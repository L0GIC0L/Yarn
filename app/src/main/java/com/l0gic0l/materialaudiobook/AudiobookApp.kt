package com.l0gic0l.materialaudiobook

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.data.Library
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.PhoneFolder
import com.l0gic0l.materialaudiobook.data.PhoneVault
import com.l0gic0l.materialaudiobook.data.Store
import com.l0gic0l.materialaudiobook.play.Player
import com.l0gic0l.materialaudiobook.said.Scribe
import com.l0gic0l.materialaudiobook.said.Teller
import com.l0gic0l.materialaudiobook.said.Texts
import com.l0gic0l.materialaudiobook.said.Pacer
import com.l0gic0l.materialaudiobook.said.Voices
import com.l0gic0l.materialaudiobook.source.Archive
import com.l0gic0l.materialaudiobook.source.Device
import com.l0gic0l.materialaudiobook.source.Folders
import com.l0gic0l.materialaudiobook.source.Http
import com.l0gic0l.materialaudiobook.source.Links
import com.l0gic0l.materialaudiobook.source.Podcasts
import com.l0gic0l.materialaudiobook.source.Servers
import com.l0gic0l.materialaudiobook.source.Sponsors
import com.l0gic0l.materialaudiobook.source.YouTube
import com.l0gic0l.materialaudiobook.widget.PlayerWidget
import com.l0gic0l.materialaudiobook.work.Downloads
import com.l0gic0l.materialaudiobook.work.Stories
import com.l0gic0l.materialaudiobook.work.Writing
import com.l0gic0l.tritomite.client.Tritomite
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Holds what there is one of in the app. */
class AudiobookApp : Application(), SingletonImageLoader.Factory {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    override fun onCreate() {
        super.onCreate()
        Journal.open(File(filesDir, "log"))
    }

    // Lazy, as Android also starts the app for a widget or a download alone.
    val library by lazy { Library(Store(filesDir), File(filesDir, "books"), scope, Dispatchers.IO, PhoneVault(), outside) }
    val outside by lazy { PhoneFolder(this) }
    val http by lazy { Http(sources = { library.now.sources }, change = library::changeSource) }
    val archive by lazy { Archive(http) }
    val podcasts by lazy { Podcasts(http) }
    val sponsors by lazy { Sponsors(http) }
    val youtube by lazy { YouTube(this).also { it.onChapters = library::split } }
    val links by lazy { Links(http, archive, youtube, folders) }
    private val folders by lazy { Folders(http) }
    val servers by lazy { Servers(http, links, folders) }
    val device by lazy { Device(this, library::folderOf) }
    val downloads by lazy { Downloads(this) }
    /** The way to the app that holds the models. */
    private val tritomite by lazy { Tritomite(this) }
    val voices by lazy { Voices(this, scope, tritomite) }
    val teller by lazy { Teller(library, scribe, tritomite, File(noBackupFilesDir, "stories")) }
    val stories by lazy { Stories(this) }
    val scribe by lazy { Scribe(library, player, voices, Texts(File(noBackupFilesDir, "words")), youtube, scope) }
    /** Listens for the pace of a book that plays, where all of them are to have the same. */
    val pacer by lazy {
        Pacer(library, scribe, scribe::rest).also { p ->
            scope.launch {
                combine(library.state, player.now, voices.there) { s, n, _ -> n.book?.takeIf { id -> n.playing && s.prefs.pace > 0 && s.progress[id].let { it?.speed == null && (it?.words ?: 0) == 0 } } }.distinctUntilChanged().collectLatest { id ->
                    val book = library.now.book(id) ?: return@collectLatest
                    if (p.find(book, player.spot) != null) player.applySpeed()
                }
            }
        }
    }
    val writing by lazy { Writing(this) }
    val player by lazy {
        Player(this, library, http.client, youtube, sponsors, scope).also { p ->
            // A server of the person's own hears how far they are, for its other apps.
            p.onRest = { book ->
                val source = library.now.sources.firstOrNull { it.url.isNotEmpty() && book.origin == Origin.SERVER && book.link.startsWith(it.url.trimEnd('/') + "/") }
                val progress = library.now.of(book)
                if (source != null) scope.launch { runCatching { servers.report(source, book, book.elapsed(progress.spot), progress.finished) } }
            }
            p.onNear = downloads::ahead
            scope.launch {
                combine(p.now, library.state) { now, shelf -> Triple(now.book ?: shelf.current.firstOrNull()?.id, now.playing, now.track) }.distinctUntilChanged().collect { PlayerWidget.refresh(this@AudiobookApp) }
            }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context).components { add(OkHttpNetworkFetcherFactory(callFactory = { http.client })) }.crossfade(true).build()

    companion object {
        fun of(context: Context) = context.applicationContext as AudiobookApp
    }
}
