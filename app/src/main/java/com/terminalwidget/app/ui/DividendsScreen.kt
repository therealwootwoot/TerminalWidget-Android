package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.AppViewModel
import com.terminalwidget.app.AnalysisFeature
import com.terminalwidget.core.Dividends
import com.terminalwidget.core.Fmt
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Dividend center: expected income of the next 12 months, ex-dates, yield per position. */
@Composable
fun DividendsView(state: AppState, data: AnalysisFeature.DividendState, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    if (state.positions.isEmpty()) {
        EmptyState(TwIcons.Wallet, tr("Noch keine Positionen"), tr("Sobald du Positionen im Depot hast, siehst du hier erwartete Dividenden, Ex-Tage und Renditen."), modifier.padding(top = 40.dp))
        return
    }
    val c = data.center
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        if (c == null) {
            if (data.failed) {
                EmptyState(TwIcons.Wallet, tr("Keine Daten"), tr("Die Dividenden-Historie konnte nicht geladen werden. Zum Aktualisieren herunterziehen."), Modifier.padding(top = 40.dp))
            } else {
                Skeleton(Modifier.fillMaxWidth().height(150.dp))
                Spacer(Modifier.height(14.dp))
                Skeleton(Modifier.fillMaxWidth().height(140.dp))
                Spacer(Modifier.height(14.dp))
                Skeleton(Modifier.fillMaxWidth().height(220.dp))
            }
            return@Column
        }
        DividendHero(c, state.base)
        if (c.annual > 0) {
            SectionHeader(tr("Nächste 12 Monate"))
            TwCard { ForecastBars(c.months, state.base) }
        }
        if (c.upcoming.isNotEmpty()) {
            SectionHeader(tr("Nächste Ex-Tage"))
            TwCard(padding = 0.dp) {
                val list = c.upcoming.take(8)
                list.forEachIndexed { i, p ->
                    if (i > 0) Hairline(start = 56.dp)
                    ExRow(p, state.base, onClick = { onOpen(p.ticker) })
                }
            }
        }
        if (c.holdings.isNotEmpty()) {
            SectionHeader(tr("Nach Position"))
            TwCard(padding = 0.dp) {
                c.holdings.forEachIndexed { i, h ->
                    if (i > 0) Hairline(start = 56.dp)
                    HoldingRow(h, c.annual, state.base, onClick = { onOpen(h.ticker) })
                }
            }
        }
        if (c.withoutDividend.isNotEmpty()) {
            Text(tr("Ohne Dividende in den letzten 12 Monaten: ") + c.withoutDividend.joinToString(", "), style = TwType.Caption, color = TwColors.Muted,
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 14.dp))
        }
        Text(
            tr("Schätzung: Jede Ausschüttung der letzten 12 Monate wird ein Jahr später mit deinen heutigen Stücken wiederholt, brutto vor Quellensteuer, zu heutigen Wechselkursen. ") +
                tr("Ex-Tage sind daraus abgeleitet, die Zahlung folgt meist einige Tage bis Wochen später."),
            style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.padding(horizontal = 4.dp, vertical = 16.dp),
        )
        Spacer(Modifier.height(80.dp))
    }
}

@Composable
private fun DividendHero(c: Dividends.Center, base: String) {
    TwCard {
        Text(tr("Erwartet in 12 Monaten"), style = TwType.Caption, color = TwColors.Muted)
        Spacer(Modifier.height(2.dp))
        HeroAmount(pMoney(c.annual, base), TwType.Hero)
        Text(tr("≈ {0} pro Monat, brutto", pMoney(c.annual / 12, base)), style = TwType.Label, color = TwColors.Muted)
        Spacer(Modifier.height(16.dp))
        StatGrid(
            listOf(
                Triple(tr("Dividendenrendite"), c.yieldPct?.let { Fmt.number(it, 2) + " %" } ?: "–", TwColors.Text),
                Triple(tr("Rendite auf Einstand"), c.yocPct?.let { Fmt.number(it, 2) + " %" } ?: "–", TwColors.Up),
                Triple(tr("Erhalten, 12 Monate"), pMoney(c.received12m, base), TwColors.Text),
                Triple(tr("Erhalten {0}", LocalDate.now().year), pMoney(c.receivedThisYear, base), TwColors.Text),
            ),
        )
    }
}

/** Twelve month bars starting this month, amounts under the strongest month. */
@Composable
private fun ForecastBars(months: List<Pair<java.time.YearMonth, Double>>, base: String) {
    val max = months.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: return
    val top = months.maxBy { it.second }
    Row(verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(tr("Stärkster Monat"), style = TwType.Caption, color = TwColors.Muted)
            Text(top.first.month.getDisplayName(TextStyle.FULL, com.terminalwidget.core.I18n.locale) + " " + top.first.year, style = TwType.Label, color = TwColors.Text)
        }
        Text(pMoney(top.second, base), style = TwType.Num, color = TwColors.Up)
    }
    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        months.forEachIndexed { i, (ym, v) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                val h = (v / max * 66).toFloat().coerceAtLeast(if (v > 0) 3f else 2f)
                Box(
                    Modifier.fillMaxWidth().height(h.dp).background(
                        if (v > 0) TwColors.Up.copy(alpha = if (v == max) 1f else 0.55f) else TwColors.Stroke,
                        RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp),
                    ),
                )
                Spacer(Modifier.height(5.dp))
                val label = ym.month.getDisplayName(TextStyle.NARROW, com.terminalwidget.core.I18n.locale)
                Text(label, style = TwType.Caption.copy(fontSize = 10.sp), color = if (i == 0) TwColors.Accent else if (v > 0) TwColors.Muted else TwColors.Faint)
            }
        }
    }
}

private val dayFmt = com.terminalwidget.core.I18n.dates("dd.MM.yy")

@Composable
private fun ExRow(p: Dividends.Payment, base: String, onClick: () -> Unit) {
    val days = ChronoUnit.DAYS.between(LocalDate.now(), p.exDate)
    val soon = days <= 7
    Row(Modifier.fillMaxWidth().pressable(onClick).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        TickerAvatar(p.ticker, 30.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.ticker, style = TwType.BodyStrong, color = TwColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                tr("Ex-Tag ≈ {0} · ", p.exDate.format(dayFmt)) + when (days) { 0L -> tr("heute"); 1L -> tr("morgen"); else -> tr("in {0} Tagen", days) },
                style = TwType.Caption, color = if (soon) TwColors.Warn else TwColors.Muted,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(pMoney(p.amount, base), style = TwType.Num, color = TwColors.Up)
            Text(Fmt.money(p.perShare, p.currency, 4).trimZeros() + tr(" je Stück"), style = TwType.Caption, color = TwColors.Muted)
        }
    }
}

@Composable
private fun HoldingRow(h: Dividends.Holding, total: Double, base: String, onClick: () -> Unit) {
    val freq = when (h.payments) { 1 -> tr("jährlich"); 2 -> tr("halbjährlich"); 3, 4 -> tr("quartalsweise"); in 10..13 -> tr("monatlich"); else -> tr("{0}× im Jahr", h.payments) }
    Column(Modifier.fillMaxWidth().pressable(onClick).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TickerAvatar(h.ticker, 30.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(h.ticker, style = TwType.BodyStrong, color = TwColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tr("{0} · {1} je Stück", freq, Fmt.money(h.perShare, h.currency, 4).trimZeros()), style = TwType.Caption, color = TwColors.Muted, maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(pMoney(h.annual, base), style = TwType.Num, color = TwColors.Text)
                Text(
                    (h.yieldPct?.let { Fmt.number(it, 2) + " %" } ?: "–") + " · YoC " + (h.yocPct?.let { Fmt.number(it, 2) + " %" } ?: "–"),
                    style = TwType.Caption, color = TwColors.Muted, textAlign = TextAlign.End,
                )
            }
        }
        if (total > 0) {
            Spacer(Modifier.height(8.dp))
            StackBar(listOf(TwColors.Up to h.annual / total, TwColors.Stroke to (1 - h.annual / total)), Modifier.padding(start = 42.dp), height = 4.dp)
        }
    }
}

/** "0,2400 USD" -> "0,24 USD" */
private fun String.trimZeros(): String = Regex.escape(Fmt.decimalSeparator.toString()).let { d ->
    replace(Regex("($d\\d*?[1-9])0+(?=\\D|$)"), "$1").replace(Regex("${d}0+(?=\\D|$)"), "")
}
