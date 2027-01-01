package com.l0gic0l.materialaudiobook.said

import com.l0gic0l.materialaudiobook.data.Progress
import com.l0gic0l.materialaudiobook.data.Shelf
import com.l0gic0l.materialaudiobook.data.UiPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PacerTest {
    private fun words(n: Int, every: Long, from: Long = 0) = List(n) { Word("w$it", from + it * every) }

    @Test fun `the pace leaves out music and silence`() {
        assertEquals(150, Pacer.of(words(300, 400)))
        // Half a minute of music between two parts hardly counts.
        assertEquals(148, Pacer.of(words(150, 400) + words(150, 400, 150 * 400 + 30_000)))
        assertNull("too few to tell", Pacer.of(words(100, 400)))
        assertNull("nobody reads like that", Pacer.of(words(300, 50)))
    }

    @Test fun `every reader comes to the same pace`() {
        val s = Shelf(prefs = UiPrefs(speed = 1.2f, pace = 180))
        assertEquals(1.2f, s.speedOf(Progress()), 0f)
        assertEquals(1.5f, s.speedOf(Progress(words = 120)), 0.001f)
        assertEquals(0.9f, s.speedOf(Progress(words = 200)), 0.001f)
        assertEquals("nobody wants it faster than that", 2.5f, s.speedOf(Progress(words = 60)), 0.001f)
        assertEquals("a speed of its own comes first", 2f, s.speedOf(Progress(speed = 2f, words = 120)), 0f)
        assertEquals(1.2f, s.copy(prefs = UiPrefs(speed = 1.2f)).speedOf(Progress(words = 120)), 0f)
    }
}
