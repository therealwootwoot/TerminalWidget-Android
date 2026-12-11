package com.terminalwidget.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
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
    onFullscreen: (() -> Unit)? = null,
    onMeta: (() -> Unit)? = null,
    onCompare: ((String) -> Unit)? = null,
) {
    var compareSheet by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val s = chart.series
    val quote = app.quotes[chart.symbol]
    val price = quote?.price ?: s?.price
    val cur = quote?.currency ?: s?.currency ?: ""
    val dayPct = quote?.changePct
    val o = chart.options
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        // hero price, as in the desktop header
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Top) {
            TickerAvatar(chart.symbol, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    HeroAmount(price?.let { Fmt.price(it) } ?: "–", TwType.Hero)
                    Text(" $cur", style = TwType.Label, color = TwColors.Muted, modifier = Modifier.padding(bottom = 6.dp))
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ChangePill(dayPct)
                    quote?.change?.let {
                        Spacer(Modifier.width(8.dp))
                        Text(signedNum(it, Fmt.priceDecimals(kotlin.math.abs(price ?: it))), style = TwType.Label, color = TwColors.forChange(it))
                    }
                    Spacer(Modifier.weight(1f))
                    val ms = quote?.tp?.state(System.currentTimeMillis() / 1000)
                    if (ms != null) MarketBadge(ms)
                }
                val ext = quote?.extPrice
                if (quote != null && ext != null) {
                    val ep = quote.extPct
                    Text(
                        (if (quote.extSession == "PRE") "Vorbörse  " else "Nachbörse  ") + Fmt.price(ext) + "  " + (ep?.let { signedPct(it) } ?: ""),
                        style = TwType.Caption, color = TwColors.forChange(ep), modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        val model = chart.model
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(TwColors.Panel)) {
            if (model != null && s != null && model.bars.isNotEmpty()) {
                TerminalChart(model, o, chart.timeframe, s.tp, s.gmtOffset, height = if (o.showRsi) 400.dp else 320.dp,
                    levels = chartLevels(app, chart.symbol, s.currency), earnings = app.events[chart.symbol]?.earningsDate?.takeIf { it.isNotEmpty() })
            } else if (chart.error != null) {
                Box(Modifier.fillMaxWidth().height(320.dp), contentAlignment = Alignment.Center) {
                    EmptyState(TwIcons.Chart, "Chart nicht verfügbar", chart.error)
                }
            } else {
                Skeleton(Modifier.fillMaxWidth().height(320.dp))
            }
            androidx.compose.animation.AnimatedVisibility(chart.loading && model != null, Modifier.align(Alignment.TopCenter)) {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = TwColors.Accent, trackColor = Color.Transparent)
            }
        }
        Spacer(Modifier.height(12.dp))
        Segmented(Timeframe.entries.map { it.label }, Timeframe.entries.indexOf(chart.timeframe), { onTimeframe(Timeframe.entries[it]) })
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onFullscreen != null) Chip("Vollbild", false, color = TwColors.Accent) { onFullscreen() }
            Chip(o.type.label, true, color = TwColors.Text) { onOptions(o.copy(type = o.type.next())) }
            Box(Modifier.width(1.dp).height(20.dp).background(TwColors.Stroke))
            Chip("SMA", o.showSma, color = TwColors.Sma20) { onOptions(o.copy(showSma = !o.showSma)) }
            Chip("VWAP", o.showVwap, color = TwColors.Vwap) { onOptions(o.copy(showVwap = !o.showVwap)) }
            Chip("Bollinger", o.showBollinger) { onOptions(o.copy(showBollinger = !o.showBollinger)) }
            Chip("RSI", o.showRsi, color = TwColors.Violet) { onOptions(o.copy(showRsi = !o.showRsi)) }
            Chip("Volumen", o.showVolume) { onOptions(o.copy(showVolume = !o.showVolume)) }
            Chip("Vor-/Nachbörse", o.showExtended, color = TwColors.Warn) { onOptions(o.copy(showExtended = !o.showExtended)) }
            Chip("Vortag", o.showPrevClose) { onOptions(o.copy(showPrevClose = !o.showPrevClose)) }
            Chip("Log", o.logScale) { onOptions(o.copy(logScale = !o.logScale)) }
            Chip("Termine", o.showEvents, color = TwColors.Warn) { onOptions(o.copy(showEvents = !o.showEvents)) }
        }
        if (onCompare != null) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip(if (chart.compareList.isEmpty()) "Vergleichen mit …" else "+ Vergleich", false, color = TwColors.Accent) { compareSheet = true }
                chart.compareList.forEach { c -> Chip("$c  ✕", true, color = TwColors.Muted) { onCompare(c) } }
            }
        }

        // actions
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (chart.symbol !in app.watchlist) SecondaryButton("Watchlist", onAddToWatchlist, Modifier.weight(1f), icon = TwIcons.Watchlist)
            SecondaryButton("Position", onEditPosition, Modifier.weight(1f), icon = TwIcons.Depot)
            SecondaryButton("Alarm", onAlert, Modifier.weight(1f), icon = TwIcons.Bell)
        }

        if (model != null && s != null && model.bars.isNotEmpty()) {
            val hi = model.bars.maxOf { it.high }
            val lo = model.bars.minOf { it.low }
            val periodPct = model.basePrice.takeIf { it > 0 }?.let { (model.bars.last().close - it) / it * 100 }
            SectionHeader("Kennzahlen")
            InfoCard(
                listOf(
                    Triple("Zeitraum ${chart.timeframe.label}", periodPct?.let { signedPct(it) } ?: "–", TwColors.forChange(periodPct)),
                    Triple("Vortag", quote?.prevClose?.let { Fmt.price(it) } ?: "–", TwColors.Text),
                    Triple("Hoch", Fmt.price(hi), TwColors.Text),
                    Triple("Tief", Fmt.price(lo), TwColors.Text),
                    Triple("52W Hoch", quote?.high52?.let { Fmt.price(it) } ?: "–", TwColors.Text),
                    Triple("52W Tief", quote?.low52?.let { Fmt.price(it) } ?: "–", TwColors.Text),
                    Triple("RSI 1h", quote?.rsi?.let { Fmt.number(it, 1) } ?: "–", quote?.rsi?.let { if (it >= 70) TwColors.Down else if (it <= 30) TwColors.Up else TwColors.Text } ?: TwColors.Text),
                    Triple("Börse", s.exchange.ifBlank { "–" }, TwColors.Text),
                ),
            )
            val l52 = quote?.low52
            val h52 = quote?.high52
            if (quote != null && l52 != null && h52 != null && h52 > l52) RangeBar(l52, h52, quote.price)
        }

        // own target, note and dates (desktop: Zielkurs, Notiz, Termine)
        val tgt = app.targets[chart.symbol]
        val note = app.notes[chart.symbol]
        val ev = app.events[chart.symbol]
        if (onMeta != null) {
            SectionHeader("Zielkurs, Notiz und Termine", action = if (tgt == null && note == null) "Anlegen" else "Bearbeiten", onAction = onMeta)
            TwCard {
                val dist = tgt?.let { com.terminalwidget.core.TickerMeta.targetDistPct(it, quote, app.fx) }
                StatGrid(listOf(
                    Triple("Eigener Zielkurs", tgt?.let { pMoney(it.price, it.currency) } ?: "–", TwColors.Text),
                    Triple("Abstand", dist?.let { signedPct(it, 1) } ?: "–", TwColors.forChange(dist)),
                    Triple("Quartalszahlen", ev?.earningsDate?.takeIf { it.isNotEmpty() }?.let { deDate(it) + (com.terminalwidget.core.Events.earningsBadge(it, windowDays = 30)?.let { b -> " ($b)" } ?: "") } ?: "–", TwColors.Text),
                    Triple("Ex-Tag", ev?.exDividendDate?.takeIf { it.isNotEmpty() }?.let { deDate(it) } ?: "–", TwColors.Text),
                ))
                if (note != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(note.text, style = TwType.Body, color = TwColors.Text)
                    if (note.updated.isNotBlank()) Text("Notiz vom ${note.updated}", style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }

        val pos = app.positions.firstOrNull { it.ticker == chart.symbol }
        if (pos != null) {
            val v = Portfolio.value(pos, quote, app.fx, app.base)
            SectionHeader("Deine Position", action = "Bearbeiten", onAction = onEditPosition)
            InfoCard(
                listOf(
                    Triple("Wert", v.marketValue?.let { pMoney(it, app.base) } ?: "–", TwColors.Text),
                    Triple("G/V", v.pnl?.let { pSignedMoney(it, app.base) } ?: "–", TwColors.forChange(v.pnl)),
                    Triple("Stück", Fmt.number(pos.shares, if (pos.shares % 1.0 == 0.0) 0 else 4), TwColors.Text),
                    Triple("Rendite", v.pnlPct?.let { signedPct(it) } ?: "–", TwColors.forChange(v.pnlPct)),
                    Triple("Ø Kaufkurs", pMoney(pos.avgPrice, pos.currency), TwColors.Text),
                    Triple("Heute", v.dayPnl?.let { pSignedMoney(it, app.base) } ?: "–", TwColors.forChange(v.dayPnl)),
                ),
            )
        }
        Spacer(Modifier.height(32.dp))
    }
    if (compareSheet && onCompare != null) CompareSheet(chart.symbol, chart.compareList, app, onDismiss = { compareSheet = false }) { onCompare(it); compareSheet = false }
}

/** "yyyy-MM-dd" -> "dd.MM.yyyy" */
fun deDate(iso: String): String = if (iso.length >= 10) "${iso.substring(8, 10)}.${iso.substring(5, 7)}.${iso.substring(0, 4)}" else iso

/** The own price target as a line in the chart currency. */
fun chartLevels(app: AppState, symbol: String, currency: String): List<Pair<Double, String>> =
    listOfNotNull(app.targets[symbol]?.let { t -> com.terminalwidget.core.TickerMeta.targetInQuote(t, currency, app.fx)?.let { it to "Ziel" } })

/** Up to 3 tickers drawn as % lines from the chart start (desktop "Vergleichen mit"). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CompareSheet(symbol: String, current: List<String>, app: AppState, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var text by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    val picks = (listOf("^GSPC", "URTH", "^GDAXI", "^NDX", "^ATX") + app.watchlist + app.positions.map { it.ticker }).distinct().filter { it != symbol }
    TwSheet(
        onDismissRequest = onDismiss,
        title = { Text("Vergleichen mit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Bis zu 3 Werte als Linie in % ab Chartbeginn. Antippen fügt hinzu oder entfernt.", style = TwType.Caption, color = TwColors.Muted)
                androidx.compose.material3.OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Symbol, z. B. ^GSPC oder MSFT") })
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    picks.take(24).forEach { p -> Chip(com.terminalwidget.app.ui.Markets.names[p] ?: p, p in current) { onPick(p) } }
                }
                if (current.isNotEmpty()) androidx.compose.material3.TextButton(onClick = { onPick("") }) { Text("Alle Vergleiche entfernen") }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(enabled = text.isNotBlank(), onClick = { onPick(text) }) { Text("Hinzufügen") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}

/** Where the price sits in its 52-week range. */
@Composable
private fun RangeBar(low: Double, high: Double, price: Double) {
    val t = ((price - low) / (high - low)).coerceIn(0.0, 1.0).toFloat()
    Column(Modifier.padding(top = 14.dp, start = 4.dp, end = 4.dp)) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().height(14.dp)) {
            Box(Modifier.align(Alignment.CenterStart).fillMaxWidth().height(4.dp).clip(PillShape)
                .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(TwColors.Down.copy(alpha = 0.7f), TwColors.Warn.copy(alpha = 0.6f), TwColors.Up.copy(alpha = 0.7f)))))
            Box(Modifier.align(Alignment.CenterStart).padding(start = (maxWidth - 14.dp) * t).size(14.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .background(TwColors.Text).border(3.dp, TwColors.Bg, androidx.compose.foundation.shape.CircleShape))
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text("52W Tief", style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.weight(1f))
            Text("52W Hoch", style = TwType.Caption, color = TwColors.Faint)
        }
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
    Row(Modifier.clip(PillShape).background(c.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).clip(androidx.compose.foundation.shape.CircleShape).background(c))
        Spacer(Modifier.width(5.dp))
        Text(ms.short, style = TwType.Caption, color = c)
    }
}

/** Two values per line, label above value. */
@Composable
fun InfoCard(rows: List<Triple<String, String, Color>>) {
    TwCard { StatGrid(rows) }
}

/** Toolbar toggle (desktop Style-FlatButton), drawn as a chip. */
@Composable
fun ToolButton(label: String, active: Boolean, activeColor: Color = TwColors.Accent, onClick: () -> Unit) =
    Chip(label, active, color = activeColor, onClick = onClick)

/**
 * The chart alone over the whole screen: landscape, status and navigation bars hidden
 * (swipe from the edge shows them briefly), content kept clear of a display cutout.
 */
@Composable
fun FullscreenChart(
    chart: ChartState, app: AppState,
    onTimeframe: (Timeframe) -> Unit, onOptions: (ChartOptions) -> Unit, onClose: () -> Unit,
) {
    val view = androidx.compose.ui.platform.LocalView.current
    val activity = androidx.compose.ui.platform.LocalContext.current.let { c ->
        var x = c
        while (x is android.content.ContextWrapper && x !is android.app.Activity) x = x.baseContext
        x as? android.app.Activity
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val before = activity?.requestedOrientation
        activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val ctl = activity?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        ctl?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctl?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        onDispose {
            ctl?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = before ?: android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    androidx.activity.compose.BackHandler(onBack = onClose)
    val quote = app.quotes[chart.symbol]
    val s = chart.series
    val price = quote?.price ?: s?.price
    val o = chart.options
    Column(
        Modifier.fillMaxSize().background(TwColors.Bg)
            // swallow touches so nothing underneath reacts
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.Companion.displayCutout)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            TickerAvatar(chart.symbol, 28.dp)
            Spacer(Modifier.width(10.dp))
            Text(quote?.name ?: chart.symbol, style = TwType.BodyStrong, color = TwColors.Text, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(12.dp))
            Text((price?.let { Fmt.price(it) } ?: "–") + " " + (quote?.currency ?: s?.currency ?: ""), style = TwType.Num, color = TwColors.Text, maxLines = 1)
            Spacer(Modifier.width(8.dp))
            ChangePill(quote?.changePct)
            Spacer(Modifier.weight(1f))
            IconCircle(TwIcons.Close, "Vollbild schließen", onClose)
        }
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(vertical = 6.dp)) {
            val model = chart.model
            if (model != null && s != null && model.bars.isNotEmpty()) TerminalChart(model, o, chart.timeframe, s.tp, s.gmtOffset, height = maxHeight,
                levels = chartLevels(app, chart.symbol, s.currency), earnings = app.events[chart.symbol]?.earningsDate?.takeIf { it.isNotEmpty() })
            else Skeleton(Modifier.fillMaxSize())
        }
        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            Segmented(Timeframe.entries.map { it.label }, Timeframe.entries.indexOf(chart.timeframe), { onTimeframe(Timeframe.entries[it]) }, Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(o.type.label, true, color = TwColors.Text) { onOptions(o.copy(type = o.type.next())) }
                Chip("SMA", o.showSma, color = TwColors.Sma20) { onOptions(o.copy(showSma = !o.showSma)) }
                Chip("Bollinger", o.showBollinger) { onOptions(o.copy(showBollinger = !o.showBollinger)) }
                Chip("RSI", o.showRsi, color = TwColors.Violet) { onOptions(o.copy(showRsi = !o.showRsi)) }
                Chip("Volumen", o.showVolume) { onOptions(o.copy(showVolume = !o.showVolume)) }
                Chip("Log", o.logScale) { onOptions(o.copy(logScale = !o.logScale)) }
            }
        }
    }
}
