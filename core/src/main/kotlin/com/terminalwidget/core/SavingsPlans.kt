package com.terminalwidget.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import java.time.LocalDate
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * A monthly savings plan, same fields as the desktop savingsplans.json: on [day] (1-28) of every
 * month a buy for [amount] (minus [fee]) is booked at that day's close. [increase] = % more per full
 * year since [start]; [pause] = months without a buy ("7, 8" or "Jul, Aug"), not caught up later.
 */
data class SavingsPlan(
    val id: String,
    val ticker: String,
    val amount: Double,
    val currency: String = "EUR",
    val fee: Double = 0.0,
    val day: Int = 1,
    val start: String,
    val lastBooked: String = "",
    val active: Boolean = true,
    val increase: Double = 0.0,
    val pause: String = "",
)

object SavingsPlans {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val MONTHS = mapOf("jan" to 1, "feb" to 2, "mar" to 3, "mrz" to 3, "mär" to 3, "apr" to 4, "mai" to 5, "may" to 5, "jun" to 6, "jul" to 7,
        "aug" to 8, "sep" to 9, "okt" to 10, "oct" to 10, "nov" to 11, "dez" to 12, "dec" to 12)
    private val NAMES = listOf("", "Jan", "Feb", tr("Mär"), "Apr", tr("Mai"), "Jun", "Jul", "Aug", "Sep", tr("Okt"), "Nov", tr("Dez"))

    /** "7, 8" / "Jul Aug" / "juli,dez" -> [7, 8] / [7, 12] (ConvertTo-PauseMonths). */
    fun pauseMonths(text: String): List<Int> {
        val out = sortedSetOf<Int>()
        for (part in text.split(Regex("[\\s,;/]+"))) {
            val t = part.trim().trim('.').lowercase()
            if (t.isEmpty()) continue
            val n = t.toIntOrNull()
            if (n != null) { if (n in 1..12) out += n }
            else if (t.length >= 3) MONTHS[t.take(3)]?.let { out += it }
        }
        return out.toList()
    }

    fun formatPause(months: List<Int>): String = months.filter { it in 1..12 }.distinct().sorted().joinToString(", ") { NAMES[it] }

    /** Amount of one booking date: + [SavingsPlan.increase] % for every full year since the start (Get-SavingsPlanAmount). */
    fun amountOn(p: SavingsPlan, date: LocalDate): Double {
        if (p.increase == 0.0) return p.amount
        val st = runCatching { LocalDate.parse(p.start) }.getOrNull() ?: return p.amount
        var years = date.year - st.year
        if (date.monthValue < st.monthValue || (date.monthValue == st.monthValue && date.dayOfMonth < st.dayOfMonth)) years--
        if (years <= 0) return p.amount
        return (p.amount * (1 + p.increase / 100).pow(years) * 100).roundToLong() / 100.0
    }

    /** Booking dates after the last booking (or from the start) up to [today], at most 24 (Get-DueSavingsDates). */
    fun dueDates(p: SavingsPlan, today: LocalDate): List<LocalDate> {
        val start = runCatching { LocalDate.parse(p.start) }.getOrNull() ?: return emptyList()
        val after = p.lastBooked.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: start.minusDays(1)
        val day = p.day.coerceIn(1, 28)
        val pause = pauseMonths(p.pause)
        val out = ArrayList<LocalDate>()
        var m = start.withDayOfMonth(1)
        while (!m.isAfter(today) && out.size < 24) {
            val d = m.withDayOfMonth(day)
            if (!d.isBefore(start) && d.isAfter(after) && !d.isAfter(today) && d.monthValue !in pause) out += d
            m = m.plusMonths(1)
        }
        return out
    }

    /** Next booking date from [today] on (inclusive), or null when inactive. */
    fun nextDate(p: SavingsPlan, today: LocalDate): LocalDate? {
        if (!p.active || p.amount <= 0) return null
        val start = runCatching { LocalDate.parse(p.start) }.getOrNull() ?: return null
        val pause = pauseMonths(p.pause)
        var m = maxOf(today, start).withDayOfMonth(1)
        repeat(24) {
            val d = m.withDayOfMonth(p.day.coerceIn(1, 28))
            if (!d.isBefore(today) && !d.isBefore(start) && d.monthValue !in pause) return d
            m = m.plusMonths(1)
        }
        return null
    }

    /** Stable identifier for one plan occurrence, including across retries. */
    fun bookingId(planId: String, date: LocalDate): String =
        "plan-" + java.util.UUID.nameUUIDFromBytes("$planId:$date".toByteArray(Charsets.UTF_8)).toString()

    /** The buy for one due date: shares = (amount - fee) / price; price already in the plan currency. */
    fun booking(p: SavingsPlan, date: LocalDate, price: Double, id: String, broker: String = ""): Transaction? {
        if (!price.isFinite() || price <= 0) return null
        val amt = amountOn(p, date)
        val sh = (amt - p.fee) / price
        if (!sh.isFinite() || sh <= 0 || !p.fee.isFinite() || p.fee < 0) return null
        return Transaction(id, date.toString(), p.ticker, Transaction.BUY, sh, price, p.fee, p.currency,
            note = tr("Sparplan ") + Fmt.number(amt, 2) + " " + p.currency, broker = broker)
    }

    /** Result of one booking round over all plans ([run]). */
    data class RunResult(
        val transactions: List<Transaction>,
        val positions: List<Position>,
        val plans: List<SavingsPlan>,
        val booked: Int,
        /** plan id -> why a due month is not booked yet (shown under the plan) */
        val waiting: Map<String, String>,
        /** a plan's price history could not be loaded: try again on the next refresh */
        val retry: Boolean,
    )

    /** The plans with due dates up to [today] (what [run] needs a price history for). */
    fun due(plans: List<SavingsPlan>, today: LocalDate): Map<String, List<LocalDate>> =
        plans.filter { it.active && it.amount > 0 }.associate { it.id to dueDates(it, today) }.filterValues { it.isNotEmpty() }

    /**
     * Books the due months of every active plan at the close of the due day (Invoke-SavingsPlans), pure:
     * [histories] = daily closes per plan id (null = not loaded). An occurrence that is already booked
     * (same [bookingId]) only moves the cursor, so a retry or a restored stale cursor never books twice.
     * The current day, a missing close, another quote currency or a foreign / short holding stop that plan
     * until the next round, with the reason in [RunResult.waiting].
     */
    fun run(
        plans: List<SavingsPlan>,
        transactions: List<Transaction>,
        positions: List<Position>,
        fx: FxRates,
        today: LocalDate,
        histories: Map<String, DailyHistory?>,
    ): RunResult {
        val due = due(plans, today)
        var tx = transactions
        var pos = positions
        var out = plans
        var booked = 0
        var retry = false
        val waiting = LinkedHashMap<String, String>()
        for (p in plans.filter { it.id in due }) {
            val h = histories[p.id]
            if (h == null) { retry = true; waiting[p.id] = tr("Kursdaten nicht geladen – neuer Versuch bei der nächsten Aktualisierung"); continue }
            val broker = tx.lastOrNull { it.ticker == p.ticker && it.broker.isNotBlank() }?.broker ?: ""
            var last = p.lastBooked
            for (d in due.getValue(p.id)) {
                val id = bookingId(p.id, d)
                if (tx.any { it.id == id }) { last = d.toString(); continue }
                // the close of the current day is not final yet: booked on the next day
                if (!d.isBefore(today)) break
                val reason = blockReason(p, h, pos)
                if (reason != null) { waiting[p.id] = reason; break }
                val close = closeOnOrBefore(h.dates, h.closes, d.toString())?.second
                if (close == null) { waiting[p.id] = tr("Kein Schlusskurs für {0}", d.format(I18n.dates("dd.MM.yyyy"))); break }
                val t = booking(p, d, close, id, broker)
                if (t == null) { waiting[p.id] = tr("Betrag abzüglich Gebühr ist nicht positiv"); break }
                val withR = Bookings.withRealized(tx, t)
                tx = tx + withR
                pos = Bookings.applyToPositions(pos, withR, fx)
                last = d.toString()
                booked++
            }
            if (last != p.lastBooked) out = out.map { if (it.id == p.id) it.copy(lastBooked = last) else it }
        }
        return RunResult(tx, pos, out, booked, waiting, retry)
    }

    /**
     * Why a plan cannot book safely: until historical FX is available, a quote in another currency is
     * deferred instead of booked at today's rate; a buy must not reprice a foreign holding or cover a short.
     */
    private fun blockReason(p: SavingsPlan, h: DailyHistory, positions: List<Position>): String? {
        if (h.currency != p.currency) return tr("Kurs in {0}, Sparplan in {1} – bitte Planwährung anpassen", h.currency, p.currency)
        val held = positions.firstOrNull { it.ticker == p.ticker } ?: return null
        if (held.shares < 0) return tr("Leerverkauf-Position im Depot – Kauf wird nicht gebucht")
        if (held.currency != p.currency) return tr("Position wird in {0} geführt, Sparplan in {1}", held.currency, p.currency)
        return null
    }

    fun encodeWaiting(m: Map<String, String>): String = buildJsonObject { m.forEach { (k, v) -> put(k, v) } }.toString()

    fun decodeWaiting(text: String?): Map<String, String> =
        (text?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() } as? JsonObject)
            ?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.takeIf { it.isString }?.let { k to it.content } }?.toMap() ?: emptyMap()

    /** What the active plans buy per month now, per currency (Get-ActivePlanAmounts). */
    fun monthly(plans: List<SavingsPlan>, today: LocalDate): Map<String, Double> =
        plans.filter { it.active }.groupBy { it.currency }.mapValues { (_, l) -> l.sumOf { amountOn(it, today) } }

    /** Last close on or before [date] (weekend / holiday -> the trading day before), with its date. */
    fun closeOnOrBefore(dates: List<String>, closes: List<Double>, date: String): Pair<String, Double>? {
        var best = -1
        for (i in 0 until minOf(dates.size, closes.size)) if (dates[i] <= date && closes[i] > 0) best = i
        return if (best < 0) null else dates[best] to closes[best]
    }

    fun encode(list: List<SavingsPlan>): String = buildJsonArray {
        list.forEach { p ->
            add(buildJsonObject {
                put("Id", p.id); put("Ticker", p.ticker); put("Amount", p.amount); put("Fee", p.fee); put("Currency", p.currency)
                put("Day", p.day); put("Start", p.start); put("LastBooked", p.lastBooked); put("Active", p.active)
                put("Increase", p.increase); put("Pause", p.pause)
            })
        }
    }.toString()

    /** Desktop savingsplans.json (an array; a single object is accepted too). */
    fun decode(text: String?): List<SavingsPlan>? {
        val el = text?.let { runCatching { json.parseToJsonElement(it.removePrefix("﻿").trim()) }.getOrNull() } ?: return null
        val arr = when (el) { is JsonArray -> el; is JsonObject -> if ("Ticker" in el && "Amount" in el) JsonArray(listOf(el)) else return null; else -> return null }
        return arr.mapIndexedNotNull { i, e ->
            val o = e as? JsonObject ?: return@mapIndexedNotNull null
            fun s(k: String) = (o[k] as? JsonPrimitive)?.content ?: ""
            fun d(k: String) = (o[k] as? JsonPrimitive)?.let { it.doubleOrNull ?: Fmt.parseDecimal(it.content) } ?: 0.0
            val t = Yahoo.cleanSymbol(s("Ticker")).takeIf { it.isNotEmpty() } ?: return@mapIndexedNotNull null
            if ("Amount" !in o) return@mapIndexedNotNull null
            SavingsPlan(
                id = s("Id").ifBlank { "plan-$i-$t" }, ticker = t, amount = d("Amount"),
                currency = s("Currency").uppercase().takeIf { it.length == 3 } ?: "EUR", fee = d("Fee"),
                day = d("Day").toInt().coerceIn(1, 28), start = s("Start").take(10).ifEmpty { LocalDate.now().toString() },
                lastBooked = s("LastBooked").take(10), active = s("Active").toBooleanStrictOrNull() ?: true,
                increase = d("Increase").coerceIn(-50.0, 100.0), pause = s("Pause"),
            )
        }
    }
}
