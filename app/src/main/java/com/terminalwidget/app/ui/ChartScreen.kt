package com.terminalwidget.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.ChartState
import com.terminalwidget.core.ChartOptions
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.MarketState
import com.terminalwidget.core.Portfolio
import com.terminalwidget.core.Timeframe

@Composable
fun ChartScreen(
    chart: ChartState,
    app: AppState,
    onTimeframe: (Timeframe) -> Unit,
    onOptions: (ChartOptions) -> Unit,
    onAddToWatchlist: () -> Unit,
    onEditPosition: () -> Unit,
    onAlert: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = chart.series
    val quote = app.quotes[chart.symbol]
    val price = quote?.price ?: s?.price
    val cur = quote?.currency ?: s?.currency ?: ""
    val dayPct = quote?.changePct
    val o = chart.options
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp)) {
        // live price line, as in the desktop header
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(quote?.name ?: s?.name ?: chart.symbol, color = TwColors.Muted, fontSize = 12.sp, maxLines = 1)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(price?.let { Fmt.price(it) } ?: "–", fontSize = 28.sp, fontWeight = FontWeight.Bold, fontFamily = TwFonts.Num)
                    Text(" $cur", fontSize = 13.sp, color = TwColors.Muted, modifier = Modifier.padding(bottom = 4.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.padding(bottom = 2.dp)) {
                        Text(
                            (quote?.change?.let { (if (it >= 0) "+" else "") + Fmt.price(it) + "  " } ?: "") + (dayPct?.let { Fmt.pct(it) } ?: ""),
                            color = TwColors.forChange(dayPct), fontFamily = TwFonts.Num, fontSize = 14.sp,
                        )
                    }
                }
                val ext = quote?.extPrice
                if (quote != null && ext != null) {
                    val ep = quote.extPct
                    Text(
                        (if (quote.extSession == "PRE") "Vorbörse " else "Nachbörse ") + Fmt.price(ext) + "  " + Fmt.pct(ep ?: 0.0),
                        color = TwColors.forChange(ep), fontSize = 12.sp, fontFamily = TwFonts.Num,
                    )
                }
            }
            val ms = quote?.tp?.state(System.currentTimeMillis() / 1000)
            if (ms != null) MarketBadge(ms)
        }
        Spacer(Modifier.height(6.dp))

        // timeframe buttons 1T..5J and chart options (desktop toolbar)
        // timeframes as one segmented bar across the full width
        Row(Modifier.fillMaxWidth().border(1.dp, TwColors.Border, RoundedCornerShape(6.dp)).background(TwColors.Card, RoundedCornerShape(6.dp)).padding(2.dp)) {
            Timeframe.entries.forEach { tf ->
                val on = tf == chart.timeframe
                Box(
                    Modifier.weight(1f).background(if (on) TwColors.Accent.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(4.dp))
                        .clickable { onTimeframe(tf) }.padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(tf.label, color = if (on) TwColors.Accent else TwColors.Muted, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ToolButton(o.type.label, true) { onOptions(o.copy(type = o.type.next())) }
            Spacer(Modifier.width(4.dp))
            ToolButton("SMA", o.showSma, TwColors.Sma20) { onOptions(o.copy(showSma = !o.showSma)) }
            ToolButton("VWAP", o.showVwap, TwColors.Vwap) { onOptions(o.copy(showVwap = !o.showVwap)) }
            ToolButton("BB", o.showBollinger) { onOptions(o.copy(showBollinger = !o.showBollinger)) }
            ToolButton("RSI", o.showRsi) { onOptions(o.copy(showRsi = !o.showRsi)) }
            ToolButton("Vol", o.showVolume) { onOptions(o.copy(showVolume = !o.showVolume)) }
            ToolButton("Ext", o.showExtended) { onOptions(o.copy(showExtended = !o.showExtended)) }
            ToolButton("Vortag", o.showPrevClose) { onOptions(o.copy(showPrevClose = !o.showPrevClose)) }
        }
        if (chart.loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp)) else Spacer(Modifier.height(8.dp))

        val model = chart.model
        if (model != null && s != null) {
            TerminalChart(model, o, chart.timeframe, s.tp, s.gmtOffset, height = if (o.showRsi) 400.dp else 320.dp)
            Spacer(Modifier.height(8.dp))
            val hi = model.bars.maxOf { it.high }
            val lo = model.bars.minOf { it.low }
            val periodPct = model.basePrice.takeIf { it > 0 }?.let { (model.bars.last().close - it) / it * 100 }
            InfoCard(
                listOf(
                    "Zeitraum" to (periodPct?.let { Fmt.pct(it) } ?: "–"),
                    "Hoch / Tief" to "${Fmt.price(hi)} / ${Fmt.price(lo)}",
                    "Vortag" to (quote?.prevClose?.let { Fmt.price(it) } ?: "–"),
                    "RSI 1h" to (quote?.rsi?.let { Fmt.number(it, 1) } ?: "–"),
                    "52W" to (quote?.let { q ->
                        val l52 = q.low52
                        val h52 = q.high52
                        if (l52 != null && h52 != null) "${Fmt.price(l52)} – ${Fmt.price(h52)}" else null
                    } ?: "–"),
                    "Börse" to s.exchange,
                ),
            )
        } else if (chart.error != null) {
            Text(chart.error, color = TwColors.Down, modifier = Modifier.padding(vertical = 16.dp))
        }

        val pos = app.positions.firstOrNull { it.ticker == chart.symbol }
        if (pos != null) {
            val v = Portfolio.value(pos, quote, app.fx, app.base)
            Spacer(Modifier.height(8.dp))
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
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (chart.symbol !in app.watchlist) OutlinedButton(onClick = onAddToWatchlist, modifier = Modifier.weight(1f)) { Text("Watchlist", maxLines = 1) }
            OutlinedButton(onClick = onEditPosition, modifier = Modifier.weight(1f)) { Text("Position", maxLines = 1) }
            OutlinedButton(onClick = onAlert, modifier = Modifier.weight(1f)) { Text("Alarm", maxLines = 1) }
        }
        Spacer(Modifier.height(16.dp))
    }
}

fun marketColor(ms: MarketState): Color = when (ms) {
    MarketState.REGULAR, MarketState.OPEN24 -> TwColors.Up
    MarketState.PRE -> TwColors.Warn
    MarketState.POST -> TwColors.Violet
    MarketState.CLOSED -> TwColors.Muted
}

@Composable
fun MarketBadge(ms: MarketState) {
    val c = marketColor(ms)
    Box(Modifier.background(c.copy(alpha = 0.15f), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(ms.short, color = c, fontSize = 12.sp, fontFamily = TwFonts.Num)
    }
}

/** Flat toolbar button like Style-FlatButton (card background, border, accent when active). */
@Composable
fun ToolButton(label: String, active: Boolean, activeColor: Color = TwColors.Accent, onClick: () -> Unit) {
    Box(
        Modifier
            .background(if (active) activeColor.copy(alpha = 0.16f) else TwColors.Card, RoundedCornerShape(4.dp))
            .border(1.dp, if (active) activeColor.copy(alpha = 0.7f) else TwColors.Border, RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(label, color = if (active) activeColor else TwColors.Muted, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
fun InfoCard(rows: List<Pair<String, String>>, title: String? = null) {
    Card(colors = CardDefaults.cardColors(containerColor = TwColors.Card), shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp)) {
            if (title != null) Text(title, color = TwColors.Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
            // label above value, two tiles per line: nothing wraps on a phone
            rows.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    pair.forEach { (k, v) ->
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(k, color = TwColors.Muted, fontSize = 11.sp, maxLines = 1)
                            Text(v, fontSize = 14.sp, fontFamily = TwFonts.Num, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
