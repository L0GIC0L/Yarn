package com.l0gic0l.materialaudiobook.source

import androidx.test.core.app.ApplicationProvider
import com.l0gic0l.materialaudiobook.data.Source
import com.l0gic0l.materialaudiobook.data.SourceKind
import com.l0gic0l.materialaudiobook.work.DownloadWorker
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Talks to real servers, which scripts/qa/servers.py starts. Runs only when LIVE_SERVERS is set. */
@RunWith(RobolectricTestRunner::class)
class LiveServersTest {
    private var sources = listOf<Source>()
    private val http = Http(sources = { sources }, change = { id, change -> sources = sources.map { if (it.id == id) it.change() else it } })
    private val folders = Folders(http)
    private val servers = Servers(http, Links(http, Archive(http), YouTube(ApplicationProvider.getApplicationContext()), folders), folders)

    @Before fun live() = assumeTrue(System.getenv("LIVE_SERVERS") != null)

    @Test fun audiobookshelf() = through(SourceKind.SHELF, "http://127.0.0.1:13378")
    @Test fun jellyfin() = through(SourceKind.JELLYFIN, "http://127.0.0.1:8096")

    private fun through(kind: SourceKind, url: String) = runBlocking {
        val bare = Source("live", kind, "Live", url)
        assertThrows(Trouble::class.java) { runBlocking { servers.signIn(bare, "sir", "wrong") } }
        sources = listOf(servers.signIn(bare, "sir", "tea and biscuits"))
        val source = sources[0]

        val books = servers.open(source).books
        assertEquals(listOf("Emma" to "Jane Austen", "The Time Machine" to "H. G. Wells"), books.map { it.title to it.author })
        assertEquals(180.0, books[0].seconds, 2.0)
        val library = servers.open(source).search
        assertEquals(listOf("The Time Machine"), servers.open(source, "$library?q=machine").books.map { it.title })

        val emma = servers.book(source, books[0])
        assertEquals(3, emma.tracks.size)
        assertEquals("Jane Austen", emma.author)
        val machine = servers.book(source, books[1])
        assertEquals(listOf("Introduction", "The Machine"), machine.chapters.map { it.title })
        assertTrue(abs(machine.chapters[1].at - 45_000) < 200)

        // The player jumps within a file, and the download takes it whole.
        http.client.newCall(Request.Builder().url(emma.tracks[1].url).header("Range", "bytes=1000-1999").build()).await().use { r ->
            assertEquals(206, r.code)
            assertEquals(1000, r.body.bytes().size)
        }
        val file = DownloadWorker.fetch(http.client, machine.tracks[0], File(System.getProperty("java.io.tmpdir")!!), "live-$kind") { }
        assertTrue(file.length() > 100_000)
        assertEquals("ftyp", file.readBytes().decodeToString(4, 8))
        file.delete()

        servers.report(source, emma, 95_000, false)
        val heard = servers.heard(source, emma)!!
        assertEquals(95_000.0, heard.elapsed.toDouble(), 1500.0)
        assertTrue(!heard.finished && abs(heard.at - System.currentTimeMillis()) < 60_000)
        // Back to the first file, which the server took for heard.
        servers.report(source, emma, 20_000, false)
        assertEquals(20_000.0, servers.heard(source, emma)!!.elapsed.toDouble(), 1500.0)
        servers.report(source, machine, 0, true)
        assertTrue(servers.heard(source, machine)!!.finished)

        if (kind == SourceKind.SHELF) {
            // The server is told to give out keys that last for twenty seconds.
            val old = sources[0]
            delay(22_000)
            assertEquals(2, servers.open(source).books.size)
            assertTrue(sources[0].token != old.token && sources[0].renew != old.renew)
        }
    }
}
