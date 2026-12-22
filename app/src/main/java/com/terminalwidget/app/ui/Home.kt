package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AppState
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.PortfolioSummary
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** "Guten Morgen" … by the hour. */
fun greeting(now: LocalDateTime = LocalDateTime.now()): String = when (now.hour) {
    in 5..10 -> tr("Guten Morgen")
    in 11..17 -> tr("Guten Tag")
    in 18..22 -> tr("Guten Abend")
    else -> tr("Gute Nacht")
}

fun todayLabel(now: LocalDateTime = LocalDateTime.now()): String =
    now.format(com.terminalwidget.core.I18n.dates("EEEE, d. MMMM"))

/**
 * The depot's value over the quotes' 5-day sparklines: each position's line scaled to its
 * current market value in the base currency, resampled to a common length and summed.
 */
fun depotSeries(sum: PortfolioSummary, points: Int = 60): List<Double> {
    val parts = sum.positions.mapNotNull { v ->
        val q = v.quote ?: return@mapNotNull null
        val mv = v.marketValue ?: return@mapNotNull null
        if (q.spark.size < 2 || q.price <= 0) return@mapNotNull null
        val f = mv / q.price
        List(points) { i ->
            val t = i.toDouble() * (q.spark.size - 1) / (points - 1)
            val a = q.spark[t.toInt()]
            val b = q.spark[minOf(t.toInt() + 1, q.spark.size - 1)]
            (a + (b - a) * (t - t.toInt())) * f
        }
    }
    if (parts.isEmpty()) return emptyList()
    val missing = sum.marketValue - sum.positions.filter { v -> v.quote?.spark?.size ?: 0 >= 2 }.sumOf { it.marketValue ?: 0.0 }
    return List(points) { i -> parts.sumOf { it[i] } + missing }.let { it.dropLast(1) + sum.marketValue }
}

/** Depot summary on the start screen: value, today, 5-day line you can scrub. Tap opens the depot. */
@Composable
fun DepotHeroCard(state: AppState, onOpen: () -> Unit, modifier: Modifier = Modifier, chart: Dp = 96.dp) {
    val sum = state.summary
    val series = remember(sum) { depotSeries(sum) }
    var scrub by remember { mutableStateOf<Int?>(null) }
    val shown = scrub?.let { series.getOrNull(it) } ?: sum.marketValue
    val first = series.firstOrNull()
    val fiveDay = first?.takeIf { it > 0 }?.let { (sum.marketValue - it) / it * 100 }
    val color = TwColors.forChange(if (series.size > 1) series.last() - series.first() else sum.dayPnl).let { if (it == TwColors.Muted) TwColors.Accent else it }
    TwCard(modifier, onClick = onOpen, padding = 0.dp) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (state.depots.isNotEmpty()) state.depotName.uppercase() + (if (sum.incomplete > 0) tr(" · TEILSUMME") else "") else if (sum.incomplete > 0) tr("DEPOT · TEILSUMME") else tr("DEPOTWERT"),
                    Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TwType.Overline, color = TwColors.Muted)
                PrivacyToggle(Modifier.padding(start = 2.dp))
                Spacer(Modifier.weight(1f))
                Text(if (scrub != null) scrubLabel(scrub!!, series.size) else tr("5 Tage") + (fiveDay?.let { "  " + signedPct(it, 1) } ?: ""),
                    style = TwType.Caption, color = if (scrub == null && fiveDay != null) TwColors.forChange(fiveDay) else TwColors.Faint, maxLines = 1)
            }
            Spacer(Modifier.height(6.dp))
            LiveAmount(shown, "depot ${state.activeDepot}", TwType.Hero, still = scrub != null) { pMoney(it, sum.base) }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChangePill(sum.dayPct)
                Spacer(Modifier.width(8.dp))
                Text((if (sum.dayPnl >= 0) "+" else "−") + pMoney(abs(sum.dayPnl), sum.base) + tr(" heute"), style = TwType.Label,
                    color = TwColors.forChange(sum.dayPnl), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (series.size > 1) {
            HeroChart(series, color, Modifier.fillMaxWidth().height(chart).padding(top = 12.dp).named(tr("Verlauf des Depotwerts")), onScrub = { scrub = it })
        } else Spacer(Modifier.height(18.dp))
    }
}

private fun scrubLabel(i: Int, n: Int): String {
    val hoursBack = ((n - 1 - i).toDouble() / (n - 1) * 5 * 6.5).toInt() // ~5 trading days of 6.5 h
    return when {
        hoursBack <= 0 -> tr("Jetzt")
        hoursBack < 7 -> tr("vor {0} Std.", hoursBack)
        else -> (hoursBack / 6.5).toInt().coerceAtLeast(1).let { if (it == 1) tr("vor 1 Tag") else tr("vor {0} Tagen", it) }
    }
}

/** The day's biggest movers of the watchlist as small cards. */
@Composable
fun MoversRow(state: AppState, onOpen: (String) -> Unit) {
    val movers = remember(state.watchlist, state.quotes) {
        state.watchlist.mapNotNull { s -> state.quotes[s]?.takeIf { it.changePct != null } }
            .sortedByDescending { abs(it.changePct!!) }.take(5)
    }
    if (movers.size < 2) return
    Column {
        SectionHeader(tr("Größte Bewegungen heute"), Modifier.padding(horizontal = 16.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(movers, key = { it.symbol }) { q ->
                TwCard(Modifier.width(150.dp), onClick = { onOpen(q.symbol) }, padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TickerAvatar(q.symbol, 30.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(q.symbol, style = TwType.Label, color = TwColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(12.dp))
                    Sparkline(q.spark, TwColors.forChange(q.changePct), Modifier.fillMaxWidth().height(34.dp), baseline = q.prevClose)
                    Spacer(Modifier.height(10.dp))
                    LiveText(Fmt.price(q.price), q.price, TwType.Num)
                    Text(q.changePct?.let { signedPct(it) } ?: "", style = TwType.Label, color = TwColors.forChange(q.changePct))
                }
            }
        }
    }
}
