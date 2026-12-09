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
) {
    val kind: AlertKind get() = AlertKind.of(condition)
}

enum class AlertKind(val portfolio: Boolean = false) {
    PRICE, PCT, RSI, SMA, TRAIL, EKPCT, HIGH52, LOW52, VOL, TREND, GAP, CROSS, PFVAL(true), PFPCT(true);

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
)

data class AlertEval(val ok: Boolean, val value: Double = Double.NaN, val met: Boolean = false, val text: String = "", val peak: Double = Double.NaN)

data class AlertHit(val alert: Alert, val title: String, val text: String)

enum class AlertStatus(val label: String) { Active("aktiv"), Hit("ausgelöst"), Paused("pausiert"), Expired("abgelaufen") }

object Alerts {
    /** Conditions the Android app can evaluate (volume and trend lines need desktop-only data). */
    val CONDITIONS = listOf(
        ">=", "<=", "Tag% >=", "Tag% <=", "RSI >=", "RSI <=", "> SMA", "< SMA",
        "Trailing %", "EK% >=", "EK% <=", "52W Hoch", "52W Tief",
        "Gap% >=", "Gap% <=", "Golden Cross", "Death Cross",
        "Depot >=", "Depot <=", "Depot Tag% >=", "Depot Tag% <=",
    )

    fun targetHint(condition: String): String = when (AlertKind.of(condition)) {
        AlertKind.PCT -> "Tagesänderung in %, z. B. 5 oder -3"
        AlertKind.RSI -> "RSI-Wert 0-100, z. B. 70"
        AlertKind.SMA -> "keine Zahl nötig"
        AlertKind.TRAIL -> "Rückgang vom Höchstkurs in %, z. B. 8"
        AlertKind.EKPCT -> "Gewinn/Verlust zum Einstand in %, z. B. 20 oder -10"
        AlertKind.HIGH52 -> "Abstand zum 52W-Hoch in %, 0 = neues Hoch"
        AlertKind.LOW52 -> "Abstand zum 52W-Tief in %, 0 = neues Tief"
        AlertKind.VOL -> "Vielfaches des normalen Volumens, z. B. 2"
        AlertKind.PFVAL -> "Depotwert in der Alarmwährung"
        AlertKind.PFPCT -> "Tagesänderung des Depots in %"
        AlertKind.GAP -> "Eröffnungslücke zum Vortagesschluss in %, z. B. 3 oder -3"
        AlertKind.CROSS -> "Wie viele Tage die Kreuzung höchstens zurückliegen darf (1-20), z. B. 5"
        else -> "Kurs in der gewählten Währung"
    }

    /** "" when two conditions can be combined, else the reason (Test-AlertCombination). */
    fun combinationError(first: String, second: String): String {
        val a = AlertKind.of(first)
        val b = AlertKind.of(second)
        return when {
            a == AlertKind.TREND || b == AlertKind.TREND -> "Trendlinien-Alarme lassen sich nicht kombinieren."
            b == AlertKind.TRAIL -> "Trailing % geht nur als erste Bedingung."
            a.portfolio != b.portfolio -> "Depot-Bedingungen lassen sich nur mit Depot-Bedingungen kombinieren."
            first == second -> "Zwei gleiche Bedingungen ergeben keinen Sinn."
            else -> ""
        }
    }

    private fun n2(v: Double) = Fmt.number(v, 2)
    private fun n1(v: Double) = Fmt.number(v, 1)
    private fun sgn(v: Double) = (if (v >= 0) "+" else "−") + Fmt.number(abs(v), 2) + " %"

    private fun cmp(v: Double, op: String, t: Double) = (op.contains(">=") && v >= t) || (op.contains("<=") && v <= t)

    /** Get-AlertEvaluation for one condition. */
    fun evaluate(condition: String, target: Double, currency: String, peak: Double, ctx: AlertContext): AlertEval {
        val t = target
        val no = AlertEval(false)
        return when (AlertKind.of(condition)) {
            AlertKind.PCT -> ctx.changePct?.let { v ->
                AlertEval(true, v, cmp(v, condition, t), "Tagesänderung ${sgn(v)} (Ziel ${condition.substring(4).trim()} ${n2(t)} %)")
            } ?: no
            AlertKind.RSI -> ctx.rsi?.let { v ->
                AlertEval(true, v, cmp(v, condition, t), "RSI-${ctx.rsiPeriod} (1h) ${n1(v)} (Ziel ${condition.substring(3).trim()} ${n1(t)})")
            } ?: no
            AlertKind.SMA -> {
                val sma = ctx.sma
                val qp = ctx.quotePrice
                if (sma == null || sma <= 0 || qp == null) no else {
                    val dist = (qp / sma - 1) * 100
                    val met = if (condition.startsWith(">")) qp > sma else qp < sma
                    AlertEval(true, dist, met, "Kurs ${n2(qp)} vs. SMA${ctx.smaPeriod} (1h) ${n2(sma)} (${sgn(dist)})")
                }
            }
            AlertKind.TRAIL -> {
                val px = ctx.price
                if (px == null || px <= 0 || t <= 0) no else {
                    val pk = if (peak.isNaN() || peak <= 0 || px > peak) px else peak
                    val drop = (px / pk - 1) * 100
                    val stop = pk * (1 - t / 100)
                    AlertEval(true, drop, px <= stop, "Kurs ${n2(px)} $currency, Hoch seit Start ${n2(pk)} (${sgn(drop)}), Stopp bei ${n2(stop)}", pk)
                }
            }
            AlertKind.EKPCT -> {
                val px = ctx.price
                val avg = ctx.avgCost
                if (px == null || avg == null || avg <= 0) no else {
                    val v = (px / avg - 1) * 100
                    AlertEval(true, v, cmp(v, condition, t), "Kurs ${n2(px)} $currency = ${sgn(v)} zum EK ${n2(avg)} (Ziel ${condition.substring(3).trim()} ${n1(t)} %)")
                }
            }
            AlertKind.HIGH52 -> {
                val qp = ctx.quotePrice
                val h = ctx.high52
                if (qp == null || h == null || h <= 0) no else {
                    val v = (qp / h - 1) * 100
                    AlertEval(true, v, qp >= h * (1 - abs(t) / 100) - 1e-9, "Kurs ${n2(qp)}, 52W-Hoch ${n2(h)} (${sgn(v)})")
                }
            }
            AlertKind.LOW52 -> {
                val qp = ctx.quotePrice
                val l = ctx.low52
                if (qp == null || l == null || l <= 0) no else {
                    val v = (qp / l - 1) * 100
                    AlertEval(true, v, qp <= l * (1 + abs(t) / 100) + 1e-9, "Kurs ${n2(qp)}, 52W-Tief ${n2(l)} (${sgn(v)})")
                }
            }
            AlertKind.PFVAL -> ctx.pfValue?.let { v ->
                AlertEval(true, v, cmp(v, condition, t), "Depotwert ${n2(v)} $currency (Ziel ${condition.substring(5).trim()} ${n2(t)})")
            } ?: no
            AlertKind.PFPCT -> ctx.pfDayPct?.let { v ->
                AlertEval(true, v, cmp(v, condition, t), "Depot heute ${sgn(v)} (Ziel ${condition.substring(10).trim()} ${n2(t)} %)")
            } ?: no
            AlertKind.GAP -> ctx.gapPct?.let { v ->
                AlertEval(true, v, cmp(v, condition, t), "Eröffnungslücke ${sgn(v)} (Ziel ${condition.substring(4).trim()} ${n2(t)} %)")
            } ?: no
            AlertKind.CROSS -> ctx.crossSpread?.let { sp ->
                val golden = condition.startsWith("Golden")
                val days = if (golden) ctx.crossGoldenDays else ctx.crossDeathDays
                val limit = maxOf(1.0, Math.round(t).toDouble()).toInt()
                val what = if (golden) "Golden Cross" else "Death Cross"
                val whenTxt = when {
                    days == null -> "keine Kreuzung in den letzten 20 Tagen"
                    days < 1 -> "Kreuzung heute"
                    else -> "Kreuzung vor $days Tag(en)"
                }
                AlertEval(true, sp, days != null && days <= limit, "$what: SMA50 ${sgn(sp)} zur SMA200, $whenTxt (Ziel: höchstens $limit Tage her)")
            } ?: no
            AlertKind.VOL, AlertKind.TREND -> no
            AlertKind.PRICE -> ctx.price?.let { v ->
                AlertEval(true, v, cmp(v, condition, t), "Kurs ${n2(v)} $currency (Ziel $condition ${n2(t)})")
            } ?: no
        }
    }

    /** Both conditions of a combined alert must be met (Join-AlertEvaluations). */
    fun evaluate(a: Alert, ctx: AlertContext): AlertEval {
        val first = evaluate(a.condition, a.target, a.currency, a.peak, ctx)
        val c2 = a.condition2 ?: return first
        val second = evaluate(c2, a.target2, a.currency, 0.0, ctx)
        if (!(first.ok && second.ok)) return AlertEval(false, peak = first.peak)
        return AlertEval(true, first.value, first.met && second.met, "${first.text}  UND  ${second.text}", first.peak)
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
    val EXPIRY_CHOICES = linkedMapOf("unbegrenzt" to 0, "heute" to 1, "1 Woche" to 7, "1 Monat" to 31, "3 Monate" to 92)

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

    /** Short display of what an alert watches (Format-AlertBody). */
    fun describe(a: Alert): String {
        val t = a.target
        val first = when (a.kind) {
            AlertKind.PCT, AlertKind.PFPCT -> "${a.condition} ${n2(t)} %"
            AlertKind.RSI -> "${a.condition} ${Fmt.number(t, 0)}"
            AlertKind.SMA -> "${a.condition}20 (1h)"
            AlertKind.TRAIL -> if (a.peak > 0) "Trail ${n1(t)} % (Stopp ${n2(a.peak * (1 - t / 100))})" else "Trail ${n1(t)} %"
            AlertKind.EKPCT -> "${a.condition} ${n1(t)} %"
            AlertKind.HIGH52 -> if (t > 0) "52W-Hoch −${n1(t)} %" else "52W-Hoch"
            AlertKind.LOW52 -> if (t > 0) "52W-Tief +${n1(t)} %" else "52W-Tief"
            AlertKind.VOL -> "Vol >= ${n1(t)}x"
            AlertKind.GAP -> "${a.condition} ${n2(t)} %"
            AlertKind.CROSS -> "${a.condition} (≤ ${Fmt.number(maxOf(1.0, t), 0)} T)"
            AlertKind.PFVAL -> "${a.condition} ${Fmt.number(t, 0)} ${a.currency}"
            else -> "${a.condition} ${n2(t)} ${a.currency}"
        }
        val c2 = a.condition2 ?: return first
        return "$first UND " + describe(a.copy(condition = c2, target = a.target2, condition2 = null, peak = 0.0))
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
                val title = if (pf) "Alarm: Depot" else "Alarm: ${a.ticker}"
                val text = (if (pf) st.text else "${a.ticker}: ${st.text}") + (if (a.note.isNotBlank()) "\n${a.note}" else "")
                hits.add(AlertHit(a, title, text))
            }
            a
        }
        return out to hits
    }

    const val PORTFOLIO_TICKER = "DEPOT"
}
