package com.terminalwidget.core

import kotlin.math.abs

/** Text of the morning / evening depot report notification. */
object DailyReport {
    data class Text(val title: String, val body: String)

    /** The next weekday at [at] after [now] (the reports run Monday to Friday). */
    fun nextRun(now: java.time.LocalDateTime, at: java.time.LocalTime): java.time.LocalDateTime {
        var next = now.toLocalDate().atTime(at)
        if (!next.isAfter(now)) next = next.plusDays(1)
        while (next.dayOfWeek == java.time.DayOfWeek.SATURDAY || next.dayOfWeek == java.time.DayOfWeek.SUNDAY) next = next.plusDays(1)
        return next
    }

    /** A report that comes more than [maxLateMinutes] after its time (phone off, no network) is dropped. */
    fun tooLate(now: java.time.LocalDateTime, at: java.time.LocalTime, maxLateMinutes: Long = 180): Boolean {
        var due = now.toLocalDate().atTime(at)
        if (due.isAfter(now)) due = due.minusDays(1)
        return java.time.Duration.between(due, now).toMinutes() > maxLateMinutes
    }

    /**
     * [evening]: today's result; otherwise the morning view (last close, then what moved).
     * [weekPct]: change over the last five days, shown on Fridays' evening report.
     * [hide]: leave out money amounts ("Beträge ausblenden").
     */
    fun build(sum: PortfolioSummary, watch: List<Quote>, evening: Boolean, weekPct: Double?, hide: Boolean): Text? {
        val lines = mutableListOf<String>()
        fun money(v: Double) = if (hide) "" else " (" + Fmt.signedMoney(v, sum.base) + ")"
        val title: String
        if (sum.positions.isNotEmpty() && sum.marketValue > 0) {
            val dp = sum.dayPct
            title = (if (evening) tr("Depot heute ") else tr("Depot zuletzt ")) + (dp?.let { Fmt.pct(it) } ?: "–") + money(sum.dayPnl)
            if (!hide) lines += tr("Wert ") + Fmt.money(sum.marketValue, sum.base) + tr(", gesamt ") + Fmt.signedMoney(sum.pnl, sum.base) +
                (sum.pnlPct?.let { " (" + Fmt.pct(it, 1) + ")" } ?: "")
            weekPct?.let { lines += tr("Diese Woche ") + Fmt.pct(it) }
            val movers = sum.positions.filter { it.quote?.changePct != null }.sortedByDescending { abs(it.quote!!.changePct!!) }.take(3)
            if (movers.isNotEmpty()) lines += tr("Bewegung: ") + movers.joinToString(", ") { it.position.ticker + " " + Fmt.pct(it.quote!!.changePct!!, 1) }
        } else {
            title = if (evening) tr("Watchlist heute") else "Watchlist"
        }
        val held = sum.positions.map { it.position.ticker }.toSet()
        val wl = watch.filter { it.symbol !in held && it.changePct != null }.sortedByDescending { abs(it.changePct!!) }.take(3)
        if (wl.isNotEmpty()) lines += "Watchlist: " + wl.joinToString(", ") { it.symbol + " " + Fmt.pct(it.changePct!!, 1) }
        if (lines.isEmpty()) return null
        return Text(title, lines.joinToString("\n"))
    }
}
