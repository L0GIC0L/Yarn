package com.l0gic0l.materialaudiobook.play

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.data.Noise
import kotlin.math.pow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Plays a [Noise] behind the book, for as long as the book plays. */
class Ambience(scope: CoroutineScope) {
    /** [level] is how loud it is meant to be, [with] how loud the player is, which gets quieter before sleep. */
    private data class Wish(val noise: Noise = Noise.NONE, val on: Boolean = false, val level: Float = 0f, val with: Float = 1f, val trial: Long = 0)
    private val wish = MutableStateFlow(Wish())

    /** The loop that was made last, as it takes a moment to make, and where it stopped. */
    @Volatile private var made: Pair<Noise, ShortArray>? = null
    @Volatile private var at = 0

    init {
        scope.launch { wish.map { Triple(it.noise, it.on, it.trial) }.distinctUntilChanged().collectLatest { (noise, on, trial) -> if (noise != Noise.NONE && (on || trial > 0)) play(noise, if (on) null else TRIAL) } }
    }

    fun choose(noise: Noise, percent: Int) = wish.update { it.copy(noise = noise, level = gain(percent)) }
    fun playing(on: Boolean) = wish.update { it.copy(on = on, trial = 0) }
    fun with(volume: Float) = wish.update { it.copy(with = volume) }
    /** Lets the noise be heard for a few seconds, also while no book plays. */
    fun trial() = wish.update { if (it.on) it else it.copy(trial = it.trial + 1) }

    private suspend fun play(noise: Noise, forMs: Long?) = withContext(Dispatchers.IO) {
        val loop = made?.takeIf { it.first == noise }?.second ?: withContext(Dispatchers.Default) { Noises.render(noise).also { made = noise to it; at = 0 } }
        val format = AudioFormat.Builder().setSampleRate(Noises.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
        val track = try {
            // A long buffer lets the processor sleep between two helpings.
            AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(format).setBufferSizeInBytes(Noises.RATE * 4).setTransferMode(AudioTrack.MODE_STREAM).build().also { it.setVolume(0f); it.play() }
        } catch (e: Exception) { Journal.note("Player", "No background sound: $e"); return@withContext }
        var now = 0f
        try {
            val began = System.currentTimeMillis()
            while (isActive && (forMs == null || System.currentTimeMillis() - began < forMs)) {
                // It comes and goes softly.
                val to = wish.value.let { it.level * it.with }
                val fading = kotlin.math.abs(to - now) > 0.002f
                val n = track.write(loop, at, minOf(CHUNK, loop.size - at), AudioTrack.WRITE_NON_BLOCKING)
                if (n < 0) { Journal.note("Player", "The background sound broke off: $n"); break }
                at = (at + n) % loop.size
                if (n > 0) continue
                now = if (fading) now + (to - now) * 0.12f else to
                track.setVolume(now)
                delay(if (fading) 30 else 200)
            }
        } finally {
            withContext(NonCancellable) {
                repeat(10) { now *= 0.65f; track.setVolume(now); delay(25) }
                runCatching { track.pause(); track.flush() }
                track.release()
            }
        }
    }

    companion object {
        private const val CHUNK = 16_384
        private const val TRIAL = 6_000L
        /** Ears hear loudness by steps, not by amounts. */
        internal fun gain(percent: Int): Float = (percent.coerceIn(0, 100) / 100f).pow(2)
    }
}
