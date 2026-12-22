package com.terminalwidget.core

/**
 * A monthly savings plan replayed on real closes (desktop core\39b-TimeTravel.ps1): bought on the first trading day of
 * each month, compared with paying the same total in at the start. Amounts in the currency of the symbol, no dividends.
 */
object TimeTravel {
    data class Point(val date: String, val invested: Double, val value: Double, val lump: Double)

    data class Result(
        val from: String, val to: String, val months: Int, val invested: Double, val endValue: Double,
        /** % per year on the money actually paid in; NaN when it cannot be computed */
        val xirr: Double, val fees: Double, val lumpEnd: Double, val lumpXirr: Double,
        /** lowest value against what was paid in until then, in % */
        val worstPct: Double, val worstDate: String,
        /** share of the months that ended below what was paid in, in % */
        val underwater: Double,
        val points: List<Point>,
    ) {
        val gainPct: Double get() = (endValue / invested - 1) * 100
    }

    fun problem(h: DailyHistory, monthly: Double, lump: Double, feePct: Double): String? = when {
        h.closes.count { it > 0 } < 60 -> tr("Zu wenig Kurse (mindestens 60 Tage)")
        !(monthly >= 0 && lump >= 0 && monthly + lump > 0) -> tr("Monatsbetrag oder Einmalbetrag muss größer als 0 sein")
        !(feePct >= 0 && feePct < 50) -> tr("Die Gebühr muss zwischen 0 und 50 % liegen")
        else -> null
    }

    fun run(h: DailyHistory, monthly: Double, lump: Double = 0.0, feePct: Double = 0.0): Result? {
        if (problem(h, monthly, lump, feePct) != null) return null
        val days = h.dates.zip(h.closes).filter { it.second > 0 }
        val keep = 1 - feePct / 100
        val dates = ArrayList<String>(); val flows = ArrayList<Double>()
        var shares = 0.0; var paid = 0.0; var worst = 0.0; var worstDate = ""
        val ends = LinkedHashMap<String, Triple<String, Double, Double>>() // month -> date, paid in, shares
        for ((i, day) in days.withIndex()) {
            val (d, p) = day
            val amount = (if (i == 0 || d.take(7) != days[i - 1].first.take(7)) monthly else 0.0) + if (i == 0) lump else 0.0
            if (amount > 0) { shares += amount * keep / p; paid += amount; dates += d; flows += -amount }
            ends[d.take(7)] = Triple(d, paid, shares)
            val r = shares * p / paid - 1
            if (r < worst) { worst = r; worstDate = d }
        }
        val price = days.toMap()
        val (first, p0) = days.first(); val (last, p1) = days.last()
        val lumpShares = paid * keep / p0
        val points = ends.values.map { (d, inv, sh) -> Point(d, inv, sh * price.getValue(d), lumpShares * price.getValue(d)) }
        val end = shares * p1
        return Result(first, last, points.size, paid, end, Analysis.xirr(dates + last, flows + end) * 100, paid * (1 - keep),
            lumpShares * p1, Analysis.xirr(listOf(first, last), listOf(-paid, lumpShares * p1)) * 100,
            worst * 100, worstDate, points.count { it.value < it.invested * 0.9999 } * 100.0 / points.size, points)
    }
}
