package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.AppViewModel
import com.terminalwidget.app.AnalysisFeature
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Risk
import kotlin.math.abs

private val YEARS = listOf(1, 3, 5)
private val RISK_BENCH = listOf("" to tr("Kein Vergleich"), "URTH" to "MSCI World", "^GSPC" to "S&P 500", "^GDAXI" to "DAX")

private fun pctOrDash(v: Double, d: Int = 1) = if (v.isNaN()) "–" else Fmt.number(v, d) + " %"
private fun numOrDash(v: Double, d: Int = 2) = if (v.isNaN()) "–" else Fmt.number(v, d)
private fun deD(d: String) = com.terminalwidget.core.I18n.date(d)

@Composable
private fun RiskHeader(data: AnalysisFeature.RiskData, onLoad: (Int, String, Boolean) -> Unit, bench: Boolean) {
    Segmented(YEARS.map { tr("{0} J", it) }, YEARS.indexOf(data.years).coerceAtLeast(0), { onLoad(YEARS[it], data.benchSymbol, false) })
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (bench) RISK_BENCH.forEach { (sym, label) -> Chip(label, sym == data.benchSymbol, color = TwColors.Violet) { onLoad(data.years, sym, false) } }
        Chip(tr("Neu laden"), false) { onLoad(data.years, data.benchSymbol, true) }
    }
    if (data.loading) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = TwColors.Accent, trackColor = TwColors.Card)
}

/** Today's depot weights on the price history (desktop Labor > Risiko). */
internal class RiskCalc(val matrix: Risk.Matrix, val stats: Risk.Stats, val values: List<Triple<String, Double, String>>)

internal fun calc(state: AppState, data: AnalysisFeature.RiskData): RiskCalc {
    val values = state.summary.positions.mapNotNull { p ->
        val v = p.marketValue ?: return@mapNotNull null
        if (v <= 0) null else Triple(p.position.ticker, v, (p.quote?.currency ?: p.position.currency).uppercase())
    }
    val series = data.prices + (data.bench?.let { mapOf(data.benchSymbol to it) } ?: emptyMap())
    val m = Risk.returnMatrix(series, maxDays = 252 * data.years + 10)
    val s = Risk.stats(m, values.groupBy { it.first }.mapValues { e -> e.value.sumOf { it.second } }, data.benchSymbol)
    return RiskCalc(m, s, values)
}

@Composable
fun RiskView(state: AppState, data: AnalysisFeature.RiskData, onLoad: (Int, String, Boolean) -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(state.activeDepot, state.positions.size) { onLoad(data.years, data.benchSymbol, false) }
    val base = state.base
    val c = remember(data, state.summary) { calc(state, data) }
    val s = c.stats
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RiskHeader(data, onLoad, bench = true)
        if (c.values.isEmpty()) {
            EmptyState(TwIcons.Chart, tr("Keine Positionen"), tr("Lege Positionen an, dann siehst du hier Schwankung, Verlustrisiko und Streuung."))
            return@Column
        }
        if (!s.ok) {
            if (data.loading || data.loadedAt == 0L) Skeleton(Modifier.fillMaxWidth().height(160.dp))
            else Text(s.error.ifEmpty { tr("Keine Kurse geladen.") }, style = TwType.Caption, color = TwColors.Warn)
        }
        val currencies = c.values.groupBy { it.third }.mapValues { e -> e.value.sumOf { it.second } }
        val findings = remember(c) { Risk.findings(c.values.map { it.first to it.second }, currencies, s.takeIf { it.ok }, base) }
        SectionHeader(tr("Auffällig"), Modifier.padding(top = 4.dp))
        TwCard {
            findings.forEachIndexed { i, (lvl, txt) ->
                if (i > 0) Spacer(Modifier.height(8.dp))
                Row {
                    Box(Modifier.padding(top = 6.dp).width(6.dp).height(6.dp).background(
                        when (lvl) { "WARN" -> TwColors.Warn; "OK" -> TwColors.Up; else -> TwColors.Accent }, RoundedCornerShape(3.dp)))
                    Spacer(Modifier.width(10.dp))
                    Text(txt, fontSize = 13.sp, color = TwColors.Text)
                }
            }
        }
        if (!s.ok) return@Column
        RiskComparison(c.matrix, s, data.benchSymbol, c.values.map { it.first }.toSet())
        val total = c.values.sumOf { it.second }
        SectionHeader(tr("Kennzahlen ({0} Kurstage)", s.days), Modifier.padding(top = 4.dp))
        TwCard {
            StatGrid(listOf(
                Triple(tr("Schwankung p.a."), pctOrDash(s.vol), TwColors.Text),
                Triple(tr("Rendite p.a."), if (s.annReturn.isNaN()) "–" else signedPct(s.annReturn, 1), if (s.annReturn.isNaN()) TwColors.Text else TwColors.forChange(s.annReturn)),
                Triple(tr("Schlechter Tag (VaR 95)"), "−" + pctOrDash(s.var95, 2), TwColors.Down),
                Triple(tr("Sehr schlechter Tag (VaR 99)"), "−" + pctOrDash(s.var99, 2), TwColors.Down),
                Triple(tr("Ø schlechteste 5 %"), "−" + pctOrDash(s.es95, 2), TwColors.Down),
                Triple(tr("VaR 95 in ") + base, if (s.var95.isNaN()) "–" else "−" + pMoney(s.var95 / 100 * total, base), TwColors.Down),
                Triple(tr("Größter Rückgang"), pctOrDash(s.maxDd), TwColors.Down),
                Triple(tr("Schlechtester Tag"), pctOrDash(s.worstDay, 2), TwColors.Down),
                Triple(tr("Schlechtester Monat"), pctOrDash(s.worstMonth), TwColors.Down),
                Triple(tr("Bester Tag"), "+" + pctOrDash(s.bestDay, 2), TwColors.Up),
                Triple(tr("Beta zum Vergleich"), numOrDash(s.beta), TwColors.Text),
                Triple(tr("Mittlere Korrelation"), numOrDash(s.avgCorr), TwColors.Text),
                Triple(tr("Streuungsfaktor"), numOrDash(s.divRatio), TwColors.Text),
                Triple("Sharpe / Sortino", numOrDash(s.sharpe) + " / " + numOrDash(s.sortino), TwColors.Text),
            ))
            Text(tr("VaR: Verlust an einem Tag, den nur 1 von 20 (bzw. 1 von 100) Tagen im Zeitraum überschritten hat. Streuungsfaktor über 1: die Positionen gleichen sich teilweise aus."),
                style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.padding(top = 12.dp))
        }

        SectionHeader(tr("Wer trägt das Risiko"), Modifier.padding(top = 4.dp))
        TwCard(padding = 12.dp) {
            Row(Modifier.fillMaxWidth()) {
                listOf(tr("Wert"), tr("Anteil"), tr("Schwank."), tr("Risiko"), "Beta").forEachIndexed { i, h ->
                    Text(h, color = TwColors.Muted, fontSize = 11.sp, textAlign = if (i == 0) TextAlign.Start else TextAlign.End,
                        modifier = if (i == 0) Modifier.weight(1.3f) else Modifier.weight(1f))
                }
            }
            s.rows.forEach { r ->
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(r.symbol, fontFamily = TwFonts.Num, color = TwColors.Text, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1.3f))
                    Text(Fmt.number(r.weight, 1) + " %", fontFamily = TwFonts.Num, color = TwColors.Text, fontSize = 12.sp, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                    Text(Fmt.number(r.vol, 0) + " %", fontFamily = TwFonts.Num, fontSize = 12.sp, color = TwColors.Muted, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                    Text(Fmt.number(r.riskShare, 1) + " %", fontFamily = TwFonts.Num, fontSize = 12.sp,
                        color = if (r.riskShare > r.weight * 1.3) TwColors.Warn else TwColors.Text, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                    Text(numOrDash(r.beta), fontFamily = TwFonts.Num, fontSize = 12.sp, color = TwColors.Muted, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                }
            }
            Text(tr("Risikoanteil: wie viel der Depotschwankung auf die Position entfällt. Gelb: deutlich mehr als ihr Anteil."),
                style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.padding(top = 10.dp))
        }

        val stress = remember(c) { Risk.stress(s, c.values, base) }
        if (stress.isNotEmpty()) {
            SectionHeader(tr("Was wäre wenn"), Modifier.padding(top = 4.dp))
            TwCard(padding = 12.dp) {
                stress.forEachIndexed { i, r ->
                    if (i > 0) Hairline(Modifier.padding(vertical = 6.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.name, color = TwColors.Text, fontSize = 13.sp)
                            Text(r.note, style = TwType.Caption, color = TwColors.Faint)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(signedPct(r.pct, 1), fontFamily = TwFonts.Num, fontSize = 13.sp, color = TwColors.forChange(r.pct))
                            Text(pSignedMoney(r.money, base), fontFamily = TwFonts.Num, fontSize = 11.sp, color = TwColors.Muted)
                        }
                    }
                }
            }
        }

        val corrSyms = s.rows.sortedByDescending { it.weight }.take(8).map { it.symbol }
        if (corrSyms.size >= 2) {
            val cm = remember(c) { Risk.correlationMatrix(c.matrix, corrSyms) }
            SectionHeader(tr("Wie gleich laufen die Werte (Korrelation)"), Modifier.padding(top = 4.dp))
            TwCard(padding = 12.dp) {
                Row {
                    Spacer(Modifier.width(56.dp))
                    corrSyms.forEach { Text(it.take(5), color = TwColors.Muted, fontSize = 9.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
                }
                corrSyms.forEachIndexed { i, a ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(a, color = TwColors.Muted, fontSize = 10.sp, maxLines = 1, modifier = Modifier.width(56.dp))
                        for (j in corrSyms.indices) {
                            val v = cm[i][j]
                            val col = if (v.isNaN() || i == j) Color.Transparent
                            else (if (v >= 0) TwColors.Warn else TwColors.Accent).copy(alpha = (0.1 + abs(v) * 0.6).toFloat())
                            Box(Modifier.weight(1f).height(24.dp).padding(1.5.dp).background(col, RoundedCornerShape(5.dp)), contentAlignment = Alignment.Center) {
                                Text(if (i == j || v.isNaN()) "" else Fmt.number(v, 2), color = TwColors.Text, fontSize = 9.sp, fontFamily = TwFonts.Num)
                            }
                        }
                    }
                }
                Text(tr("1 = laufen gleich, 0 = unabhängig, negativ = gegenläufig. Je niedriger, desto mehr bringt die Streuung."),
                    style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.padding(top = 8.dp))
            }
        }
        if (s.covered < 99.5) Text(tr("Ohne Kurse: ") + c.values.map { it.first }.filter { it !in data.prices }.joinToString(", "), style = TwType.Caption, color = TwColors.Warn)
        Text(tr("Berechnet mit den Gewichten von heute auf der Kursgeschichte, je Wert in seiner Handelswährung. Vergangenheit sagt nichts Sicheres über die Zukunft. Keine Anlageberatung."),
            style = TwType.Caption, color = TwColors.Faint)
        Spacer(Modifier.height(40.dp))
    }
}

private val MONTH_SHORT = listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")

/** Rückblick: month table, drawdown episodes, where the depot stands now (desktop 28.3). */
@Composable
fun HistoryView(state: AppState, data: AnalysisFeature.RiskData, onLoad: (Int, String, Boolean) -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(state.activeDepot, state.positions.size) { onLoad(data.years, data.benchSymbol, false) }
    val c = remember(data, state.summary) { calc(state, data) }
    val s = c.stats
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RiskHeader(data, onLoad, bench = false)
        if (!s.ok) {
            if (c.values.isEmpty()) EmptyState(TwIcons.Chart, tr("Keine Positionen"), tr("Lege Positionen an, dann siehst du hier, wie sich das Depot Monat für Monat entwickelt hätte."))
            else if (data.loading || data.loadedAt == 0L) Skeleton(Modifier.fillMaxWidth().height(200.dp))
            else Text(s.error, style = TwType.Caption, color = TwColors.Warn)
            return@Column
        }
        val table = remember(c) { Risk.monthlyTable(s.dates, s.portR) }
        val eps = remember(c) { Risk.drawdownEpisodes(s.dates, s.portR) }
        val now = remember(c) { Risk.currentDrawdown(s.dates, s.portR) }
        TwCard {
            Risk.summary(table, eps, now).forEachIndexed { i, l ->
                if (i > 0) Spacer(Modifier.height(6.dp))
                Text(l, fontSize = 13.sp, color = if (l.startsWith(tr("Mit wenigen"))) TwColors.Faint else TwColors.Text)
            }
        }
        if (table.ok) {
            SectionHeader(tr("Monate und Jahre"), Modifier.padding(top = 4.dp))
            TwCard(padding = 12.dp) {
                Row {
                    Spacer(Modifier.width(36.dp))
                    MONTH_SHORT.forEach { Text(it, color = TwColors.Muted, fontSize = 10.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
                    Text(tr("Jahr"), color = TwColors.Muted, fontSize = 10.sp, textAlign = TextAlign.End, modifier = Modifier.width(44.dp))
                }
                table.years.sortedByDescending { it.year }.forEach { y ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(y.year.toString().takeLast(2).let { "'$it" }, color = TwColors.Muted, fontSize = 11.sp, modifier = Modifier.width(36.dp))
                        y.months.forEach { v -> MonthCell(v, Modifier.weight(1f)) }
                        Text(signedNum(y.total, 1) + if (y.partial) "*" else "", fontFamily = TwFonts.Num, fontSize = 10.sp,
                            color = TwColors.forChange(y.total), textAlign = TextAlign.End, modifier = Modifier.width(44.dp))
                    }
                }
                Hairline(Modifier.padding(vertical = 6.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Ø", color = TwColors.Muted, fontSize = 11.sp, modifier = Modifier.width(36.dp))
                    table.avgByMonth.forEach { v -> MonthCell(v, Modifier.weight(1f)) }
                    Spacer(Modifier.width(44.dp))
                }
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Plus", color = TwColors.Muted, fontSize = 11.sp, modifier = Modifier.width(36.dp))
                    table.hitRate.forEach { v ->
                        Text(if (v.isNaN()) "" else Fmt.number(v, 0), fontSize = 9.sp, fontFamily = TwFonts.Num, color = TwColors.Muted,
                            textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.width(44.dp))
                }
                Text(tr("Monatsrenditen in %, mit den Gewichten von heute. Plus: Anteil der Jahre mit Gewinn in diesem Monat (%). * = Teiljahr."),
                    style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.padding(top = 8.dp))
            }
        }
        if (eps.isNotEmpty()) {
            SectionHeader(tr("Rückgänge (ab 3 %)"), Modifier.padding(top = 4.dp))
            TwCard(padding = 12.dp) {
                eps.forEachIndexed { i, e ->
                    if (i > 0) Hairline(Modifier.padding(vertical = 6.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(Fmt.number(e.depth, 1) + " %", fontFamily = TwFonts.Num, fontSize = 13.sp, color = TwColors.Down, modifier = Modifier.width(70.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${deD(e.peakDate)} → ${deD(e.troughDate)}", color = TwColors.Text, fontSize = 12.sp, fontFamily = TwFonts.Num)
                            Text(tr("{0} Tage abwärts, ", e.daysDown) + if (e.open) tr("noch nicht aufgeholt") else tr("{0} Tage zurück bis {1}", e.daysRecover, deD(e.recoverDate)),
                                style = TwType.Caption, color = if (e.open) TwColors.Warn else TwColors.Muted)
                        }
                    }
                }
            }
        }
        Text(tr("Rückblick mit dem Depot von heute: so hätte es sich entwickelt, wenn du diese Werte im ganzen Zeitraum gehalten hättest. Die echte Entwicklung mit Käufen und Verkäufen steht unter Entwicklung."),
            style = TwType.Caption, color = TwColors.Faint)
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun MonthCell(v: Double, modifier: Modifier) {
    val col = if (v.isNaN()) Color.Transparent else TwColors.forChange(v).copy(alpha = (0.15 + minOf(abs(v), 10.0) / 10 * 0.6).toFloat())
    Box(modifier.height(22.dp).padding(1.dp).background(col, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
        Text(if (v.isNaN()) "" else Fmt.number(v, if (abs(v) >= 10) 0 else 1), color = TwColors.Text, fontSize = 8.sp, fontFamily = TwFonts.Num, maxLines = 1)
    }
}
