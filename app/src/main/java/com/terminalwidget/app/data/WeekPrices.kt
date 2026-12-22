package com.terminalwidget.app.data

import android.content.Context
import android.util.AtomicFile
import com.terminalwidget.core.DayRange
import com.terminalwidget.core.storySunday
import java.io.File
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/** Device-only rolling cache. Keep at most the last story and the week currently in progress. */
internal object WeekPrices {
    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "week-prices.json"))

    @Synchronized
    fun load(context: Context): Map<String, List<DayRange>> = runCatching {
        val json = JSONObject(file(context).readFully().toString(Charsets.UTF_8))
        json.keys().asSequence().associateWith { key ->
            val days = json.getJSONArray(key)
            List(days.length()) { i ->
                val row = days.getJSONArray(i)
                DayRange(row.getLong(0), row.getDouble(1), row.getDouble(2))
            }
        }
    }.getOrDefault(emptyMap())

    @Synchronized
    fun update(context: Context, symbols: Set<String>, fresh: Map<String, List<DayRange>>) {
        val today = LocalDate.now()
        val window = storySunday(today).minusDays(6).toEpochDay()..today.plusDays(1).toEpochDay()
        val old = load(context)
        val next = symbols.associateWith { key ->
            (old[key].orEmpty() + fresh[key].orEmpty()).filter { it.day in window }
                .associateBy { it.day }.values.sortedBy { it.day }
        }.filterValues { it.isNotEmpty() }
        if (next == old) return
        val data = JSONObject()
        for ((key, days) in next) {
            val rows = JSONArray()
            days.forEach { rows.put(JSONArray().put(it.day).put(it.first).put(it.last)) }
            data.put(key, rows)
        }
        val cache = file(context)
        val out = cache.startWrite()
        try {
            out.write(data.toString().toByteArray())
            cache.finishWrite(out)
        } catch (_: Exception) {
            cache.failWrite(out)
        }
    }
}
