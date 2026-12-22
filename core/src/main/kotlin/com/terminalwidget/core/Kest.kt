package com.terminalwidget.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Estimate of the Austrian capital gains tax (KESt) for one year, ported from Get-RealizedReport /
 * Get-KestEstimate / Get-YearEndTaxHints (desktop 20.14, 23.1, 23.2). Not tax advice: a rough figure
 * for the tax return (Beilage E1kv) of a foreign broker without KESt withholding.
 */
object Kest {
    data class Row(
        val date: String, val ticker: String, val type: String, val shares: Double,
        /** in base: proceeds of the sale or the gross dividend */
        val proceeds: Double, val cost: Double, val fee: Double, val result: Double,
    )

    data class Report(val year: Int, val base: String, val rows: List<Row>, val warnings: List<String>)

    data class Estimate(
        val year: Int, val base: String, val rate: Double, val treaty: Double,
        val gains: Double, val losses: Double, val saleNet: Double, val saleFees: Double,
        val dividendsGross: Double, val withholding: Double, val creditable: Double, val excess: Double,
        val taxableBase: Double, val taxGross: Double, val creditApplied: Double, val taxDue: Double, val lossUnused: Double,
        /** ticker, number of sales, result incl. the sale fees */
        val byTicker: List<Triple<String, Int, Double>>,
    )

    /**
     * Realized results of one year with average costs in [base]. [conv] converts an amount from a
     * currency into [base] on a date (historical rate where known).
     */
    fun realized(transactions: List<Transaction>, year: Int, base: String, conv: (Double, String, String) -> Double): Report {
        val yearEnd = "$year-12-31"
        val key = year.toString()
        val rows = ArrayList<Row>()
        val warn = ArrayList<String>()
        transactions.withIndex().filter { it.value.type in Transaction.TYPES && it.value.ticker.isNotBlank() }
            .groupBy { it.value.ticker.uppercase() }.toSortedMap().forEach { (sym, list) ->
                var sh = 0.0
                var cost = 0.0
                for (t in list.sortedWith(compareBy({ it.value.date }, { it.index })).map { it.value }) {
                    if (t.date > yearEnd) break
                    val inYear = t.date.startsWith(key)
                    val cur = t.currency.uppercase().ifBlank { "EUR" }
                    var q = t.shares
                    when (t.type) {
                        Transaction.BUY -> {
                            if (q <= 0 || t.price <= 0) continue
                            cost += conv(q * t.price + t.fee, cur, t.date)
                            sh += q
                        }
                        Transaction.SELL -> {
                            if (q <= 0 || t.price <= 0) continue
                            if (q > sh + 1e-6) {
                                if (inYear) warn += tr("{0} {1}: Verkauf von {2} Stück, Bestand laut Buchungen nur {3} – begrenzt", t.date, sym, Fmt.number(q, 4), Fmt.number(sh, 4))
                                q = sh
                            }
                            if (q <= 0) continue
                            val part = cost / sh * q
                            val pr = conv(q * t.price, cur, t.date)
                            val fe = conv(t.fee, cur, t.date)
                            cost -= part
                            sh -= q
                            if (sh <= 1e-6) { sh = 0.0; cost = 0.0 }
                            if (inYear) rows += Row(t.date, sym, t.type, q, pr, part, fe, pr - part - fe)
                        }
                        Transaction.DIVIDEND -> {
                            if (!inYear || t.price <= 0) continue
                            val g = conv(t.price, cur, t.date)
                            val fe = conv(t.fee, cur, t.date)
                            rows += Row(t.date, sym, t.type, q, g, 0.0, fe, g - fe)
                        }
                    }
                }
            }
        return Report(year, base, rows.sortedWith(compareBy({ it.date }, { it.ticker })), warn)
    }

    /**
     * Gains and losses of sales offset each other, losses also offset dividends (same year, no carry
     * forward). Sale fees are not deductible (added back). Foreign withholding tax is credited up to
     * [treaty] of the gross dividend.
     */
    fun estimate(r: Report, rate: Double = 0.275, treaty: Double = 0.15): Estimate {
        var gains = 0.0; var losses = 0.0; var saleFees = 0.0
        val sales = r.rows.filter { it.type == Transaction.SELL }
        for (s in sales) {
            val x = s.result + s.fee
            if (x >= 0) gains += x else losses += x
            saleFees += s.fee
        }
        var gross = 0.0; var wht = 0.0; var credit = 0.0; var excess = 0.0
        for (d in r.rows.filter { it.type == Transaction.DIVIDEND }) {
            val c = min(d.fee, treaty * d.proceeds)
            gross += d.proceeds; wht += d.fee; credit += c; excess += d.fee - c
        }
        val saleNet = gains + losses
        val baseAmt = saleNet + gross
        val taxGross = max(0.0, baseAmt) * rate
        val applied = min(credit, taxGross)
        val by = sales.groupBy { it.ticker }.toSortedMap().map { (k, l) -> Triple(k, l.size, l.sumOf { it.result + it.fee }) }
        return Estimate(r.year, r.base, rate, treaty, gains, losses, saleNet, saleFees, gross, wht, credit, excess,
            baseAmt, taxGross, applied, taxGross - applied, if (baseAmt < 0) -baseAmt else 0.0, by)
    }

    /** First booking year up to [toYear], at most 15 years (Get-KestYearList). */
    fun years(transactions: List<Transaction>, toYear: Int): List<Int> {
        val first = transactions.filter { it.type in Transaction.TYPES }.mapNotNull { it.date.take(4).toIntOrNull() }.filter { it in 2000 until toYear }.minOrNull() ?: toYear
        return (max(first, toYear - 14)..toYear).toList()
    }

    data class Hint(val symbol: String, val unrealized: Double, val effect: Double)

    /** "Losses": realizing these losses lowers the tax; "Gains": the net loss expires, gains up to [room] are tax free; "None". */
    data class Hints(val mode: String, val items: List<Hint>, val room: Double, val saving: Double)

    /** What selling open positions before year end would do (Get-YearEndTaxHints). [positions]: symbol, value, cost in base. */
    fun yearEndHints(e: Estimate, positions: List<Triple<String, Double, Double>>): Hints {
        val rows = positions.map { (s, v, c) -> s to v - c }.filter { abs(it.second) >= 0.005 }
        val b = e.taxableBase
        return when {
            b > 0.005 -> {
                var left = b
                val items = rows.filter { it.second < 0 }.sortedBy { it.second }.map { (s, u) ->
                    val use = min(-u, left); left -= use
                    Hint(s, u, use * e.rate)
                }
                Hints("Losses", items, 0.0, items.sumOf { it.effect })
            }
            b < -0.005 -> {
                val room = -b
                Hints("Gains", rows.filter { it.second > 0 }.sortedByDescending { it.second }.map { (s, u) -> Hint(s, u, min(u, room) * e.rate) }, room, 0.0)
            }
            else -> Hints("None", emptyList(), 0.0, 0.0)
        }
    }

    private fun c(v: Double, d: Int = 2) = String.format(I18n.locale, "%.${d}f", if (v == 0.0) 0.0 else v)
    private fun q(t: String) = if (t.any { it == ';' || it == '"' || it == '\n' }) "\"" + t.replace("\"", "\"\"") + "\"" else t

    /**
     * Year export for the tax return or the tax advisor: German Excel CSV (semicolon, decimal comma,
     * with a byte order mark). The first block holds the estimate, the second every sale and dividend
     * with proceeds, cost, fee and result in the base currency. Not tax advice.
     */
    fun csv(r: Report, e: Estimate): String = buildString {
        append('\uFEFF')
        fun line(vararg f: String) { append(f.joinToString(";") { q(it) }); append("\r\n") }
        line(tr("TerminalWidget Steuer-Schätzung {0}", r.year), tr("Währung {0}", r.base))
        line(tr("Gewinne aus Verkäufen"), c(e.gains)); line(tr("Verluste aus Verkäufen"), c(e.losses))
        line(tr("Verkaufsgebühren (nicht abzugsfähig)"), c(e.saleFees))
        line(tr("Dividenden brutto"), c(e.dividendsGross)); line(tr("Quellensteuer gezahlt"), c(e.withholding))
        line(tr("Anrechenbare Quellensteuer"), c(e.creditable)); line(tr("Zurückzufordern (über Abkommenssatz)"), c(e.excess))
        line(tr("Steuerpflichtige Basis"), c(e.taxableBase)); line(tr("KESt-Satz %"), c(e.rate * 100, 1))
        line(tr("KESt brutto"), c(e.taxGross)); line(tr("Angerechnete Quellensteuer"), c(e.creditApplied)); line(tr("Geschätzte Nachzahlung"), c(e.taxDue))
        line(tr("Nicht nutzbarer Netto-Verlust"), c(e.lossUnused))
        line()
        line(tr("Datum"), tr("Wert"), tr("Art"), tr("Stück"), tr("Erlös / Brutto"), tr("Anschaffungskosten"), tr("Gebühr / Quellensteuer"), tr("Ergebnis"))
        for (x in r.rows) line(x.date, x.ticker, x.type, c(x.shares, 4), c(x.proceeds), c(x.cost), c(x.fee), c(x.result))
        if (r.warnings.isNotEmpty()) { line(); r.warnings.forEach { line(tr("Hinweis"), it) } }
        line()
        line(tr("Nur eine Schätzung, keine Steuerberatung. Durchschnittskosten, Wechselkurs am Buchungstag soweit bekannt."))
    }
}
