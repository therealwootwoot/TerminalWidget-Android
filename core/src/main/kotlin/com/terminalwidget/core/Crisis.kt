package com.terminalwidget.core

import java.time.LocalDate

/**
 * Today's depot in the big market crashes (desktop core\40-Crisis.ps1). A position with prices of that time moves as it
 * really did, a younger one like the index times its beta, one without both is left out. Prices only: no dividends,
 * taxes or currency effects.
 */
object Crisis {
    data class Scenario(val id: String, val name: String, val from: String, val to: String, val text: String)

    /** S&P 500 closing peak to closing trough. */
    val SCENARIOS = listOf(
        Scenario("dotcom", tr("Dotcom-Blase"), "2000-03-24", "2002-10-09", tr("Technologiewerte brachen ein, der Markt brauchte Jahre.")),
        Scenario("911", tr("Terror 2001"), "2001-09-10", "2001-09-21", tr("Die Börsen blieben tagelang zu, dann ein steiler Absturz.")),
        Scenario("fin", tr("Finanzkrise"), "2007-10-09", "2009-03-09", tr("Die Banken wankten, der Markt halbierte sich.")),
        Scenario("euro", tr("Schuldenkrise 2011"), "2011-04-29", "2011-10-03", tr("Staatsschulden in Europa, Herabstufung der USA.")),
        Scenario("q4_18", tr("Kurssturz Ende 2018"), "2018-09-20", "2018-12-24", tr("Zinsangst und Handelsstreit, ein Weihnachtstief.")),
        Scenario("corona", tr("Corona-Crash"), "2020-02-19", "2020-03-23", tr("Ein Absturz innerhalb weniger Wochen.")),
        Scenario("zins22", tr("Zinswende 2022"), "2022-01-03", "2022-10-12", tr("Steigende Zinsen: Aktien und Anleihen fielen zusammen.")),
        Scenario("zoll25", tr("Zollschock 2025"), "2025-02-19", "2025-04-08", tr("Handelszölle ließen die Kurse in Wochen fallen.")),
    )

    enum class Kind { REAL, ESTIMATED, MISSING }

    /** [ret] and [low] as fractions of the start: end of the window and lowest close in it. */
    data class Window(val ret: Double, val low: Double)

    data class Row(val symbol: String, val value: Double, val kind: Kind, val pct: Double, val money: Double, val beta: Double)

    data class Result(
        val scenario: Scenario, val ok: Boolean, val indexPct: Double,
        /** in % of the value that could be calculated */
        val depotPct: Double, val lowPct: Double, val money: Double,
        /** shares of the depot value in % */
        val real: Double, val estimated: Double, val missing: Double,
        /** worst first */
        val rows: List<Row>,
    )

    /** Index of the last date on or before [date], at most a week earlier; -1 when the prices do not reach back. */
    private fun at(dates: List<String>, date: String): Int {
        var i = dates.binarySearch(date)
        if (i < 0) i = -i - 2
        return if (i >= 0 && dates[i] >= LocalDate.parse(date).minusDays(7).toString()) i else -1
    }

    fun window(h: DailyHistory, from: String, to: String): Window? {
        if (h.dates.size < 5 || h.dates.size != h.closes.size) return null
        val a = at(h.dates, from); val b = at(h.dates, to)
        if (a < 0 || b < a || h.closes[a] <= 0 || h.closes[b] <= 0) return null
        var low = 0.0
        for (i in a..b) if (h.closes[i] > 0) low = minOf(low, h.closes[i] / h.closes[a] - 1)
        return Window(h.closes[b] / h.closes[a] - 1, low)
    }

    /** Beta over the last three common years, inside -0.5..3; 1 (like the market) without enough common days. */
    fun beta(h: DailyHistory?, index: DailyHistory?): Double {
        if (h == null || index == null) return 1.0
        val m = Risk.returnMatrix(mapOf("a" to h, "b" to index), 756, 120)
        if (!m.ok) return 1.0
        return Risk.beta(m.r["a"] ?: return 1.0, m.r["b"] ?: return 1.0).takeIf { it.isFinite() }?.coerceIn(-0.5, 3.0) ?: 1.0
    }

    /** [weights]: today's value per symbol in the base currency. */
    fun replay(prices: Map<String, DailyHistory>, weights: Map<String, Double>, index: DailyHistory?, scenarios: List<Scenario> = SCENARIOS): List<Result> {
        val held = weights.filterValues { it > 0 }.toSortedMap()
        val total = held.values.sum()
        if (total <= 0) return emptyList()
        val betas = held.keys.associateWith { beta(prices[it], index) }
        return scenarios.map { sc ->
            val iw = index?.let { window(it, sc.from, sc.to) }
            var sum = 0.0; var low = 0.0; var real = 0.0; var est = 0.0
            val rows = held.map { (sym, v) ->
                val own = prices[sym]?.let { window(it, sc.from, sc.to) }
                val b = betas.getValue(sym)
                val w = own ?: iw?.let { Window((b * it.ret).coerceAtLeast(-1.0), (b * it.low).coerceAtLeast(-1.0)) }
                if (own != null) real += v else if (w != null) est += v
                if (w != null) { sum += v * w.ret; low += v * w.low }
                Row(sym, v, if (own != null) Kind.REAL else if (w != null) Kind.ESTIMATED else Kind.MISSING, (w?.ret ?: Double.NaN) * 100, v * (w?.ret ?: 0.0), b)
            }.sortedBy { it.money }
            val known = real + est
            Result(sc, known > 0, (iw?.ret ?: Double.NaN) * 100, if (known > 0) sum / known * 100 else Double.NaN,
                if (known > 0) low / known * 100 else Double.NaN, sum, real / total * 100, est / total * 100, 100 - known / total * 100, rows)
        }
    }

    /** What stands out: level WARN / INFO / OK and a sentence, without amounts. */
    fun insights(results: List<Result>): List<Pair<String, String>> = buildList {
        val ok = results.filter { it.ok }
        val worst = ok.minByOrNull { it.depotPct } ?: return@buildList
        fun p(v: Double) = Fmt.number(v, 1)
        if (worst.depotPct < 0) add((if (worst.depotPct <= -35) "WARN" else "INFO") to
            tr("Am schlimmsten wäre {0} gewesen: Das heutige Depot hätte {1} % verloren. Um das aufzuholen, braucht es danach +{2} %.",
                worst.scenario.name, p(-worst.depotPct), if (worst.depotPct > -99.9) p(100 / (1 + worst.depotPct / 100) - 100) else "∞"))
        if (!worst.indexPct.isNaN() && worst.indexPct < -5) {
            val ratio = worst.depotPct / worst.indexPct
            add(when {
                ratio < 0.8 -> "OK" to tr("Dein Depot wäre dabei weniger gefallen als der S&P 500 ({0} % gegen {1} %).", p(worst.depotPct), p(worst.indexPct))
                ratio > 1.2 -> "WARN" to tr("Dein Depot wäre dabei stärker gefallen als der S&P 500 ({0} % gegen {1} %).", p(worst.depotPct), p(worst.indexPct))
                else -> "INFO" to tr("Dein Depot wäre dabei ungefähr so weit gefallen wie der S&P 500 ({0} % gegen {1} %).", p(worst.depotPct), p(worst.indexPct))
            })
        }
        if (worst.lowPct < worst.depotPct - 3) add("INFO" to tr("Zwischendurch stand das Depot sogar bei {0} %.", p(worst.lowPct)))
        val est = ok.map { it.estimated }.average()
        if (est > 30) add("WARN" to tr("Im Schnitt sind {0} % des Depots nur geschätzt, weil es die Werte damals noch nicht gab.", Fmt.number(est, 0)))
        add("INFO" to tr("Die nächste Krise kann anders und tiefer sein. Kurse ohne Dividenden, Steuern und Währungseffekt."))
    }
}
