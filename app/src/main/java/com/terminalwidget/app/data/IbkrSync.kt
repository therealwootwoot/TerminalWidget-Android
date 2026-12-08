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
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.terminalwidget.app.MainActivity
import com.terminalwidget.app.R
import com.terminalwidget.core.CashPlanState
import com.terminalwidget.core.FlexReport
import com.terminalwidget.core.Ibkr
import com.terminalwidget.core.PlanState
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Automatic IBKR sync: fetches the Flex report once a day, remembers the result and, when it
 * holds new bookings, keeps the report and notifies. Nothing is imported without the user's review.
 */
object IbkrSync {
    private const val WORK = "ibkr-sync"
    private const val CHANNEL = "ibkr"
    const val TAB = "ibkr"

    fun pendingFile(context: Context) = File(context.filesDir, "ibkr-pending.xml")

    fun schedule(context: Context, on: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!on) { wm.cancelUniqueWork(WORK); return }
        val req = PeriodicWorkRequestBuilder<Worker>(24, TimeUnit.HOURS, 4, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    /** New trades and cash rows in a report that are not booked yet. */
    fun newRows(store: Store, r: FlexReport): Int {
        val plan = Ibkr.plan(r, store.transactions, store.ibkrSymbols)
        val cash = Ibkr.cashPlan(r, store.cash.entries, store.cash.enabled)
        return plan.count { it.state != PlanState.KNOWN } + if (store.cash.enabled) cash.count { it.state == CashPlanState.NEW } else 0
    }

    /** Records a finished fetch (manual or automatic). */
    fun record(store: Store, r: FlexReport?, error: String) {
        store.ibkrLastSync = System.currentTimeMillis()
        store.ibkrLastError = error
        if (r != null) {
            store.ibkrAccount = r.accounts.joinToString(", ")
            store.ibkrLastNew = newRows(store, r)
        }
    }

    class Worker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val store = Store(applicationContext)
            val token = store.ibkrToken
            val query = store.ibkrQuery
            if (!store.ibkrAuto || !Ibkr.validToken(token) || !Ibkr.validQuery(query)) return Result.success()
            return try {
                val xml = IbkrClient.fetch(token, query) {}
                val r = Ibkr.parseReport(xml, Ibkr.knownIds(store.transactions, store.cash.entries))
                if (!r.ok) { record(store, null, r.error); return Result.success() }
                record(store, r, "")
                if (store.ibkrLastNew > 0) {
                    pendingFile(applicationContext).writeText(xml)
                    notify(applicationContext, store.ibkrLastNew)
                }
                Result.success()
            } catch (e: IbkrClient.FlexException) {
                record(store, null, e.message.orEmpty())
                if (runAttemptCount < 2) Result.retry() else Result.success()
            }
        }
    }

    private fun notify(context: Context, n: Int) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "IBKR-Abgleich", NotificationManager.IMPORTANCE_DEFAULT))
            }
        }
        val open = PendingIntent.getActivity(
            context, 7,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_TAB, TAB),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle("IBKR: $n neue Buchung" + if (n == 1) "" else "en")
            .setContentText("Tippen zum Prüfen und Übernehmen.")
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(4711, note) }
    }
}
