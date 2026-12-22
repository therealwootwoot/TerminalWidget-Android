package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.data.ResearchData
import com.terminalwidget.core.*
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val expiryFormat = com.terminalwidget.core.I18n.dates("dd.MM.yy")
private fun expiryText(seconds: Long) = Instant.ofEpochSecond(seconds).atZone(ZoneOffset.UTC).format(expiryFormat)
private fun number(v: Double?, digits: Int = 2) = v?.takeIf { it.isFinite() }?.let { Fmt.number(it, digits) } ?: "–"
private fun percent(v: Double?, digits: Int = 1) = v?.takeIf { it.isFinite() }?.let { Fmt.number(it, digits) + " %" } ?: "–"

/** One expiry of a chain: summary figures, then the strikes around the price. */
@Composable
internal fun OptionAnalysis(chain: OptionChain, price: Double?, at: Instant, onExpiry: (Long) -> Unit) {
    val spot = chain.spot ?: price
    val shown = chain.contracts.minOf { it.expiry }
    val summary = remember(chain, spot, at) { spot?.let { OptionAnalytics.summary(chain.contracts, it, at) } }
    if (chain.expiries.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        chain.expiries.take(24).forEach { e -> Chip(expiryText(e), e == shown) { if (e != shown) onExpiry(e) } }
    }
    if (summary == null) Text(tr("Ohne Kurs des Basiswerts keine Auswertung."), style = TwType.Label, color = TwColors.Warn)
    else TwCard {
        Text(tr("Verfall {0} · noch {1} Tage", expiryText(shown), summary.days), style = TwType.BodyStrong)
        Spacer(Modifier.height(12.dp))
        StatGrid(listOf(
            Triple(tr("Basiswert"), Fmt.price(summary.spot) + " " + chain.currency.orEmpty(), TwColors.Text),
            Triple(tr("Implizite Vola am Geld"), percent(summary.atmIv?.times(100)), TwColors.Text),
            Triple(tr("Erwartete Bewegung"), summary.expectedMovePct?.let { "± " + percent(it) } ?: "–", TwColors.Text),
            Triple(tr("Spanne bis Verfall"), summary.expectedMove?.let { Fmt.price(summary.spot - it) + " – " + Fmt.price(summary.spot + it) } ?: "–", TwColors.Text),
            Triple(tr("Put/Call offen"), number(summary.putCallOpenInterest), TwColors.Text),
            Triple(tr("Put/Call Volumen"), number(summary.putCallVolume), TwColors.Text),
            Triple("Max Pain", summary.maxPain?.let(Fmt::price) ?: "–", TwColors.Text),
        ))
    }
    Text(tr("Modell für europäische Optionen ohne Zinsen und Dividenden, daher Näherung. Erwartete Bewegung = Preis von Call und Put am Geld. Kurse können verzögert sein. Keine Empfehlung."),
        style = TwType.Caption, color = TwColors.Muted)
    var side by remember { mutableIntStateOf(0) }
    val names = listOf("Call", "Put")
    Segmented(names, side, { side = it })
    val rows = remember(chain, spot, at, side) {
        chain.contracts.filter { it.side == names[side] && it.expiry == shown }
            .sortedBy { abs(it.strike - (spot ?: 0.0)) }.take(12).sortedBy { it.strike }
            .map { c -> spot?.let { OptionAnalytics.row(c, it, at) } ?: OptionRow(c, null, null, null, null) }
    }
    if (rows.isEmpty()) Text(tr("Keine Kontrakte für diese Seite."))
    rows.forEach { r ->
        val c = r.contract
        val inMoney = spot != null && (if (c.side == "Put") c.strike > spot else c.strike < spot)
        TwCard {
            Text("${c.side} · ${Fmt.price(c.strike)}" + if (inMoney) tr(" · im Geld") else "", style = TwType.BodyStrong)
            Text(c.symbol, color = TwColors.Muted, style = TwType.Caption)
            Spacer(Modifier.height(10.dp))
            StatGrid(listOf(
                Triple(tr("Geld / Brief"), listOf(c.bid, c.ask).joinToString(" / ") { it?.let(Fmt::price) ?: "–" }, TwColors.Text),
                Triple(tr("Letzter"), c.last?.let(Fmt::price) ?: "–", TwColors.Text),
                Triple(tr("Implizite Vola"), percent(r.iv?.times(100)), TwColors.Text),
                Triple("Break-even", r.breakEven?.let(Fmt::price) ?: "–", TwColors.Text),
                Triple("Delta", number(r.greeks?.delta), TwColors.Text),
                Triple("Gamma", number(r.greeks?.gamma, 4), TwColors.Text),
                Triple(tr("Theta je Tag"), number(r.greeks?.theta, 3), TwColors.Text),
                Triple(tr("Vega je Vola-Punkt"), number(r.greeks?.vega, 3), TwColors.Text),
                Triple(tr("Volumen"), number(c.volume, 0), TwColors.Text),
                Triple(tr("Offene Kontrakte"), number(c.openInterest, 0), TwColors.Text),
            ))
            Text(tr("Letzter Handel: ") + (c.time?.let(::marketStamp) ?: tr("unbekannt")), Modifier.padding(top = 10.dp), style = TwType.Caption, color = TwColors.Muted)
        }
    }
}

@Composable
internal fun AssetRiskView(r: AssetRisk) {
    TwCard {
        Text(tr("Rendite"), style = TwType.BodyStrong)
        Spacer(Modifier.height(12.dp))
        StatGrid(r.returns.map { (label, v) -> Triple(label, signedPct(v, 1), if (v >= 0) TwColors.Up else TwColors.Down) } +
            Triple(tr("Abstand zum Hoch"), percent(r.fromHigh), TwColors.Text))
    }
    TwCard {
        Text(tr("Risiko"), style = TwType.BodyStrong)
        Spacer(Modifier.height(12.dp))
        StatGrid(listOf(
            Triple(tr("Schwankung p.a."), percent(r.stats.vol), TwColors.Text),
            Triple(tr("Schwankung, 30 Tage"), percent(r.vol30), TwColors.Text),
            Triple(tr("Größter Rückgang"), percent(r.stats.maxDd), TwColors.Text),
            Triple(tr("Schlechtester Tag"), percent(r.stats.worstDay), TwColors.Text),
            Triple(tr("Tagesverlust 95 %"), percent(r.stats.var95), TwColors.Text),
            Triple(tr("Ø Verlust darüber"), percent(r.stats.es95), TwColors.Text),
            Triple(tr("Beta zu {0}", ResearchData.BENCHMARK), number(r.stats.beta), TwColors.Text),
            Triple(tr("Korrelation"), number(r.correlation), TwColors.Text),
            Triple(tr("Rendite / Risiko"), number(r.stats.sharpe), TwColors.Text),
        ))
    }
    Text(tr("Tageskurse vom {0} bis {1}, {2} Handelstage, in Handelswährung und ohne Dividenden. „Tagesverlust 95 %“ wurde nur an 5 % der Tage überschritten. {3} steht für den S&P 500. Vergangene Werte sind keine Prognose.", r.from, r.to, r.stats.days, ResearchData.BENCHMARK),
        style = TwType.Caption, color = TwColors.Muted)
}
