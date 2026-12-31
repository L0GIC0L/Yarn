package com.l0gic0l.materialaudiobook.work

import android.Manifest
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.l0gic0l.materialaudiobook.AudiobookApp
import com.l0gic0l.materialaudiobook.MainActivity
import com.l0gic0l.materialaudiobook.R
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.said.Teller
import com.l0gic0l.materialaudiobook.said.Telling
import com.l0gic0l.materialaudiobook.source.Trouble
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Has the story so far of a book told, also while the app is closed. */
class Stories(private val context: Context) {
    internal val going = MutableStateFlow<Map<String, Telling>>(emptyMap())
    /** How it goes, by the id of the book. */
    val state: StateFlow<Map<String, Telling>> = going.asStateFlow()

    fun start(id: String, whole: Boolean) {
        going.update { it + (id to Telling()) }
        val work = OneTimeWorkRequestBuilder<StoryWorker>().setInputData(workDataOf(Downloads.BOOK to id, StoryWorker.WHOLE to whole)).setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build()
        WorkManager.getInstance(context).enqueueUniqueWork("story-$id", ExistingWorkPolicy.REPLACE, work)
    }

    fun stop(id: String) {
        WorkManager.getInstance(context).cancelUniqueWork("story-$id")
        going.update { it - id }
    }

    /** Has the stories of the books in hand ready once a day, while the phone charges, or never. */
    fun keepReady(on: Boolean, wifiOnly: Boolean) {
        val work = WorkManager.getInstance(context)
        if (!on) { work.cancelUniqueWork(READY); return }
        val when_ = Constraints.Builder().setRequiresCharging(true).setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.NOT_REQUIRED).build()
        work.enqueueUniquePeriodicWork(READY, ExistingPeriodicWorkPolicy.UPDATE, PeriodicWorkRequestBuilder<StoryWorker>(1, TimeUnit.DAYS).setConstraints(when_).build())
    }

    private companion object { const val READY = "stories" }
}

/** Tells the story of one book, or without one of those that were listened to lately. */
class StoryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app get() = AudiobookApp.of(applicationContext)
    private val id = params.inputData.getString(Downloads.BOOK)
    private val notes get() = applicationContext.getSystemService(NotificationManager::class.java)

    override suspend fun doWork(): Result {
        runCatching { setForeground(getForegroundInfo()) }
        return if (id == null) ready() else one(id)
    }

    private suspend fun one(id: String): Result {
        val going = app.stories.going
        // Whoever stops it takes it off the list, and it must not come back.
        fun tell(t: Telling) = going.update { if (id in it) it + (id to t) else it }
        return try {
            going.update { it + (id to Telling()) }
            val book = app.library.now.book(id) ?: return Result.success().also { going.update { it - id } }
            var shown = -1
            app.teller.tell(id, app.library.now.of(book).spot, inputData.getBoolean(WHOLE, true)) { t ->
                tell(t)
                val percent = (t.part * 100).toInt()
                if (percent != shown) { shown = percent; notes.notify(NOTE, note(book.title, t)) }
            }
            going.update { it - id }
            if (!watched()) done(book)
            Result.success()
        } catch (e: CancellationException) {
            going.update { if (id in it) it + (id to Telling()) else it }
            throw e
        } catch (e: Exception) {
            Journal.note("Story", "$e")
            tell(Telling(trouble = if (e is Trouble) e.message else "It stopped at a part that can't be read. Try again."))
            Result.failure()
        }
    }

    /** Nobody asked for these just now, so nobody hears when one can't be told. */
    private suspend fun ready(): Result {
        val teller = app.teller
        val lately = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(3)
        app.voices.look()
        if (!teller.tritomite.value.writes) return Result.success()
        for (b in app.library.now.let { s -> s.current.filter { !it.isShow && s.of(it).heard > lately }.take(3) }) {
            val spot = app.library.now.of(b).spot
            if (!Teller.worth(b, spot) || teller.deaf(b, spot, true)) continue
            try { teller.tell(b.id, spot, true) } catch (e: CancellationException) { throw e } catch (e: Exception) { Journal.note("Story", "${b.title}: $e") }
        }
        return Result.success()
    }

    /** Whether the app is on the screen. */
    private fun watched() = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState).importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND

    private fun done(book: Book) {
        if (Build.VERSION.SDK_INT >= 33 && applicationContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(applicationContext, "story-${book.id}".hashCode(), Intent(applicationContext, MainActivity::class.java).setAction(MainActivity.STORY).putExtra(MainActivity.BOOK, book.id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        notes.notify("story-${book.id}".hashCode(), NotificationCompat.Builder(applicationContext, CHANNEL).setSmallIcon(R.drawable.ic_book).setContentTitle(book.title).setContentText("The story so far is ready").setContentIntent(open).setAutoCancel(true).build())
    }

    private fun note(title: String, t: Telling): Notification = (t.part * 100).toInt().let { percent ->
        NotificationCompat.Builder(applicationContext, CHANNEL).setSmallIcon(R.drawable.ic_book).setContentTitle(title).setContentText(if (t.writing) "Summing up the story so far" else "Going over what you have heard").setProgress(100, percent, percent == 0).setOngoing(true).setOnlyAlertOnce(true).build()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        notes.createNotificationChannel(NotificationChannel(CHANNEL, "The story so far", NotificationManager.IMPORTANCE_LOW))
        return ForegroundInfo(NOTE, note(app.library.now.book(id)?.title ?: "Your books", Telling()), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    internal companion object { const val WHOLE = "whole"; private const val CHANNEL = "story"; private const val NOTE = 43 }
}
