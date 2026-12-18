package com.terminalwidget.app.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.terminalwidget.app.MainActivity
import com.terminalwidget.app.R
import com.terminalwidget.core.DailyReport
import com.terminalwidget.core.Portfolio
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Depot report as a notification, Monday to Friday: in the morning before the European open
 * and in the evening after the US close. On Fridays the evening report adds the week.
 */
class ReportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val evening = inputData.getBoolean(KEY_EVENING, false)
        val store = Store(applicationContext)
        if (if (evening) !store.reportEvening else !store.reportMorning) return Result.success()
        // one run at a time: the next one is planned right away, so the time does not drift;
        // it waits for this run, so this run must not fail
        plan(applicationContext, evening, true, chain = true)
        try { report(store, evening) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
        return Result.success()
    }

    private suspend fun report(store: Store, evening: Boolean) {
        val day = LocalDate.now().dayOfWeek
        if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) return
        if (DailyReport.tooLate(LocalDateTime.now(), if (evening) EVENING else MORNING)) return
        runCatching { Repository.refresh(applicationContext) }
        val quotes = store.quotes
        val sum = Portfolio.summarize(store.positions, quotes, store.fx, store.baseCurrency)
        val week = if (evening && day == DayOfWeek.FRIDAY) com.terminalwidget.app.ui.depotSeries(sum).takeIf { it.size > 1 && it.first() > 0 }
            ?.let { (it.last() / it.first() - 1) * 100 } else null
        val hide = applicationContext.getSharedPreferences("tw_ui", 0).getBoolean("hide_amounts", false)
        val watch = store.allWatchlistSymbols().mapNotNull { quotes[it] }
        var text = DailyReport.build(sum, watch, evening, week, hide) ?: return
        if (!evening) {
            // dates of today and the next trading day (Friday: up to Monday): earnings, ex-dates, pay dates
            val est = if (store.dividendReminder) runCatching { com.terminalwidget.core.Dividends.exSoon(DividendData.center(store)) }.getOrNull().orEmpty()
                .map { it.ticker to it.exDate } else emptyList()
            val syms = (store.allWatchlistSymbols() + store.positions.map { it.ticker }).toSet()
            val cal = com.terminalwidget.core.Events.calendar(store.events, syms, days = if (day == DayOfWeek.FRIDAY) 3 else 1, estimatedEx = est)
            com.terminalwidget.core.Events.reportLine(cal, store.positions.map { it.ticker }.toSet())?.let { text = text.copy(body = text.body + "\n" + it) }
        }
        notify(applicationContext, text, evening)
    }

    companion object {
        private const val CHANNEL = "report"
        private const val KEY_EVENING = "evening"
        val MORNING: LocalTime = LocalTime.of(8, 30)
        val EVENING: LocalTime = LocalTime.of(22, 15)

        /** (Re)plans both reports according to the settings. */
        fun schedule(context: Context) {
            val store = Store(context)
            val wm = WorkManager.getInstance(context)
            // up to rc22 the reports were 24 h periodic jobs that drifted; they are replaced by one-time runs
            wm.cancelUniqueWork("report-morning")
            wm.cancelUniqueWork("report-evening")
            plan(context, false, store.reportMorning)
            plan(context, true, store.reportEvening)
        }

        /** One run at the next weekday report time; [chain] = called from the running report itself. */
        private fun plan(context: Context, evening: Boolean, on: Boolean, chain: Boolean = false) {
            val wm = WorkManager.getInstance(context)
            val name = if (evening) "report-evening-next" else "report-morning-next"
            if (!on) { wm.cancelUniqueWork(name); return }
            val now = LocalDateTime.now()
            val next = DailyReport.nextRun(now, if (evening) EVENING else MORNING)
            val req = OneTimeWorkRequestBuilder<ReportWorker>()
                .setInitialDelay(Duration.between(now, next).toMinutes().coerceAtLeast(1), TimeUnit.MINUTES)
                .setInputData(workDataOf(KEY_EVENING to evening))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            // from inside the running report REPLACE would cancel it: the next run is appended instead
            wm.enqueueUniqueWork(name, if (chain) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE, req)
        }

        private fun notify(context: Context, t: DailyReport.Text, evening: Boolean) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            if (Build.VERSION.SDK_INT >= 26) {
                val nm = context.getSystemService(NotificationManager::class.java)
                if (nm.getNotificationChannel(CHANNEL) == null) {
                    nm.createNotificationChannel(NotificationChannel(CHANNEL, "Tagesbericht", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "Depot am Morgen und nach US-Börsenschluss"
                    })
                }
            }
            val open = PendingIntent.getActivity(
                context, 7,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(MainActivity.EXTRA_TAB, "depot"),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_alert)
                .setContentTitle(t.title)
                .setContentText(t.body.lineSequence().first())
                .setStyle(NotificationCompat.BigTextStyle().bigText(t.body))
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
            runCatching { NotificationManagerCompat.from(context).notify(if (evening) 9102 else 9101, n) }
        }

        /** Shows a report right now (settings: "Probe senden"). */
        suspend fun test(context: Context) {
            runCatching { Repository.refresh(context) }
            val store = Store(context)
            val sum = Portfolio.summarize(store.positions, store.quotes, store.fx, store.baseCurrency)
            val hide = context.getSharedPreferences("tw_ui", 0).getBoolean("hide_amounts", false)
            val text = DailyReport.build(sum, store.allWatchlistSymbols().mapNotNull { store.quotes[it] }, true, null, hide) ?: return
            notify(context, text, true)
        }
    }
}
