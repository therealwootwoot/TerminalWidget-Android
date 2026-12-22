package com.terminalwidget.app.widget

import android.content.Context
import androidx.work.Constraints
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.ExistingWorkPolicy
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.terminalwidget.app.data.Repository
import com.terminalwidget.app.data.MeasuredWorker
import com.terminalwidget.app.data.Store
import java.util.concurrent.TimeUnit

/** Refreshes quotes in the background (Android allows at most every 15 minutes) and redraws the widget. */
class RefreshWorker(context: Context, params: WorkerParameters) : MeasuredWorker(context, params) {
    override suspend fun work(): Result {
        // A foreground cycle may just have completed. Explicit widget requests still run immediately.
        if (tags.contains(PERIODIC) && System.currentTimeMillis() - Store(applicationContext).lastUpdate in 0L..45_000L) {
            TickerWidget.updateAll(applicationContext)
            return Result.success()
        }
        val r = try {
            Repository.refresh(applicationContext)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) { null }
        TickerWidget.updateAll(applicationContext)
        val failed = r == null || (r.loaded == 0 && r.failed.isNotEmpty())
        return if (failed && runAttemptCount < 2) Result.retry() else Result.success()
    }

    companion object {
        private const val PERIODIC = "quotes-periodic"
        const val NAME = "quote-refresh"

        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun request(context: Context) {
            val request = OneTimeWorkRequestBuilder<RefreshWorker>().setConstraints(network)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniqueWork("widget-refresh-now", ExistingWorkPolicy.KEEP, request)
        }

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<RefreshWorker>(15, TimeUnit.MINUTES).addTag(PERIODIC)
                .setConstraints(network).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}
