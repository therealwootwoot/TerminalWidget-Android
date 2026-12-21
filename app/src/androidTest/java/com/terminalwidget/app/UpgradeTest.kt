package com.terminalwidget.app

import android.Manifest
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.terminalwidget.app.data.AutoBackup
import com.terminalwidget.app.data.IbkrSync
import com.terminalwidget.app.data.Notifier
import com.terminalwidget.app.data.Store
import com.terminalwidget.app.widget.RefreshWorker
import com.terminalwidget.core.Position
import com.terminalwidget.core.Transaction
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class UpgradeTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val positions = listOf(Position("SAP.DE", 3.25, 115.0))
    private val trades = listOf(Transaction("fixture", "2026-01-02", "SAP.DE", "Kauf", 3.25, 115.0))

    @Test fun seedRc21() {
        check(Build.FINGERPRINT.contains("generic") || Build.HARDWARE.startsWith("ranchu"))
        check(context.packageManager.getPackageInfo(context.packageName, 0).versionName?.endsWith("rc21") == true)
        val store = Store(context)
        check(store.positions.isEmpty() && store.transactions.isEmpty())
        store.positions = positions
        store.transactions = trades
        store.watchlist = listOf("SAP.DE")
        assertTrue(context.getSharedPreferences("terminalwidget", 0).edit().commit())
    }

    @Test fun verifyUpgrade() {
        val store = Store(context)
        assertEquals(positions, store.positions)
        assertEquals(trades, store.transactions)
        assertEquals(listOf("SAP.DE"), store.watchlist)
        val wm = WorkManager.getInstance(context)
        repeat(2) { RefreshWorker.schedule(context) }
        val refresh = wm.getWorkInfosForUniqueWork("quote-refresh").get(15, TimeUnit.SECONDS)
        assertEquals(1, refresh.count { !it.state.isFinished })
        // No backup folder or broker account configured on the emulator.
        for (request in listOf(OneTimeWorkRequestBuilder<AutoBackup.Worker>().build(),
            OneTimeWorkRequestBuilder<IbkrSync.Worker>().build())) {
            wm.enqueue(request).result.get(15, TimeUnit.SECONDS)
            val deadline = android.os.SystemClock.elapsedRealtime() + 30000
            while (!wm.getWorkInfoById(request.id).get(5, TimeUnit.SECONDS)!!.state.isFinished) {
                check(android.os.SystemClock.elapsedRealtime() < deadline)
                Thread.sleep(200)
            }
            assertEquals(WorkInfo.State.SUCCEEDED, wm.getWorkInfoById(request.id).get()!!.state)
        }
        assertEquals(positions, store.positions)
        assertEquals(trades, store.transactions)
    }

    @Test fun notificationPermission() {
        val enabled = Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val nm = context.getSystemService(NotificationManager::class.java)
        Notifier.info(context, "RC22", "Synthetic test", 2242)
        Thread.sleep(1000)
        assertEquals(enabled, nm.activeNotifications.any { it.id == 2242 })
        nm.cancel(2242)
    }
}
