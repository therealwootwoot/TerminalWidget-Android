package com.terminalwidget.app.data

import android.content.Context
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
        val originalPlans = store.savingsPlans
        val due = SavingsPlans.due(originalPlans, today)
        if (due.isEmpty()) { store.plansChecked = today.toString(); store.plansWaiting = emptyMap(); return 0 }
        val originalTx = store.transactions
        val originalPositions = store.positions
        val p2 = System.currentTimeMillis() / 1000 + 86_400
        val histories = originalPlans.filter { it.id in due }.associate { p ->
            val p1 = due.getValue(p.id).first().minusDays(10).atStartOfDay(ZoneOffset.UTC).toEpochSecond()
            p.id to try { history(History.dailyUrl(p.ticker, p1, p2)) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
        }
        val r = SavingsPlans.run(originalPlans, originalTx, originalPositions, store.fx, today, histories)
        if (r.booked > 0 || r.plans != originalPlans) {
            // Avoid overwriting changes made while history requests were in flight.
            if (store.transactions != originalTx || store.positions != originalPositions || store.savingsPlans != originalPlans) return 0
            check(store.savePortfolioSnapshot(r.transactions.sortedWith(compareBy({ it.date }, { it.id })), r.positions, r.plans)) {
                "Savings booking persistence failed"
            }
            if (r.booked > 0) Notifier.info(context, "Sparplan", if (r.booked == 1) "1 Kauf gebucht – siehe Depot > Buchungen" else "${r.booked} Käufe gebucht – siehe Depot > Buchungen")
        }
        store.plansWaiting = r.waiting
        // Once a day is enough when every plan is booked or waits for a reason a retry cannot fix
        // (today's close comes tomorrow); a failed download is retried on the next refresh.
        if (!r.retry) store.plansChecked = today.toString()
        return r.booked
    }
}
