package com.terminalwidget.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * A chart drawing as in the desktop drawings.json (v5.0): [kind] H = horizontal line, T = trend line
 * (a ray to the right), R = zone, F = Fibonacci retracement, N = text note. Points are (epoch ms,
 * price in [currency]), so they survive zoom and timeframe changes.
 */
data class Drawing(
    val id: String,
    val kind: String,
    val t1: Long,
    val p1: Double,
    val t2: Long = 0,
    val p2: Double = 0.0,
    val currency: String = "",
    val text: String = "",
)

object Drawings {
    val KINDS = setOf("H", "T", "R", "F", "N")
    /** Fibonacci levels the desktop draws between the two points */
    val FIB = listOf(0.0, 0.236, 0.382, 0.5, 0.618, 0.786, 1.0)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Desktop drawings.json: { "TICKER": [ { Id, Kind, T1, P1, T2, P2, Cur, Text } ] }. Null when unreadable. */
    fun decode(text: String?): Map<String, List<Drawing>>? {
        val root = text?.let { runCatching { json.parseToJsonElement(it.removePrefix("\uFEFF").trim()) }.getOrNull() } as? JsonObject ?: return null
        val out = LinkedHashMap<String, List<Drawing>>()
        for ((k, v) in root) {
            val list = (v as? JsonArray ?: (v as? JsonObject)?.let { JsonArray(listOf(it)) } ?: continue).mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                fun s(key: String) = (o[key] as? JsonPrimitive)?.content.orEmpty()
                fun d(key: String) = (o[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: Fmt.parseDecimal(it.content) } ?: 0.0
                fun l(key: String) = (o[key] as? JsonPrimitive)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() } ?: 0L
                val kind = s("Kind").uppercase()
                val p1 = d("P1")
                if (kind !in KINDS || !p1.isFinite() || p1 <= 0) return@mapNotNull null
                val p2 = d("P2")
                if (kind in setOf("T", "R", "F") && (!p2.isFinite() || p2 <= 0)) return@mapNotNull null
                Drawing(s("Id").ifBlank { "d-${k.uppercase()}-${l("T1")}-$p1" }, kind, l("T1"), p1, l("T2"), p2,
                    s("Cur").uppercase(), s("Text"))
            }
            val sym = Yahoo.cleanSymbol(k)
            if (sym.isNotEmpty() && list.isNotEmpty()) out[sym] = list
        }
        return out
    }

    fun encode(m: Map<String, List<Drawing>>): String = buildJsonObject {
        for ((k, list) in m.toSortedMap()) {
            if (list.isEmpty()) continue
            put(k, buildJsonArray {
                list.forEach { d ->
                    add(buildJsonObject {
                        put("Id", d.id); put("Kind", d.kind); put("T1", d.t1); put("P1", d.p1)
                        put("T2", d.t2); put("P2", d.p2); put("Cur", d.currency); put("Text", d.text)
                    })
                }
            })
        }
    }.toString()

    /** A horizontal line at [price] (phone: "Linie hinzufügen"). */
    fun horizontal(price: Double, currency: String, nowMs: Long, text: String = ""): Drawing =
        Drawing("h-$nowMs-${(price * 10_000).toLong()}", "H", nowMs, price, 0, 0.0, currency.uppercase(), text)

    /** Adds or replaces [d] for [symbol]. */
    fun put(m: Map<String, List<Drawing>>, symbol: String, d: Drawing): Map<String, List<Drawing>> {
        val l = m[symbol].orEmpty().filterNot { it.id == d.id } + d
        return m + (symbol to l)
    }

    fun remove(m: Map<String, List<Drawing>>, symbol: String, id: String): Map<String, List<Drawing>> {
        val l = m[symbol].orEmpty().filterNot { it.id == id }
        return if (l.isEmpty()) m - symbol else m + (symbol to l)
    }

    /**
     * Fractional bar index of a time (epoch seconds) among bar times (Get-FracIndexAtTs): interpolated
     * between bars, extrapolated with the average spacing before the first and after the last bar.
     */
    fun fracIndex(barTimes: List<Long>, t: Long): Double {
        val n = barTimes.size
        if (n == 0) return 0.0
        if (n == 1) return 0.0
        val avg = (barTimes.last() - barTimes.first()).toDouble() / (n - 1)
        if (t <= barTimes.first()) return if (avg > 0) (t - barTimes.first()) / avg else 0.0
        if (t >= barTimes.last()) return (n - 1) + if (avg > 0) (t - barTimes.last()) / avg else 0.0
        var lo = 0
        var hi = n - 1
        while (hi - lo > 1) { val mid = (lo + hi) ushr 1; if (barTimes[mid] <= t) lo = mid else hi = mid }
        val span = (barTimes[hi] - barTimes[lo]).toDouble()
        return lo + if (span > 0) (t - barTimes[lo]) / span else 0.0
    }

    /** Fibonacci prices from the start [p1] to the end [p2] of a move: 0 % = end, 100 % = start (retracement). */
    /** Index of the bar under a touch at [x] (plot starts at [left], is [width] wide, [n] bars); clamped to the plot. */
    fun barIndexAt(x: Float, left: Float, width: Float, n: Int): Int =
        if (n <= 1 || width <= 0f) 0 else (((x - left) / width) * (n - 1)).toInt().coerceIn(0, n - 1)

    fun fibLevels(p1: Double, p2: Double): List<Pair<Double, Double>> = FIB.map { f -> f to (p2 - (p2 - p1) * f) }

    /** Converts a drawing's prices with [rate] (units of the chart currency per unit of the drawing currency). */
    fun Drawing.scaled(rate: Double): Drawing = if (rate == 1.0) this else copy(p1 = p1 * rate, p2 = p2 * rate)

    /** Text for a list entry: "Linie 182,50", "Trendlinie 150,00 → 182,50" etc. */
    fun label(d: Drawing): String = when (d.kind) {
        "H" -> tr("Linie ") + Fmt.price(d.p1)
        "T" -> tr("Trendlinie ") + Fmt.price(d.p1) + " → " + Fmt.price(d.p2)
        "R" -> "Zone " + Fmt.price(minOf(d.p1, d.p2)) + " – " + Fmt.price(maxOf(d.p1, d.p2))
        "F" -> "Fibonacci " + Fmt.price(d.p1) + " → " + Fmt.price(d.p2)
        else -> tr("Notiz ") + d.text.ifBlank { Fmt.price(d.p1) }
    } + if (d.kind != "N" && d.text.isNotBlank()) " · " + d.text else ""
}
