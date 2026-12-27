package com.l0gic0l.materialaudiobook.play

import android.net.Uri
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.okhttp.OkHttpDataSource
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Long files in pieces, as YouTube wants them asked for. */
@RunWith(RobolectricTestRunner::class)
class SlicesTest {
    private val whole = ByteArray(2_500) { (it % 251).toByte() }
    private val ranges = ArrayList<String?>()
    private val server = MockWebServer()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val range = request.headers["Range"]
                synchronized(ranges) { ranges += range }
                val (from, to) = range?.removePrefix("bytes=")?.split('-')?.let { it[0].toInt() to (it[1].toIntOrNull() ?: whole.lastIndex) } ?: (0 to whole.lastIndex)
                val last = minOf(to, whole.lastIndex)
                return MockResponse.Builder().code(206).setHeader("Content-Range", "bytes $from-$last/${whole.size}").body(Buffer().write(whole, from, last - from + 1)).build()
            }
        }
        server.start()
    }

    @After fun stop() = server.close()

    private fun fetch(from: Long, wants: Boolean = true): Pair<Long, ByteArray> {
        val source = Slices(OkHttpDataSource.Factory(OkHttpClient()).createDataSource(), 1_000) { wants }
        val length = source.open(DataSpec.Builder().setUri(Uri.parse(server.url("/a").toString())).setPosition(from).build())
        val out = Buffer()
        val some = ByteArray(700)
        while (true) { val n = source.read(some, 0, some.size); if (n < 0) break; out.write(some, 0, n) }
        source.close()
        return length to out.readByteArray()
    }

    @Test fun `a file arrives whole, piece by piece`() {
        val (length, got) = fetch(0)
        assertEquals(2_500L, length)
        assertArrayEquals(whole, got)
        assertEquals(listOf("bytes=0-999", "bytes=1000-1999", "bytes=2000-2499"), ranges)
    }

    @Test fun `it can start in the middle`() {
        val (length, got) = fetch(1_900)
        assertEquals(600L, length)
        assertArrayEquals(whole.copyOfRange(1_900, 2_500), got)
    }

    @Test fun `other addresses are fetched in one go`() {
        assertArrayEquals(whole, fetch(0, wants = false).second)
        assertEquals(1, ranges.size)
    }

    @Test fun `night goes past midnight`() {
        assertEquals(listOf(0, 5, 22, 23), (0..23).filter { Player.isNight(it, 22, 6) }.let { listOf(it.first(), it[5], it[6], it.last()) })
        assertEquals(listOf(1, 2), (0..23).filter { Player.isNight(it, 1, 3) })
    }
}
