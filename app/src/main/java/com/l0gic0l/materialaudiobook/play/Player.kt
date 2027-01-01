package com.l0gic0l.materialaudiobook.play

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player as Media3Player
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.data.SoundShape
import java.time.LocalTime
import com.l0gic0l.materialaudiobook.data.Bookmark
import com.l0gic0l.materialaudiobook.data.Library
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.source.Skip
import com.l0gic0l.materialaudiobook.source.Sponsors
import com.l0gic0l.materialaudiobook.source.Trouble
import com.l0gic0l.materialaudiobook.source.YouTube
import java.io.File
import java.io.InterruptedIOException
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient

/** What is going on. [playing] means it should be playing, also while it still loads. [trouble] says why it stopped by itself. */
data class Now(val book: String? = null, val track: Int = 0, val playing: Boolean = false, val loading: Boolean = false, val speed: Float = 1f, val trouble: String? = null)

/** When to stop: after some time, or at the end of the chapter when [left] is null. */
data class Sleep(val left: Long?, val whole: Long)

/**
 * The one player of the app. It remembers where the person is in every book, counts what they listen to and stops when
 * they fall asleep. All of it runs on the main thread.
 */
class Player(private val context: Context, private val library: Library, client: OkHttpClient, private val youtube: YouTube, private val sponsors: Sponsors, private val scope: CoroutineScope) {
    private val state = MutableStateFlow(Now())
    val now: StateFlow<Now> = state.asStateFlow()

    private val sleeping = MutableStateFlow<Sleep?>(null)
    val sleep: StateFlow<Sleep?> = sleeping.asStateFlow()

    private val telling = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** What the person has to know. */
    val messages = telling.asSharedFlow()

    private val hinting = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** What is good to know, where nothing went wrong. */
    val hints = hinting.asSharedFlow()
    private fun told(words: String) { hinting.tryEmit(words) }

    private val dodging = MutableSharedFlow<Skip>(extraBufferCapacity = 4)
    /** What SponsorBlock had the player skip just now. */
    val dodged = dodging.asSharedFlow()

    /** Called with a book whenever its place is worth telling others: every minute, on a pause and at its end. */
    var onRest: (Book) -> Unit = {}

    /** Where the person was before the last jump, or surely awake before the timer stopped, to go back to. It is offered for a while, and then only in the list of ways back. */
    private val left = MutableStateFlow<Bookmark?>(null)
    val leftAt: StateFlow<Bookmark?> = left.asStateFlow()
    private var offered = 0L

    /** Remembers [from] in the list of ways back, and offers it. */
    private fun leave(from: Spot, why: String) {
        val id = state.value.book ?: return
        library.progress(id) { leaving(from, why) }
        left.value = library.now.progress[id]?.ways?.firstOrNull()
        offered = 0
    }

    /** Where the person last did something, so was awake. */
    private var sure: Spot? = null
    private fun awake() { sure = spot }

    private val cache by lazy { SimpleCache(File(context.cacheDir, "audio"), LeastRecentlyUsedCacheEvictor(library.now.prefs.cacheSize.toLong() shl 20), StandaloneDatabaseProvider(context)) }

    /** How often to try again. An answer in words stays the same, what is gone stays gone, and asking YouTube takes long enough once. */
    private val patience = object : DefaultLoadErrorHandlingPolicy() {
        override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val page = info.loadEventInfo.dataSpec.uri.toString().takeIf(YouTube::knows)
            val refused = refusal(info.exception)
            Journal.note("Player", "Loading failed ${info.errorCount} times: ${info.exception}")
            if (page != null) youtube.forget(page)
            return if (causes(info.exception).any { it is Trouble } || page == null && (refused == 404 || refused == 410) || page != null && (refused == null || info.errorCount > 1)) C.TIME_UNSET else super.getRetryDelayMsFor(info)
        }
    }

    /** Where sound comes from. Files of the phone go past the cache, which only keeps what came over the network. */
    val sources: DataSource.Factory = DefaultDataSource.Factory(context, { CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(ResolvingDataSource.Factory({ Slices(OkHttpDataSource.Factory(client).createDataSource()) }, ::whereSoundIs)).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR).createDataSource() })

    private val leveler = Leveler()
    /** What is heard softly behind the book. */
    val ambience = Ambience(context, scope)
    /** The music beside the book. */
    val band = Band(context, scope) { media() }
    private fun media() = DefaultMediaSourceFactory(sources, DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)).setLoadErrorHandlingPolicy(patience)

    val exo: ExoPlayer = ExoPlayer.Builder(context, object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(leveler)).build()
    })
        .setMediaSourceFactory(media())
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(60_000, 5 * 60_000, 1_500, 3_000).build())
        .setAudioAttributes(SPEECH, true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()

    private var loudness: LoudnessEnhancer? = null
    private var ticking: Job? = null
    private var pausedAt = 0L
    /** What was loaded into the player, as it can change in the library meanwhile. */
    private var loaded: Book? = null

    val book: Book? get() = library.now.book(state.value.book)
    val spot: Spot get() = Spot(exo.currentMediaItemIndex, exo.currentPosition.coerceAtLeast(0))

    init {
        exo.addListener(object : Media3Player.Listener {
            override fun onVolumeChanged(volume: Float) { ambience.with(volume); band.with(volume) }

            override fun onEvents(player: Media3Player, events: Media3Player.Events) {
                val sounds = exo.playWhenReady && exo.playbackSuppressionReason == Media3Player.PLAYBACK_SUPPRESSION_REASON_NONE && (exo.playbackState == Media3Player.STATE_READY || exo.playbackState == Media3Player.STATE_BUFFERING)
                ambience.playing(sounds)
                band.playing(sounds)
                state.update { it.copy(track = exo.currentMediaItemIndex, playing = exo.playWhenReady && exo.playbackState != Media3Player.STATE_ENDED && exo.playerError == null, loading = exo.playbackState == Media3Player.STATE_BUFFERING, speed = exo.playbackParameters.speed, trouble = if (exo.playbackState == Media3Player.STATE_IDLE) it.trouble else null) }
            }

            override fun onPlayWhenReadyChanged(play: Boolean, reason: Int) {
                if (play) {
                    val away = SystemClock.elapsedRealtime() - pausedAt
                    if (pausedAt > 0 && library.now.prefs.smartRewind) rewindFor(away)?.let { exo.seekTo((exo.currentPosition - (it * library.now.prefs.rewind.factor).toLong()).coerceAtLeast(0)) }
                    pausedAt = 0
                    began()
                } else {
                    pausedAt = SystemClock.elapsedRealtime()
                    keep()
                    library.flush()
                    book?.let(onRest)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) = if (isPlaying) tick() else { ticking?.cancel(); keep() }

            override fun onPlaybackStateChanged(s: Int) { if (s == Media3Player.STATE_BUFFERING) watch() else watching?.cancel(); if (s == Media3Player.STATE_ENDED && exo.mediaItemCount > 0) finished() }

            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                if (reason == Media3Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) { if (loaded?.isShow == true) nextEpisode() else keep() }
                lookAhead()
            }

            override fun onAudioSessionIdChanged(id: Int) = boost()

            override fun onPlayerError(error: PlaybackException) {
                val book = book
                val gone = error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND || error.errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION
                // The address of a video's sound can end early.
                book?.tracks?.getOrNull(exo.currentMediaItemIndex)?.takeIf { it.page }?.let { youtube.forget(it.url) }
                val said = causes(error).firstOrNull { it is Trouble }?.message
                val refused = refusal(error)
                val video = book?.tracks?.getOrNull(exo.currentMediaItemIndex)?.let { it.page && it.file == null } == true
                val words = when {
                    said != null -> said
                    video && refused != null -> "YouTube refuses the sound of this video ($refused). Try later, or update yt-dlp in Settings."
                    error.errorCode in 2000..2999 && gone -> "The file of this part is gone."
                    error.errorCode in 2000..2999 && book?.onDevice != true -> "Can't reach the audio. Check your connection, or download the book."
                    error.errorCode in 2000..2999 -> "The file could not be read."
                    else -> "This phone can't play that file."
                }
                stopped(words)
            }
        })
        scope.launch { combine(library.state, state) { s, n -> s.book(n.book) to n.track }.distinctUntilChanged().collect { (b, _) -> if (b != null) freshen(b) } }
        scope.launch {
            library.state.map { it.prefs }.distinctUntilChanged().collect {
                exo.skipSilenceEnabled = it.skipSilence
                leveler.on = it.evenVolume
                ambience.choose(it.noise, it.noiseLevel)
                band.choose(if (it.musicOn) Tunes(it.music, it.shuffle && it.music.isNotEmpty()) else Tunes(), it.musicLevel)
                exo.setAudioAttributes(SPEECH, !it.playOver)
                exo.setHandleAudioBecomingNoisy(it.unplugPause)
                boost()
                applySpeed()
            }
        }
    }

    /** A video has its sound at an address that changes, so the cache and the library go by its page. Runs where the audio loads. */
    private fun whereSoundIs(asked: DataSpec): DataSpec {
        val page = asked.uri.toString()
        if (!YouTube.knows(page)) return asked
        val sound = try { runBlocking { youtube.sound(page) } } catch (e: InterruptedException) { throw InterruptedIOException().apply { initCause(e) } }
        return asked.buildUpon().setUri(sound.url).setHttpRequestHeaders(asked.httpRequestHeaders + sound.headers).build()
    }

    private fun causes(e: Throwable) = generateSequence(e) { it.cause }

    /** The number a server refused with. */
    private fun refusal(e: Throwable): Int? = causes(e).firstNotNullOfOrNull { (it as? HttpDataSource.InvalidResponseCodeException)?.responseCode }

    private fun stopped(words: String) {
        Journal.note("Player", "Stopped: $words ${exo.playerError?.let { e -> causes(e).joinToString(" < ") { it.toString() } }.orEmpty()}")
        state.update { it.copy(trouble = words, playing = false, loading = false) }
        telling.tryEmit(words)
    }

    private var watching: Job? = null

    /** Nobody should look at a turning wheel forever. */
    private fun watch() {
        watching?.cancel()
        watching = scope.launch {
            var had = exo.totalBufferedDuration
            var since = SystemClock.elapsedRealtime()
            while (isActive) {
                delay(2_000)
                val has = exo.totalBufferedDuration
                if (has != had) { had = has; since = SystemClock.elapsedRealtime() }
                if (SystemClock.elapsedRealtime() - since < STUCK) continue
                exo.pause()
                exo.stop()
                stopped("The sound does not arrive. Check your connection and try again.")
                break
            }
        }
    }

    /** Tries again after something went wrong. */
    fun again() { if (state.value.trouble != null) { exo.prepare(); exo.play() } }

    /** Notes where the person begins to listen, to find the way back after nodding off, and starts the timer at bedtime. */
    private fun began() {
        val id = state.value.book ?: return
        val here = spot
        awake()
        library.progress(id) {
            val last = trail.firstOrNull()?.spot
            if (last != null && last.track == here.track && kotlin.math.abs(last.at - here.at) < 60_000) this else copy(trail = (listOf(Bookmark(System.currentTimeMillis(), here)) + trail).take(20))
        }
        val p = library.now.prefs
        if (p.bedtime && sleeping.value == null && SystemClock.elapsedRealtime() - declined > 6 * 3600_000L && isNight(LocalTime.now().hour, p.bedFrom, p.bedTo)) sleepIn(p.sleepMinutes)
    }

    /** When the person last turned the timer off by hand. */
    private var declined = -24 * 3600_000L
    fun noSleep() { declined = SystemClock.elapsedRealtime(); stayAwake() }

    private var equalizer: Equalizer? = null

    private fun boost() {
        runCatching {
            equalizer?.release()
            equalizer = null
            val shape = library.now.prefs.sound
            if (shape != SoundShape.PLAIN && exo.audioSessionId != C.AUDIO_SESSION_ID_UNSET) equalizer = Equalizer(0, exo.audioSessionId).apply {
                val (low, high) = bandLevelRange.let { it[0].toInt() to it[1].toInt() }
                for (b in 0 until numberOfBands) setBandLevel(b.toShort(), (shape.gain(getCenterFreq(b.toShort()) / 1000) * 100).coerceIn(low, high).toShort())
                enabled = true
            }
        }.onFailure { Journal.note("Player", "No equalizer: $it") }
        val db = library.now.prefs.boost * 3
        runCatching {
            loudness?.release()
            loudness = null
            if (db > 0 && exo.audioSessionId != C.AUDIO_SESSION_ID_UNSET) loudness = LoudnessEnhancer(exo.audioSessionId).apply { setTargetGain(db * 100); enabled = true }
        }
    }

    /** Takes the speed of the book that plays from the shelf again. */
    fun applySpeed() {
        val speed = library.now.let { s -> book?.let { s.speedOf(s.of(it)) } ?: s.prefs.speed }
        if (exo.playbackParameters.speed != speed) exo.playbackParameters = PlaybackParameters(speed)
    }

    /** Fetches what comes next, and lets go of what was heard. The part before this one stays, as people go back. */
    private fun lookAhead() {
        val b = book ?: return
        if (library.now.prefs.ahead == 0) return
        library.clearHeard(b.id, exo.currentMediaItemIndex - 1)
        onNear(b.id)
    }

    /** Called with a book whose next parts may be wanted soon. */
    var onNear: (String) -> Unit = {}

    /** Plays the copies that came or went meanwhile, all but the part that is playing. */
    private fun freshen(book: Book) {
        val had = loaded ?: return
        if (had.id != book.id || had.tracks.size != book.tracks.size || exo.mediaItemCount != book.tracks.size) return
        val here = exo.currentMediaItemIndex
        val changed = book.tracks.indices.filter { it != here && had.tracks[it].url == book.tracks[it].url && had.tracks[it].file != book.tracks[it].file }
        if (changed.isEmpty()) return
        val items = itemsOf(book)
        for (i in changed) exo.replaceMediaItem(i, items[i])
        loaded = had.copy(tracks = had.tracks.mapIndexed { i, t -> if (i in changed) book.tracks[i] else t })
    }

    /** Loads [book] and starts it at [at], or where the person left it. */
    fun open(book: Book, at: Spot? = null, play: Boolean = true) {
        if (book.tracks.isEmpty()) return
        val p = library.now.of(book)
        val same = state.value.book == book.id && loaded?.tracks?.map { it.url to it.file } == book.tracks.map { it.url to it.file } && exo.mediaItemCount > 0
        if (!same) {
            keep()
            // Whoever nodded off yesterday finds the way back today.
            left.value = p.ways.firstOrNull()?.takeIf { it.note == ASLEEP && it.made > p.heard - 60_000 }
            offered = 0
            if (at != null && p.started && at.farFrom(p.spot, FAR)) library.progress(book.id) { leaving(p.spot, JUMPED) }
            loaded = book
            state.update { it.copy(book = book.id) }
            exo.setMediaItems(itemsOf(book))
        }
        else if (at != null) keep()
        val to = at ?: if (same && exo.playbackState != Media3Player.STATE_ENDED) null else p.entry(book)
        if (to != null) exo.seekTo(to.track.coerceIn(book.tracks.indices), to.at)
        library.progress(book.id) { copy(finished = false, heard = System.currentTimeMillis(), spot = to ?: spot) }
        if (book.fresh > 0) library.change(book.id) { copy(fresh = 0) }
        applySpeed()
        if (exo.playbackState == Media3Player.STATE_IDLE) exo.prepare()
        lookAhead()
        if (!same) pausedAt = 0
        exo.playWhenReady = play
    }

    fun itemsOf(book: Book): List<MediaItem> = library.copiesOf(book).zip(book.tracks).mapIndexed { i, (copy, t) ->
        MediaItem.Builder().setMediaId("${book.id}/$i").setUri(Uri.parse(copy ?: t.url))
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(if (book.tracks.size == 1) book.title else t.title).setArtist(book.author.ifEmpty { book.title }).setAlbumTitle(book.title).setTrackNumber(i + 1).setTotalTrackCount(book.tracks.size)
                    .setArtworkUri(Covers.of(context, book)).setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK_CHAPTER).setIsPlayable(true).setIsBrowsable(false).build(),
            ).build()
    }

    fun toggle() {
        val now = state.value
        when {
            now.book == null -> library.now.current.firstOrNull()?.let { open(it) }
            now.playing -> exo.pause()
            exo.playbackState == Media3Player.STATE_ENDED || exo.playbackState == Media3Player.STATE_IDLE -> book?.let { b -> if (now.trouble != null) again() else open(b) }
            else -> exo.play()
        }
    }

    /** Skips [seconds], back when negative, over the ends of files where their lengths are known. */
    fun skip(seconds: Int) {
        if (loaded == null) return
        // Several in a row are one way back, to where the first began.
        val t = SystemClock.elapsedRealtime()
        val from = ran?.takeIf { t - it.second < 8_000 }?.first ?: spot
        ran = from to t
        move(seconds)
        if (spot.farFrom(from, 60_000)) leave(from, SKIPPED)
        awake()
    }
    private var ran: Pair<Spot, Long>? = null

    private fun move(seconds: Int) {
        val b = loaded ?: return
        val ms = seconds * 1000L
        val target = exo.currentPosition + ms
        val length = exo.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        when {
            target < 0 && exo.currentMediaItemIndex > 0 -> {
                val before = exo.currentMediaItemIndex - 1
                val end = (b.tracks[before].seconds * 1000).toLong()
                exo.seekTo(before, (end + target).coerceAtLeast(0))
            }
            target >= length && exo.hasNextMediaItem() -> exo.seekTo(exo.currentMediaItemIndex + 1, (target - length).coerceAtLeast(0))
            else -> exo.seekTo(target.coerceIn(0, length))
        }
        keep()
    }

    /** Goes to a place far away, and remembers this one. */
    fun jump(to: Spot) {
        if (exo.mediaItemCount == 0) return
        val from = spot
        keep()
        exo.seekTo(to.track.coerceIn(0, exo.mediaItemCount - 1), to.at.coerceAtLeast(0))
        if (exo.playbackState == Media3Player.STATE_IDLE) exo.prepare()
        keep()
        if (spot.farFrom(from, FAR)) leave(from, JUMPED) else { left.value = Bookmark(0, from, JUMPED); offered = 0 }
        awake()
    }

    fun jumpBack() {
        val to = left.value ?: return
        jump(to.spot)
        left.value = null
    }

    fun chapter(step: Int) {
        val b = book ?: return
        val at = b.chapterAt(spot)
        val start = b.chapters[at].let { Spot(it.track, it.at) }
        // Like a CD player: back goes to the start of this chapter first.
        val far = spot.track == start.track && spot.at - start.at > 4_000
        val target = b.chapters.getOrNull(if (step < 0 && far) at else at + step) ?: return
        keep()
        val to = if (b.isShow && target.track != spot.track && target.at == 0L) library.now.of(b).spotIn(b, target.track) else Spot(target.track, target.at)
        val from = spot
        exo.seekTo(to.track, to.at)
        keep()
        if (to.farFrom(from, FAR)) leave(from, JUMPED)
        awake()
    }

    /** The speed of this book. */
    fun speed(value: Float) {
        val id = state.value.book ?: return
        library.progress(id) { copy(speed = value) }
        awake()
        applySpeed()
    }

    fun bookmark(note: String = "") {
        val id = state.value.book ?: return
        val mark = Bookmark(System.currentTimeMillis(), spot, note)
        library.progress(id) { copy(bookmarks = bookmarks + mark) }
        awake()
    }

    fun sleepIn(minutes: Int) { awake(); sleeping.value = (minutes * 60_000L).let { Sleep(it, it) }; listenForShakes(true); exo.volume = 1f }
    fun sleepAtChapterEnd() { awake(); sleeping.value = Sleep(null, 0); listenForShakes(false); exo.volume = 1f }
    fun stayAwake() { sleeping.value = null; listenForShakes(false); exo.volume = 1f }

    /** Stops [id] and lets go of it, because it is being removed. */
    fun close(id: String) {
        if (state.value.book != id) return
        keep()
        stayAwake()
        loaded = null
        state.value = Now()
        exo.stop()
        exo.clearMediaItems()
    }

    /** Throws away what was kept of streams. */
    fun forgetStreams() { cache.keys.toList().forEach(cache::removeResource) }
    val streamed: Long get() = cache.cacheSpace

    /** Goes to where another app has got to in [id], when it is loaded here and rests. */
    fun follow(id: String, to: Spot) {
        if (state.value.book == id && !state.value.playing && exo.mediaItemCount > to.track) exo.seekTo(to.track, to.at)
    }

    /** Writes down where the person is. */
    private fun keep() {
        val id = state.value.book ?: return
        if (exo.mediaItemCount == 0 || exo.playbackState == Media3Player.STATE_ENDED || loaded?.id != id) return
        val at = spot
        library.progress(id) { if (finished) this else copy(spot = at, heard = System.currentTimeMillis()).let { p -> loaded?.takeIf { it.isShow }?.let { p.reached(it, at) } ?: p } }
        // Feeds and folders often do not say how long their files are. The player knows once it has opened one.
        val length = exo.duration
        val track = library.now.book(id)?.tracks?.getOrNull(at.track) ?: return
        if (length != C.TIME_UNSET && length > 0 && kotlin.math.abs(track.seconds * 1000 - length) > 1500) library.changeTrack(id, at.track) { copy(seconds = length / 1000.0) }
    }

    /** An episode of a show has ended by itself. The next one that has not been heard follows, from where the person left it. */
    private fun nextEpisode() {
        val b = loaded ?: return
        val here = exo.currentMediaItemIndex
        ended(b, here - 1)
        val p = library.now.of(b)
        val next = (here until b.tracks.size).firstOrNull { b.tracks[it].key !in p.done }
        if (next == null) { exo.seekTo(here - 1, 0); rest(b, here - 1); return }
        val to = p.spotIn(b, next)
        if (to != Spot(here)) exo.seekTo(to.track, to.at)
        keep()
    }

    private fun ended(b: Book, n: Int) {
        val t = b.tracks.getOrNull(n) ?: return
        library.progress(b.id) { heard(t) }
        if (library.now.prefs.deleteFinished) library.now.book(b.id)?.tracks?.indexOfFirst { it.key == t.key }?.let { library.deleteDownload(b.id, it) }
    }

    /** Nothing of the show is left to hear. */
    private fun rest(b: Book, n: Int) {
        library.progress(b.id) { copy(finished = true, spot = Spot(n), heard = System.currentTimeMillis()) }
        stayAwake()
        exo.playWhenReady = false
        onRest(b)
    }

    private fun finished() {
        val b = book ?: return
        if (b.isShow) { ended(b, exo.currentMediaItemIndex); rest(b, exo.currentMediaItemIndex); return }
        library.progress(b.id) { copy(finished = true, spot = Spot(), heard = System.currentTimeMillis()) }
        val asleep = sleeping.value != null
        stayAwake()
        exo.playWhenReady = false
        onRest(b)
        // Whoever set the timer wants to sleep, not to begin another book.
        val next = if (library.now.prefs.nextInSeries && !asleep) library.now.after(b) else null
        if (library.now.prefs.deleteFinished) library.deleteDownloads(b.id)
        if (next != null) { open(next); told("Next in ${b.series}: ${next.title}") }
    }

    /** Runs while there is sound. */
    private fun tick() {
        ticking?.cancel()
        ticking = scope.launch {
            var last = SystemClock.elapsedRealtime()
            var unsaved = 0L
            var n = 0
            try {
                while (isActive) {
                    delay(500)
                    val t = SystemClock.elapsedRealtime()
                    val passed = t - last
                    last = t
                    unsaved += passed
                    if (++n % 10 == 0) {
                        keep()
                        library.listened(unsaved / 1000, book = book)
                        unsaved %= 1000
                    }
                    // For whoever goes on at another device while this one still plays, or has run out of power.
                    if (n % 120 == 0) book?.let(onRest)
                    nod(passed)
                    offered += passed
                    if (offered > 3 * 60_000) left.value = null
                    dodge()
                }
            } finally {
                if (unsaved >= 1000) library.listened(unsaved / 1000, book = book)
            }
        }
    }

    /** The video whose pieces to skip are in [skips], and which of them the person wants to hear. */
    private var skipsOf = ""
    private var skips = emptyList<Skip>()
    private val heard = HashSet<Pair<String, Skip>>()

    /** Jumps over the pieces of a video that nobody comes for. */
    private fun dodge() {
        val track = loaded?.tracks?.getOrNull(exo.currentMediaItemIndex)?.takeIf { it.page } ?: return
        val kinds = library.now.prefs.skips
        val key = "${track.url} $kinds"
        if (key != skipsOf) {
            skipsOf = key
            skips = emptyList()
            // Without an answer the video plays whole.
            scope.launch { runCatching { sponsors.of(track.url, kinds, track.seconds) }.onSuccess { if (skipsOf == key) skips = it } }
            return
        }
        val at = exo.currentPosition
        val s = skips.firstOrNull { at >= it.from && at < it.to - 500 && (track.url to it) !in heard } ?: return
        val length = exo.duration
        exo.seekTo(if (length != C.TIME_UNSET) s.to.coerceAtMost(length) else s.to)
        dodging.tryEmit(s)
    }

    /** Goes back to a piece that was skipped, and plays it from now on. */
    fun hear(skip: Skip) {
        val url = loaded?.tracks?.getOrNull(exo.currentMediaItemIndex)?.url ?: return
        if (skip !in skips) return
        heard += url to skip
        exo.seekTo(skip.from)
    }

    /** Lets the sleep timer run on by [passed] ms. */
    internal fun nod(passed: Long) {
        val s = sleeping.value ?: return
        val rest = s.left?.minus(passed) ?: run {
            val b = book ?: return
            val end = b.chapterEnd(b.chapterAt(spot)) ?: exo.duration.takeIf { it != C.TIME_UNSET } ?: return
            ((end - spot.at) / exo.playbackParameters.speed).toLong().let { if (it < 700) 0 else it }
        }
        if (rest <= 0) {
            exo.pause()
            stayAwake()
            val awake = sure?.takeIf { it.farFrom(spot, FAR) }
            library.now.prefs.sleepBack.let { if (it > 0) { move(-it * 60) } }
            awake?.let { leave(it, ASLEEP) }
            return
        }
        if (s.left != null) sleeping.value = s.copy(left = rest)
        // It gets quieter over the last seconds, which wakes nobody up.
        val fade = library.now.prefs.fadeSeconds * 1000f
        exo.volume = if (library.now.prefs.sleepFade && rest < fade) (rest / fade).coerceIn(0.05f, 1f) else 1f
    }

    private val sensors by lazy { context.getSystemService(SensorManager::class.java) }
    private val shakes = object : SensorEventListener {
        private var last = 0L
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        override fun onSensorChanged(e: SensorEvent) {
            val force = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]) / SensorManager.GRAVITY_EARTH
            val t = SystemClock.elapsedRealtime()
            if (force < library.now.prefs.shake.g || t - last < 2_000) return
            last = t
            sleeping.value?.takeIf { it.left != null }?.let { sleeping.value = it.copy(left = it.whole); exo.volume = 1f; awake() }
        }
    }

    private fun listenForShakes(on: Boolean) {
        sensors?.unregisterListener(shakes)
        if (on && library.now.prefs.sleepShake) sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensors?.registerListener(shakes, it, SensorManager.SENSOR_DELAY_UI) }
    }

    companion object {
        /** Why a way back is in the list. */
        const val JUMPED = "Before a jump"
        const val SKIPPED = "Before you skipped"
        const val ASLEEP = "Last touch before the timer stopped"
        /** Less than this many ms is no loss. */
        private const val FAR = 30_000L

        private val SPEECH = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build()
        /** Longer than YouTube may take. */
        private const val STUCK = 160_000L

        /** Whether [hour] lies between [from] and [to], over midnight as well. */
        internal fun isNight(hour: Int, from: Int, to: Int) = if (from <= to) hour in from until to else hour >= from || hour < to

        /** How many milliseconds to go back after a pause of [away] ms; null for none. */
        internal fun rewindFor(away: Long): Long? = when {
            away < 10_000 -> null
            away < 60_000 -> 3_000
            away < 10 * 60_000 -> 8_000
            away < 3600_000 -> 15_000
            else -> 25_000
        }
    }
}
