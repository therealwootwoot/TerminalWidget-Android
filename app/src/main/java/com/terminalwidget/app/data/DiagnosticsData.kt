package com.terminalwidget.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.app.NotificationManagerCompat
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.terminalwidget.core.AlertStatus
import com.terminalwidget.core.Alerts
import com.terminalwidget.core.Dataset
import com.terminalwidget.core.HealthInput
import com.terminalwidget.core.StorageHealth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Collects the app's own state for the diagnosis. Local only, nothing is sent. */
internal object DiagnosticsData {
    suspend fun collect(context: Context): HealthInput = withContext(Dispatchers.IO) {
        val store = Store(context)
        val prefs = store.prefs
        val now = System.currentTimeMillis()
        fun age(at: Long) = at.takeIf { it > 0 }?.let { now - it }
        val symbols = (store.allWatchlistSymbols() + store.everyDepot().flatMap { it.positions }.map { it.ticker }).distinct()
        val quotes = store.quotes
        HealthInput(
            quoteAge = age(store.lastUpdate), quotesMissing = symbols.count { it !in quotes }, quotesTotal = symbols.size,
            online = online(context), pausedSources = RateLimits.paused(),
            notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
            activeAlerts = store.alerts.count { Alerts.status(it, now) == AlertStatus.Active },
            refreshScheduled = scheduled(context, com.terminalwidget.app.widget.RefreshWorker.NAME),
            cloudConnected = prefs.getBoolean("cloud.connected", false), cloudAuto = prefs.getBoolean("cloud.auto", false),
            cloudReview = prefs.getBoolean("cloud.review", false), cloudAge = age(prefs.getLong("cloud.last", 0)),
            cloudPending = Dataset.entries.count { prefs.getBoolean("cloud.pending.$it", false) } + store.pendingDepots().size, cloudRetries = prefs.getInt("cloud.retries", 0),
            backupOn = store.autoBackupDir.isNotEmpty(), backupAge = age(store.autoBackupLast), backupFailed = store.autoBackupError.isNotEmpty(),
            backupEncrypted = store.backupEncrypted, backupKeyReadable = store.backupPass.isNotEmpty(),
            keystore = Secret.unprotect(Secret.protect("probe")) == "probe",
            plansWaiting = store.everyDepot().sumOf { it.plansWaiting.size }, ibkrAuto = store.ibkrAuto, ibkrFailed = store.ibkrLastError.isNotEmpty(),
            storage = store.database?.health() ?: StorageHealth.OLD, copyAge = age(store.database?.copyTime ?: 0),
        )
    }

    private fun online(context: Context): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    internal suspend fun scheduled(context: Context, name: String): Boolean = runCatching {
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(name).first()
            .any { it.state in setOf(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.BLOCKED) }
    }.getOrDefault(false)
}
