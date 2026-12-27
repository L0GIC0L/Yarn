package com.l0gic0l.materialaudiobook.work

import java.io.ByteArrayOutputStream
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.l0gic0l.materialaudiobook.AudiobookApp
import com.l0gic0l.materialaudiobook.data.Journal
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Writes the backup, and the log if wanted, into the folder the person chose. The first one comes at once. */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = AudiobookApp.of(applicationContext)
        val prefs = app.library.now.prefs
        if (prefs.backupTo.isEmpty()) return@withContext Result.success()
        try {
            if (!app.outside.open(prefs.backupTo)) error("The folder for backups is out of reach. Choose it again.")
            val day = LocalDate.now()
            app.outside.write(prefs.backupTo, "$BACKUP$day.json", "application/json", app.library.backup().toByteArray())
            if (prefs.backupLog) app.outside.write(prefs.backupTo, "$LOG$day.txt", "text/plain", Journal.text().toByteArray())
            if (prefs.backupWords) words(app)
            app.outside.prune(prefs.backupTo, BACKUP, KEPT)
            app.outside.prune(prefs.backupTo, LOG, KEPT)
            app.library.prefs { copy(backedUp = System.currentTimeMillis(), backupTrouble = "") }
            Journal.note("Backup", "Written")
            Result.success()
        } catch (e: Exception) {
            Journal.note("Backup", "Failed: $e")
            app.library.prefs { copy(backupTrouble = (e as? IllegalStateException)?.message ?: "The last backup could not be written. Is there room in the folder?") }
            Result.failure()
        }
    }

    companion object {
        internal const val BACKUP = "material-audiobook-"
        internal const val LOG = "material-audiobook-log-"
        /** How many of each stay. */
        const val KEPT = 5
        private const val NAME = "backup"
        /** What was written down. There is one of it, as it only ever grows. */
        internal const val WORDS = "material-audiobook-words.zip"

        /** Puts what was written down into the folder for backups. */
        internal fun words(app: AudiobookApp) {
            val bytes = ByteArrayOutputStream().also(app.scribe.texts::pack).toByteArray()
            if (bytes.size > 100) app.outside.write(app.library.now.prefs.backupTo, WORDS, "application/zip", bytes)
        }

        /** Backs up now and then every [days] days; never when that is 0. */
        fun every(context: Context, days: Int) {
            val work = WorkManager.getInstance(context)
            if (days == 0) { work.cancelUniqueWork(NAME); return }
            work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, PeriodicWorkRequestBuilder<BackupWorker>(days.toLong(), TimeUnit.DAYS).build())
        }
    }
}
