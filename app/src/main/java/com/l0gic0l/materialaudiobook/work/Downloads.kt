package com.l0gic0l.materialaudiobook.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.l0gic0l.materialaudiobook.AudiobookApp
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Chapter
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.data.Track
import com.l0gic0l.materialaudiobook.source.Links
import com.l0gic0l.materialaudiobook.source.Trouble
import com.l0gic0l.materialaudiobook.source.await
import com.l0gic0l.materialaudiobook.source.extension
import com.l0gic0l.materialaudiobook.source.isAudioName
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** How a download is doing: [part] of it is there, or it stopped because of [trouble]. */
data class Fetching(val part: Float = 0f, val waiting: Boolean = true, val trouble: String? = null)

/** Downloads whole books, one file after the other, also while the app is closed. */
class Downloads(private val context: Context) {
    internal val going = MutableStateFlow<Map<String, Fetching>>(emptyMap())
    val state: StateFlow<Map<String, Fetching>> = going.asStateFlow()

    /** Fetches a book, or only its track [one]. Of a show it is always one. */
    fun start(id: String, wifiOnly: Boolean, one: String? = null) {
        going.update { it + (id to Fetching()) }
        WorkManager.getInstance(context).cancelUniqueWork("ahead-$id")
        val request = OneTimeWorkRequestBuilder<DownloadWorker>().setInputData(workDataOf(BOOK to id, ONE to one)).addTag(BOOK)
            .setConstraints(constraints(AudiobookApp.of(context).library.now.book(id), wifiOnly))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 20, TimeUnit.SECONDS)
        // Android only starts work at once that waits for nothing but the network.
        request.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        WorkManager.getInstance(context).enqueueUniqueWork("book-$id", if (one != null) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE, request.build())
    }

    /** Fetches the parts of a book that come next, without a word, where the whole book is not on its way already. */
    fun ahead(id: String) {
        if (id in going.value) return
        val shelf = AudiobookApp.of(context).library.now
        val book = shelf.book(id) ?: return
        if (wanted(book, shelf.of(book).spot.track, shelf.prefs.ahead).isEmpty()) return
        val request = OneTimeWorkRequestBuilder<DownloadWorker>().setInputData(workDataOf(BOOK to id, AHEAD to true)).setConstraints(constraints(book, shelf.prefs.wifiOnly)).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
        WorkManager.getInstance(context).enqueueUniqueWork("ahead-$id", ExistingWorkPolicy.KEEP, request.build())
    }

    private fun constraints(book: Book?, wifiOnly: Boolean): Constraints {
        // Android calls a network connected only when the internet is behind it, which a server at home can do without.
        val home = book?.tracks?.all { it.onDevice || it.url.toHttpUrlOrNull()?.let { u -> Links.isHome(u.host) } == true } == true
        return Constraints.Builder().setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else if (home) NetworkType.NOT_REQUIRED else NetworkType.CONNECTED).build()
    }

    fun stop(id: String) {
        WorkManager.getInstance(context).cancelUniqueWork("ahead-$id")
        WorkManager.getInstance(context).cancelUniqueWork("book-$id")
        going.update { it - id }
    }

    companion object { 
        internal const val BOOK = "book"
        internal const val AHEAD = "ahead"
        internal const val ONE = "one"

        /** The tracks to fetch so that the one at [at] and [n] after it are there. */
        internal fun wanted(book: Book, at: Int, n: Int): List<Int> = if (n == 0) emptyList() else (at..at + n).filter { i -> book.tracks.getOrNull(i)?.onDevice == false }
    }
}

class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app get() = AudiobookApp.of(applicationContext)
    private val id = params.inputData.getString(Downloads.BOOK).orEmpty()
    private val ahead = params.inputData.getBoolean(Downloads.AHEAD, false)
    private val one = params.inputData.getString(Downloads.ONE)

    override suspend fun doWork(): Result {
        val book = app.library.now.book(id) ?: return Result.failure()
        fun tell(f: Fetching) = if (ahead) Unit else app.downloads.going.update { it + (id to f) }
        runCatching { setForeground(getForegroundInfo()) }
        return try {
            val folder = app.library.folderOf(id).apply { mkdirs() }
            // Asked before the first file comes, and not after an hour.
            val tree = app.library.now.prefs.folder
            if (tree.isNotEmpty() && !withContext(Dispatchers.IO) { app.outside.open(tree) }) throw Trouble(LOST)
            val copies = withContext(Dispatchers.IO) { app.library.copiesOf(book) }
            for ((i, track) in book.tracks.withIndex()) {
                if (track.onDevice && (track.file == null || copies[i] != null)) continue
                if (one != null && track.key != one) continue
                // The person listens on meanwhile, so what is wanted is asked each time.
                if (ahead && i !in app.library.now.let { s -> Downloads.wanted(s.book(id) ?: book, s.of(book).spot.track, s.prefs.ahead) }) continue
                fun part(p: Float) {
                    tell(Fetching(if (one != null) p else (i + p) / book.tracks.size, waiting = false))
                }
                part(0f)
                // Named by its address too, as parts can be put in another order later.
                val name = "%04d-%s".format(i + 1, track.url.hashCode().toUInt().toString(16))
                val file = if (track.page) app.youtube.download(track.url, folder, name, ::part) else fetch(app.http.client, track, folder, name, ::part)
                val tags = withContext(Dispatchers.IO) { app.device.tagsOf(Uri.fromFile(file)) }
                val bytes = file.length()
                val kept = if (tree.isEmpty()) file.name else withContext(Dispatchers.IO) { moveOut(file, tree, "%02d %s".format(i + 1, track.title)) }
                app.library.change(id) {
                    // The feed may have changed meanwhile, so the track is found by its address.
                    val at = tracks.indexOfFirst { it.key == track.key }
                    val inside = tags?.marks.orEmpty().takeIf { it.size > 1 && marks.none { m -> m.track == at } }.orEmpty()
                    if (at < 0) this else copy(
                        tracks = tracks.mapIndexed { n, t -> if (n == at) t.copy(file = kept, bytes = bytes, ahead = ahead, seconds = tags?.seconds?.takeIf { it > 0 } ?: t.seconds) else t },
                        marks = (marks + inside.map { Chapter(it.first, at, it.second) }).sortedWith(compareBy({ it.track }, { it.at })),
                    )
                }
                getSystem().notify(NOTE, note(book.title, (i + 1) * 100 / book.tracks.size))
            }
            if (!ahead) { app.downloads.going.update { it - id }; if (app.library.now.prefs.writeNew) app.writing.startAll() }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Journal.note("Download", "${book.title}: $e")
            // A connection that broke off comes back; an answer of "no" stays the same.
            if (e !is Trouble && e is IOException && runAttemptCount < 4) { tell(Fetching(trouble = null)); Result.retry() }
            else { tell(Fetching(waiting = false, trouble = e.message ?: "The download failed.")); Result.failure() }
        }
    }

    /** Moves [file] into the folder this book has already, or else into a new one in [tree]. */
    private fun moveOut(file: File, tree: String, name: String): String = try {
        val book = app.library.now.book(id)
        val old = book?.folder?.takeIf { app.outside.inside(it).isNotEmpty() }
        val dir = old ?: app.outside.make(tree, listOfNotNull(book?.author?.ifEmpty { null }, book?.title ?: "Audiobook").joinToString(" - ")).also { d -> app.library.change(id) { copy(folder = d) } }
        app.outside.put(file, dir, name).also { file.delete() }
    } catch (e: Exception) {
        throw Trouble(if (app.outside.open(tree)) "The download can't be written to the folder. Is there room?" else LOST, e)
    }

    private fun getSystem() = applicationContext.getSystemService(NotificationManager::class.java).apply {
        createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
    }

    private fun note(title: String, percent: Int) = NotificationCompat.Builder(applicationContext, CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle(title).setContentText("Downloading").setProgress(100, percent, percent == 0).setOngoing(true).setOnlyAlertOnce(true).build()

    override suspend fun getForegroundInfo(): ForegroundInfo {
        getSystem()
        return ForegroundInfo(NOTE, note(app.library.now.book(id)?.title ?: "Audiobook", 0), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        private const val CHANNEL = "downloads"
        private const val NOTE = 41
        private const val LOST = "The folder for downloads is out of reach. Choose it again in Settings."

        /** Fetches one file into [folder], going on where an earlier try broke off. */
        internal suspend fun fetch(client: OkHttpClient, track: Track, folder: File, name: String, onPart: (Float) -> Unit): File = withContext(Dispatchers.IO) {
            val draft = File(folder, "$name.part")
            val have = draft.length()
            val request = Request.Builder().url(track.url).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
            client.newCall(request).await().use { r ->
                if (r.code == 416) { draft.delete(); throw IOException("The file changed on the server.") }
                if (r.code >= 500 || r.code == 429) throw IOException("The server is busy (${r.code}).")
                if (!r.isSuccessful) throw Trouble("The server refused the file (${r.code}).")
                val type = r.header("Content-Type").orEmpty()
                if (type.startsWith("text/html")) throw Trouble("The server sent a web page instead of audio.")
                // A server that knows nothing of ranges sends everything again.
                val goingOn = r.code == 206
                val whole = r.body.contentLength().let { if (it < 0) -1 else it + if (goingOn) have else 0 }
                var got = if (goingOn) have else 0L
                r.body.byteStream().use { from ->
                    java.io.FileOutputStream(draft, goingOn).use { to ->
                        val buffer = ByteArray(1 shl 16)
                        var told = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = from.read(buffer)
                            if (n < 0) break
                            to.write(buffer, 0, n)
                            got += n
                            if (whole > 0 && got - told > whole / 100) { told = got; onPart(got.toFloat() / whole) }
                        }
                    }
                }
                if (whole > 0 && got < whole) throw IOException("The connection broke off.")
                val ending = track.url.takeIf { it.isAudioName() }?.extension() ?: r.request.url.toString().takeIf { it.isAudioName() }?.extension() ?: when {
                    "mp4" in type || "m4a" in type -> "m4a"
                    "ogg" in type || "opus" in type -> "ogg"
                    else -> "mp3"
                }
                File(folder, "$name.$ending").also { if (!draft.renameTo(it)) throw Trouble("There is no room for the download.") }
            }
        }
    }
}
