package com.l0gic0l.materialaudiobook.play

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player as Media3Player
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.l0gic0l.materialaudiobook.AudiobookApp
import com.l0gic0l.materialaudiobook.MainActivity
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Spot
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Keeps the player going while the app is away, and shows it to Android, headsets and cars. */
class PlayService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null
    private val app get() = AudiobookApp.of(this)

    override fun onCreate() {
        super.onCreate()
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).setAction(MainActivity.PLAYER), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaLibrarySession.Builder(this, Remote(app), Shelves()).setSessionActivity(open)
            // Covers on a server of the person's own need the sign-in too.
            .setBitmapLoader(CacheBitmapLoader(DataSourceBitmapLoader.Builder(this).setDataSourceFactory(DefaultDataSource.Factory(this, OkHttpDataSource.Factory(app.http.client))).build()))
            .setMediaButtonPreferences(buttons(app.player.now.value.speed)).build()
        watch()
        // It begins to listen for the pace of what plays.
        app.pacer
    }

    private fun buttons(speed: Float): List<CommandButton> {
        val p = app.library.now.prefs
        val back = when (p.back) { 5 -> CommandButton.ICON_SKIP_BACK_5; 10 -> CommandButton.ICON_SKIP_BACK_10; 15 -> CommandButton.ICON_SKIP_BACK_15; 30 -> CommandButton.ICON_SKIP_BACK_30; else -> CommandButton.ICON_SKIP_BACK }
        val forward = when (p.forward) { 10 -> CommandButton.ICON_SKIP_FORWARD_10; 15 -> CommandButton.ICON_SKIP_FORWARD_15; 30 -> CommandButton.ICON_SKIP_FORWARD_30; else -> CommandButton.ICON_SKIP_FORWARD }
        val fast = when (speed) { 1f -> CommandButton.ICON_PLAYBACK_SPEED_1_0; 1.2f -> CommandButton.ICON_PLAYBACK_SPEED_1_2; 1.5f -> CommandButton.ICON_PLAYBACK_SPEED_1_5; 1.8f -> CommandButton.ICON_PLAYBACK_SPEED_1_8; 2f -> CommandButton.ICON_PLAYBACK_SPEED_2_0; else -> CommandButton.ICON_PLAYBACK_SPEED }
        return listOf(
            CommandButton.Builder(back).setDisplayName("Back ${p.back} seconds").setSessionCommand(BACK).setSlots(CommandButton.SLOT_BACK).build(),
            CommandButton.Builder(forward).setDisplayName("Forward ${p.forward} seconds").setSessionCommand(FORWARD).setSlots(CommandButton.SLOT_FORWARD).build(),
            CommandButton.Builder(CommandButton.ICON_BOOKMARK_UNFILLED).setDisplayName("Bookmark").setSessionCommand(MARK).setSlots(CommandButton.SLOT_OVERFLOW).build(),
            CommandButton.Builder(fast).setDisplayName("Speed").setSessionCommand(SPEED).setSlots(CommandButton.SLOT_OVERFLOW).build(),
        )
    }

    /** Tells the car when what it shows has changed. */
    private fun watch() {
        val shelf = app.library.state
        watching = app.scope.launch {
            launch { combine(app.player.now, shelf) { n, s -> Triple(n.speed, s.prefs.back, s.prefs.forward) }.distinctUntilChanged().drop(1).collect { session?.setMediaButtonPreferences(buttons(it.first)) } }
            launch {
                combine(app.player.now, shelf) { n, s -> Triple(n.book to s.books.map { it.id to it.downloaded }, s.books.map { it.series to it.shelves }, s.book(n.book)?.chapterAt(s.of(s.book(n.book)!!).spot)) }.distinctUntilChanged().drop(1).collect {
                    val car = Car(shelf.value, app.player.book) { b -> Covers.of(this@PlayService, b) }
                    for (id in listOf(Car.LISTEN, Car.CHAPTERS, Car.DOWNLOADED, Car.LIBRARY)) session?.notifyChildrenChanged(id, car.inside(id)!!.size, null)
                }
            }
        }
    }
    private var watching: Job? = null

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        watching?.cancel()
        app.library.flush()
        session?.release()
        session = null
        super.onDestroy()
    }

    /** The player as headsets and cars see it: next and previous skip some seconds, unless that is switched off. */
    private class Remote(private val app: AudiobookApp) : ForwardingPlayer(app.player.exo) {
        private val skips get() = app.library.now.prefs.headsetSkips
        private fun ahead() = if (skips) app.player.skip(app.library.now.prefs.forward) else app.player.chapter(1)
        private fun back() = if (skips) app.player.skip(-app.library.now.prefs.back) else app.player.chapter(-1)
        // The bar in the notification is easily touched by accident, so there is a way back from it.
        override fun seekTo(positionMs: Long) = app.player.jump(Spot(currentMediaItemIndex, positionMs))
        override fun seekTo(mediaItemIndex: Int, positionMs: Long) = app.player.jump(Spot(mediaItemIndex, positionMs))
        override fun seekToNext() = ahead()
        override fun seekToNextMediaItem() = ahead()
        override fun seekToPrevious() = back()
        override fun seekToPreviousMediaItem() = back()
        override fun seekForward() = app.player.skip(app.library.now.prefs.forward)
        override fun seekBack() = app.player.skip(-app.library.now.prefs.back)
        // Also in the last file there is something ahead.
        override fun getAvailableCommands(): Media3Player.Commands = super.getAvailableCommands().buildUpon().addAll(Media3Player.COMMAND_SEEK_TO_NEXT, Media3Player.COMMAND_SEEK_TO_PREVIOUS, Media3Player.COMMAND_SEEK_BACK, Media3Player.COMMAND_SEEK_FORWARD).build()
        override fun isCommandAvailable(command: Int) = availableCommands.contains(command)
        // A press on play when nothing is loaded goes on with the last book.
        override fun play() = if (mediaItemCount == 0) app.player.toggle() else super.play()
    }

    /** The library for Android Auto and other apps that look into it. */
    private inner class Shelves : MediaLibrarySession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().add(BACK).add(FORWARD).add(MARK).add(SPEED).build()).build()

        override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, command: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
            when (command.customAction) {
                BACK.customAction -> app.player.skip(-app.library.now.prefs.back)
                FORWARD.customAction -> app.player.skip(app.library.now.prefs.forward)
                MARK.customAction -> app.player.bookmark()
                SPEED.customAction -> app.player.now.value.speed.let { now -> app.player.speed(SPEEDS.firstOrNull { it > now + 0.01f } ?: SPEEDS[0]) }
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        private fun car() = Car(app.library.now, app.player.book) { Covers.of(this@PlayService, it) }

        override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(car().root(), LibraryParams.Builder().setExtras(Car.style(true)).build()))

        override fun onGetChildren(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val items = car().inside(parentId) ?: return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
            return Futures.immediateFuture(LibraryResult.ofItemList(items.paged(page, pageSize), params))
        }

        override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(car().find(mediaId)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))

        override fun onSearch(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, params: LibraryParams?): ListenableFuture<LibraryResult<Void>> {
            session.notifySearchResultChanged(browser, query, car().search(query).size, params)
            return Futures.immediateFuture(LibraryResult.ofVoid(params))
        }

        override fun onGetSearchResult(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            Futures.immediateFuture(LibraryResult.ofItemList(car().search(query).paged(page, pageSize), params))

        private fun List<MediaItem>.paged(page: Int, size: Int) = drop((page.toLong() * size).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()).take(size)

        /** Another app chose a book, or said a title aloud. */
        override fun onSetMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val shelf = app.library.now
            val asked = mediaItems.firstOrNull()
            val said = asked?.requestMetadata?.searchQuery
            val (book, at) = Car.chosen(shelf, asked?.mediaId) ?: shelf.sought(said)?.let { it to null }
                ?: return Futures.immediateFailedFuture(UnsupportedOperationException())
            return Futures.immediateFuture(resume(book, at))
        }

        override fun onPlaybackResumption(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val book = app.library.now.current.firstOrNull() ?: return Futures.immediateFailedFuture(UnsupportedOperationException())
            return Futures.immediateFuture(resume(book, load = isForPlayback))
        }

        /** Loads the book the way the app does, and tells the session the same. */
        private fun resume(book: Book, to: Spot? = null, load: Boolean = true): MediaSession.MediaItemsWithStartPosition {
            val at = to ?: app.library.now.of(book).entry(book)
            if (load) app.player.open(book, at, play = false)
            return MediaSession.MediaItemsWithStartPosition(app.player.itemsOf(book), at.track, at.at)
        }
    }

    companion object {
        private val BACK = SessionCommand("back", Bundle.EMPTY)
        private val FORWARD = SessionCommand("forward", Bundle.EMPTY)
        private val SPEED = SessionCommand("speed", Bundle.EMPTY)
        private val SPEEDS = listOf(1f, 1.2f, 1.5f, 1.8f, 2f)
        private val MARK = SessionCommand("bookmark", Bundle.EMPTY)

        fun intent(context: Context) = Intent(context, PlayService::class.java)
    }
}
