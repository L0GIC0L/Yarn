package com.l0gic0l.materialaudiobook.play

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Brings quiet and loud recordings to the same volume. It follows how loud the voice has been over the last seconds,
 * passes over the pauses, and turns the volume so slowly that nobody hears it at work.
 */
internal class Leveler : BaseAudioProcessor() {
    /** Off, it passes everything on as it is. Set from another thread. */
    @Volatile var on = false

    private var block = 0
    private var filled = 0
    private var sum = 0.0
    /** The power of the voice lately, and what the volume is turned by, in dB. */
    private var power = 0.0
    private var turned = 0.0
    private var factor = 1.0

    override fun onConfigure(format: AudioFormat): AudioFormat {
        if (format.encoding != C.ENCODING_PCM_16BIT) throw UnhandledAudioFormatException(format)
        block = format.sampleRate * format.channelCount * BLOCK_MS / 1000
        return format
    }

    override fun onFlush() { filled = 0; sum = 0.0 }

    override fun onReset() { power = 0.0; turned = 0.0; factor = 1.0 }

    override fun queueInput(input: ByteBuffer) {
        // An empty input can be the very buffer this one answers with.
        if (!input.hasRemaining()) return
        val out = replaceOutputBuffer(input.remaining())
        if (!on) { out.put(input).flip(); return }
        while (input.hasRemaining()) {
            val s = input.getShort() / 32768.0
            sum += s * s
            if (++filled >= block) { heard(sum / filled); filled = 0; sum = 0.0 }
            out.putShort((limited(s * factor) * 32767).toInt().toShort())
        }
        out.flip()
    }

    /** One block of [BLOCK_MS] with the mean [p] of its squares went by. */
    private fun heard(p: Double) {
        // Pauses and breaths say nothing about how loud the reader is.
        if (p < FLOOR || p < power * 0.02) return
        power = if (power == 0.0) p else power + (p - power) * KEEP
        val wanted = (TARGET - 10 * log10(power)).coerceIn(-12.0, 15.0)
        turned += (wanted - turned).coerceIn(-DOWN, UP)
        factor = 10.0.pow(turned / 20)
    }

    /** Rounds off what would be too loud instead of cutting it. */
    private fun limited(x: Double): Double {
        val a = abs(x)
        if (a <= KNEE) return x
        return (if (x < 0) -1 else 1) * (KNEE + (1 - KNEE) * (1 - exp(-(a - KNEE) / (1 - KNEE))))
    }

    internal companion object {
        const val BLOCK_MS = 50
        /** Where voices should lie, in dB below the loudest there can be. */
        const val TARGET = -19.0
        private const val FLOOR = 1e-5
        /** About three seconds. */
        private const val KEEP = BLOCK_MS / 3000.0
        /** The most the volume turns in one block, in dB. */
        private const val UP = 4.0 * BLOCK_MS / 1000
        private const val DOWN = 10.0 * BLOCK_MS / 1000
        private const val KNEE = 0.7
        fun loudness(samples: ShortArray) = 20 * log10(sqrt(samples.sumOf { (it / 32768.0).pow(2) } / samples.size))
    }
}
