package com.terminalwidget.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AppState
import com.terminalwidget.core.*
import java.time.Instant
import kotlin.math.abs

@Composable
internal fun RegimeSummary(quotes: Map<String, Quote>, explain: Boolean = false) {
    val b = Intelligence.breadth(Markets.sectors, quotes, Instant.now().epochSecond)
    Text(b.regime ?: "Datenbasis zu klein", style = TwType.Headline, color = TwColors.forChange(b.mean))
    Text("↑ ${b.up}    ↓ ${b.down}    = ${b.flat}    ·    ${b.observed}/${b.total} Sektoren", style = TwType.Label)
    if (b.observed > 0) {
        StackBar(listOf(TwColors.Up to b.up.toDouble(), TwColors.Muted to b.flat.toDouble(), TwColors.Down to b.down.toDouble()),
            Modifier.padding(vertical = 8.dp))
    }
    Text("US-Sektor-ETFs · Ø Tag " + (b.mean?.let { signedPct(it) } ?: "–"), style = TwType.Caption, color = TwColors.Muted)
    if (explain) Text("Regelbasierte Einschätzung ab 9 von 11 Kursen (max. 24 h). Ein Trend erfordert mindestens zwei Drittel in derselben Richtung und einen gleichgerichteten Mittelwert.",
        style = TwType.Caption, color = TwColors.Muted)
}

@Composable
internal fun PortfolioInsight(state: AppState) {
    val summary = state.summary
    val values = remember(summary) {
        summary.positions.mapNotNull { p -> p.marketValue?.let { p.position.ticker to it } }
    }
    val count = Intelligence.effectivePositions(values)
    if (summary.incomplete > 0 || count == null) {
        Text("Vollständige Positionswerte erforderlich", style = TwType.Label, color = TwColors.Muted)
        return
    }
    val largest = values.groupBy { it.first }.mapValues { e -> e.value.sumOf { it.second } }.maxByOrNull { it.value } ?: return
    Text("${Fmt.number(count, 1)} effektive Positionen", style = TwType.Headline)
    Text("Größtes Gewicht · ${largest.key}   ${Fmt.number(100 * largest.value / values.sumOf { it.second }, 1)} %", style = TwType.Label)
    Text("Streuung nach Marktwert · ohne Cash und Korrelation", style = TwType.Caption, color = TwColors.Muted)
}

@Composable
internal fun RiskComparison(matrix: Risk.Matrix, stats: Risk.Stats, benchmark: String, positions: Set<String>) {
    val relative = remember(matrix, stats, benchmark) {
        matrix.r[benchmark]?.let { Intelligence.relative(stats.portR, it) }
    }
    val pair = remember(matrix, positions) { Intelligence.strongestPair(matrix.r.filterKeys { it in positions }) }
    TwCard {
        Text("Vergleich · $benchmark", style = TwType.BodyStrong)
        if (relative != null) {
            Stat("Tracking Error p.a.", Fmt.number(relative.trackingError) + " %")
            Stat("Ø Differenz pro Handelstag", signedNum(relative.excess) + " Basispunkte")
            Stat("Korrelation zum Index", relative.correlation?.let { Fmt.number(it) } ?: "–")
        } else Text("Keine gemeinsamen Indexdaten", style = TwType.Caption, color = TwColors.Muted)
        if (pair != null) Stat("Stärkster Gleich- oder Gegenlauf · ${pair.first} / ${pair.second}", Fmt.number(pair.third))
        Text("Historisch · heutige Gewichte · gemeinsame Handelstage · lokale Kurswährungen", style = TwType.Caption, color = TwColors.Muted)
    }
}

@Composable
internal fun TechnicalCard(model: ChartModel, comparisons: List<String>) {
    val reading = remember(model) { TrendStudy.evaluate(model.bars, Instant.now().epochSecond) }
    var expanded by remember { mutableStateOf(false) }
    TwCard(Modifier.padding(top = 12.dp), onClick = { expanded = !expanded }) {
        Text("Technik · " + if (expanded) "Weniger anzeigen" else "Berechnung anzeigen", style = TwType.Label, color = TwColors.Accent)
        if (reading == null) {
            Text("Mindestens 22 gültige Kursbalken erforderlich.", style = TwType.Caption, color = TwColors.Muted)
        } else {
            val score = reading.score
            val anomaly = reading.zScore?.let { abs(it) >= 3 } == true
            Text("Trendwert ${signedNum(score.toDouble(), 0)} / ±${reading.evidence.size}" +
                if (anomaly) " · Auffällige Bewegung" else "", style = TwType.Headline,
                color = if (anomaly) TwColors.Warn else TwColors.forChange(score.toDouble()))
            Text("Stand ${marketStamp(reading.time)} · Modellwert, keine Prognose", style = TwType.Caption, color = TwColors.Muted)
            if (expanded) {
                Text(reading.evidence.entries.joinToString("  ·  ") { (key, value) -> "$key ${signedNum(value.toDouble(), 0)}" },
                    style = TwType.Label)
                Text("Je ±1 für Kurs über/unter EMA, positives/negatives Momentum und RSI über 55/unter 45. Sonst 0.",
                    style = TwType.Caption, color = TwColors.Muted)
                Stat("EMA 20", Fmt.price(reading.ema))
                Stat("Momentum 10", signedPct(reading.momentum))
                Stat("RSI 14", reading.rsi?.let { Fmt.number(it) } ?: "–")
                Stat("Volatilität je Balken", Fmt.number(reading.volatility) + " %")
                Stat("Abweichung (z)", reading.zScore?.let { signedNum(it) } ?: "–")
                Text("Auffällig ab 3 Standardabweichungen der letzten Rendite vom Mittel der 20 vorherigen Balken. Ohne Streuung kein z-Wert.",
                    style = TwType.Caption, color = TwColors.Muted)
            }
        }
        comparisons.forEach { symbol ->
            val series = model.compare.find { it.symbol == symbol }?.closes
            val valid = series?.indices?.filter { it < model.bars.size && series[it].isFinite() && series[it] > 0 }.orEmpty()
            val out = if (series != null && valid.size > 1) {
                val i = valid.first()
                val j = valid.last()
                val spread = model.bars[j].close / model.bars[i].close - series[j] / series[i]
                signedNum(100 * spread) + " Pp."
            } else "–"
            Stat("Renditedifferenz zu $symbol · gemeinsamer Zeitraum", out)
        }
    }
}
