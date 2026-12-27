package com.l0gic0l.materialaudiobook.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.l0gic0l.materialaudiobook.AudiobookApp
import com.l0gic0l.materialaudiobook.MainActivity
import com.l0gic0l.materialaudiobook.R
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.data.twins
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/** Asks the feeds of podcasts in the library for new episodes, and tells about them. */
class EpisodesWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = AudiobookApp.of(applicationContext)
        if (!app.library.now.prefs.newEpisodes) return Result.success()
        for (b in app.library.now.books.filter { it.origin == Origin.FEED && it.link.isNotEmpty() }) {
            try {
                val n = look(app, b)
                if (n > 0) tell(b, n)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Journal.note("Episodes", "${b.title}: $e")
            }
        }
        return Result.success()
    }

    private fun tell(book: Book, n: Int) {
        if (Build.VERSION.SDK_INT >= 33 && applicationContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(applicationContext, book.id.hashCode(), Intent(applicationContext, MainActivity::class.java).setAction(MainActivity.BOOK).putExtra(MainActivity.BOOK, book.id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val system = applicationContext.getSystemService(NotificationManager::class.java)
        system.createNotificationChannel(NotificationChannel(CHANNEL, "New episodes", NotificationManager.IMPORTANCE_DEFAULT))
        val newest = AudiobookApp.of(applicationContext).library.now.book(book.id)?.let { now -> book.tracks.twins().let { twin -> now.tracks.filter { twin(it) == null } }.asReversed().joinToString(", ") { it.title } }
        system.notify(book.id.hashCode(), NotificationCompat.Builder(applicationContext, CHANNEL).setSmallIcon(R.drawable.ic_book).setContentTitle(if (n == 1) "New episode of ${book.title}" else "$n new episodes of ${book.title}").setContentText(newest).setContentIntent(open).setAutoCancel(true).build())
    }

    companion object {
        private const val CHANNEL = "episodes"
        private const val NAME = "episodes"

        /** Adds what is new in the feed of [book], and says how many there are. */
        suspend fun look(app: AudiobookApp, book: Book): Int {
            val now = app.links.book(book.link)
            val twin = book.tracks.twins()
            val new = now.tracks.filter { twin(it) == null }.map { it.key }.toSet()
            app.library.add(now.copy(id = book.id, title = book.title, author = book.author))
            if (new.isEmpty()) return 0
            app.library.change(book.id) { copy(fresh = fresh + new.size) }
            // Whoever has heard all of a show goes on with what is new.
            val b = app.library.now.book(book.id) ?: return new.size
            if (b.isShow) app.library.progress(b.id) { if (finished) copy(finished = false, spot = Spot(b.tracks.indexOfFirst { it.key in new }.coerceAtLeast(0))) else this }
            return new.size
        }

        /** Looks twice a day from now on, or never. */
        fun watch(context: Context, on: Boolean) {
            val work = WorkManager.getInstance(context)
            if (!on) { work.cancelUniqueWork(NAME); return }
            work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<EpisodesWorker>(12, TimeUnit.HOURS).setInitialDelay(1, TimeUnit.HOURS).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
        }
    }
}
