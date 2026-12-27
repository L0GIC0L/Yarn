package com.l0gic0l.materialaudiobook.play

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LevelerTest {
    private val rate = 16_000

    /** Something like speech at [db]: words of 0.6 s with pauses of 0.3 s between them. */
    private fun voice(seconds: Int, db: Double) = ShortArray(seconds * rate) { i ->
        if (i % (rate * 9 / 10) > rate * 6 / 10) 0 else (sin(2 * PI * 180 * i / rate) * 10.0.pow(db / 20) * Math.sqrt(2.0) * 32767).toInt().coerceIn(-32768, 32767).toShort()
    }

    private fun through(on: Boolean, all: ShortArray): ShortArray {
        val leveler = Leveler().apply { this.on = on }
        leveler.configure(AudioFormat(rate, 1, C.ENCODING_PCM_16BIT))
        leveler.flush()
        val out = ArrayList<Short>()
        for (piece in all.toList().chunked(1024)) {
            leveler.queueInput(ByteBuffer.allocateDirect(piece.size * 2).order(ByteOrder.nativeOrder()).apply { piece.forEach(::putShort); flip() })
            leveler.output.let { while (it.hasRemaining()) out += it.getShort() }
        }
        return out.toShortArray()
    }

    private fun loud(x: ShortArray, from: Int, to: Int) = Leveler.loudness(x.sliceArray(from * rate until to * rate).filter { it.toInt() != 0 }.toShortArray())

    @Test fun `quiet and loud parts come out alike`() {
        val all = voice(30, -36.0) + voice(30, -12.0)
        val out = through(true, all)
        assertEquals(all.size, out.size)
        val quiet = loud(out, 20, 30)
        val noisy = loud(out, 50, 60)
        assertEquals(24.0, loud(all, 50, 60) - loud(all, 20, 30), 0.5)
        assertTrue("$quiet and $noisy", abs(quiet - noisy) < 4)
        assertTrue("$noisy", abs(noisy - Leveler.TARGET) < 2)
        // Nothing is cut off at the edge.
        assertTrue(out.maxOf { abs(it.toInt()) } < 32767)
    }

    @Test fun `switched off nothing changes`() = voice(2, -20.0).let { assertArrayEquals(it, through(false, it)) }

    @Test fun `silence stays silent`() = assertEquals(0, through(true, voice(20, -30.0) + ShortArray(rate * 5)).takeLast(rate * 5).maxOf { abs(it.toInt()) })

    @Test fun `nothing in, nothing out`() {
        val l = Leveler()
        l.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
        l.flush()
        l.queueInput(androidx.media3.common.audio.AudioProcessor.EMPTY_BUFFER)
        assertEquals(0, l.output.remaining())
    }
}
