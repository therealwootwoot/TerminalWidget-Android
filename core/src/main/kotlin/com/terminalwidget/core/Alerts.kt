package com.terminalwidget.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * Price alerts, ported from core\09-Alerts.ps1. Conditions use the desktop
 * strings (">=", "Tag% <=", "Trailing %", ...) so alerts.json can be imported.
 */
data class Alert(
    val id: String,
    val ticker: String,
    val condition: String,
    val target: Double,
    val currency: String = "EUR",
    val note: String = "",
    val triggered: Boolean = false,
    /** epoch ms of the last hit, 0 = never */
    val triggeredAt: Long = 0,
    /** re-arm after this many minutes once the condition is no longer met, 0 = off */
    val rearmMin: Int = 0,
    /** last valid day "yyyy-MM-dd", "" = no end */
    val expiresAt: String = "",
    /** epoch ms, 0 = not paused */
    val snoozeUntil: Long = 0,
    /** trailing stop: highest price since start */
    val peak: Double = 0.0,
    val condition2: String? = null,
    val target2: Double = 0.0,
    /** trend line of a "Trend >=" / "Trend <=" alert: two points (epoch ms, price in the alert currency) */
    val t1: Long = 0,
    val p1: Double = 0.0,
    val t2: Long = 0,
    val p2: Double = 0.0,
) {
    val kind: AlertKind get() = AlertKind.of(condition)
}

enum class AlertKind(val portfolio: Boolean = false) {
    PRICE, PCT, RSI, SMA, TRAIL, EKPCT, HIGH52, LOW52, VOL, TREND, GAP, CROSS, WEIGHT, TARGET, PFVAL(true), PFPCT(true);

    companion object {
        /** Order matters: "Depot Tag% >=" is a portfolio alert, "Tag% >=" a ticker alert. */
        fun of(c: String): AlertKind = when {
            c.startsWith("Depot Tag%") -> PFPCT
            c.startsWith("Depot") -> PFVAL
            c.startsWith("Tag%") -> PCT
            c.startsWith("RSI") -> RSI
            c.endsWith("SMA") -> SMA
            c.startsWith("Trailing") -> TRAIL
            c.startsWith("EK%") -> EKPCT
            c == "52W Hoch" -> HIGH52
            c == "52W Tief" -> LOW52
            c.startsWith("Volumen") -> VOL
            c.startsWith("Trend") -> TREND
            c.startsWith("Gap%") -> GAP      // 28.0: opening gap against the previous close
            c.startsWith("Gewicht") -> WEIGHT
            c.startsWith("Eigenes Ziel") -> TARGET
            c.endsWith("Cross") -> CROSS     // 28.0: SMA50 / SMA200 cross (daily bars)
            else -> PRICE
        }
    }
}

/** Everything an evaluation may need; null = unknown. Price/AvgCost/PfValue are in the alert currency. */
data class AlertContext(
    val price: Double? = null,
    val quotePrice: Double? = null,
    val changePct: Double? = null,
    val high52: Double? = null,
    val low52: Double? = null,
    val rsi: Double? = null,
    val sma: Double? = null,
    val avgCost: Double? = null,
    val pfValue: Double? = null,
    val pfDayPct: Double? = null,
    val rsiPeriod: Int = 14,
    val smaPeriod: Int = 20,
    /** today's regular open against the previous close, in % */
    val gapPct: Double? = null,
    /** SMA50 / SMA200 - 1 in % and days since the last golden / death cross (null = none in 20 days) */
    val crossSpread: Double? = null,
    val crossGoldenDays: Int? = null,
    val crossDeathDays: Int? = null,
    /** today's volume so far against the usual volume up to the same time of day (Get-RelativeVolume) */
    val relVol: Double? = null,
    /** share of the position in the depot value, in % */
    val weightPct: Double? = null,
    /** distance to the own target price in % (target / price - 1); <= 0 = reached */
    val targetPct: Double? = null,
    /** for trend lines; 0 = now */
    val nowMs: Long = 0,
)

data class AlertEval(val ok: Boolean, val value: Double = Double.NaN, val met: Boolean = false, val text: String = "", val peak: Double = Double.NaN)

data class AlertHit(val alert: Alert, val title: String, val text: String)

enum class AlertStatus(val label: String) { Active(tr("aktiv")), Hit(tr("ausgelöst")), Paused(tr("pausiert")), Expired(tr("abgelaufen")) }

object Alerts {
    /** Conditions to pick when creating an alert (trend lines come from a chart line). */
    val CONDITIONS = listOf(
        ">=", "<=", "Tag% >=", "Tag% <=", "RSI >=", "RSI <=", "> SMA", "< SMA",
        "Trailing %", "EK% >=", "EK% <=", "52W Hoch", "52W Tief", "Volumen x",
        "Gap% >=", "Gap% <=", "Golden Cross", "Death Cross",
        "Gewicht >=", "Gewicht <=", "Eigenes Ziel <=", "Depot >=", "Depot <=", "Depot Tag% >=", "Depot Tag% <=",
    )

    fun targetHint(condition: String): String = when (AlertKind.of(condition)) {
        AlertKind.PCT -> tr("Tagesänderung in %, z. B. 5 oder -3")
        AlertKind.RSI -> tr("RSI-Wert 0-100, z. B. 70")
        AlertKind.SMA -> tr("keine Zahl nötig")
        AlertKind.TRAIL -> tr("Rückgang vom Höchstkurs in %, z. B. 8")
        AlertKind.EKPCT -> tr("Gewinn/Verlust zum Einstand in %, z. B. 20 oder -10")
        AlertKind.HIGH52 -> tr("Abstand zum 52W-Hoch in %, 0 = neues Hoch")
        AlertKind.LOW52 -> tr("Abstand zum 52W-Tief in %, 0 = neues Tief")
        AlertKind.VOL -> tr("Vielfaches des normalen Volumens, z. B. 2")
        AlertKind.TARGET -> tr("Abstand zum eigenen Zielkurs in %, 0 = Ziel erreicht, z. B. 3")
        AlertKind.WEIGHT -> tr("Anteil der Position am Depot in %, z. B. 25")
        AlertKind.PFVAL -> tr("Depotwert in der Alarmwährung")
        AlertKind.PFPCT -> tr("Tagesänderung des Depots in %")
        AlertKind.GAP -> tr("Eröffnungslücke zum Vortagesschluss in %, z. B. 3 oder -3")
        AlertKind.CROSS -> tr("Wie viele Tage die Kreuzung höchstens zurückliegen darf (1-20), z. B. 5")
        AlertKind.TREND -> tr("keine Zahl nötig: das Ziel folgt der Trendlinie")
        else -> tr("Kurs in der gewählten Währung")
    }

    /** "" when two conditions can be combined, else the reason (Test-AlertCombination). */
    fun combinationError(first: String, second: String): String {
        val a = AlertKind.of(first)
        val b = AlertKind.of(second)
        return when {
            a == AlertKind.TREND || b == AlertKind.TREND -> tr("Trendlinien-Alarme lassen sich nicht kombinieren.")
            b == AlertKind.TRAIL -> tr("Trailing % geht nur als erste Bedingung.")
            a.portfolio != b.portfolio -> tr("Depot-Bedingungen lassen sich nur mit Depot-Bedingungen kombinieren.")
            first == second -> tr("Zwei gleiche Bedingungen ergeben keinen Sinn.")
            else -> ""
        }
    }

    private fun n2(v: Double) = Fmt.number(v, 2)
    private fun n1(v: Double) = Fmt.number(v, 1)
    private fun sgn(v: Double) = (if (v >= 0) "+" else "−") + Fmt.number(abs(v), 2) + " %"

    private fun cmp(v: Double, op: String, t: Double) = (op.contains(">=") && v >= t) || (op.contains("<=") && v <= t)

    /** Get-AlertEvaluation for one condition. */
    /** Price of a trend line at time [t] (Get-TrendPriceAt), linear in time; NaN when both points share a time. */
    fun trendPriceAt(t1: Long, p1: Double, t2: Long, p2: Double, t: Long): Double =
        if (t2 == t1) Double.NaN else p1 + (p2 - p1) * ((t - t1).toDouble() / (t2 - t1).toDouble())

    /**
     * Today's volume so far / average volume of the earlier days up to the same time of day
     * (Get-RelativeVolume), from regular-session bars (epoch seconds). Null when not computable.
     */
    fun relativeVolume(times: List<Long>, volumes: List<Double>, gmtOffset: Int): Double? {
        val n = minOf(times.size, volumes.size)
        if (n < 2) return null
        val days = LinkedHashMap<Long, MutableList<Pair<Long, Double>>>()
        for (i in 0 until n) {
            val loc = times[i] + gmtOffset
            val day = Math.floorDiv(loc, 86_400L)
            days.getOrPut(day) { ArrayList() } += (loc - day * 86_400L) to volumes[i]
        }
        if (days.size < 2) return null
        val keys = days.keys.toList()
        val today = days.getValue(keys.last())
        val lastTod = today.last().first
        val todayVol = today.sumOf { it.second }
        var sum = 0.0
        var cnt = 0
        for (k in 0 until keys.size - 1) {
            val s = days.getValue(keys[k]).filter { it.first <= lastTod }.sumOf { it.second }
            if (s > 0) { sum += s; cnt++ }
        }
        if (cnt == 0 || sum <= 0) return null
        return todayVol / (sum / cnt)
    }

    /** Alert on a chart line: a horizontal line is a price alert, a trend line a trend alert (desktop "Alarm auf diese Linie"). */
    fun fromLine(id: String, ticker: String, d: Drawing, price: Double, currency: String): Alert? = when (d.kind) {
        "H" -> Alert(id, ticker, if (d.p1 >= price) ">=" else "<=", d.p1, currency, note = tr("Linie im Chart"))
        "T" -> {
            val now = trendPriceAt(d.t1, d.p1, d.t2, d.p2, System.currentTimeMillis())
            if (now.isNaN()) null else Alert(id, ticker, if (now >= price) "Trend >=" else "Trend <=", now, currency,
                note = tr("Trendlinie im Chart"), t1 = d.t1, p1 = d.p1, t2 = d.t2, p2 = d.p2)
        }
        else -> null
    }

    /** The end of an evaluation, readable in a notification: ", Ziel 135,00 erreicht". */
    private fun goal(met: Boolean, value: String) = if (met) tr(", Ziel {0} erreicht", value) else tr(", Ziel {0}", value)

    fun evaluate(condition: String, target: Double, currency: String, peak: Double, ctx: AlertContext): AlertEval =
        evaluate(condition, target, currency, peak, ctx, null)

    private fun evaluate(condition: String, target: Double, currency: String, peak: Double, ctx: AlertContext, alert: Alert?): AlertEval {
        val t = target
        val no = AlertEval(false)
        return when (AlertKind.of(condition)) {
            AlertKind.PCT -> ctx.changePct?.let { v ->
                AlertEval(true, v, cmp(v, condition, t), tr("Tagesänderung {0}", sgn(v)) + goal(cmp(v, condition, t), n2(t) + " %"))
            } ?: no
            AlertKind.RSI -> ctx.rsi?.let { v ->
                AlertEval(true, v, cmp(v, condition, t), "RSI-${ctx.rsiPeriod} (1h) ${n1(v)}" + goal(cmp(v, condition, t), n1(t)))
            } ?: no
            AlertKind.SMA -> {
                val sma = ctx.sma
                val qp = ctx.quotePrice
                if (sma == null || sma <= 0 || qp == null) no else {
                    val dist = (qp / sma - 1) * 100
                    val met = if (condition.startsWith(">")) qp > sma else qp < sma
                    AlertEval(true, dist, met, tr("Kurs {0} vs. SMA{1} (1h) {2} ({3})", n2(qp), ctx.smaPeriod, n2(sma), sgn(dist)))
                }
            }
            AlertKind.TRAIL -> {
                val px = ctx.price
                if (px == null || px <= 0 || t <= 0) no else {
                    val pk = if (peak.isNaN() || peak <= 0 || px > peak) px else peak
                    val drop = (px / pk - 1) * 100
                    val stop = pk * (1 - t / 100)
                    AlertEval(true, drop, px <= stop, tr("Kurs {0} {1}, Hoch seit Start {2} ({3}), Stopp bei {4}", n2(px), currency, n2(pk), sgn(drop), n2(stop)), pk)
                }
            }
            AlertKind.EKPCT -> {
                val px = ctx.price
                val avg = ctx.avgCost
                if (px == null || avg == null || avg <= 0) no else {
                    val v = (px / avg - 1) * 100
                    AlertEval(true, v, cmp(v, condition, t), tr("Kurs {0} {1}, {2} zum Kaufkurs {3}", n2(px), currency, sgn(v), n2(avg)) + goal(cmp(v, condition, t), n1(t) + " %"))
                }
            }
            AlertKind.HIGH52 -> {
                val qp = ctx.quotePrice
                val h = ctx.high52
                if (qp == null || h == null || h <= 0) no else {
                    val v = (qp / h - 1) * 100
                    AlertEval(true, v, qp >= h * (1 - abs(t) / 100) - 1e-9, tr("Kurs {0}, 52W-Hoch {1} ({2})", n2(qp), n2(h), sgn(v)))
                }
            }
            AlertKind.LOW52 -> {
                val qp = ctx.quotePrice
                val l = ctx.low52
                if (qp == null || l == null || l <= 0) no else {
                    val v = (qp / l - 1) * 100
                    AlertEval(true, v, qp <= l * (1 + abs(t) / 100) + 1e-9, tr("Kurs {0}, 52W-Tief {1} ({2})", n2(qp), n2(l), sgn(v)))
                }
            }
            AlertKind.TARGET -> ctx.targetPct?.let { v ->
                AlertEval(true, v, v <= t + 1e-9, if (v <= 0) tr("Eigenes Ziel erreicht ({0})", sgn(v)) else tr("Bis zum eigenen Ziel {0} % (Alarm ab {1} %)", n1(v), n1(t)))
            } ?: no
            AlertKind.WEIGHT -> ctx.weightPct?.let { v ->
                AlertEval(true, v, cmp(v, condition, t), tr("Anteil am Depot {0} %", n1(v)) + goal(cmp(v, condition, t), n1(t) + " %"))
            } ?: no
            AlertKind.PFVAL -> ctx.pfValue?.let { v ->
                AlertEval(true, v, cmp(v, condition, t), tr("Depotwert {0} {1}", n2(v), currency) + goal(cmp(v, condition, t), n2(t)))
            } ?: no
            AlertKind.PFPCT -> ctx.pfDayPct?.let { v ->
                AlertEval(true, v, cmp(v, condition, t), tr("Depot heute {0}", sgn(v)) + goal(cmp(v, condition, t), n2(t) + " %"))
            } ?: no
            AlertKind.GAP -> ctx.gapPct?.let { v ->
                AlertEval(true, v, cmp(v, condition, t), tr("Eröffnungslücke {0}", sgn(v)) + goal(cmp(v, condition, t), n2(t) + " %"))
            } ?: no
            AlertKind.CROSS -> ctx.crossSpread?.let { sp ->
                val golden = condition.startsWith("Golden")
                val days = if (golden) ctx.crossGoldenDays else ctx.crossDeathDays
                val limit = maxOf(1.0, Math.round(t).toDouble()).toInt()
                val what = if (golden) "Golden Cross" else "Death Cross"
                val whenTxt = when {
                    days == null -> tr("keine Kreuzung in den letzten 20 Tagen")
                    days < 1 -> tr("Kreuzung heute")
                    else -> tr("Kreuzung vor {0} Tag(en)", days)
                }
                AlertEval(true, sp, days != null && days <= limit, tr("{0}: SMA50 {1} zur SMA200, {2} (Ziel: höchstens {3} Tage her)", what, sgn(sp), whenTxt, limit))
            } ?: no
            AlertKind.VOL -> {
                val rv = ctx.relVol
                if (rv == null || rv.isNaN() || t <= 0) no
                else AlertEval(true, rv, rv >= t, tr("Volumen {0}x so hoch wie üblich um diese Zeit", n1(rv)) + goal(rv >= t, n1(t) + "x"))
            }
            AlertKind.TREND -> {
                val v = ctx.price
                val a = alert
                if (v == null || a == null) no else {
                    val line = trendPriceAt(a.t1, a.p1, a.t2, a.p2, if (ctx.nowMs > 0) ctx.nowMs else System.currentTimeMillis())
                    if (line.isNaN() || line <= 0) no
                    else AlertEval(true, v, cmp(v, condition, line), tr("Kurs {0} {1} vs. Trendlinie {2} ({3})", n2(v), currency, n2(line), condition))
                }
            }
            AlertKind.PRICE -> ctx.price?.let { v ->
                AlertEval(true, v, cmp(v, condition, t), tr("Kurs {0} {1}", n2(v), currency) + goal(cmp(v, condition, t), n2(t)))
            } ?: no
        }
    }

    /** Both conditions of a combined alert must be met (Join-AlertEvaluations). */
    fun evaluate(a: Alert, ctx: AlertContext): AlertEval {
        val first = evaluate(a.condition, a.target, a.currency, a.peak, ctx, a)
        val c2 = a.condition2 ?: return first
        val second = evaluate(c2, a.target2, a.currency, 0.0, ctx)
        if (!(first.ok && second.ok)) return AlertEval(false, peak = first.peak)
        return AlertEval(true, first.value, first.met && second.met, tr("{0} und {1}", first.text, second.text), first.peak)
    }

    fun today(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().toString()

    fun isExpired(a: Alert, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        a.expiresAt.isNotEmpty() && today(nowMs, zone) > a.expiresAt

    fun isSnoozed(a: Alert, nowMs: Long): Boolean = a.snoozeUntil > nowMs

    fun status(a: Alert, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): AlertStatus = when {
        isExpired(a, nowMs, zone) -> AlertStatus.Expired
        isSnoozed(a, nowMs) -> AlertStatus.Paused
        a.triggered -> AlertStatus.Hit
        else -> AlertStatus.Active
    }

    /** Expiry choices like the desktop: label -> days (0 = none). */
    val EXPIRY_CHOICES = linkedMapOf(tr("unbegrenzt") to 0, tr("heute") to 1, tr("1 Woche") to 7, tr("1 Monat") to 31, tr("3 Monate") to 92)

    fun expiryDate(days: Int, today: LocalDate): String = when {
        days <= 0 -> ""
        days == 1 -> today.toString()
        days == 31 -> today.plusMonths(1).toString()
        days == 92 -> today.plusMonths(3).toString()
        else -> today.plusDays(days.toLong()).toString()
    }

    /** "1h", "4h", "Tomorrow" (next day 08:00), "Week" -> epoch ms (Get-SnoozeUntil). */
    fun snoozeUntil(kind: String, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val now = Instant.ofEpochMilli(nowMs).atZone(zone)
        return when (kind) {
            "1h" -> nowMs + 3_600_000
            "4h" -> nowMs + 4 * 3_600_000
            "Tomorrow" -> now.toLocalDate().plusDays(1).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
            "Week" -> now.toLocalDate().plusDays(7).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
            else -> 0
        }
    }

    /**
     * "Remind me again" for an alert that fired: armed again, but quiet until [kind] is over. A trailing
     * stop keeps its high, so it fires again while the price is still below the stop. Null when the
     * alert would be expired by then.
     */
    fun remind(a: Alert, kind: String, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Alert? {
        val until = snoozeUntil(kind, nowMs, zone)
        if (until <= nowMs || isExpired(a, until, zone)) return null
        return a.copy(triggered = false, snoozeUntil = until)
    }

    /** Short display of what an alert watches (Format-AlertBody). */
    fun describe(a: Alert): String {
        val t = a.target
        val first = when (a.kind) {
            AlertKind.PCT, AlertKind.PFPCT -> "${tr(a.condition)} ${n2(t)} %"
            AlertKind.RSI -> "${tr(a.condition)} ${Fmt.number(t, 0)}"
            AlertKind.SMA -> "${tr(a.condition)}20 (1h)"
            AlertKind.TRAIL -> if (a.peak > 0) tr("Trail {0} % (Stopp {1})", n1(t), n2(a.peak * (1 - t / 100))) else "Trail ${n1(t)} %"
            AlertKind.EKPCT -> "${tr(a.condition)} ${n1(t)} %"
            AlertKind.HIGH52 -> if (t > 0) tr("52W-Hoch −{0} %", n1(t)) else tr("52W-Hoch")
            AlertKind.LOW52 -> if (t > 0) tr("52W-Tief +{0} %", n1(t)) else tr("52W-Tief")
            AlertKind.VOL -> "Vol >= ${n1(t)}x"
            AlertKind.TREND -> tr("{0} Linie ({1} → {2})", tr(a.condition), n2(a.p1), n2(a.p2))
            AlertKind.GAP -> "${tr(a.condition)} ${n2(t)} %"
            AlertKind.CROSS -> tr("{0} (≤ {1} T)", tr(a.condition), Fmt.number(maxOf(1.0, t), 0))
            AlertKind.TARGET -> if (t <= 0) tr("Eigenes Ziel erreicht") else tr("Eigenes Ziel in ≤ {0} %", n1(t))
            AlertKind.WEIGHT -> "${tr(a.condition)} ${n1(t)} %"
            AlertKind.PFVAL -> "${tr(a.condition)} ${Fmt.number(t, 0)} ${a.currency}"
            else -> "${tr(a.condition)} ${n2(t)} ${a.currency}"
        }
        val c2 = a.condition2 ?: return first
        return tr("{0} UND ", first) + describe(a.copy(condition = c2, target = a.target2, condition2 = null, peak = 0.0))
    }

    /**
     * One pass of Evaluate-GlobalAlerts: returns the updated alert list and the hits.
     * A hit alert re-arms after [Alert.rearmMin] once its condition is no longer met
     * (a trailing stop starts over). [ctxFor] returns null when there is no live data.
     */
    fun check(alerts: List<Alert>, nowMs: Long, ctxFor: (Alert) -> AlertContext?): Pair<List<Alert>, List<AlertHit>> {
        val hits = ArrayList<AlertHit>()
        val out = alerts.map { a0 ->
            var a = a0
            if (isExpired(a, nowMs) || isSnoozed(a, nowMs)) return@map a
            val ctx = ctxFor(a) ?: return@map a
            val st = evaluate(a, ctx)
            if (!st.ok) return@map a
            val trail = a.kind == AlertKind.TRAIL
            if (a.triggered) {
                if (a.rearmMin > 0 && (trail || !st.met) && nowMs - a.triggeredAt >= a.rearmMin * 60_000L) {
                    a = a.copy(triggered = false, peak = if (trail) 0.0 else a.peak)
                }
                return@map a
            }
            if (trail && !st.peak.isNaN() && abs(st.peak - a.peak) > 1e-9) a = a.copy(peak = st.peak)
            if (st.met) {
                a = a.copy(triggered = true, triggeredAt = nowMs)
                val pf = a.kind.portfolio
                val title = if (pf) tr("Alarm: Depot") else tr("Alarm: {0}", a.ticker)
                // the title already names the symbol
                val text = st.text + (if (a.note.isNotBlank()) "\n${a.note}" else "")
                hits.add(AlertHit(a, title, text))
            }
            a
        }
        return out to hits
    }

    const val PORTFOLIO_TICKER = "DEPOT"
}
