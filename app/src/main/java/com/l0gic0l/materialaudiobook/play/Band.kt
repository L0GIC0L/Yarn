package com.l0gic0l.materialaudiobook.play

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.data.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/** The songs to play, over and over. */
data class Tunes(val songs: List<Song> = emptyList(), val shuffle: Boolean = false)

/** Which song it is, by its address, and how it goes. */
data class Playing(val url: String? = null, val loading: Boolean = false, val sounds: Boolean = false, val trouble: Boolean = false)

/** Plays music beside the book. [sources] opens addresses the way the player of the books does, YouTube's too. */
class Band(private val context: Context, scope: CoroutineScope, private val sources: () -> MediaSource.Factory) : Beside<Tunes>(scope, Tunes()) {
    private val state = MutableStateFlow(Playing())
    val now: StateFlow<Playing> = state.asStateFlow()

    /** How many songs in a row did not play. */
    private var failed = 0

    private val exo: ExoPlayer by lazy {
        ExoPlayer.Builder(context).setMediaSourceFactory(sources()).setWakeMode(C.WAKE_MODE_NETWORK)
            // Which app may be heard is settled by the player of the book.
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false).build().apply {
                repeatMode = Player.REPEAT_MODE_ALL
                addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) {
                        if (player.isPlaying) failed = 0
                        state.update { it.copy(url = player.currentMediaItem?.mediaId, loading = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING, sounds = player.isPlaying, trouble = it.trouble && !player.isPlaying) }
                    }
                    override fun onPlayerError(e: PlaybackException) {
                        Journal.note("Music", "Stopped: $e < ${e.cause}")
                        if (++failed < mediaItemCount) { seekToNextMediaItem(); prepare() } else state.update { it.copy(trouble = true) }
                    }
                })
            }
    }

    override fun begin(what: Tunes) {
        failed = 0
        state.update { it.copy(trouble = false) }
        val new = what.songs.map { it.url }
        if (new != List(exo.mediaItemCount) { exo.getMediaItemAt(it).mediaId }) {
            // The song that plays goes on when others come or go.
            val at = new.indexOf(exo.currentMediaItem?.mediaId)
            exo.setMediaItems(new.map { MediaItem.Builder().setUri(it).setMediaId(it).build() }, at.coerceAtLeast(0), if (at < 0) 0 else exo.currentPosition)
        }
        exo.shuffleModeEnabled = what.shuffle
        exo.prepare()
        exo.play()
    }

    override suspend fun ready() { now.first { it.sounds || it.trouble } }
    override fun loud(volume: Float) { exo.volume = volume }
    // Keeps the place, and lets go of what it holds.
    override fun end() { exo.pause(); exo.stop() }

    fun play(url: String) {
        val at = (0 until exo.mediaItemCount).firstOrNull { exo.getMediaItemAt(it).mediaId == url } ?: return
        failed = 0
        exo.seekTo(at, 0)
        if (exo.playWhenReady) exo.prepare() else trial()
    }
    fun next() { failed = 0; exo.seekToNextMediaItem(); if (exo.playWhenReady) exo.prepare() else trial() }
}
