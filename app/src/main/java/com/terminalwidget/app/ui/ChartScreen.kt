package com.terminalwidget.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.ChartState
import com.terminalwidget.core.Currency
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Portfolio
import com.terminalwidget.core.Timeframe

@Composable
fun ChartScreen(
    chart: ChartState,
    app: AppState,
    onTimeframe: (Timeframe) -> Unit,
    onAddToWatchlist: () -> Unit,
    onEditPosition: () -> Unit,
    onAlert: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = chart.series
    val quote = app.quotes[chart.symbol]
    val price = quote?.price ?: s?.price
    val cur = quote?.currency ?: s?.currency ?: ""
    // header shows the day change like the desktop widget; the chart compares to the range start
    val dayPct = quote?.changePct
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
        Text(quote?.name ?: s?.name ?: chart.symbol, color = TwColors.Muted, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(price?.let { Fmt.price(it) } ?: "–", fontSize = 30.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Text(" " + Currency.symbol(cur), fontSize = 16.sp, color = TwColors.Muted, modifier = Modifier.padding(bottom = 4.dp))
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                Text(dayPct?.let { Fmt.pct(it) } ?: "", color = TwColors.forChange(dayPct), fontFamily = FontFamily.Monospace)
                Text(quote?.change?.let { (if (it > 0) "+" else "") + Fmt.price(it) } ?: "", color = TwColors.forChange(dayPct), fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Timeframe.entries.forEach { tf ->
                FilterChip(selected = tf == chart.timeframe, onClick = { onTimeframe(tf) }, label = { Text(tf.label) })
            }
        }
        if (chart.loading) LinearProgressIndicator(Modifier.fillMaxWidth()) else Spacer(Modifier.height(4.dp))
        if (s != null) {
            val ref = if (chart.timeframe == Timeframe.D1) s.prevClose else s.bars.firstOrNull()?.close
            PriceChart(s.bars, ref, s.gmtOffset, chart.timeframe.intraday, Modifier.padding(vertical = 8.dp))
            val hi = s.bars.maxOfOrNull { it.close }
            val lo = s.bars.minOfOrNull { it.close }
            val first = ref
            val periodPct = if (first != null && first > 0) (s.bars.last().close - first) / first * 100 else null
            InfoCard(
                listOf(
                    "Zeitraum" to (periodPct?.let { Fmt.pct(it) } ?: "–"),
                    "Hoch" to (hi?.let { Fmt.price(it) } ?: "–"),
                    "Tief" to (lo?.let { Fmt.price(it) } ?: "–"),
                    "Vortag" to (quote?.prevClose?.let { Fmt.price(it) } ?: "–"),
                    "Börse" to s.exchange,
                    "Währung" to s.currency,
                ),
            )
        } else if (chart.error != null) {
            Text(chart.error, color = TwColors.Down, modifier = Modifier.padding(vertical = 16.dp))
        }

        val pos = app.positions.firstOrNull { it.ticker == chart.symbol }
        if (pos != null) {
            val v = Portfolio.value(pos, quote, app.fx, app.base)
            Spacer(Modifier.height(10.dp))
            InfoCard(
                listOf(
                    "Stück" to Fmt.number(pos.shares, if (pos.shares % 1.0 == 0.0) 0 else 4),
                    "Ø Kaufkurs" to Fmt.money(pos.avgPrice, pos.currency),
                    "Wert" to (v.marketValue?.let { Fmt.money(it, app.base) } ?: "–"),
                    "G/V" to (v.pnl?.let { Fmt.signedMoney(it, app.base) + (v.pnlPct?.let { p -> "  " + Fmt.pct(p) } ?: "") } ?: "–"),
                    "Heute" to (v.dayPnl?.let { Fmt.signedMoney(it, app.base) } ?: "–"),
                ),
                title = "Position",
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (chart.symbol !in app.watchlist) OutlinedButton(onClick = onAddToWatchlist) { Text("Zur Watchlist") }
            OutlinedButton(onClick = onEditPosition) { Text(if (pos != null) "Position" else "Position anlegen") }
            OutlinedButton(onClick = onAlert) { Text("Alarm") }
        }
    }
}

@Composable
fun InfoCard(rows: List<Pair<String, String>>, title: String? = null) {
    Card(colors = CardDefaults.cardColors(containerColor = TwColors.Card), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            if (title != null) Text(title, color = TwColors.Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
            rows.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    pair.forEach { (k, v) ->
                        Row(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(k, color = TwColors.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Text(v, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
