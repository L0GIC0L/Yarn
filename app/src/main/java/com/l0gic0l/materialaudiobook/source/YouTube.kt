package com.l0gic0l.materialaudiobook.source

import android.content.Context
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Chapter
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.Track
import com.l0gic0l.materialaudiobook.said.Piece
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Audio from YouTube, through yt-dlp. It is unpacked the first time it is needed and brings itself up to date. */
class YouTube(private val context: Context) {
    /** Hears of the chapters of a video, by its page, whenever YouTube has told them. */
    var onChapters: (String, List<Chapter>) -> Unit = { _, _ -> }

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

    /** Long videos that fit [wish]. Before anyone has typed, readings of LibriVox, which are in the public domain. */
    suspend fun search(wish: Wish, page: Int = 1): List<Hit> {
        prepare()
        return hitsOf(answer(flat(searchOf(wish)).addOption("--playlist-items", "${(page - 1) * PAGE + 1}-${page * PAGE}")).also(::note))
    }

    /** YouTube's player is a puzzle that takes a phone many seconds, so its solution is kept. Without a folder for it, it would be solved each time. */
    private fun ask(url: String) = YoutubeDLRequest(url).addOption("--cache-dir", File(context.cacheDir, "yt-dlp").path).addOption("--no-warnings").addOption("--socket-timeout", "20").addOption("--extractor-retries", "1")

    /** The channel of each video seen so far, by its page. */
    private val channels = ConcurrentHashMap<String, String>()
    private fun note(j: JsonObject) {
        for (e in j.arr("entries").mapNotNull { it as? JsonObject } + j) { val id = e.words("id"); val c = e.words("channel_id"); if (id != null && c != null) channels["https://www.youtube.com/watch?v=$id"] = c }
    }

    /**
     * The other parts of the book that [seed] is a part of: from a playlist of its channel that has the video in it and
     * fits by name, or else from the videos of the channel whose titles differ in their number only. Videos of any
     * channel that might belong to it follow, not taken.
     */
    suspend fun parts(seed: Hit): List<Part> {
        prepare()
        // Without its channel there is still the search.
        if (channels[seed.link] == null) runCatching { note(answer(flat(seed.link).addOption("--ignore-no-formats-error"))) }.onFailure { if (it is CancellationException) throw it }
        val channel = channels[seed.link] ?: return Parts.of(seed, lookFor(Parts.nameOf(seed.title)))
        val name = Parts.nameOf(seed.title)
        val (found, others) = coroutineScope {
            val wide = async { runCatching { lookFor(name) }.getOrElse { if (it is CancellationException) throw it else emptyList() } }
            answer(flat("https://www.youtube.com/channel/$channel/search".toHttpUrl().newBuilder().addQueryParameter("query", name).build().toString()).addOption("--playlist-items", "1-60")) to wide.await()
        }
        note(found)
        val near = hitsOf(found) + others
        val lists = found.arr("entries").mapNotNull { it as? JsonObject }.filter { "list=" in it.words("url").orEmpty() && Parts.fits(it.words("title").orEmpty(), seed.title) }
        for (l in lists.take(2)) {
            val videos = hitsOf(answer(flat(l.words("url")!!)))
            if (videos.size > 1 && videos.any { it.id == seed.id }) {
                // A playlist may hold a whole series; the other books of it are not parts of this one.
                val own = Parts.of(seed, videos).filter { it.on }
                if (own.size > 1) return own + Parts.maybe(seed, (videos + near).distinctBy { it.id }.filter { h -> own.none { it.hit.id == h.id } })
                // The channel knows its order, but some add the newest on top.
                val numbered = videos.map { Parts.numbers(it.title) }
                return (if (numbered.all { it.isNotEmpty() } && numbered.distinct().size == videos.size) Parts.sorted(videos) else videos).map { Part(it) } + Parts.maybe(seed, near.filter { h -> videos.none { it.id == h.id } }.distinctBy { it.id })
            }
        }
        return Parts.of(seed, near)
    }

    /** Videos of any length and channel that fit [words]. */
    suspend fun lookFor(words: String): List<Hit> {
        prepare()
        val url = "https://www.youtube.com/results".toHttpUrl().newBuilder().addQueryParameter("search_query", if ("audio" in words.lowercase()) words else "$words audiobook").addQueryParameter("sp", "EgIQAQ==").build()
        return hitsOf(answer(flat(url.toString()).addOption("--playlist-items", "1-40")).also(::note))
    }

    /** Music that fits [words]. */
    suspend fun music(words: String): List<Hit> {
        prepare()
        return hitsOf(answer(flat("https://www.youtube.com/results".toHttpUrl().newBuilder().addQueryParameter("search_query", words).addQueryParameter("sp", "EgIQAQ==").build().toString()).addOption("--playlist-items", "1-20")))
    }

    private fun flat(url: String) = ask(url).addOption("-J").addOption("--flat-playlist")

    private suspend fun answer(request: YoutubeDLRequest): JsonObject {
        val start = System.currentTimeMillis()
        val said = withTimeoutOrNull(LIMIT) { run(request, UUID.randomUUID().toString()) { } } ?: throw Trouble("YouTube did not answer in time. Try again.")
        Journal.note(TAG, "yt-dlp answered after ${System.currentTimeMillis() - start} ms")
        return withContext(Dispatchers.Default) { parse(said.substring(said.indexOf('{').coerceAtLeast(0))) }
    }

    /** Where the sound of a video is, and the [headers] to ask for it with. It works after [from], when the time for ads is over, and before [until]. */
    data class Sound(val url: String, val headers: Map<String, String>, val from: Long, val until: Long)

    private val sounds = ConcurrentHashMap<String, Sound>()

    suspend fun sound(url: String): Sound {
        val known = sounds[url]?.takeIf { it.until > System.currentTimeMillis() }
        val sound = known ?: run {
            prepare()
            val j = answer(ask(url).addOption("-J").addOption("-f", SOUND).addOption("--no-playlist"))
            onChapters(url, chaptersOf(j))
            soundOf(j, System.currentTimeMillis()).also { sounds[url] = it }
        }
        // YouTube refuses who comes too early.
        delay((sound.from - System.currentTimeMillis()).coerceIn(0, 60_000))
        return sound
    }

    /** Asks anew the next time, because the address no longer works. */
    fun forget(url: String) { sounds.remove(url) }

    /** What a video or a playlist holds. */
    suspend fun book(url: String): Book {
        prepare()
        val j = answer(flat(url).addOption("-f", SOUND).addOption("--ignore-no-formats-error"))
        note(j)
        val book = bookOf(j, url)
        // The answer about one video already says where its sound is, which saves asking again when it is played.
        if (book.tracks.size == 1 && j.words("url")?.startsWith("https") == true) runCatching { sounds[book.tracks[0].url] = soundOf(j, System.currentTimeMillis()) }
        return book
    }

    /** The chapters of a video: its own, or the times its description lists. */
    suspend fun chapters(url: String): List<Chapter> {
        prepare()
        return chaptersOf(answer(ask(url).addOption("-J").addOption("--no-playlist").addOption("--ignore-no-formats-error"))).also { onChapters(url, it) }
    }

    /** What is said in a video by its own captions, or by those YouTube made; null when there are none. */
    suspend fun captions(url: String): Piece? {
        prepare()
        val folder = File(context.cacheDir, "captions-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            // Those of the language that is spoken end in "orig"; others may be translations.
            run(ask(url).addOption("--skip-download").addOption("--no-playlist").addOption("--ignore-no-formats-error").addOption("--write-subs").addOption("--write-auto-subs").addOption("--sub-langs", ".*-orig,en").addOption("--sub-format", "json3").addOption("-o", "${folder.path}/c.%(ext)s"), UUID.randomUUID().toString()) { }
            val file = folder.listFiles().orEmpty().filter { it.extension == "json3" }.maxByOrNull { if ("-orig" in it.name) 1 else 0 } ?: return null
            return withContext(Dispatchers.Default) { captionsOf(parse(file.readText())) }
        } finally {
            folder.deleteRecursively()
        }
    }

    /** Fetches the audio of the video at [url] into [folder], under [name] and an ending that fits it. */
    suspend fun download(url: String, folder: File, name: String, onPart: (Float) -> Unit): File {
        prepare()
        folder.mkdirs()
        val request = ask(url).addOption("-f", "bestaudio[ext=m4a]/bestaudio").addOption("--no-playlist").addOption("--no-mtime").addOption("--fixup", "never")
            .addOption("-o", "${folder.path}/$name.%(ext)s").addOption("--write-info-json")
        run(request, UUID.randomUUID().toString()) { if (it in 0f..100f) onPart(it / 100) }
        File(folder, "$name.info.json").let { f -> runCatching { onChapters(url, chaptersOf(parse(f.readText()))) }; f.delete() }
        return folder.listFiles()?.firstOrNull { it.nameWithoutExtension == name && it.extension != "part" && it.extension != "ytdl" } ?: throw Trouble("YouTube gave no audio for that video.")
    }

    private suspend fun run(request: YoutubeDLRequest, id: String, onPart: (Float) -> Unit): String = try {
        runInterruptible(Dispatchers.IO) { YoutubeDL.getInstance().execute(request, id) { part, _, _ -> onPart(part) }.out }
    } catch (e: Exception) {
        if (e is CancellationException) { YoutubeDL.getInstance().destroyProcessById(id); throw e }
        Journal.note(TAG, "yt-dlp failed: ${e.message.orEmpty().take(600)}")
        throw Trouble(reason(e.message.orEmpty()), e)
    }

    companion object {
        internal const val TAG = "YouTube"
        /** One request of a slow phone, with the puzzle and all. */
        private const val LIMIT = 90_000L
        private const val SOUND = "bestaudio[ext=m4a][protocol=https]/bestaudio[protocol=https]"
        private const val CHECKED = "checked"
        private const val WEEK = 7L * 24 * 3600 * 1000

        fun knows(url: String): Boolean = url.toHttpUrlOrNull()?.host?.removePrefix("www.")?.removePrefix("m.")?.removePrefix("music.") in setOf("youtube.com", "youtu.be", "youtube-nocookie.com")

        /** What yt-dlp says is meant for people who run it by hand. */
        internal fun reason(error: String): String = when {
            "not a bot" in error || "Sign in" in error -> "YouTube wants proof that you are a person, and does not give out this video right now. Try another connection or try later."
            // For a video that is gone, but also for a connection that asked too much. The apostrophe is not always the same one.
            Regex("This content isn.t available") in error -> "YouTube does not give out this video right now. It may be gone. If others don't play either, try later or on another connection."
            "Private video" in error -> "That video is private."
            "unavailable" in error -> "That video is not available."
            "Unable to download" in error || "resolve" in error -> "Can't reach YouTube. Check your connection."
            else -> error.lines().lastOrNull { "ERROR" in it }?.substringAfter("ERROR:")?.trim()?.take(200)?.ifEmpty { null } ?: "YouTube gave no audio. Updating yt-dlp in Settings may help."
        }

        private const val PAGE = 20

        internal fun searchOf(wish: Wish): String {
            val words = wish.words.trim()
            val all = listOfNotNull(words.ifEmpty { "LibriVox" }, wish.genre?.label, wish.tongue.label.takeIf { wish.tongue != Tongue.ANY && wish.tongue != Tongue.ENGLISH }, "audiobook".takeIf { !words.contains("audiobook", ignoreCase = true) })
            // YouTube's own filters: videos of more than 20 minutes, and Creative Commons on top.
            return "https://www.youtube.com/results".toHttpUrl().newBuilder().addQueryParameter("search_query", all.joinToString(" ")).addQueryParameter("sp", if (wish.free) "EgYQARgCMAE=" else "EgQQARgC").build().toString()
        }

        internal fun hitsOf(j: JsonObject): List<Hit> = j.arr("entries").mapNotNull { it as? JsonObject }.mapNotNull { e ->
            val id = e.words("id") ?: return@mapNotNull null
            // What is on the air has no length and no end.
            val seconds = e.words("duration")?.toDoubleOrNull() ?: return@mapNotNull null
            Hit(idOf("yt", id), e.words("title") ?: "Video", e.words("channel") ?: e.words("uploader").orEmpty(), pictureOf(e.arr("thumbnails")), seconds, Origin.YOUTUBE, "https://www.youtube.com/watch?v=$id")
        }

        internal fun soundOf(j: JsonObject, now: Long): Sound {
            val url = j.words("url") ?: throw Trouble("YouTube gave no audio for that video.")
            val until = url.toHttpUrlOrNull()?.queryParameter("expire")?.toLongOrNull()?.let { it * 1000 - 600_000 } ?: (now + 3_600_000)
            val from = j.words("available_at")?.toDoubleOrNull()?.let { (it * 1000).toLong() } ?: 0
            return Sound(url, j.obj("http_headers")?.let { h -> h.keys.associateWith { h.words(it).orEmpty() } }.orEmpty(), from, until)
        }

        private fun pictureOf(all: List<JsonElement>): String? = all.mapNotNull { it as? JsonObject }.maxByOrNull { it.words("width")?.toIntOrNull() ?: 0 }?.words("url")

        /** One book of several videos, in the order of [parts]. */
        fun bookOf(parts: List<Hit>, title: String, author: String) = Book(
            id = idOf("yt", parts.joinToString { it.link }), title = title, author = author, cover = parts.first().cover, origin = Origin.YOUTUBE, link = parts.first().link,
            tracks = parts.map { Track(it.title, it.link, it.seconds, page = true) },
        )

        /** The words of captions in YouTube's own form. Where it gives times for whole lines only, the words share them by their length. */
        internal fun captionsOf(j: JsonObject): Piece? {
            val words = ArrayList<String>()
            val at = ArrayList<Long>()
            var end = 0L
            for (e in j.arr("events").mapNotNull { it as? JsonObject }) {
                val start = e.words("tStartMs")?.toLongOrNull() ?: continue
                val long = e.words("dDurationMs")?.toLongOrNull() ?: 0
                val pieces = e.arr("segs").mapNotNull { it as? JsonObject }
                val line = pieces.joinToString("") { it.words("utf8").orEmpty() }
                // What is no speech stands in brackets, like [Music].
                if (line.isBlank() || line.trim().let { it.startsWith("[") && it.endsWith("]") }) continue
                end = maxOf(end, start + long)
                if (pieces.size > 1 || pieces[0].words("tOffsetMs") != null || "aAppend" in e) for (p in pieces) {
                    val said = p.words("utf8").orEmpty().trim()
                    if (said.isNotEmpty()) for (w in said.split(Regex("\\s+"))) { words += w; at += start + (p.words("tOffsetMs")?.toLongOrNull() ?: 0) }
                } else {
                    val all = line.trim().split(Regex("\\s+"))
                    var before = 0
                    val whole = all.sumOf { it.length + 1 }
                    for (w in all) { words += w; at += start + long * before / whole; before += w.length + 1 }
                }
            }
            return if (words.isEmpty()) null else Piece(0, end, words, at)
        }

        internal fun chaptersOf(j: JsonObject) = j.arr("chapters").mapNotNull { it as? JsonObject }.map { Chapter(it.words("title") ?: "Chapter", 0, ((it.words("start_time")?.toDoubleOrNull() ?: 0.0) * 1000).toLong()) }

        internal fun bookOf(j: JsonObject, url: String): Book {
            val entries = j.arr("entries").mapNotNull { it as? JsonObject }
            fun page(o: JsonObject) = o.words("webpage_url") ?: o.words("url")?.takeIf { it.startsWith("http") } ?: "https://www.youtube.com/watch?v=${o.words("id")}"
            val gone = setOf("[Private video]", "[Deleted video]")
            val tracks = if (entries.isEmpty()) listOf(Track(j.words("title") ?: "Video", page(j), j.words("duration")?.toDoubleOrNull() ?: 0.0, page = true))
            else entries.filter { it.words("title") !in gone }.map { Track(it.words("title") ?: "Video", page(it), it.words("duration")?.toDoubleOrNull() ?: 0.0, page = true) }
            if (tracks.isEmpty()) throw Trouble("There are no videos in that playlist.")
            return Book(
                id = idOf("yt", j.words("id") ?: url), title = j.words("title") ?: "YouTube", author = j.words("channel") ?: j.words("uploader").orEmpty(), about = j.words("description").orEmpty().trim(),
                cover = j.words("thumbnail") ?: pictureOf(j.arr("thumbnails").ifEmpty { (entries.firstOrNull() ?: j).arr("thumbnails") }), origin = Origin.YOUTUBE, link = j.words("webpage_url") ?: url, tracks = tracks,
                marks = if (entries.isEmpty()) chaptersOf(j) else emptyList(),
            )
        }
    }
}
