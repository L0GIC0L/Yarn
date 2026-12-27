package com.l0gic0l.materialaudiobook.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.l0gic0l.materialaudiobook.AudiobookApp
import com.l0gic0l.materialaudiobook.R
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.source.Trouble
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Writes down whole books, also while the app is closed. */
class Writing(private val context: Context) {
    internal val going = MutableStateFlow<Map<String, Fetching>>(emptyMap())
    /** How it goes, by the id of the book. All downloads together go by [ALL]. */
    val state: StateFlow<Map<String, Fetching>> = going.asStateFlow()

    init {
        // What waits for the charger still does after a new start of the app.
        AudiobookApp.of(context).scope.launch {
            val waits = runCatching { WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(NAME).first().any { !it.state.isFinished } }.getOrDefault(false)
            if (waits) going.update { if (ALL in it) it else it + (ALL to Fetching()) }
        }
    }

    /** Writes down one book, and at once. */
    fun start(id: String) {
        going.update { it + (id to Fetching()) }
        WorkManager.getInstance(context).enqueueUniqueWork("words-$id", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<WritingWorker>().setInputData(workDataOf(Downloads.BOOK to id)).setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build())
    }

    /** Writes down all that is downloaded, one book after the other; only while the phone charges, unless the person wants it otherwise. */
    fun startAll() {
        going.update { it + (ALL to Fetching()) }
        val request = OneTimeWorkRequestBuilder<WritingWorker>().setInputData(workDataOf(Downloads.BOOK to ALL))
        // Android starts nothing at once that waits for the charger.
        if (AudiobookApp.of(context).library.now.prefs.writeCharging) request.setConstraints(Constraints.Builder().setRequiresCharging(true).build()) else request.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request.build())
    }

    fun stop(id: String) {
        WorkManager.getInstance(context).cancelUniqueWork("words-$id")
        going.update { it - id }
    }

    companion object {
        const val ALL = "*"
        private const val NAME = "words-$ALL"
    }
}

class WritingWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app get() = AudiobookApp.of(applicationContext)
    private val id = params.inputData.getString(Downloads.BOOK).orEmpty()
    private val all get() = id == Writing.ALL

    override suspend fun doWork(): Result {
        // Whoever stops it takes it off the list, and it must not come back.
        fun tell(f: Fetching) = app.writing.going.update { if (id in it) it + (id to f) else it }
        // Refused when it begins behind closed doors. Then Android stops it after a while and starts it again, and it goes on where it was.
        runCatching { setForeground(getForegroundInfo()) }
        return try {
            app.writing.going.update { it + (id to Fetching(waiting = false)) }
            if (all) downloads(::tell) else app.scribe.writeAll(id) { part -> tell(Fetching(part, waiting = false)); show(app.library.now.book(id)?.title.orEmpty(), part) }
            app.writing.going.update { it - id }
            keep()
            Result.success()
        } catch (e: CancellationException) {
            // Stopped by Android, it will be back; stopped by the person, it is gone from the list already.
            app.writing.going.update { if (id in it) it + (id to Fetching()) else it }
            throw e
        } catch (e: Exception) {
            Journal.note("Speech", "Writing all: $e")
            tell(Fetching(waiting = false, trouble = if (e is Trouble) e.message else "It stopped at a part that can't be read. Try again."))
            Result.failure()
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { app.scribe.rest() }
        }
    }

    private suspend fun downloads(tell: (Fetching) -> Unit) {
        val scribe = app.scribe
        var trouble: Exception? = null
        val passed = HashSet<String>()
        // Asked again after each book, as new ones may have come meanwhile. The one that is played most lately comes first.
        while (true) {
            val books = withContext(Dispatchers.IO) { app.library.now.let { s -> s.books.filter { b -> scribe.tracksOf(b, false).isNotEmpty() }.sortedByDescending { s.of(it).heard } } }
            val left = withContext(Dispatchers.IO) { books.filter { it.id !in passed && !scribe.done(it) } }
            val book = left.firstOrNull() ?: break
            passed += book.id
            val before = books.size - left.size
            tell(Fetching(before.toFloat() / books.size, waiting = false))
            try {
                scribe.writeAll(book.id, all = false) { part -> tell(Fetching((before + part) / books.size, waiting = false)); show(book.title, (before + part) / books.size) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // One bad file must not keep the others waiting.
                Journal.note("Speech", "${book.title}: $e")
                trouble = e
            }
            keep()
        }
        trouble?.let { throw Trouble((it as? Trouble)?.message ?: "Some files could not be read. The log says which.") }
    }

    /** Puts the words beside the backups, where there is a folder for them. */
    private suspend fun keep() = withContext(Dispatchers.IO) {
        val p = app.library.now.prefs
        if (p.backupTo.isNotEmpty() && p.backupWords) runCatching { BackupWorker.words(app) }.onFailure { Journal.note("Backup", "No words: $it") }
    }

    private fun show(title: String, part: Float) = applicationContext.getSystemService(NotificationManager::class.java).notify(NOTE, note(title, (part * 100).toInt()))

    private fun note(title: String, percent: Int): Notification = NotificationCompat.Builder(applicationContext, CHANNEL).setSmallIcon(R.drawable.ic_book).setContentTitle(title).setContentText("Writing down what is said").setProgress(100, percent, percent == 0).setOngoing(true).setOnlyAlertOnce(true).build()

    override suspend fun getForegroundInfo(): ForegroundInfo {
        applicationContext.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Writing down", NotificationManager.IMPORTANCE_LOW))
        return ForegroundInfo(NOTE, note(if (all) "Your downloads" else app.library.now.book(id)?.title ?: "Audiobook", 0), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    private companion object { const val CHANNEL = "words"; const val NOTE = 42 }
}
