package com.terminalwidget.core

/** A cash ledger row: deposit, withdrawal, interest, fee, opening balance or correction (desktop cash.json). */
data class CashEntry(val id: String, val date: String, val kind: String, val amount: Double, val currency: String, val note: String = "")

/** One movement of the cash balance: a ledger row or (with [CashAccount.fromTrades]) a booking. */
data class CashMovement(val date: String, val kind: String, val ticker: String, val amount: Double, val currency: String, val fromTrade: Boolean, val id: String)

data class CashBalance(val balance: Double, val currency: String, val missing: List<String>, val movements: List<CashMovement>)

/**
 * Cash account of the depot (desktop v5.0/v15.4). Off by default. The ledger holds deposits,
 * withdrawals, interest, fees, the opening balance and corrections; with [fromTrades] buys,
 * sells and dividends booked after switching it on move the balance too.
 */
data class CashAccount(
    val enabled: Boolean = false,
    val currency: String = "EUR",
    val baselineIds: List<String> = emptyList(),
    val entries: List<CashEntry> = emptyList(),
    val fromTrades: Boolean = false,
) {
    companion object {
        const val DEPOSIT = "Einzahlung"
        const val WITHDRAWAL = "Auszahlung"
        const val INTEREST = "Zinsen"
        const val FEE = "Gebühr"
        const val START = "Start"
        const val CORRECTION = "Korrektur"

        /** Kinds a person can add by hand, with the sign their amount gets. */
        val MANUAL = listOf(DEPOSIT to 1, WITHDRAWAL to -1, INTEREST to 1, FEE to -1)

        /** Get-CashMovements: buy = -(shares x price + fee), sell = +(shares x price - fee), dividend = +(amount - tax). Oldest first, ledger before trades on a day. */
        fun movements(transactions: List<Transaction>, entries: List<CashEntry>, excludeIds: Collection<String> = emptySet()): List<CashMovement> {
            val skip = excludeIds.toHashSet()
            val out = ArrayList<CashMovement>()
            for (t in transactions) {
                if (t.id in skip) continue
                val amt = when (t.type) {
                    Transaction.BUY -> -(t.shares * t.price + t.fee)
                    Transaction.SELL -> t.shares * t.price - t.fee
                    Transaction.DIVIDEND -> t.price - t.fee
                    else -> continue
                }
                out.add(CashMovement(t.date, t.type, t.ticker.uppercase(), amt, t.currency.uppercase(), true, t.id))
            }
            entries.forEach { out.add(CashMovement(it.date, it.kind, "", it.amount, it.currency.uppercase(), false, it.id)) }
            return out.sortedWith(compareBy({ it.date }, { it.fromTrade }))
        }

        /** Get-CashBalance: sum in [currency]; currencies without a rate are left out and listed in missing. */
        fun balance(movements: List<CashMovement>, currency: String, rate: (String) -> Double?): Pair<Double, List<String>> {
            val cc = currency.uppercase()
            var sum = 0.0
            val missing = ArrayList<String>()
            for (m in movements) {
                if (m.currency.isEmpty() || m.currency == cc) { sum += m.amount; continue }
                val f = rate(m.currency)
                if (f == null || f.isNaN() || f <= 0) { if (m.currency !in missing) missing.add(m.currency); continue }
                sum += m.amount * f
            }
            return sum to missing
        }
    }

    /** Balance in the account currency; null while the account is off. [fx] converts other currencies at today's rate. */
    fun info(transactions: List<Transaction>, fx: FxRates): CashBalance? {
        if (!enabled) return null
        val mv = movements(if (fromTrades) transactions else emptyList(), entries, baselineIds)
        val (b, missing) = balance(mv, currency) { c -> fx.convert(1.0, c, currency) }
        return CashBalance(b, currency, missing, mv)
    }

    /** Switches the account on; bookings that exist now never move the balance (BaselineIds). */
    fun switchOn(transactions: List<Transaction>, startBalance: Double, date: String, newId: () -> String): CashAccount {
        val base = transactions.map { it.id }
        val start = if (kotlin.math.abs(startBalance) >= 0.005) listOf(CashEntry(newId(), date, START, startBalance, currency, tr("Kontostand beim Einschalten"))) else emptyList()
        return copy(enabled = true, baselineIds = (baselineIds + base).distinct(), entries = entries + start)
    }

    /** Duplicate check for imports: same day, kind and amount. */
    fun hasSimilar(date: String, kind: String, amount: Double) = entries.any { it.date == date && it.kind == kind && kotlin.math.abs(it.amount - amount) < 0.005 }
}
