package com.l0gic0l.materialaudiobook.source

import android.content.Context
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Chapter
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.Track
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Audio from YouTube, through yt-dlp. It is unpacked the first time it is needed and brings itself up to date. */
class YouTube(private val context: Context) {
    private val gate = Mutex()
    private var ready = false
    private val prefs by lazy { context.getSharedPreferences("ytdlp", Context.MODE_PRIVATE) }

    private suspend fun prepare() = gate.withLock {
        if (ready) return@withLock
        runInterruptible(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().init(context)
            } catch (e: Exception) {
                throw Trouble("The YouTube part of the app could not start on this phone.", e)
            }
        }
        ready = true
        // YouTube changes often, and an old yt-dlp soon stops working.
        if (System.currentTimeMillis() - prefs.getLong(CHECKED, 0) > WEEK) runCatching { updateNow() }
    }

    /** Fetches the newest yt-dlp and says which one that is. */
    suspend fun update(): String {
        prepare()
        return gate.withLock { updateNow() }
    }

    private suspend fun updateNow(): String = runInterruptible(Dispatchers.IO) {
        try {
            YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
        } catch (e: Exception) {
            throw Trouble("yt-dlp could not be updated. Try again later.", e)
        }
        prefs.edit().putLong(CHECKED, System.currentTimeMillis()).apply()
        YoutubeDL.getInstance().versionName(context) ?: "newest version"
    }

    /** What a video or a playlist holds. */
    suspend fun book(url: String): Book {
        prepare()
        val out = run(YoutubeDLRequest(url).addOption("-J").addOption("--flat-playlist").addOption("--no-warnings"), UUID.randomUUID().toString()) { }
        return bookOf(parse(out.substring(out.indexOf('{').coerceAtLeast(0))), url)
    }

    /** Fetches the audio of the video at [url] into [folder], under [name] and an ending that fits it. */
    suspend fun download(url: String, folder: File, name: String, onPart: (Float) -> Unit): File {
        prepare()
        folder.mkdirs()
        val request = YoutubeDLRequest(url).addOption("-f", "bestaudio[ext=m4a]/bestaudio").addOption("--no-playlist").addOption("--no-mtime").addOption("--fixup", "never")
            .addOption("-o", "${folder.path}/$name.%(ext)s")
        run(request, UUID.randomUUID().toString()) { if (it in 0f..100f) onPart(it / 100) }
        return folder.listFiles()?.firstOrNull { it.nameWithoutExtension == name && it.extension != "part" && it.extension != "ytdl" } ?: throw Trouble("YouTube gave no audio for that video.")
    }

    private suspend fun run(request: YoutubeDLRequest, id: String, onPart: (Float) -> Unit): String = try {
        runInterruptible(Dispatchers.IO) { YoutubeDL.getInstance().execute(request, id) { part, _, _ -> onPart(part) }.out }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) { YoutubeDL.getInstance().destroyProcessById(id); throw e }
        throw Trouble(reason(e.message.orEmpty()), e)
    }

    companion object {
        private const val CHECKED = "checked"
        private const val WEEK = 7L * 24 * 3600 * 1000

        fun knows(url: String): Boolean = url.toHttpUrlOrNull()?.host?.removePrefix("www.")?.removePrefix("m.")?.removePrefix("music.") in setOf("youtube.com", "youtu.be", "youtube-nocookie.com")

        /** What yt-dlp says is meant for people who run it by hand. */
        internal fun reason(error: String): String = when {
            "not a bot" in error || "Sign in" in error -> "YouTube wants proof that you are a person, and does not give out this video right now. Try another connection or try later."
            "Private video" in error -> "That video is private."
            "unavailable" in error -> "That video is not available."
            "Unable to download" in error || "resolve" in error -> "Can't reach YouTube. Check your connection."
            else -> error.lines().lastOrNull { "ERROR" in it }?.substringAfter("ERROR:")?.trim()?.take(200)?.ifEmpty { null } ?: "YouTube gave no audio. Updating yt-dlp in Settings may help."
        }

        internal fun bookOf(j: JsonObject, url: String): Book {
            val entries = j.arr("entries").mapNotNull { it as? JsonObject }
            fun page(o: JsonObject) = o.words("webpage_url") ?: o.words("url")?.takeIf { it.startsWith("http") } ?: "https://www.youtube.com/watch?v=${o.words("id")}"
            val gone = setOf("[Private video]", "[Deleted video]")
            val tracks = if (entries.isEmpty()) listOf(Track(j.words("title") ?: "Video", page(j), j.words("duration")?.toDoubleOrNull() ?: 0.0, page = true))
            else entries.filter { it.words("title") !in gone }.map { Track(it.words("title") ?: "Video", page(it), it.words("duration")?.toDoubleOrNull() ?: 0.0, page = true) }
            if (tracks.isEmpty()) throw Trouble("There are no videos in that playlist.")
            val pictures = j.arr("thumbnails").ifEmpty { (entries.firstOrNull() ?: j).arr("thumbnails") }.mapNotNull { it as? JsonObject }
            return Book(
                id = idOf("yt", j.words("id") ?: url), title = j.words("title") ?: "YouTube", author = j.words("channel") ?: j.words("uploader").orEmpty(), about = j.words("description").orEmpty().trim(),
                cover = j.words("thumbnail") ?: pictures.maxByOrNull { it.words("width")?.toIntOrNull() ?: 0 }?.words("url"), origin = Origin.YOUTUBE, link = j.words("webpage_url") ?: url, tracks = tracks,
                marks = if (entries.isEmpty()) j.arr("chapters").mapNotNull { it as? JsonObject }.map { Chapter(it.words("title") ?: "Chapter", 0, ((it.words("start_time")?.toDoubleOrNull() ?: 0.0) * 1000).toLong()) } else emptyList(),
            )
        }
    }
}
