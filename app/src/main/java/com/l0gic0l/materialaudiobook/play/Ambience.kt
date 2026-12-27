package com.l0gic0l.materialaudiobook.play

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player.Listener
import androidx.media3.common.Player.REPEAT_MODE_ONE
import androidx.media3.exoplayer.ExoPlayer
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.data.Noise
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay

/** A stretch of a recording: where it begins, how long it is heard, in ms, and how fast and how loud. */
internal data class Piece(val from: Long, val lasts: Long, val speed: Float, val gain: Float)

/**
 * Plays a [Noise] behind the book. No recording is heard as a loop: pieces of it are drawn by chance, each a little higher
 * or lower and louder or softer than the last, and run into each other.
 */
class Ambience(private val context: Context, scope: CoroutineScope) : Beside<Noise>(scope, Noise.NONE) {
    private inner class Deck {
        val exo: ExoPlayer = ExoPlayer.Builder(context).setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false).build().apply {
            repeatMode = REPEAT_MODE_ONE
            addListener(object : Listener { override fun onPlayerError(e: PlaybackException) = Journal.note("Player", "No background sound: $e") })
        }
        /** The part of the whole it has now, and what it is meant to have. */
        var share = 0f
        var gain = 1f

        fun start(noise: Noise, piece: Piece) {
            gain = piece.gain
            val address = "asset:///${noise.file}"
            if (exo.currentMediaItem?.mediaId != address) exo.setMediaItem(MediaItem.Builder().setUri(address).setMediaId(address).build())
            exo.seekTo(piece.from)
            // As a tape does it: faster is higher.
            exo.playbackParameters = PlaybackParameters(piece.speed, piece.speed)
            exo.prepare()
            exo.play()
        }
        fun stop() { share = 0f; exo.pause(); exo.stop() }
    }
    private val decks by lazy { List(2) { Deck() } }
    private var volume = 0f

    override fun loud(volume: Float) { this.volume = volume; for (d in decks) d.exo.volume = volume * d.share * d.gain }
    override fun end() = decks.forEach { it.stop() }

    override fun begin(what: Noise) = Unit

    override suspend fun keep(what: Noise) {
        var piece = draw(what, null)
        var turn = 0
        decks[0].start(what, piece)
        decks[0].share = 1f
        loud(volume)
        // Noise that is made has nothing in it to know again.
        while (what.seconds > 0) {
            delay(piece.lasts)
            piece = draw(what, piece)
            val old = decks[turn]
            turn = 1 - turn
            val new = decks[turn]
            new.start(what, piece)
            for (i in 1..STEPS) {
                // What has nothing in common keeps its loudness when the powers add up to one.
                val t = i * PI / 2 / STEPS
                new.share = sin(t).toFloat()
                old.share = cos(t).toFloat()
                loud(volume)
                delay(FADE / STEPS)
            }
            old.stop()
        }
    }

    internal companion object {
        const val FADE = 4_000L
        private const val STEPS = 80

        /** The next piece of [noise], from another place than the [last] one. */
        fun draw(noise: Noise, last: Piece?, r: Random = Random): Piece {
            if (noise.seconds == 0) return Piece(0, 0, 1f, 1f)
            val all = noise.seconds * 1000L
            val lasts = r.nextLong(noise.piece * 500L, noise.piece * 1000L)
            val speed = 1 + (r.nextFloat() * 2 - 1) * noise.sway
            // It is heard while it comes and goes, too.
            val room = (all - ((lasts + 2 * FADE) * speed).toLong()).coerceAtLeast(1)
            val from = List(4) { r.nextLong(room) }.maxBy { if (last == null) 0 else kotlin.math.abs(it - last.from) }
            return Piece(from, lasts, speed, 0.8f + r.nextFloat() * 0.3f)
        }
    }
}
