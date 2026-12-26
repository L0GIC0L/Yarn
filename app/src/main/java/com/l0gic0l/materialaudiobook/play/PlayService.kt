package com.l0gic0l.materialaudiobook.play

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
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
import java.io.File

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
            .setMediaButtonPreferences(
                listOf(
                    CommandButton.Builder(CommandButton.ICON_SKIP_BACK).setDisplayName("Back").setSessionCommand(BACK).setSlots(CommandButton.SLOT_BACK).build(),
                    CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD).setDisplayName("Forward").setSessionCommand(FORWARD).setSlots(CommandButton.SLOT_FORWARD).build(),
                    CommandButton.Builder(CommandButton.ICON_BOOKMARK_UNFILLED).setDisplayName("Bookmark").setSessionCommand(MARK).setSlots(CommandButton.SLOT_OVERFLOW).build(),
                ),
            ).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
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
                .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().add(BACK).add(FORWARD).add(MARK).build()).build()

        override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, command: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
            when (command.customAction) {
                BACK.customAction -> app.player.skip(-app.library.now.prefs.back)
                FORWARD.customAction -> app.player.skip(app.library.now.prefs.forward)
                MARK.customAction -> app.player.bookmark()
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(folder(ROOT, "Material Audiobook"), params))

        override fun onGetChildren(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val shelf = app.library.now
            val items = when {
                parentId == ROOT -> listOf(folder(CURRENT, "Continue"), folder(ALL, "All books"))
                parentId == CURRENT -> shelf.current.map(::item)
                parentId == ALL -> shelf.books.sortedBy { it.title.lowercase() }.map(::item)
                else -> return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
            }
            return Futures.immediateFuture(LibraryResult.ofItemList(items.drop(page * pageSize).take(pageSize), params))
        }

        override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(app.library.now.book(mediaId)?.let { LibraryResult.ofItem(item(it), null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))

        /** Another app chose a book, or said a title aloud. */
        override fun onSetMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val shelf = app.library.now
            val asked = mediaItems.firstOrNull()
            val said = asked?.requestMetadata?.searchQuery
            val book = shelf.book(asked?.mediaId?.substringBefore('/')) ?: shelf.sought(said)
                ?: return Futures.immediateFailedFuture(UnsupportedOperationException())
            return Futures.immediateFuture(resume(book))
        }

        override fun onPlaybackResumption(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val book = app.library.now.current.firstOrNull() ?: return Futures.immediateFailedFuture(UnsupportedOperationException())
            return Futures.immediateFuture(resume(book, load = isForPlayback))
        }

        /** Loads the book the way the app does, and tells the session the same. */
        private fun resume(book: Book, load: Boolean = true): MediaSession.MediaItemsWithStartPosition {
            val at = app.library.now.of(book).let { if (it.finished) com.l0gic0l.materialaudiobook.data.Spot() else it.spot }
            if (load) app.player.open(book, play = false)
            return MediaSession.MediaItemsWithStartPosition(app.player.itemsOf(book), at.track, at.at)
        }

        private fun folder(id: String, title: String) = MediaItem.Builder().setMediaId(id).setMediaMetadata(MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false).setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_AUDIO_BOOKS).build()).build()

        private fun item(book: Book) = MediaItem.Builder().setMediaId(book.id).setMediaMetadata(
            MediaMetadata.Builder().setTitle(book.title).setArtist(book.author).setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK)
                .setArtworkUri(book.cover?.let { if (it.startsWith("/")) Uri.fromFile(File(it)) else Uri.parse(it) }).build(),
        ).build()
    }

    companion object {
        private const val ROOT = "root"
        private const val CURRENT = "current"
        private const val ALL = "all"
        private val BACK = SessionCommand("back", Bundle.EMPTY)
        private val FORWARD = SessionCommand("forward", Bundle.EMPTY)
        private val MARK = SessionCommand("bookmark", Bundle.EMPTY)

        fun intent(context: Context) = Intent(context, PlayService::class.java)
    }
}
