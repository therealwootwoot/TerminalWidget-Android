package com.terminalwidget.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Risk of today's depot on the price history (desktop core\20-Risk.ps1, Labor > Risiko) and the
 * Rückblick: month table and drawdown episodes (core\26-History.ps1). Pure math, no network.
 */
object Risk {
    data class Matrix(val ok: Boolean, val error: String, val dates: List<String>, val r: Map<String, DoubleArray>)

    /** Daily returns on the days ALL series have, the last [maxDays] (Get-RiskReturnMatrix). */
    fun returnMatrix(series: Map<String, DailyHistory>, maxDays: Int = 756, minDays: Int = 40): Matrix {
        val per = LinkedHashMap<String, Map<String, Double>>()
        var common: MutableSet<String>? = null
        for (s in series.keys.sorted()) {
            val h = series.getValue(s)
            if (h.dates.size < 3) continue
            val rm = HashMap<String, Double>()
            for (i in 1 until minOf(h.dates.size, h.closes.size)) {
                val p0 = h.closes[i - 1]; val p1 = h.closes[i]
                if (p0 <= 0 || p1 <= 0 || p0.isNaN() || p1.isNaN()) continue
                rm[h.dates[i]] = p1 / p0 - 1
            }
            per[s] = rm
            common = common?.apply { retainAll(rm.keys) } ?: rm.keys.toMutableSet()
        }
        val c = common
        if (per.isEmpty() || c == null || c.size < minDays) return Matrix(false, tr("Zu wenige gemeinsame Kurstage ({0}, nötig {1})", c?.size ?: 0, minDays), emptyList(), emptyMap())
        val dates = c.sorted().takeLast(maxDays)
        return Matrix(true, "", dates, per.mapValues { (_, m) -> DoubleArray(dates.size) { m.getValue(dates[it]) } })
    }

    data class PosRisk(val symbol: String, val weight: Double, val vol: Double, val riskShare: Double, val beta: Double)

    data class Stats(
        val ok: Boolean, val error: String = "", val days: Int = 0,
        /** volatility p.a. in % */
        val vol: Double = 0.0, val var95: Double = Double.NaN, val var99: Double = Double.NaN, val es95: Double = Double.NaN,
        val maxDd: Double = 0.0, val worstDay: Double = 0.0, val worstDayDate: String = "", val bestDay: Double = 0.0, val worstMonth: Double = 0.0,
        val avgCorr: Double = Double.NaN, val divRatio: Double = Double.NaN, val beta: Double = Double.NaN,
        /** share of the depot value that had prices, % */
        val covered: Double = 0.0,
        val rows: List<PosRisk> = emptyList(),
        val portR: DoubleArray = DoubleArray(0), val dates: List<String> = emptyList(),
        /** return p.a. of the path in %, Sharpe and Sortino (risk-free 0) */
        val annReturn: Double = Double.NaN, val sharpe: Double = Double.NaN, val sortino: Double = Double.NaN,
    )

    /** Historic VaR: the loss in % that only (100 - level) % of the days exceeded (Get-HistoricVaR). */
    fun historicVar(r: DoubleArray, level: Double): Double {
        if (r.size < 20) return Double.NaN
        val s = r.sorted()
        val pos = (1 - level / 100) * (s.size - 1)
        val lo = floor(pos).toInt(); val hi = kotlin.math.ceil(pos).toInt()
        val q = s[lo] + (s[hi] - s[lo]) * (pos - lo)
        return max(0.0, -q * 100)
    }

    fun correlation(a: DoubleArray, b: DoubleArray): Double {
        val n = minOf(a.size, b.size)
        if (n < 3) return Double.NaN
        val ma = a.take(n).average(); val mb = b.take(n).average()
        var c = 0.0; var va = 0.0; var vb = 0.0
        for (i in 0 until n) { val da = a[i] - ma; val db = b[i] - mb; c += da * db; va += da * da; vb += db * db }
        return if (va <= 0 || vb <= 0) Double.NaN else c / sqrt(va * vb)
    }

    fun beta(r: DoubleArray, b: DoubleArray): Double {
        val n = minOf(r.size, b.size)
        if (n < 3) return Double.NaN
        val mr = r.take(n).average(); val mb = b.take(n).average()
        var c = 0.0; var vb = 0.0
        for (i in 0 until n) { c += (r[i] - mr) * (b[i] - mb); vb += (b[i] - mb) * (b[i] - mb) }
        return if (vb <= 0) Double.NaN else c / vb
    }

    /** Today's depot (weights sym -> value) on the matrix (Get-RiskStats). [bench] is a symbol of the matrix that is not held. */
    fun stats(m: Matrix, weights: Map<String, Double>, bench: String = ""): Stats {
        if (!m.ok) return Stats(false, m.error)
        val syms = weights.keys.filter { it in m.r && (weights[it] ?: 0.0) > 0 }.sorted()
        if (syms.isEmpty()) return Stats(false, tr("Für die Positionen fehlen Kurse"))
        val wsum = syms.sumOf { weights.getValue(it) }
        val tot = weights.values.filter { it > 0 }.sum()
        val k = syms.size
        val w = DoubleArray(k) { weights.getValue(syms[it]) / wsum }
        val nT = m.dates.size
        val rs = syms.map { m.r.getValue(it) }
        val mean = DoubleArray(k) { rs[it].average() }
        val cov = Array(k) { DoubleArray(k) }
        for (i in 0 until k) for (j in i until k) {
            var c = 0.0
            for (t in 0 until nT) c += (rs[i][t] - mean[i]) * (rs[j][t] - mean[j])
            c /= (nT - 1)
            cov[i][j] = c; cov[j][i] = c
        }
        val sw = DoubleArray(k) { i -> (0 until k).sumOf { j -> cov[i][j] * w[j] } }
        val pv = (0 until k).sumOf { w[it] * sw[it] }
        val sp = sqrt(max(0.0, pv))
        val pr = DoubleArray(nT) { t -> (0 until k).sumOf { w[it] * rs[it][t] } }
        val v95 = historicVar(pr, 95.0)
        val srt = pr.sorted()
        val nTail = max(1, floor(nT * 0.05).toInt())
        val es = max(0.0, -(srt.take(nTail).sum() / nTail) * 100)
        var eq = 1.0; var peak = 1.0; var dd = 0.0; var worst = 1.0; var best = -1.0; var wd = ""
        for (t in 0 until nT) {
            eq *= 1 + pr[t]; if (eq > peak) peak = eq
            dd = minOf(dd, eq / peak - 1)
            if (pr[t] < worst) { worst = pr[t]; wd = m.dates[t] }
            if (pr[t] > best) best = pr[t]
        }
        var worstMonth = 0.0
        if (nT >= 21) {
            var win = 1.0; for (t in 0 until 21) win *= 1 + pr[t]
            var wm = win
            for (t in 21 until nT) { win = win / (1 + pr[t - 21]) * (1 + pr[t]); if (win < wm) wm = win }
            worstMonth = (wm - 1) * 100
        }
        val sd = DoubleArray(k) { sqrt(max(0.0, cov[it][it])) }
        var csum = 0.0; var ccnt = 0
        for (i in 0 until k) for (j in i + 1 until k) if (sd[i] > 0 && sd[j] > 0) { csum += cov[i][j] / (sd[i] * sd[j]); ccnt++ }
        val ws = (0 until k).sumOf { w[it] * sd[it] }
        val bR = m.r[bench]?.takeIf { bench.isNotEmpty() && bench !in syms }
        val rows = (0 until k).map { i ->
            PosRisk(syms[i], w[i] * 100, sd[i] * sqrt(252.0) * 100, if (pv > 0) w[i] * sw[i] / pv * 100 else 0.0, bR?.let { beta(rs[i], it) } ?: Double.NaN)
        }.sortedByDescending { it.riskShare }
        val years = nT / 252.0
        val ann = if (years > 0 && eq > 0) (Math.pow(eq, 1 / years) - 1) * 100 else Double.NaN
        val volPa = sp * sqrt(252.0) * 100
        val down = sqrt(pr.sumOf { val d = minOf(0.0, it); d * d } / nT) * sqrt(252.0) * 100
        return Stats(
            ok = true, days = nT, vol = volPa, var95 = v95, var99 = historicVar(pr, 99.0), es95 = es,
            maxDd = dd * 100, worstDay = worst * 100, worstDayDate = wd, bestDay = best * 100, worstMonth = worstMonth,
            avgCorr = if (ccnt > 0) csum / ccnt else Double.NaN, divRatio = if (sp > 0) ws / sp else Double.NaN,
            beta = bR?.let { beta(pr, it) } ?: Double.NaN, covered = if (tot > 0) wsum / tot * 100 else 0.0,
            rows = rows, portR = pr, dates = m.dates,
            annReturn = ann, sharpe = if (volPa > 0 && !ann.isNaN()) ann / volPa else Double.NaN,
            sortino = if (down > 0 && !ann.isNaN()) ann / down else Double.NaN,
        )
    }

    /** Pairwise correlation of the matrix columns (Get-CorrelationMatrix on the common days). */
    fun correlationMatrix(m: Matrix, symbols: List<String>): Array<DoubleArray> {
        val n = symbols.size
        return Array(n) { i -> DoubleArray(n) { j -> if (i == j) 1.0 else correlation(m.r[symbols[i]] ?: DoubleArray(0), m.r[symbols[j]] ?: DoubleArray(0)) } }
    }

    data class StressRow(val name: String, val pct: Double, val money: Double, val note: String)

    /** Scenarios: market shocks over each position's beta, worst day / month / fall, foreign currencies (Get-RiskStress). */
    fun stress(s: Stats, positions: List<Triple<String, Double, String>>, base: String): List<StressRow> {
        val pos = positions.filter { it.second > 0 }
        val total = pos.sumOf { it.second }
        if (total <= 0) return emptyList()
        val betas = if (s.ok) s.rows.filter { !it.beta.isNaN() }.associate { it.symbol to it.beta } else emptyMap()
        val out = ArrayList<StressRow>()
        for (sh in listOf(-10.0, -20.0, -30.0)) {
            var assumed = 0
            val loss = pos.sumOf { (sym, v, _) -> val b = betas[sym] ?: run { assumed++; 1.0 }; v * b * sh / 100 }
            out += StressRow(tr("Markt {0} %", Fmt.number(sh, 0)), loss / total * 100, loss,
                if (assumed > 0) tr("{0} Positionen ohne Beta zählen mit 1,0", assumed) else tr("über das Beta jeder Position"))
        }
        if (s.ok) {
            out += StressRow(tr("Schlechtester Tag"), s.worstDay, s.worstDay / 100 * total, tr("am {0}, mit den Gewichten von heute", s.worstDayDate))
            if (s.worstMonth < 0) out += StressRow(tr("Schlechtester Monat (21 Tage)"), s.worstMonth, s.worstMonth / 100 * total, tr("schlechtestes Fenster im Zeitraum"))
            out += StressRow(tr("Größter Rückgang"), s.maxDd, s.maxDd / 100 * total, tr("vom Höchststand zum Tiefpunkt"))
        }
        val foreign = pos.filter { it.third.isNotEmpty() && it.third != base }.sumOf { it.second }
        if (foreign > 0) out += StressRow(tr("Fremdwährungen −10 % gegen {0}", base), -foreign * 0.1 / total * 100, -foreign * 0.1,
            tr("{0} % des Depots liegen nicht in {1}", Fmt.number(foreign / total * 100, 0), base))
        return out
    }

    /** Plain sentences about what stands out: level WARN / INFO / OK (Get-RiskFindings, without sectors). */
    fun findings(values: List<Pair<String, Double>>, currencies: Map<String, Double>, s: Stats?, base: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val pos = values.filter { it.second > 0 }.sortedByDescending { it.second }
        val total = pos.sumOf { it.second }
        if (pos.isEmpty() || total <= 0) return listOf("INFO" to tr("Keine Positionen mit Kurs."))
        val top = pos.first()
        if (top.second / total * 100 > 25) out += "WARN" to tr("Klumpenrisiko: {0} macht {1} % des Depots aus (Grenze 25 %).", top.first, Fmt.number(top.second / total * 100, 0))
        val eff = 1 / pos.sumOf { (it.second / total) * (it.second / total) }
        if (pos.size >= 2 && eff < 4) out += "WARN" to tr("Nur etwa {0} gleich große Positionen wirksam (bei {1} Werten): das Depot ist weniger gestreut, als es aussieht.", Fmt.number(eff, 1), pos.size)
        val foreign = currencies.filterKeys { it != base }.values.sum() / max(1e-9, currencies.values.sum()) * 100
        if (foreign > 60) out += "INFO" to tr("{0} % des Depots liegen in Fremdwährungen: Wechselkurse bewegen das Ergebnis mit.", Fmt.number(foreign, 0))
        if (s != null && s.ok) {
            if (!s.var95.isNaN() && s.var95 > 3) out += "WARN" to tr("Ein schlechter Tag (1 von 20) kostet etwa {0} % des Depots oder mehr.", Fmt.number(s.var95, 1))
            if (s.maxDd < -30) out += "WARN" to tr("Mit den Gewichten von heute gab es im Zeitraum einen Rückgang von {0} %.", Fmt.number(s.maxDd, 0))
            if (!s.avgCorr.isNaN() && s.avgCorr > 0.7 && s.rows.size >= 3) out += "WARN" to tr("Die Positionen laufen sehr gleich (mittlere Korrelation {0}): Streuung hilft wenig.", Fmt.number(s.avgCorr, 2))
            val t = s.rows.firstOrNull()
            if (t != null && s.rows.size >= 3 && t.riskShare > 40) out += "WARN" to tr("{0} trägt {1} % des Risikos (bei {2} % Anteil): das Risiko hängt an dieser Position.", t.symbol, Fmt.number(t.riskShare, 0), Fmt.number(t.weight, 0))
            if (s.covered < 90) out += "INFO" to tr("Für {0} % des Depots lagen Kurse vor; der Rest ist in den Risikozahlen nicht enthalten.", Fmt.number(s.covered, 0))
        }
        if (out.isEmpty()) out += "OK" to tr("Nichts Auffälliges: keine Klumpen, vernünftige Streuung, Risiko im üblichen Rahmen.")
        return out
    }

    // ---- Rückblick (28.3) ----
    data class YearRow(val year: Int, val months: DoubleArray, val total: Double, val partial: Boolean)
    data class MonthTable(
        val ok: Boolean, val error: String, val years: List<YearRow>, val avgByMonth: DoubleArray, val hitRate: DoubleArray,
        val best: Triple<Int, Int, Double>?, val worst: Triple<Int, Int, Double>?,
    )

    /** Month table from daily returns (Get-MonthlyReturnTable); a first month starting after the 5th is left out. */
    fun monthlyTable(dates: List<String>, returns: DoubleArray): MonthTable {
        val n = minOf(dates.size, returns.size)
        if (n < 40) return MonthTable(false, tr("Zu wenig Kurstage für eine Monatstabelle (mindestens 40)."), emptyList(), DoubleArray(12) { Double.NaN }, DoubleArray(12) { Double.NaN }, null, null)
        val mon = LinkedHashMap<String, Double>()
        val yr = sortedMapOf<Int, Double>()
        for (i in 0 until n) {
            val d = dates[i]; if (d.length < 10) continue
            val k = d.take(7); val y = d.take(4).toInt()
            mon[k] = (mon[k] ?: 1.0) * (1 + returns[i])
            yr[y] = (yr[y] ?: 1.0) * (1 + returns[i])
        }
        val firstDay = dates[0].substring(8, 10).toInt(); val firstKey = dates[0].take(7)
        val firstYear = dates[0].take(4).toInt(); val lastYear = dates[n - 1].take(4).toInt(); val lastMonth = dates[n - 1].substring(5, 7).toInt()
        val years = yr.map { (y, f) ->
            val ms = DoubleArray(12) { m ->
                val key = "%d-%02d".format(y, m + 1)
                val v = mon[key]
                if (v != null && !(key == firstKey && firstDay > 5)) (v - 1) * 100 else Double.NaN
            }
            YearRow(y, ms, (f - 1) * 100, (y == firstYear && (firstKey != "$y-01" || firstDay > 5)) || (y == lastYear && lastMonth < 12))
        }
        val avg = DoubleArray(12); val hit = DoubleArray(12)
        var best: Triple<Int, Int, Double>? = null; var worst: Triple<Int, Int, Double>? = null
        for (m in 0 until 12) {
            val vs = years.mapNotNull { y -> y.months[m].takeUnless { it.isNaN() }?.let { y.year to it } }
            avg[m] = if (vs.isEmpty()) Double.NaN else vs.sumOf { it.second } / vs.size
            hit[m] = if (vs.isEmpty()) Double.NaN else vs.count { it.second > 0 } * 100.0 / vs.size
            for ((y, v) in vs) {
                if (best == null || v > best.third) best = Triple(y, m + 1, v)
                if (worst == null || v < worst.third) worst = Triple(y, m + 1, v)
            }
        }
        return MonthTable(true, "", years, avg, hit, best, worst)
    }

    data class Episode(val peakDate: String, val troughDate: String, val recoverDate: String, val depth: Double, val daysDown: Long, val daysRecover: Long?, val open: Boolean)

    private fun daysBetween(a: String, b: String) = runCatching { ChronoUnit.DAYS.between(LocalDate.parse(a), LocalDate.parse(b)) }.getOrDefault(0L)

    /** Falls from a peak until the peak is reached again, at least [minDepth] %, the [top] deepest (Get-DrawdownEpisodes). */
    fun drawdownEpisodes(dates: List<String>, returns: DoubleArray, top: Int = 8, minDepth: Double = 3.0): List<Episode> {
        val n = minOf(dates.size, returns.size)
        if (n < 2) return emptyList()
        val eps = ArrayList<Episode>()
        var eq = 1.0; var peak = 1.0; var peakDate = dates[0]
        var inDd = false; var trough = 1.0; var troughDate = ""
        for (i in 0 until n) {
            eq *= 1 + returns[i]
            val d = dates[i]
            if (eq >= peak) {
                if (inDd) {
                    eps += Episode(peakDate, troughDate, d, (trough / peak - 1) * 100, daysBetween(peakDate, troughDate), daysBetween(troughDate, d), false)
                    inDd = false
                }
                peak = eq; peakDate = d; trough = eq
            } else {
                if (!inDd) { inDd = true; trough = eq; troughDate = d }
                if (eq < trough) { trough = eq; troughDate = d }
            }
        }
        if (inDd) eps += Episode(peakDate, troughDate, "", (trough / peak - 1) * 100, daysBetween(peakDate, troughDate), null, true)
        return eps.filter { it.depth <= -minDepth }.sortedBy { it.depth }.take(top)
    }

    /** How far the last value is below the high and since when: percent (<= 0), peak date, days. */
    fun currentDrawdown(dates: List<String>, returns: DoubleArray): Triple<Double, String, Long> {
        val n = minOf(dates.size, returns.size)
        if (n < 2) return Triple(0.0, "", 0)
        var eq = 1.0; var peak = 1.0; var pd = dates[0]
        for (i in 0 until n) { eq *= 1 + returns[i]; if (eq >= peak) { peak = eq; pd = dates[i] } }
        return Triple((eq / peak - 1) * 100, pd, daysBetween(pd, dates[n - 1]))
    }

    private val MONTHS = listOf(tr("Januar"), tr("Februar"), tr("März"), "April", tr("Mai"), tr("Juni"), tr("Juli"), "August", "September", tr("Oktober"), "November", tr("Dezember"))

    /** German sentences: best / worst month, strongest and weakest calendar month on average, deepest fall, now (Format-HistorySummary). */
    fun summary(t: MonthTable, eps: List<Episode>, now: Triple<Double, String, Long>?): List<String> {
        val l = ArrayList<String>()
        fun sp(v: Double) = (if (v >= 0) "+" else "−") + Fmt.number(abs(v), 1) + " %"
        if (t.ok) {
            t.best?.let { l += tr("Bester Monat: {0} {1}  {2}", MONTHS[it.second - 1], it.first, sp(it.third)) }
            t.worst?.let { l += tr("Schlechtester Monat: {0} {1}  {2}", MONTHS[it.second - 1], it.first, sp(it.third)) }
            val valid = (0 until 12).filter { !t.avgByMonth[it].isNaN() }
            if (valid.isNotEmpty()) {
                val bi = valid.maxBy { t.avgByMonth[it] }; val wi = valid.minBy { t.avgByMonth[it] }
                l += tr("Im Schnitt stärkster Monat: {0} ({1}), schwächster: {2} ({3}).", MONTHS[bi], sp(t.avgByMonth[bi]), MONTHS[wi], sp(t.avgByMonth[wi]))
                l += tr("Mit wenigen Jahren sind solche Muster Zufall: nicht daraus handeln.")
            }
        }
        eps.firstOrNull()?.let { e ->
            l += tr("Tiefster Rückgang: {0} %, von {1} bis {2}, ", Fmt.number(e.depth, 1), e.peakDate, e.troughDate) +
                (if (e.open) tr("bis heute nicht aufgeholt.") else tr("{0} Tage bis zur Erholung.", e.daysRecover))
        }
        if (now != null) l += if (now.first >= -1e-9) tr("Jetzt: auf dem Höchststand der gewählten Zeit.")
        else tr("Jetzt: {0} % unter dem Höchststand vom {1} ({2} Tage).", Fmt.number(abs(now.first), 1), now.second, now.third)
        return l
    }
}
