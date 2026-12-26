package com.l0gic0l.materialaudiobook.work

import com.l0gic0l.materialaudiobook.data.Track
import com.l0gic0l.materialaudiobook.source.Trouble
import java.io.File
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FetchTest {
    @get:Rule val dir = TemporaryFolder()
    private val server = MockWebServer()
    @Before fun start() = server.start()
    @After fun stop() = server.close()

    private fun fetch(path: String) = runBlocking { DownloadWorker.fetch(OkHttpClient(), Track("t", server.url(path).toString()), dir.root, "0001") { } }

    @Test fun `goes on where it broke off`() {
        File(dir.root, "0001.part").writeText("hello ")
        server.enqueue(MockResponse(code = 206, body = "world"))
        val file = fetch("/a.m4b")
        assertEquals("0001.m4b", file.name)
        assertEquals("hello world", file.readText())
        assertEquals("bytes=6-", server.takeRequest().headers["Range"])
    }

    @Test fun `starts again when the server sends everything`() {
        File(dir.root, "0001.part").writeText("old")
        server.enqueue(MockResponse(body = "whole"))
        assertEquals("whole", fetch("/a.mp3").readText())
    }

    @Test fun `a page is no audio`() {
        server.enqueue(MockResponse.Builder().setHeader("Content-Type", "text/html").body("<html>").build())
        assertThrows(Trouble::class.java) { fetch("/a.mp3") }
        assertFalse(File(dir.root, "0001.mp3").exists())
    }
}
