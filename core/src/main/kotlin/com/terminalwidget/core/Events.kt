package com.terminalwidget.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/** Earnings and dividend dates of one symbol (desktop events.json entry). Dates "yyyy-MM-dd", "" = unknown. */
data class TickerEvents(
    val earningsDate: String = "",
    val earningsEnd: String = "",
    val exDividendDate: String = "",
    val dividendDate: String = "",
    val dividendRate: Double? = null,
    /** epoch ms of the fetch */
    val fetchedAt: Long = 0,
)

/** One line of the date calendar (Get-EventCalendar). */
data class CalendarEntry(val date: LocalDate, val ticker: String, val kind: String, val days: Long, val estimated: Boolean = false) {
    val whenText: String get() = when (days) { 0L -> tr("heute"); 1L -> tr("morgen"); else -> tr("in {0} Tagen", days) }
}

object Events {
    const val EARNINGS = "Quartalszahlen"
    const val EX = "Ex-Tag"
    const val PAY = "Zahltag"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** quoteSummary with the modules the desktop uses for dates (needs the Yahoo crumb). */
    fun summaryUrl(symbol: String, crumb: String): String =
        "https://query2.finance.yahoo.com/v10/finance/quoteSummary/${Yahoo.encodeSymbol(symbol)}?modules=calendarEvents%2CsummaryDetail&crumb=" +
            URLEncoder.encode(crumb, "UTF-8")

    /** A crumb is a short token without spaces or markup (Start-ProfileJob). */
    fun isCrumb(body: String?): Boolean {
        val b = body?.trim() ?: return false
        return b.isNotEmpty() && b.length < 40 && !b.any { it == '<' || it == '{' || it.isWhitespace() }
    }

    /** What a quoteSummary status means for the rest of a fetch round. */
    enum class Reply { OK, NO_DATA, BAD_CRUMB, STOP, SKIP }

    fun reply(code: Int): Reply = when (code) {
        200 -> Reply.OK
        // unknown symbol: remembered for the day, not asked again
        404 -> Reply.NO_DATA
        401, 403 -> Reply.BAD_CRUMB
        // rate limited, server trouble or no connection: stop and retry later
        0, 429 -> Reply.STOP
        in 500..599 -> Reply.STOP
        else -> Reply.SKIP
    }

    /** After a failed round (no crumb, rate limit) Yahoo is asked again only after [retryMs]. */
    fun mayFetch(lastFail: Long, now: Long, retryMs: Long = 6 * 3_600_000L): Boolean = lastFail <= 0 || now - lastFail >= retryMs || now < lastFail

    private fun num(e: JsonElement?): Double? = when (e) {
        is JsonPrimitive -> e.doubleOrNull
        is JsonObject -> (e["raw"] as? JsonPrimitive)?.doubleOrNull
        else -> null
    }

    private fun date(e: JsonElement?): String {
        val n = num(e) ?: return ""
        if (n <= 0) return ""
        return Instant.ofEpochSecond(n.toLong()).atOffset(ZoneOffset.UTC).toLocalDate().toString()
    }

    /** ConvertFrom-YahooCalendar: the next earnings date (or the last one), ex-date, pay date, dividend rate. */
    fun parseSummary(body: String, asOf: String = LocalDate.now().toString(), nowMs: Long = System.currentTimeMillis()): TickerEvents? {
        val root = runCatching { json.parseToJsonElement(body) as JsonObject }.getOrNull() ?: return null
        val r = ((root["quoteSummary"] as? JsonObject)?.get("result") as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
        var e = TickerEvents(fetchedAt = nowMs)
        (r["calendarEvents"] as? JsonObject)?.let { ce ->
            val ed = ((ce["earnings"] as? JsonObject)?.get("earningsDate") as? JsonArray)?.map { date(it) }?.filter { it.isNotEmpty() }?.sorted().orEmpty()
            val fut = ed.filter { it >= asOf }
            e = when {
                fut.isNotEmpty() -> e.copy(earningsDate = fut.first(), earningsEnd = if (fut.size > 1) fut.last() else "")
                ed.isNotEmpty() -> e.copy(earningsDate = ed.last())
                else -> e
            }
            e = e.copy(exDividendDate = date(ce["exDividendDate"]), dividendDate = date(ce["dividendDate"]))
        }
        (r["summaryDetail"] as? JsonObject)?.let { sd ->
            e = e.copy(dividendRate = num(sd["dividendRate"])?.takeIf { it > 0 })
            if (e.exDividendDate.isEmpty()) e = e.copy(exDividendDate = date(sd["exDividendDate"]))
        }
        return e
    }

    /** Refreshed about once a day (Test-EventsStale). */
    fun isStale(e: TickerEvents?, nowMs: Long, maxHours: Int = 20): Boolean = e == null || nowMs - e.fetchedAt > maxHours * 3_600_000L

    fun encode(m: Map<String, TickerEvents>): String = buildJsonObject {
        m.forEach { (k, e) ->
            put(k, buildJsonObject {
                put("EarningsDate", e.earningsDate); put("EarningsEnd", e.earningsEnd)
                put("ExDividendDate", e.exDividendDate); put("DividendDate", e.dividendDate)
                e.dividendRate?.let { put("DividendRate", it) }
                put("FetchedAt", if (e.fetchedAt > 0) Instant.ofEpochMilli(e.fetchedAt).toString() else "")
            })
        }
    }.toString()

    /** Reads this format and the desktop events.json (same keys; FetchedAt ISO or epoch ms). */
    fun decode(text: String?): Map<String, TickerEvents>? {
        val obj = text?.let { runCatching { json.parseToJsonElement(it.removePrefix("﻿").trim()) as? JsonObject }.getOrNull() } ?: return null
        return obj.entries.mapNotNull { (k, v) ->
            val o = v as? JsonObject ?: return@mapNotNull null
            fun s(key: String) = (o[key] as? JsonPrimitive)?.content?.take(10)?.takeIf { Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(it) } ?: ""
            val fetched = (o["FetchedAt"] as? JsonPrimitive)?.let { p -> p.longOrNull ?: StateCodec.parseTime(p.content) } ?: 0L
            Yahoo.cleanSymbol(k) to TickerEvents(s("EarningsDate"), s("EarningsEnd"), s("ExDividendDate"), s("DividendDate"),
                num(o["DividendRate"])?.takeIf { !it.isNaN() && it > 0 }, fetched)
        }.toMap()
    }

    /**
     * Upcoming dates of [symbols] within [days] days (Get-EventCalendar). [estimatedEx] adds expected
     * ex-dates (from last year's dividends) for symbols that have no ex-date of their own.
     */
    fun calendar(
        events: Map<String, TickerEvents>,
        symbols: Collection<String>,
        today: LocalDate = LocalDate.now(),
        days: Long = 60,
        estimatedEx: List<Pair<String, LocalDate>> = emptyList(),
    ): List<CalendarEntry> {
        val end = today.plusDays(days)
        val out = ArrayList<CalendarEntry>()
        fun add(d: String, sym: String, kind: String) {
            val ld = runCatching { LocalDate.parse(d) }.getOrNull() ?: return
            if (ld.isBefore(today) || ld.isAfter(end)) return
            out += CalendarEntry(ld, sym, kind, ChronoUnit.DAYS.between(today, ld))
        }
        val syms = symbols.map { it.uppercase() }.toSortedSet()
        for (s in syms) {
            val e = events[s] ?: continue
            add(e.earningsDate, s, EARNINGS)
            add(e.exDividendDate, s, EX)
            add(e.dividendDate, s, PAY)
        }
        val haveEx = out.filter { it.kind == EX }.map { it.ticker }.toSet()
        for ((s, d) in estimatedEx) {
            val u = s.uppercase()
            if (u !in syms || u in haveEx || d.isBefore(today) || d.isAfter(end)) continue
            if (out.any { it.ticker == u && it.kind == EX && it.date == d }) continue
            out += CalendarEntry(d, u, EX, ChronoUnit.DAYS.between(today, d), estimated = true)
        }
        return out.sortedWith(compareBy({ it.date }, { it.ticker }, { it.kind }))
    }

    /** One line for the morning report: "Termine: NVDA Zahlen heute, ABBN.SW Ex-Tag morgen (erwartet)"; depot first. Null when empty. */
    fun reportLine(entries: List<CalendarEntry>, held: Set<String>, max: Int = 8): String? {
        if (entries.isEmpty()) return null
        val sorted = entries.sortedWith(compareBy({ it.days }, { if (it.ticker in held) 0 else 1 }, { it.ticker }))
        val parts = sorted.take(max).map { e ->
            val k = if (e.kind == EARNINGS) tr("Zahlen") else tr(e.kind)
            "${e.ticker} $k ${e.whenText}" + if (e.estimated) tr(" (erwartet)") else ""
        }
        return tr("Termine: ") + parts.joinToString(", ") + if (sorted.size > max) tr(" und {0} weitere", sorted.size - max) else ""
    }

    /** Next earnings within [windowDays] days as "heute" / "morgen" / "in N T" (Get-EarningsBadge), else null. */
    fun earningsBadge(date: String, today: LocalDate = LocalDate.now(), windowDays: Long = 7): String? {
        val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: return null
        val days = ChronoUnit.DAYS.between(today, d)
        if (days < 0 || days > windowDays) return null
        return when (days) { 0L -> tr("heute"); 1L -> tr("morgen"); else -> tr("in {0} T", days) }
    }
}
