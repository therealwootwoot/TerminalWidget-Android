package com.terminalwidget.app.data

import android.content.Context
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.terminalwidget.core.HealthRow
import com.terminalwidget.core.Perf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Measures starts, memory and background work on this phone, for the diagnostics page. Never synced, backed up or sent. */
internal object Measure {
    private const val STARTS = "perf.starts"
    private const val RUNS = "perf.runs"
    private var activityStart = 0L
    private var done = false

    private fun prefs(context: Context) = context.getSharedPreferences("tw_perf", Context.MODE_PRIVATE)

    /** Called when the activity is created; only the first one of a process counts as a start of the app. */
    fun created() { if (activityStart == 0L) activityStart = SystemClock.uptimeMillis() else done = true }

    /** Called when the first picture stands. A process that was already running for a widget is not a cold start. */
    fun firstFrame(context: Context) {
        if (done || activityStart == 0L) return
        done = true
        val process = Process.getStartUptimeMillis()
        if (activityStart - process > 5_000) return
        val millis = (SystemClock.uptimeMillis() - process).toInt()
        val p = prefs(context)
        p.edit().putString(STARTS, Perf.addStart(p.getString(STARTS, "").orEmpty(), millis)).apply()
        android.util.Log.i("TwPerf", "start=$millis memory=${memoryMb()}")
    }

    @Synchronized fun worked(context: Context, millis: Long) {
        val p = prefs(context)
        p.edit().putString(RUNS, Perf.addRun(p.getString(RUNS, "").orEmpty(), LocalDate.now().toString(), millis)).apply()
    }

    /** What this app occupies in memory (PSS). */
    private fun memoryMb(): Int = (Debug.getPss() / 1024).toInt()

    suspend fun rows(context: Context): List<HealthRow> = withContext(Dispatchers.IO) {
        val p = prefs(context)
        Perf.rows(Perf.starts(p.getString(STARTS, "").orEmpty()), memoryMb(), Perf.decode(p.getString(RUNS, "").orEmpty()))
    }
}

/** A background job whose duration is counted. */
abstract class MeasuredWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    final override suspend fun doWork(): Result {
        val start = SystemClock.elapsedRealtime()
        try { return work() } finally { Measure.worked(applicationContext, SystemClock.elapsedRealtime() - start) }
    }

    protected abstract suspend fun work(): Result
}
