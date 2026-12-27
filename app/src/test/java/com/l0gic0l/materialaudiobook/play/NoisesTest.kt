package com.l0gic0l.materialaudiobook.play

import com.l0gic0l.materialaudiobook.data.Noise
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoisesTest {
    @Test fun `every sound is as loud as the others, and its end runs into its start`() {
        for (n in Noise.entries - Noise.NONE) {
            val s = Noises.render(n)
            assertEquals(Noises.RATE * Noises.SECONDS * 2, s.size)
            System.getenv("NOISES")?.let { d -> java.io.File(d, "$n.raw").outputStream().buffered().use { o -> for (x in s) { o.write(x.toInt() and 255); o.write(x.toInt() shr 8) } } }
            assertEquals("$n", -21.0, Leveler.loudness(s), 1.5)
            assertTrue("$n is cut off at the top", s.count { abs(it.toInt()) > 31_900 } < 20)
            for (side in 0..1) {
                val steps = (2 + side until s.size step 2).map { abs(s[it] - s[it - 2]) }
                assertTrue("$n clicks", abs(s[side] - s[s.size - 2 + side]) <= steps.max())
                // Neither the first nor the last second stands out.
                val seconds = s.toList().chunked(Noises.RATE * 2).map { Leveler.loudness(it.toShortArray()) }
                assertTrue("$n jumps: ${seconds.first()} ${seconds.last()}", abs(seconds.first() - seconds.last()) < 5)
            }
        }
    }

    @Test fun `the same sound every time`() = assertTrue(Noises.render(Noise.RAIN, 8_000, 4).contentEquals(Noises.render(Noise.RAIN, 8_000, 4)))
}
