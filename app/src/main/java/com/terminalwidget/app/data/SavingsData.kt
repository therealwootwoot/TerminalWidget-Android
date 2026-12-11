package com.terminalwidget.app.data

import android.content.Context
import com.terminalwidget.core.Bookings
import com.terminalwidget.core.History
import com.terminalwidget.core.SavingsPlans
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Books the due months of every active savings plan at the close of the due day (desktop
 * Invoke-SavingsPlans): daily history in the plan currency, the
 * position updated like a booked buy. Missed months are caught up (at most 24).
 */
object SavingsData {
    /** Returns the number of buys booked. */
    suspend fun run(context: Context): Int = runAt(context, LocalDate.now()) { url ->
        History.parseDaily(YahooClient.get(url))
    }

    internal suspend fun runAt(
        context: Context, today: LocalDate, history: suspend (String) -> com.terminalwidget.core.DailyHistory?,
    ): Int {
        val store = Store(context)
        var plans = store.savingsPlans
        val due = plans.filter { it.active && it.amount > 0 }.associate { it.id to SavingsPlans.dueDates(it, today) }.filterValues { it.isNotEmpty() }
        if (due.isEmpty()) { store.plansChecked = today.toString(); return 0 }
        val originalPlans = plans
        val originalTx = store.transactions
        val originalPositions = store.positions
        var tx = originalTx
        var positions = originalPositions
        val fx = store.fx
        var booked = 0
        for (p in plans.filter { it.id in due }) {
            val dates = due.getValue(p.id)
            val p1 = dates.first().minusDays(10).atStartOfDay(ZoneOffset.UTC).toEpochSecond()
            val p2 = System.currentTimeMillis() / 1000 + 86_400
            val h = try { history(History.dailyUrl(p.ticker, p1, p2)) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null } ?: continue
            val broker = tx.lastOrNull { it.ticker == p.ticker && it.broker.isNotBlank() }?.broker ?: ""
            var last = p.lastBooked
            for (d in dates) {
                val id = SavingsPlans.bookingId(p.id, d)
                if (tx.any { it.id == id }) { last = d.toString(); continue }
                // Do not book an unfinished current-day close or skip failed earlier occurrences.
                if (!d.isBefore(today)) break
                val (_, close) = SavingsPlans.closeOnOrBefore(h.dates, h.closes, d.toString()) ?: break
                // Until historical FX is available, defer cross-currency bookings rather than
                // silently recording a historical purchase at today's exchange rate.
                if (h.currency != p.currency) break
                // A buy must not reprice a foreign holding or replace an existing short.
                if (positions.any { it.ticker == p.ticker && (it.currency != p.currency || it.shares < 0) }) break
                val t = SavingsPlans.booking(p, d, close, id, broker) ?: break
                val withR = Bookings.withRealized(tx, t)
                tx = tx + withR
                positions = Bookings.applyToPositions(positions, withR, fx)
                last = d.toString()
                booked++
            }
            plans = plans.map { if (it.id == p.id) it.copy(lastBooked = last) else it }
        }
        if (booked > 0 || plans != originalPlans) {
            // Avoid overwriting changes made while history requests were in flight.
            if (store.transactions != originalTx || store.positions != originalPositions || store.savingsPlans != originalPlans) return 0
            check(store.savePortfolioSnapshot(tx.sortedWith(compareBy({ it.date }, { it.id })), positions, plans)) {
                "Savings booking persistence failed"
            }
            if (booked > 0) Notifier.info(context, "Sparplan", "$booked Kauf/Käufe gebucht – siehe Depot > Buchungen")
        }
        if (plans.none { it.active && it.amount > 0 && SavingsPlans.dueDates(it, today).isNotEmpty() }) {
            store.plansChecked = today.toString()
        }
        return booked
    }
}
