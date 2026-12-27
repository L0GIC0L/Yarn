package com.l0gic0l.materialaudiobook.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.l0gic0l.materialaudiobook.AudiobookApp
import com.l0gic0l.materialaudiobook.R
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.source.Trouble
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Writes down whole books, also while the app is closed. */
class Writing(private val context: Context) {
    internal val going = MutableStateFlow<Map<String, Fetching>>(emptyMap())
    val state: StateFlow<Map<String, Fetching>> = going.asStateFlow()

    fun start(id: String) {
        going.update { it + (id to Fetching()) }
        WorkManager.getInstance(context).enqueueUniqueWork("words-$id", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<WritingWorker>().setInputData(workDataOf(Downloads.BOOK to id)).setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build())
    }

    fun stop(id: String) {
        WorkManager.getInstance(context).cancelUniqueWork("words-$id")
        going.update { it - id }
    }
}

class WritingWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app get() = AudiobookApp.of(applicationContext)
    private val id = params.inputData.getString(Downloads.BOOK).orEmpty()

    override suspend fun doWork(): Result {
        fun tell(f: Fetching) = app.writing.going.update { it + (id to f) }
        runCatching { setForeground(getForegroundInfo()) }
        return try {
            tell(Fetching(waiting = false))
            app.scribe.writeAll(id) { part -> tell(Fetching(part, waiting = false)); applicationContext.getSystemService(NotificationManager::class.java).notify(NOTE, note((part * 100).toInt())) }
            app.writing.going.update { it - id }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Journal.note("Speech", "Writing all: $e")
            tell(Fetching(waiting = false, trouble = if (e is Trouble) e.message else "It stopped at a part that can't be read. Try again."))
            Result.failure()
        }
    }

    private fun note(percent: Int): Notification = NotificationCompat.Builder(applicationContext, CHANNEL).setSmallIcon(R.drawable.ic_book).setContentTitle(app.library.now.book(id)?.title ?: "Audiobook").setContentText("Writing down what is said").setProgress(100, percent, percent == 0).setOngoing(true).setOnlyAlertOnce(true).build()

    override suspend fun getForegroundInfo(): ForegroundInfo {
        applicationContext.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Writing down", NotificationManager.IMPORTANCE_LOW))
        return ForegroundInfo(NOTE, note(0), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    private companion object { const val CHANNEL = "words"; const val NOTE = 42 }
}
