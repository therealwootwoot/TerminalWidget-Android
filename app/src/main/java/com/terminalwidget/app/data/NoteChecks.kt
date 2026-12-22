package com.terminalwidget.app.data

import android.app.ActivityManager
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.terminalwidget.core.ChannelState
import com.terminalwidget.core.I18n
import com.terminalwidget.core.NoteInput
import com.terminalwidget.core.NoteKind
import com.terminalwidget.core.QuietHours
import com.terminalwidget.core.tr
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Looks at everything in Android that can hold a notification back, and sends test notifications. */
internal object NoteChecks {
    private const val WORK = "note-test"
    private const val TEST_ID = 9200

    suspend fun collect(context: Context): NoteInput {
        Notifier.ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java)
        val store = Store(context)
        val power = context.getSystemService(PowerManager::class.java)
        val rare = Build.VERSION.SDK_INT >= 28 &&
            (context.getSystemService(UsageStatsManager::class.java)?.appStandbyBucket ?: 0) >= UsageStatsManager.STANDBY_BUCKET_RARE
        return NoteInput(
            allowed = Notifier.allowed(context),
            channels = NoteKind.entries.associateWith { k ->
                val importance = if (Build.VERSION.SDK_INT >= 26) nm.getNotificationChannel(k.channel)?.importance else null
                when (importance) {
                    NotificationManager.IMPORTANCE_NONE -> ChannelState.BLOCKED
                    NotificationManager.IMPORTANCE_MIN, NotificationManager.IMPORTANCE_LOW -> ChannelState.SILENT
                    else -> ChannelState.ON
                }
            },
            off = store.notesOff,
            doNotDisturb = nm.currentInterruptionFilter !in setOf(NotificationManager.INTERRUPTION_FILTER_ALL, NotificationManager.INTERRUPTION_FILTER_UNKNOWN),
            batteryLimited = power?.isPowerSaveMode == true || rare,
            backgroundRestricted = Build.VERSION.SDK_INT >= 28 && context.getSystemService(ActivityManager::class.java)?.isBackgroundRestricted == true,
            refreshScheduled = DiagnosticsData.scheduled(context, com.terminalwidget.app.widget.RefreshWorker.NAME),
            quiet = QuietHours.isQuiet(store.quietHours, System.currentTimeMillis()),
        )
    }

    private fun clock(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(I18n.dates("HH:mm:ss"))

    fun send(context: Context) = Notifier.post(context, NoteKind.ALERTS, TEST_ID, tr("Test: Kursalarm"), test = true) {
        setContentText(tr("Gesendet um {0}. So kommt ein Alarm an.", clock(System.currentTimeMillis())))
        setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
        setContentIntent(Notifier.open(context, "notes"))
    }

    /** The same way a real alert takes: planned work that runs without the app being open. */
    fun sendLater(context: Context) {
        val request = OneTimeWorkRequestBuilder<Worker>().setInitialDelay(1, TimeUnit.MINUTES)
            .setInputData(workDataOf("due" to System.currentTimeMillis() + 60_000)).build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
    }

    class Worker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val due = inputData.getLong("due", 0)
            Notifier.post(applicationContext, NoteKind.ALERTS, TEST_ID + 1, tr("Test aus dem Hintergrund"), test = true) {
                setContentText(tr("Geplant für {0}, gesendet um {1}.", clock(due), clock(System.currentTimeMillis())))
                setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
                setContentIntent(Notifier.open(applicationContext, "notes"))
            }
            // keeps the process alive until the log entry is written
            kotlinx.coroutines.delay(3_000)
            return Result.success()
        }
    }
}
