package com.terminalwidget.core

/**
 * A health score for the depot with the reasons and the most useful steps (desktop core\28-DepotCheck.ps1). The rules and
 * limits are the desktop's. Sectors and countries are not known on the phone: they are left out and the points of the
 * rest are scaled to 100. It is a checklist, not advice.
 */
object DepotCheck {
    enum class Area(val label: String) { SPREAD(tr("Streuung")), CURRENCY(tr("Währungen")), RISK(tr("Risiko")), HEALTH(tr("Zustand der Positionen")), DATA(tr("Datenlage")) }

    data class Line(val area: Area, val points: Double, val max: Double, val text: String, val action: String = "") {
        val level: String get() = if (points / max < 0.4) "BAD" else if (points / max < 0.75) "WARN" else "OK"
    }

    data class Holding(val symbol: String, val value: Double, val currency: String)

    data class Result(val score: Int, val grade: String, val lines: List<Line>, val actions: List<Line>) {
        fun points(a: Area) = lines.filter { it.area == a }.let { l -> l.sumOf { it.points } to l.sumOf { it.max } }
    }

    /** full points up to [good], none from [bad] on */
    private fun scale(max: Double, v: Double, good: Double, bad: Double) = max * (1 - (v - good) / (bad - good)).coerceIn(0.0, 1.0)

    /** Below the average of 50 days, which itself is below the one of 200 days. */
    fun downtrend(closes: List<Double>): Boolean = closes.size >= 200 && closes.takeLast(50).average().let { it < closes.takeLast(200).average() && closes.last() < it }

    private fun yearChange(h: DailyHistory): Double? {
        val last = h.dates.lastOrNull() ?: return null
        val from = java.time.LocalDate.parse(last).minusYears(1).toString()
        if (h.dates.first() > from) return null
        return (h.closes.last() / h.valueOn(from) - 1) * 100
    }

    fun check(holdings: List<Holding>, stats: Risk.Stats?, prices: Map<String, DailyHistory>, base: String): Result? {
        val held = holdings.filter { it.value > 0 }.groupBy { it.symbol }.map { (s, l) -> Holding(s, l.sumOf { it.value }, l.first().currency) }.sortedByDescending { it.value }
        val total = held.sumOf { it.value }
        if (total <= 0) return null
        val lines = ArrayList<Line>()
        fun add(area: Area, points: Double, max: Double, text: String, action: String) { lines += Line(area, points, max, text, if (points < max) action else "") }
        fun pct(v: Double) = Fmt.number(v, 0)

        val eff = 1 / held.sumOf { (it.value / total).let { w -> w * w } }
        add(Area.SPREAD, ((eff - 1) / 7 * 15).coerceIn(0.0, 15.0), 15.0, tr("Wirksam etwa {0} gleich große Positionen bei {1} Werten.", Fmt.number(eff, 1), held.size),
            tr("Mehr gleich große Positionen aufnehmen oder die größten verkleinern"))
        val top = held.first()
        val share = top.value / total * 100
        add(Area.SPREAD, if (held.size < 2) 0.0 else scale(10.0, share, 25.0, 50.0), 10.0, tr("Größte Position {0}: {1} % des Depots.", top.symbol, pct(share)),
            tr("{0} auf höchstens 25 % des Depots bringen", top.symbol))

        val foreign = held.filter { it.currency != base }.sumOf { it.value } / total * 100
        add(Area.CURRENCY, scale(4.0, foreign, 60.0, 100.0), 4.0, tr("Fremdwährungen: {0} % des Depots.", pct(foreign)), tr("Anteil in Fremdwährungen senken oder bewusst akzeptieren"))

        if (stats != null && stats.ok) {
            fun rated(v: Double, max: Double, good: Double, bad: Double) = if (v.isNaN()) max / 2 else scale(max, v, good, bad)
            add(Area.RISK, rated(stats.var95, 8.0, 2.0, 5.0), 8.0, if (stats.var95.isNaN()) tr("Ein schlechter Tag: nicht berechenbar.") else tr("Ein schlechter Tag (1 von 20) kostet etwa {0} % des Depots.", Fmt.number(stats.var95, 1)),
                tr("Weniger schwankende Werte beimischen"))
            add(Area.RISK, scale(9.0, -stats.maxDd, 15.0, 45.0), 9.0, tr("Größter Rückgang im Zeitraum mit den heutigen Gewichten: {0} %.", pct(stats.maxDd)), tr("Schwankungsstarke Positionen verkleinern"))
            add(Area.RISK, rated(stats.avgCorr, 8.0, 0.5, 0.9), 8.0, if (stats.avgCorr.isNaN()) tr("Korrelation: nicht berechenbar.") else tr("Mittlere Korrelation der Positionen: {0}.", Fmt.number(stats.avgCorr, 2)),
                tr("Werte aufnehmen, die anders laufen als der Rest"))
        } else add(Area.RISK, 12.5, 25.0, tr("Risikozahlen fehlen, weil es zu wenig gemeinsame Kurstage gibt. Hier zählen nur halbe Punkte."), "")

        val known = held.filter { prices[it.symbol] != null }
        if (known.isNotEmpty()) {
            val down = known.filter { downtrend(prices.getValue(it.symbol).closes) }
            val deep = known.filter { h -> yearChange(prices.getValue(h.symbol))?.let { it < -30 } == true }
            fun part(l: List<Holding>) = l.sumOf { it.value } / total * 100
            fun names(l: List<Holding>) = l.take(4).joinToString(", ") { it.symbol }
            add(Area.HEALTH, scale(12.0, part(down), 10.0, 50.0), 12.0, tr("{0} % des Depots liegen in Werten im Abwärtstrend.", pct(part(down))), tr("Positionen im Abwärtstrend prüfen: {0}", names(down)))
            add(Area.HEALTH, scale(8.0, part(deep), 10.0, 40.0), 8.0, tr("{0} % des Depots liegen in Werten mit mehr als 30 % Minus im letzten Jahr.", pct(part(deep))), tr("Verlierer mit mehr als 30 % Minus prüfen: {0}", names(deep)))
        } else add(Area.HEALTH, 10.0, 20.0, tr("Für die Positionen liegen keine Kurse vor. Hier zählen nur halbe Punkte."), "")

        val covered = stats?.takeIf { it.ok }?.covered ?: 0.0
        add(Area.DATA, 8 * (covered / 95).coerceIn(0.0, 1.0), 8.0, tr("Für {0} % des Depots lagen Kurse vor.", pct(covered)), tr("Werte ohne Kurse prüfen und Symbole berichtigen"))

        val score = Math.round(lines.sumOf { it.points } / lines.sumOf { it.max } * 100).toInt()
        return Result(score, when { score >= 85 -> tr("Sehr gut aufgestellt"); score >= 70 -> tr("Gut aufgestellt"); score >= 50 -> tr("Mit Schwächen"); else -> tr("Deutlicher Handlungsbedarf") },
            lines, lines.filter { it.action.isNotEmpty() && it.max - it.points >= 1 }.sortedByDescending { it.max - it.points }.take(5))
    }
}
