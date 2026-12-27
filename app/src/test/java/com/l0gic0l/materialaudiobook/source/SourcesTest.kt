package com.l0gic0l.materialaudiobook.source

import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.SkipKind
import com.l0gic0l.materialaudiobook.data.Source
import com.l0gic0l.materialaudiobook.data.SourceKind
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the app makes of the answers of servers, which a small one on this machine gives. */
@RunWith(RobolectricTestRunner::class)
class SourcesTest {
    private val server = MockWebServer()
    private val pages = HashMap<String, MockResponse>()
    private val asked = ArrayList<RecordedRequest>()
    private var sources = listOf<Source>()
    private val http = Http(sources = { sources }, change = { id, change -> sources = sources.map { if (it.id == id) it.change() else it } })
    private val folders = Folders(http)
    private val archive by lazy { Archive(http, root()) }
    private val links by lazy { Links(http, archive, YouTube(ApplicationProvider.getApplicationContext()), folders) }
    private fun root() = server.url("/").toString().trimEnd('/')

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(asked) { asked += request }
                return pages["${request.method} ${request.url.encodedPath}"] ?: pages[request.url.encodedPath].takeIf { request.method == "GET" } ?: MockResponse(code = if (request.method == "GET") 404 else 405)
            }
        }
        server.start()
    }

    @After fun stop() = server.close()

    private fun page(path: String, body: String, type: String = "text/html; charset=utf-8", code: Int = 200) {
        pages[path] = MockResponse.Builder().code(code).setHeader("Content-Type", type).body(body).build()
    }
    private fun book(path: String): Book = runBlocking { links.book(root() + path) }

    @Test fun `an item of the Internet Archive has its parts in order, its cover and its torrent`() = runBlocking {
        page("/metadata/emma_librivox", """{"metadata":{"identifier":"emma_librivox","title":"Emma","creator":"Jane Austen","collection":["librivoxaudio","audio"],"description":"<p>Read by Moira Fogarty.</p>","subject":["librivox","romance; comedy"]},
            "files":[{"name":"emma_10.mp3","format":"128Kbps MP3","length":"61:11","title":"10 - Chapter 10"},{"name":"emma_02.mp3","format":"128Kbps MP3","length":"12.5","title":"02 - Chapter 2"},
            {"name":"emma_02_64kb.mp3","format":"64Kbps MP3","length":"12.5"},{"name":"emma_10_64kb.mp3","format":"64Kbps MP3","length":"3671"},{"name":"emma whole.m4b","format":"LibriVox Apple Audiobook"},
            {"name":"cover.jpg","format":"JPEG","size":"90000"},{"name":"cover_thumb.jpg","format":"JPEG Thumb","size":"99000"},{"name":"emma_librivox_archive.torrent","format":"Archive BitTorrent"}]}""", "application/json")
        val b = archive.book("emma_librivox")
        assertEquals(listOf("Chapter 2", "Chapter 10"), b.tracks.map { it.title })
        assertEquals(listOf(12.5, 3671.0), b.tracks.map { it.seconds })
        assertEquals(root() + "/download/emma_librivox/cover.jpg", b.cover)
        assertEquals(Origin.LIBRIVOX, b.origin)
        assertEquals("Moira Fogarty", b.narrator)
        assertEquals(listOf("romance", "comedy"), b.genres)
        assertEquals(root() + "/download/emma_librivox/emma_librivox_archive.torrent", b.torrent)
        assertTrue(archive.book("emma_librivox", small = true).tracks.all { "64kb" in it.url })
    }

    @Test fun `torrents come from the Internet Archive and LibriVox only`() {
        fun offer(link: String, torrent: String) = Torrents.of(Book("x", "X", link = link, torrent = torrent))
        assertEquals("https://archive.org/download/a/a_archive.torrent", offer("https://archive.org/details/a", "https://archive.org/download/a/a_archive.torrent"))
        assertEquals("https://ia800.us.archive.org/1/a.torrent", offer("https://librivox.org/a", "https://ia800.us.archive.org/1/a.torrent"))
        assertNull(offer("https://example.com/a", "https://archive.org/download/a/a_archive.torrent"))
        assertNull(offer("https://archive.org/details/a", "https://example.com/a.torrent"))
        assertNull(offer("https://notarchive.org/a", "https://notarchive.org/a.torrent"))
        assertNull(offer("https://archive.org.example.com/a", "https://archive.org.example.com/a.torrent"))
        assertNull(offer("https://archive.org/details/a", "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567"))
        page("/listing", """<title>A Book</title><h1>A Book</h1><a href="magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567">Get</a><a href="/a.torrent">File</a><p>Info Hash: 0123456789abcdef0123456789abcdef01234567</p>""")
        val b = book("/listing")
        assertNull(b.torrent)
        assertTrue(b.tracks.isEmpty() && "btih" !in b.toString())
    }

    @Test fun `books of Gutenberg say that a computer reads them`() = runBlocking {
        assertEquals("collection:(gutenberg-audiobooks) AND mediatype:(audio) AND (title:(moon) OR creator:(moon) OR subject:(moon))", Archive.queryOf(Wish("moon", Genre.SCIFI, Tongue.GERMAN, place = Place.GUTENBERG)))
        page("/advancedsearch.php", """{"response":{"docs":[{"identifier":"moon","title":"The Moon-Voyage","creator":"Verne, Jules, 1828-1905"}]}}""", "application/json")
        val hit = archive.search(Wish(place = Place.GUTENBERG)).single()
        assertEquals(listOf("Jules Verne", null, Origin.ARCHIVE), listOf(hit.author, hit.cover, hit.origin))
        page("/metadata/moon", """{"metadata":{"title":"The Moon-Voyage","creator":"Verne, Jules, 1828-1905","collection":["gutenberg-audiobooks","audio_bookspoetry"]},
            "files":[{"name":"moon.mp3","format":"VBR MP3","length":"39866.16","source":"original"},{"name":"moon.png","format":"PNG","size":"9","source":"derivative"},{"name":"moon_spectrogram.png","format":"Spectrogram","size":"99","source":"derivative"}]}""", "application/json")
        val b = archive.book("moon")
        assertEquals(listOf("Jules Verne", "a computer voice", null, 1), listOf(b.author, b.narrator, b.cover, b.tracks.size))
        assertEquals("H. G. Wells", Archive.authorOf("Wells, H. G. (Herbert George), 1866-1946"))
        assertEquals("John Buffa", Archive.authorOf("Buffa, John, -1812"))
        assertEquals("Anonymous", Archive.authorOf("Anonymous"))
    }

    @Test fun `podcasts of every kind are found by their feeds`() = runBlocking {
        page("/search", """{"resultCount":3,"results":[
            {"collectionName":"The Magnus Archives","artistName":"Rusty Quill","feedUrl":"https://example.com/magnus","trackCount":200,"artworkUrl600":"https://example.com/a.jpg","genres":["Drama","Podcasts","Fiction"]},
            {"collectionName":"Stock Talk","feedUrl":"https://example.com/stock","genres":["Business","Podcasts"]},{"collectionName":"No feed","genres":["Fiction"]}]}""", "text/javascript; charset=utf-8")
        val podcasts = Podcasts(http, root())
        val (hit, talk) = podcasts.search(Wish("magnus", Genre.HORROR, place = Place.PODCASTS))
        assertEquals("Stock Talk", talk.title)
        assertEquals(Hit(idOf("feed", "https://example.com/magnus"), "The Magnus Archives", "Rusty Quill", null, origin = Origin.FEED, link = "https://example.com/magnus", parts = 200), hit)
        assertEquals("magnus", asked.last().url.queryParameter("term"))
        assertEquals("audio drama", Podcasts.termOf(Wish()))
        assertTrue(podcasts.search(Wish(), 2).isEmpty())
    }

    @Test fun `a search asks for what was wished`() {
        assertEquals("collection:(librivoxaudio) AND mediatype:(audio) AND (title:(time) OR creator:(time) OR subject:(time)) AND (title:(machine) OR creator:(machine) OR subject:(machine)) AND subject:(\"science fiction\") AND language:(ger OR deu OR German)", Archive.queryOf(Wish("time: (machine) OR", Genre.SCIFI, Tongue.GERMAN)))
        page("/advancedsearch.php", """{"response":{"docs":[{"identifier":"a","title":"Emma","creator":["Jane Austen","B"],"runtime":"1:00:00"},{"title":"no id"}]}}""", "application/json")
        val hits = runBlocking { archive.search(Wish()) }
        assertEquals(listOf("a"), hits.map { it.id })
        assertEquals(3600.0, hits[0].seconds, 0.0)
        assertEquals("downloads desc", asked.last().url.queryParameter("sort[]"))
    }

    @Test fun `a feed is heard from its start`() {
        page("/feed", """<?xml version="1.0"?><rss xmlns:itunes="i"><channel><title>Tales &amp; more</title><itunes:author>Ann</itunes:author><itunes:image href="/c.jpg"/>
            <item><title>Third</title><pubDate>Wed, 03 Jan 2024 10:00:00 GMT</pubDate><enclosure url="/3.mp3?x=1" type="audio/mpeg"/><itunes:duration>1:00</itunes:duration></item>
            <item><title>Words only</title><pubDate>Tue, 02 Jan 2024 10:00:00 GMT</pubDate></item>
            <item><title><![CDATA[First]]></title><pubDate>Mon, 01 Jan 2024 10:00:00 +0000</pubDate><enclosure url="1.mp3" type="audio/mpeg"/></item></channel></rss>""", "application/rss+xml")
        val b = book("/feed")
        assertEquals("Tales & more", b.title)
        assertEquals("Ann", b.author)
        assertEquals(listOf("First", "Third"), b.tracks.map { it.title })
        assertEquals(root() + "/3.mp3?x=1", b.tracks[1].url)
        assertEquals(60.0, b.tracks[1].seconds, 0.0)
        assertEquals(root() + "/c.jpg", b.cover)
    }

    @Test fun `a talk show stands in the order of its days, a story in that of its parts`() {
        fun feed(kind: String, type: String) = """<rss xmlns:itunes="i"><channel><title>Show</title><itunes:type>$type</itunes:type><itunes:category text="$kind"><itunes:category text="Sub"/></itunes:category>
            <item><title>New</title><guid isPermaLink="false">g2</guid><itunes:episode>1</itunes:episode><pubDate>Sat, 20 Dec 2025 04:00:00 -0000</pubDate><enclosure url="https://a.example/2.mp3?updated=9" type="audio/mpeg"/><itunes:duration>13200</itunes:duration></item>
            <item><title>Old</title><guid isPermaLink="false">g1</guid><itunes:episode>2</itunes:episode><pubDate>Sat, 13 Dec 2025 04:00:00 -0000</pubDate><enclosure url="https://a.example/1.mp3?updated=8" type="audio/mpeg"/></item></channel></rss>"""
        page("/talk", feed("Technology", "episodic"), "application/rss+xml")
        val b = book("/talk")
        assertEquals(true, b.show)
        assertEquals(listOf("Old", "New"), b.tracks.map { it.title })
        assertEquals(listOf("g1", "g2"), b.tracks.map { it.key })
        assertEquals(1766203200L, b.tracks[1].day)
        for ((path, text) in listOf("/story" to feed("Fiction", "episodic"), "/serial" to feed("Technology", "serial"))) {
            page(path, text, "application/rss+xml")
            assertEquals(false, book(path).show)
            assertEquals(listOf("New", "Old"), book(path).tracks.map { it.title })
        }
    }

    @Test fun `playlists give their tracks`() {
        page("/a/list.m3u", "#EXTM3U\n#EXTINF:123,One\n1.mp3\n\nhttps://example.com/b%20c.mp3\n", "audio/x-mpegurl")
        assertEquals(listOf("One" to root() + "/a/1.mp3", "b c" to "https://example.com/b%20c.mp3"), book("/a/list.m3u").tracks.map { it.title to it.url })
        page("/x.pls", "[playlist]\nFile2=2.mp3\nTitle1=First\nFile1=1.mp3\nLength1=5\n", "audio/x-scpls")
        assertEquals(listOf("First", "2"), book("/x.pls").tracks.map { it.title })
    }

    @Test fun `a page about a book gives what it states`() {
        page("/open-graph", """<html><head><title>Emma by Jane Austen | Shop</title><meta property="og:title" content="Emma by Jane Austen"><meta property="og:image" content="/big.jpg"><meta property="og:description" content="Handsome, clever &amp; rich."><meta property="og:site_name" content="Shop"></head><body><h1>Other</h1></body></html>""")
        book("/open-graph").let { b ->
            assertEquals(listOf("Emma", "Jane Austen", "Handsome, clever & rich.", root() + "/big.jpg"), listOf(b.title, b.author, b.about, b.cover))
            assertTrue(b.tracks.isEmpty())
        }
        page("/facts", """<script type="application/ld+json">{"@graph":[{"@type":"WebPage"},{"@type":["Audiobook"],"name":"Dune","author":[{"name":"Frank Herbert"}],"readBy":{"name":"Simon Vance"},"image":{"url":"https://x.org/d.png"}}]}</script><h1>Buy now</h1>""")
        book("/facts").let { b -> assertEquals(listOf("Dune", "Frank Herbert", "Simon Vance", "https://x.org/d.png"), listOf(b.title, b.author, b.narrator, b.cover)) }
        page("/plain", """<h1>Moby Dick</h1><img src="/logo.png"><p>Written by: Herman Melville</p><img class="book-cover" src="data:image/gif;base64,R0" data-src="/late.jpg"><div class="description">Call me Ishmael.</div>""")
        book("/plain").let { b -> assertEquals(listOf("Moby Dick", "Herman Melville", "Call me Ishmael.", root() + "/late.jpg"), listOf(b.title, b.author, b.about, b.cover)) }
        page("/style", """<h1>Emma</h1><div style="background-image: url('/bg.jpg')"></div>""")
        assertEquals(root() + "/bg.jpg", book("/style").cover)
    }

    @Test fun `a page with audio on it can be played at once`() {
        page("/with", """<title>Talk</title><h1>Talk</h1><a href="p10.mp3">10</a><a href="p2.mp3">2</a><a href="p2.mp3#t=5">2</a><a href="p2.ogg">2</a>""")
        assertEquals(listOf("p2", "p10"), book("/with").tracks.map { it.title })
    }

    @Test fun `files without a telling address are known by their type or name`() {
        page("/get", "x", "audio/mp4")
        assertEquals(1, book("/get").tracks.size)
        pages["/dl"] = MockResponse.Builder().setHeader("Content-Type", "application/octet-stream").setHeader("Content-Disposition", "attachment; filename=\"My Book.m4b\"").body("x").build()
        assertEquals("My Book", book("/dl").title)
        page("/zip", "x", "application/zip")
        assertThrows(Trouble::class.java) { book("/zip") }
    }

    @Test fun `open folders list books and folders`() = runBlocking {
        page("/books/", """<h1>Index of /books/</h1><a href="../">Up</a><a href="?C=N">Name</a><a href="Emma%20(1815)/">Emma</a><a href="https://example.com/x/">x</a>""")
        page("/books/Emma%20(1815)/", """<title>Index of /books/Emma (1815)/</title><h1>Index of /books/Emma (1815)/</h1><a href="../">Up</a><a href="02.mp3">2</a><a href="01.mp3">1</a><a href="cover.jpg">c</a>""")
        val top = folders.open(root() + "/books/")
        assertEquals(listOf("Emma (1815)"), top.doors.map { it.title })
        val leaf = folders.open(top.doors[0].path)
        assertEquals(listOf("Emma (1815)"), leaf.books.map { it.title })
        val b = folders.book(leaf.books[0].link)
        assertEquals(listOf("01", "02"), b.tracks.map { it.title })
        assertTrue(b.cover!!.endsWith("cover.jpg"))
        assertEquals("Emma (1815)", links.book(root() + "/books/Emma%20(1815)/").title)
    }

    @Test fun `WebDAV with a password`() = runBlocking {
        val key = Credentials.basic("sir", "pässword", Charsets.UTF_8)
        val list = """<?xml version="1.0"?><D:multistatus xmlns:D="DAV:"><D:response><D:href>/dav/</D:href><D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat></D:response>
            <D:response><D:href>/dav/b%202.m4b</D:href><D:propstat><D:prop><D:resourcetype/></D:prop></D:propstat></D:response><D:response><D:href>/dav/More/</D:href><D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat></D:response></D:multistatus>"""
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.headers["Authorization"] != key -> MockResponse(code = 401)
                request.method == "PROPFIND" -> MockResponse(code = 207, body = list)
                else -> MockResponse(code = 405)
            }
        }
        assertThrows(Locked::class.java) { runBlocking { links.book(root() + "/dav/") } }
        sources = listOf(Source("s", SourceKind.FOLDER, "Home", root() + "/dav/", "pässword", "sir"))
        val leaf = folders.open(root() + "/dav/")
        assertEquals(listOf("More"), leaf.doors.map { it.title })
        assertEquals(listOf("b 2"), links.book(root() + "/dav/").tracks.map { it.title })
    }

    @Test fun `secrets go to their own server only`() = runBlocking {
        val other = MockWebServer().apply { dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest) = MockResponse(body = "ok") }; start() }
        page("/abs/api/x", "ok", "text/plain")
        page("/else", "ok", "text/plain")
        sources = listOf(Source("a", SourceKind.SHELF, "S", root() + "/abs", "KEY"))
        http.open(root() + "/abs/api/x")
        assertEquals("Bearer KEY", asked.last().headers["Authorization"])
        http.open(root() + "/else")
        assertNull(asked.last().headers["Authorization"])
        http.open(other.url("/abs/api/x").toString())
        assertNull(other.takeRequest().headers["Authorization"])
        other.close()
    }

    @Test fun `a book of Audiobookshelf has its chapters where they start`() {
        val item = parse("""{"id":"li1","media":{"metadata":{"title":"Emma","authorName":"Jane Austen","narratorName":"M","genres":["Fiction"]},"tracks":[{"title":"01.mp3","contentUrl":"/api/items/li1/file/1","duration":100},{"title":"02.mp3","contentUrl":"/api/items/li1/file/2","duration":50}],
            "chapters":[{"start":0,"title":"One"},{"start":40,"title":"Two"},{"start":120,"title":"Three"}]}}""")
        val b = Servers.shelfBook(item, "http://nas:13378/audiobookshelf", "s")
        assertEquals("http://nas:13378/audiobookshelf/api/items/li1/file/1", b.tracks[0].url)
        assertEquals(listOf(Triple("One", 0, 0L), Triple("Two", 0, 40_000L), Triple("Three", 1, 20_000L)), b.chapters.map { Triple(it.title, it.track, it.at) })
    }

    @Test fun `catalogs show what can be heard`() {
        val atom = """<feed xmlns="http://www.w3.org/2005/Atom"><title>Cat</title><link rel="next" href="/2"/><entry><title>New</title><link type="application/atom+xml;profile=opds-catalog" href="/new"/></entry>
            <entry><title>Emma</title><author><name>Jane</name></author><link rel="http://opds-spec.org/acquisition/open-access" type="audio/mpeg" href="/e.mp3"/></entry>
            <entry><title>To read</title><link rel="http://opds-spec.org/acquisition" type="application/epub+zip" href="/r.epub"/></entry></feed>"""
        val at = "https://x.org/opds".toHttpUrl()
        val leaf = Opds.read(Answer(at, "application/atom+xml", null, atom))
        assertEquals(listOf("New"), leaf.doors.map { it.title })
        assertEquals(listOf("Emma" to "https://x.org/e.mp3"), leaf.books.map { it.title to it.link })
        assertEquals("https://x.org/2", leaf.next)
        val two = Opds.read(Answer(at, "application/opds+json", null, """{"metadata":{"title":"Two"},"publications":[{"metadata":{"title":"A","author":{"name":"B"}},"links":[{"type":"application/audiobook+json","href":"m.json"}],"images":[{"href":"c.jpg"}]}]}"""))
        assertEquals(listOf("A" to "B"), two.books.map { it.title to it.author })
    }

    @Test fun `addresses are understood as people type them`() {
        assertEquals("https://example.com/a.mp3", Links.addressIn("Listen to this: https://example.com/a.mp3."))
        assertEquals("https://example.com/feed", Links.addressIn("example.com/feed"))
        assertEquals("http://192.168.1.20:8080/books", Links.addressIn("192.168.1.20:8080/books"))
        assertEquals("http://nas:8080/", Links.addressIn("nas:8080"))
        assertEquals("http://nas.local/x", Links.addressIn("nas.local/x"))
        assertNull(Links.addressIn("not an address"))
        assertNull(Links.addressIn("magnet:?xt=urn:btih:00"))
    }

    @Test fun `a video that YouTube holds back is told in plain words`() {
        for (mark in listOf("'", "\u2019")) assertTrue(YouTube.reason("ERROR: [youtube] NLmz8Ez-mFE: This content isn${mark}t available.").startsWith("YouTube does not give out this video right now."))
    }

    @Test fun `videos and playlists become books`() {
        val one = YouTube.bookOf(parse("""{"id":"v","title":"Story","channel":"C","webpage_url":"https://www.youtube.com/watch?v=v","duration":100,"chapters":[{"title":"A","start_time":0},{"title":"B","start_time":50.5}]}"""), "u")
        assertEquals(listOf(0L, 50_500L), one.chapters.map { it.at })
        val list = YouTube.bookOf(parse("""{"id":"p","title":"List","entries":[{"id":"1","title":"One","duration":5},{"id":"2","title":"[Private video]"}]}"""), "u")
        assertEquals(listOf("https://www.youtube.com/watch?v=1"), list.tracks.map { it.url })
        assertTrue(YouTube.knows("https://m.youtube.com/watch?v=1") && !YouTube.knows("https://youtube.com.example.org/"))
    }

    @Test fun `titles tell which videos make one book, and in which order`() {
        fun hit(title: String, seconds: Double = 2000.0) = Hit(title, title, "The Essential Reads", null, seconds, Origin.YOUTUBE, "https://www.youtube.com/watch?v=$title")
        // As the search in a channel gives them.
        val found = listOf("The Great Gatsby Chapter 1 | Audiobook", "The Great Gatsby Chapter 2 | Audiobook", "The Great Gatsby Chapter 5 | Audiobook", "The Great Gatsby Chapter 4 | Audiobook", "The Great Gatsby by F. Scott Fitzgerald chapter 9 | Audiobook", "The Great Gatsby Chapter 2 | Again", "Lord of the Flies, chapter 6", "The Great Gatsby, all of it").map { hit(it) } + hit("The Great Gatsby Chapter 10. Out now", 30.0)
        val parts = Parts.of(hit("The Great Gatsby Chapter 3 | Audiobook"), found)
        assertEquals(listOf(1, 2, 3, 4, 5, 9), parts.filter { it.on }.map { Parts.numbers(it.hit.title).single() })
        // The double and the whole book may belong to it, and another book does not.
        assertEquals(setOf("The Great Gatsby Chapter 2 | Again", "The Great Gatsby, all of it"), parts.filter { !it.on }.map { it.hit.title }.toSet())
        assertEquals(listOf(6, 7, 8), Parts.missing(parts))
        // A title without a number takes nothing by itself, and still offers what there is.
        Parts.of(hit("The Great Gatsby, all of it"), found).let { p -> assertEquals(1, p.count { it.on }); assertTrue(p.count { !it.on } >= 6) }
        // Titles as they are on YouTube.
        for ((a, b) in listOf(
            "01-Dragonsteel Prime Chapters 1 - 10" to "02-Dragonsteel Prime Chapters 11 - 20", "38a Wisteria Lodge (Part One) from His Last Bow" to "38b Wisteria Lodge (Part Two) from His Last Bow",
            "Harry Potter et le Prince \u2013 livre Audio complet (Tome 6) | Partie 1/2" to "Harry Potter et le Prince \u2013 livre Audio complet (Tome 6) | Partie 2/2", "Red Rising - 1 of 2 - ReUpload [Red Rising Saga #1]" to "Red Rising - 2 of 2 - ReUpload [Red Rising Saga #1]",
        )) assertEquals(listOf(a, b), Parts.of(hit(b), listOf(hit(a))).filter { it.on }.map { it.hit.title })
        assertEquals(1, Parts.of(hit("Dune - 1 of 2 [Dune #1] - Frank Herbert"), listOf(hit("Children of Dune - 1 of 2 [Dune #3] - Frank Herbert"))).count { it.on })
        // A new part goes where its number belongs, unless the person has an order of their own.
        val (one, two, three) = listOf(1, 2, 3).map { hit("The Great Gatsby Chapter $it") }
        assertEquals(listOf(one, two, three), Parts.put(listOf(one, three), two))
        assertEquals(listOf(three, one, two), Parts.put(listOf(three, one), two))
        for ((title, numbers) in listOf("Magician - Full Audiobook (2 of 3)" to listOf(2), "Emma (Volume 3) by Jane Austen Vol. 3 of 3" to listOf(3, 3), "Dune Book II, Chapters 4-6" to listOf(2, 4), "Dracula Part Three" to listOf(3), "Dracula 3/12" to listOf(3), "Magic Tree House #3" to listOf(3), "I read 1984" to emptyList(), "1 A Scandal in Bohemia" to listOf(1), "3 hours of rain" to emptyList(), "7-Hour Audiobook" to emptyList(), "Mix of partial parts" to emptyList(), "The Chapter in Civil War" to emptyList()))
            assertEquals(title, numbers, Parts.numbers(title))
        assertEquals("Pride & Prejudice (Audiobook with Rain Sounds", Parts.nameOf("Pride & Prejudice (Audiobook with Rain Sounds) Part 3 | ASMR"))
        assertEquals("Dracula", Parts.nameOf("Chapter 3 - Dracula"))
        assertTrue(Parts.fits("The Great Gatsby Audiobook", "The Great Gatsby Chapter 3 | Audiobook"))
        assertTrue(!Parts.fits("Down To Sleep (Audiobooks & Bedtime Stories)", "Pride & Prejudice (Audiobook with Rain Sounds) Part 3"))
        val b = YouTube.bookOf(parts.filter { it.on }.map { it.hit }, "The Great Gatsby", "")
        assertEquals(6, b.tracks.size)
        assertTrue(b.tracks.all { it.page } && b.length == 12_000_000L)
    }

    @Test fun `SponsorBlock hears the start of a hash and says what to skip`() = runBlocking {
        val id = "aqz-KE-bpKQ"
        val page = "https://www.youtube.com/watch?v=$id"
        val hash = Sponsors.hashOf(id)
        page("/api/skipSegments/${hash.take(4)}", """[{"videoID":"another","segments":[{"segment":[0,50],"category":"sponsor","actionType":"skip"}]},
            {"videoID":"$id","segments":[{"segment":[60.5,90],"category":"sponsor","videoDuration":635},{"segment":[90.2,100],"category":"selfpromo","videoDuration":0},{"segment":[10,10.4],"category":"sponsor"},{"segment":[200,220],"category":"sponsor","videoDuration":400}]}]""", "application/json")
        val sponsors = Sponsors(http, root())
        assertEquals(listOf(Skip(SkipKind.SPONSOR, 60_500, 100_000)), sponsors.of(page, setOf(SkipKind.SPONSOR, SkipKind.SELF), 635.0))
        assertEquals("[\"sponsor\",\"selfpromo\"]", asked.last().url.queryParameter("categories"))
        assertTrue(id !in asked.last().url.toString())
        assertTrue(sponsors.of("https://youtu.be/unknown1234", setOf(SkipKind.SPONSOR), 0.0).isEmpty())
        assertTrue(sponsors.of(page, emptySet(), 0.0).isEmpty())
        assertNull(Sponsors.idIn("https://example.com/watch?v=$id"))
    }

    @Test fun `YouTube is searched for long readings`() {
        fun asked(wish: Wish) = YouTube.searchOf(wish).toHttpUrl().let { it.queryParameter("search_query") to it.queryParameter("sp") }
        assertEquals("LibriVox audiobook" to "EgQQARgC", asked(Wish(place = Place.YOUTUBE)))
        assertEquals("Dracula Audiobook" to "EgYQARgCMAE=", asked(Wish("Dracula Audiobook ", place = Place.YOUTUBE, free = true)))
        assertEquals("Kafka Horror German audiobook", asked(Wish("Kafka", Genre.HORROR, Tongue.GERMAN)).first)
        val hits = YouTube.hitsOf(parse("""{"entries":[{"id":"a","title":"Emma","channel":"LibriVox Audiobooks","duration":25427,"thumbnails":[{"url":"s","width":360},{"url":"l","width":720}]},{"id":"b","title":"On the air"}]}"""))
        assertEquals(listOf(Hit(idOf("yt", "a"), "Emma", "LibriVox Audiobooks", "l", 25427.0, Origin.YOUTUBE, "https://www.youtube.com/watch?v=a")), hits)
        val sound = YouTube.soundOf(parse("""{"url":"https://r.googlevideo.com/v?expire=2000","http_headers":{"User-Agent":"X"}}"""), 0)
        assertEquals(1_400_000L to mapOf("User-Agent" to "X"), sound.until to sound.headers)
    }

    @Test fun `names sort the way people count`() {
        assertEquals(listOf("Part 1", "part 2", "Part 10"), listOf("Part 10", "part 2", "Part 1").sortedWith(naturally))
    }

    private val servers by lazy { Servers(http, links, folders) }

    @Test fun `Audiobookshelf signs in, renews what ran out once, and keeps the place`() = runBlocking {
        var good = "A1"
        var renewals = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(asked) { asked += request }
                val path = request.url.encodedPath
                return when {
                    path == "/abs/login" && "\"secret\"" in request.body!!.utf8() && request.headers["x-return-tokens"] == "true" -> MockResponse(body = """{"user":{"id":"u","accessToken":"A1","refreshToken":"R1"}}""")
                    path == "/abs/login" -> MockResponse(code = 401)
                    path == "/abs/auth/refresh" -> if (request.headers["x-refresh-token"] == "R1") { renewals++; good = "A2"; MockResponse(body = """{"user":{"accessToken":"A2","refreshToken":"R2"}}""") } else MockResponse(code = 401)
                    request.headers["Authorization"] != "Bearer $good" -> MockResponse(code = 401)
                    path == "/abs/api/libraries" -> MockResponse(body = """{"libraries":[{"id":"l","name":"Books","mediaType":"book"},{"id":"p","mediaType":"podcast"}]}""")
                    path == "/abs/api/libraries/l/items" -> MockResponse(body = """{"total":1,"results":[{"id":"li1","media":{"numTracks":2,"duration":9,"metadata":{"title":"Emma","authorName":"Jane Austen"}}}]}""")
                    path == "/abs/api/libraries/l/search" -> MockResponse(body = """{"book":[{"libraryItem":{"id":"li2","media":{"metadata":{"title":"${request.url.queryParameter("q")}"}}}}]}""")
                    path == "/abs/api/me/progress/li1" && request.method == "GET" -> MockResponse(body = """{"currentTime":61.5,"lastUpdate":1700000000000,"isFinished":false}""")
                    path == "/abs/api/me/progress/li1" -> MockResponse(body = "OK")
                    else -> MockResponse(code = 404)
                }
            }
        }
        val bare = Source("s", SourceKind.SHELF, "Home", root() + "/abs")
        assertThrows(Trouble::class.java) { runBlocking { servers.signIn(bare, "sir", "wrong") } }
        val source = servers.signIn(bare, "sir", "secret")
        assertEquals("A1" to "R1", source.token to source.renew)
        assertTrue("secret" !in source.toString())
        sources = listOf(source)
        assertEquals(listOf("Emma" to "Jane Austen"), servers.open(source).books.map { it.title to it.author })
        assertEquals("a & b", servers.open(source, "l?q=a & b").books[0].title)
        // An hour later.
        good = "none"
        List(4) { async(Dispatchers.IO) { servers.open(source) } }.awaitAll()
        assertEquals(1, renewals)
        assertEquals("A2" to "R2", sources[0].token to sources[0].renew)
        val book = Book("b", "Emma", link = root() + "/abs/item/li1", tracks = listOf(com.l0gic0l.materialaudiobook.data.Track("1", "x", 100.0)))
        assertEquals(Heard(61_500, 1_700_000_000_000, false), servers.heard(source, book))
        servers.report(source, book, 50_000, false)
        assertEquals("""{"currentTime":50.0,"duration":100.0,"isFinished":false,"progress":0.5}""", asked.last().body!!.utf8())
        // When it has run out for good, the server is asked once and not over and over.
        good = "none"
        repeat(3) { assertThrows(Locked::class.java) { runBlocking { servers.open(source) } } }
        assertEquals(2, asked.count { it.url.encodedPath == "/abs/auth/refresh" })
        assertTrue(asked.none { it.headers["x-refresh-token"] != null && it.url.encodedPath != "/abs/auth/refresh" })
    }

    @Test fun `Jellyfin puts files together to books and keeps the place in the right file`() = runBlocking {
        fun file(id: String, name: String, parent: String, more: String) = """{"Id":"$id","Name":"$name","ParentId":"$parent","RunTimeTicks":1000000000,"Type":"AudioBook"$more}"""
        val files = listOf(
            file("e2", "Two", "emma", ""","Album":"Emma","AlbumArtist":"Jane Austen","IndexNumber":2,"UserData":{"PlaybackPositionTicks":300000000,"Played":false,"LastPlayedDate":"2026-01-02T00:00:00.0000000Z"}"""),
            file("e1", "One", "emma", ""","Album":"Emma","AlbumArtist":"Jane Austen","IndexNumber":1,"ImageTags":{"Primary":"x"},"Overview":"Clever.","UserData":{"PlaybackPositionTicks":0,"Played":true,"LastPlayedDate":"2026-01-01T00:00:00Z"}"""),
            file("e3", "Three", "emma", ""","Album":"Emma","IndexNumber":3,"UserData":{"PlaybackPositionTicks":0,"Played":false}"""),
            file("p10", "Chapter 10", "persuasion", ""), file("p9", "Chapter 9", "persuasion", ""),
            file("w1", "The Time Machine", "wells", ""","Artists":["H. G. Wells"],"Chapters":[{"StartPositionTicks":0,"Name":"I"},{"StartPositionTicks":500000000,"Name":"II"}]"""), file("w2", "The Invisible Man", "wells", ""),
        )
        val told = ArrayList<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val key = request.headers["Authorization"].orEmpty()
                if (!key.startsWith("MediaBrowser Client=\"Yarn\", ")) return MockResponse(code = 400)
                if (request.url.encodedPath == "/Users/AuthenticateByName") return if (request.body!!.utf8() == """{"Username":"sir","Pw":"secret"}""") MockResponse(body = """{"AccessToken":"T","User":{"Id":"u1"}}""") else MockResponse(code = 401)
                if ("Token=\"T\"" !in key || request.url.queryParameter("userId") != "u1") return MockResponse(code = 401)
                if (request.method == "POST") { told += request.url.pathSegments[1] + request.body!!.utf8().replace(Regex(",\"LastPlayedDate.*"), ""); return MockResponse(code = 204) }
                val ids = request.url.queryParameter("ids")?.split(',')
                val all = files + """{"Id":"persuasion","Name":"Persuasion","Type":"Folder"}"""
                val found = all.filter { f -> (ids == null || ids.any { "\"Id\":\"$it\"" in f }) && (request.url.queryParameter("includeItemTypes")?.let { "\"$it\"" in f } != false) && (request.url.queryParameter("parentId")?.let { "\"ParentId\":\"$it\"" in f } != false) }
                val from = request.url.queryParameter("startIndex")!!.toInt()
                return MockResponse(body = """{"Items":[${found.drop(from).take(3).joinToString(",")}],"TotalRecordCount":${found.size}}""")
            }
        }
        val bare = Source("j", SourceKind.JELLYFIN, "Home", root())
        assertThrows(Trouble::class.java) { runBlocking { servers.signIn(bare, "sir", "wrong") } }
        val source = servers.signIn(bare, "sir", "secret")
        sources = listOf(source)
        val leaf = servers.open(source)
        assertEquals(listOf("Emma" to 300.0, "Persuasion" to 200.0, "The Invisible Man" to 100.0, "The Time Machine" to 100.0), leaf.books.map { it.title to it.seconds })
        assertEquals(listOf("The Time Machine"), servers.open(source, "?q=wells").books.map { it.title })
        val emma = servers.book(source, leaf.books[0])
        assertEquals(listOf("One", "Two", "Three"), emma.tracks.map { it.title })
        assertEquals(root() + "/Audio/e1/stream?static=true", emma.tracks[0].url)
        assertEquals("Clever." to "Jane Austen", emma.about to emma.author)
        assertEquals(listOf("Chapter 9", "Chapter 10"), servers.book(source, leaf.books[1]).tracks.map { it.title })
        assertEquals(listOf("I", "II"), servers.book(source, leaf.books[3]).chapters.map { it.title })
        assertEquals(130_000L, servers.heard(source, emma)!!.elapsed)
        servers.report(source, emma, 210_000, false)
        assertEquals(listOf("""e2{"PlaybackPositionTicks":0,"Played":true""", """e3{"PlaybackPositionTicks":100000000,"Played":false"""), told)
        told.clear()
        servers.report(source, emma, 0, true)
        assertEquals(listOf("e2", "e3"), told.map { it.take(2) })
        assertTrue(told.all { "true" in it })
    }
}
