package com.terminalwidget.app.data

import android.content.Context
import com.terminalwidget.core.Bookings
import com.terminalwidget.core.History
import com.terminalwidget.core.SavingsPlans
import com.terminalwidget.core.Transaction
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Books the due months of every active savings plan at the close of the due day (desktop
 * Invoke-SavingsPlans): price from the daily history, converted into the plan currency, the
 * position updated like a booked buy. Missed months are caught up (at most 24).
 */
object SavingsData {
    /** Returns the number of buys booked. */
    suspend fun run(context: Context): Int {
        val store = Store(context)
        val today = LocalDate.now()
        var plans = store.savingsPlans
        val due = plans.filter { it.active && it.amount > 0 }.associate { it.id to SavingsPlans.dueDates(it, today) }.filterValues { it.isNotEmpty() }
        store.plansChecked = today.toString()
        if (due.isEmpty()) return 0
        var tx = store.transactions
        var positions = store.positions
        val fx = store.fx
        var booked = 0
        for (p in plans.filter { it.id in due }) {
            val dates = due.getValue(p.id)
            val p1 = dates.first().minusDays(10).atStartOfDay(ZoneOffset.UTC).toEpochSecond()
            val p2 = System.currentTimeMillis() / 1000 + 86_400
            val h = runCatching { History.parseDaily(YahooClient.get(History.dailyUrl(p.ticker, p1, p2))) }.getOrNull() ?: continue
            val broker = tx.lastOrNull { it.ticker == p.ticker && it.broker.isNotBlank() }?.broker ?: ""
            var last = p.lastBooked
            for (d in dates) {
                val (_, close) = SavingsPlans.closeOnOrBefore(h.dates, h.closes, d.toString()) ?: continue
                val px = if (h.currency == p.currency) close else fx.convert(close, h.currency, p.currency) ?: continue
                val t = SavingsPlans.booking(p, d, px, java.util.UUID.randomUUID().toString().replace("-", ""), broker) ?: continue
                val withR = Bookings.withRealized(tx, t)
                tx = tx + withR
                positions = Bookings.applyToPositions(positions, withR, fx)
                last = d.toString()
                booked++
            }
            plans = plans.map { if (it.id == p.id) it.copy(lastBooked = last) else it }
        }
        if (booked > 0) {
            store.transactions = tx.sortedWith(compareBy({ it.date }, { it.id }))
            store.positions = positions
            store.savingsPlans = plans
            Notifier.info(context, "Sparplan", "$booked Kauf/Käufe gebucht – siehe Depot > Buchungen")
        }
        return booked
    }
}
