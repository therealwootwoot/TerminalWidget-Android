package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.ChartState
import com.terminalwidget.core.ChartOptions
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.MarketState
import com.terminalwidget.core.Portfolio
import com.terminalwidget.core.Timeframe
import kotlinx.coroutines.launch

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
    lines: ChartLineActions? = null,
    /** saves a price alert: condition (">=" or "<="), price and currency */
    onAlertAt: ((String, Double, String) -> Unit)? = null,
) {
    var toolsSheet by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    // price of the alert line while it is being placed
    var alarm by androidx.compose.runtime.saveable.rememberSaveable(chart.symbol) { androidx.compose.runtime.mutableStateOf<Double?>(null) }
    var compareSheet by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var linesSheet by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var holdLine by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val s = chart.series
    val quote = app.quotes[chart.symbol]
    val price = quote?.price ?: s?.price
    val cur = quote?.currency ?: s?.currency ?: ""
    val dayPct = androidx.compose.runtime.remember(quote, s, chart.timeframe) {
        com.terminalwidget.core.chartDayPct(quote, s, chart.timeframe)
    }
    val o = chart.options
    val scroll = rememberScrollState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val toTop: () -> Unit = { scope.launch { scroll.animateScrollTo(0) } }
    Column(modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp)) {
        // hero price, as in the desktop header
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Top) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TickerAvatar(chart.symbol, 44.dp)
                ChartPuls(chart.symbol, dayPct)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    LiveAmount(price, "chart ${chart.symbol}", TwType.Hero) { Fmt.price(it) }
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
                if (quote != null) QuoteStamp(quote, Modifier.padding(top = 4.dp))
                else if (s != null) Text("Yahoo Finance · " + marketStamp(s.marketTime), style = TwType.Caption, color = TwColors.Muted)
                val ext = quote?.extPrice
                if (quote != null && ext != null) {
                    val ep = quote.extPct
                    Text(
                        (if (quote.extSession == "PRE") tr("Vorbörse  ") else tr("Nachbörse  ")) + Fmt.price(ext) + "  " + (ep?.let { signedPct(it) } ?: ""),
                        style = TwType.Caption, color = TwColors.forChange(ep), modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        val model = chart.model
        // the old chart stays until the new timeframe is there, then its line flows into the new one
        val held = androidx.compose.runtime.remember(chart.symbol) { Held() }
        if (model != null && s != null && model.bars.isNotEmpty()) held.chart = Triple(model, chart.timeframe, s)
        val shown = held.chart
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().clip(CardShape).background(TwColors.Panel)) {
            val plotHeight = (maxWidth * 0.82f).coerceIn(240.dp, 440.dp)
            if (shown != null && (chart.error == null || model != null)) {
                val (m, tf, series) = shown
                val panes = (if (o.showRsi) 1 else 0) + (if (o.showMacd) 1 else 0)
                androidx.compose.runtime.key(chart.symbol) {
                    TerminalChart(m, o, tf, series.tp, series.gmtOffset, Modifier.drawIn(chart.symbol), height = plotHeight + 88.dp * panes,
                        levels = chartLevels(app, chart.symbol, series.currency), earnings = app.events[chart.symbol]?.earningsDate?.takeIf { it.isNotEmpty() },
                        drawings = chartDrawings(app, chart.symbol, series.currency), trades = chartTrades(app, chart.symbol, series.currency),
                        onLongPress = if (lines != null && holdLine) { price ->
                            lines.add(chart.symbol, price, series.currency, "")
                            android.widget.Toast.makeText(ctx, tr("Linie bei {0} gesetzt", com.terminalwidget.core.Fmt.price(price)), android.widget.Toast.LENGTH_SHORT).show()
                        } else null,
                        alarm = alarm, onAlarm = { alarm = it })
                }
            } else if (chart.error != null) {
                Box(Modifier.fillMaxWidth().height(plotHeight), contentAlignment = Alignment.Center) {
                    EmptyState(TwIcons.Chart, tr("Chart nicht verfügbar"), chart.error)
                }
            } else {
                Skeleton(Modifier.fillMaxWidth().height(plotHeight))
            }
            androidx.compose.animation.AnimatedVisibility(chart.loading && shown != null, Modifier.align(Alignment.TopCenter)) {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = TwColors.Accent, trackColor = Color.Transparent)
            }
        }
        Spacer(Modifier.height(12.dp))
        if (chart.error != null && model != null && model.bars.isNotEmpty()) {
            Text(chart.error + " · " + tr("Letzter Balken {0}", marketStamp(model.bars.last().time)),
                style = TwType.Caption, color = TwColors.Warn)
        }
        val target = alarm
        if (target != null && price != null) AlarmPanel(target, price, cur, onMove = { alarm = it }, onCancel = { alarm = null }, onMore = { alarm = null; onAlert() }) {
            // rounded as it is shown, so the alert means exactly the price that was read
            val exact = Fmt.input(Fmt.editable(target, Fmt.priceDecimals(target))) ?: target
            onAlertAt?.invoke(if (exact >= price) ">=" else "<=", exact, cur)
            alarm = null
        }
        else {
            TabStrip(Timeframe.entries.map { it.label }, Timeframe.entries.indexOf(chart.timeframe), { onTimeframe(Timeframe.entries[it]) })
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(tr("Werkzeuge"), { toolsSheet = true }, Modifier.weight(1f), icon = TwIcons.Tune)
                if (onFullscreen != null) SecondaryButton(tr("Vollbild"), onFullscreen, Modifier.weight(1f), icon = TwIcons.Expand)
            }
            if (onCompare != null && chart.compareList.isNotEmpty()) Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                chart.compareList.forEach { c -> Chip("$c  ✕", true, color = TwColors.Muted) { onCompare(c) } }
            }
        }

        Spacer(Modifier.height(10.dp))
        ResearchChips(chart.symbol, price)
        if (model != null && s != null) {
            TechnicalCard(model, chart.compareList)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                for (strategy in listOf(false, true)) {
                    AiAction(if (strategy) tr("KI · Strategie prüfen") else tr("KI · Wert analysieren"), chart.symbol + chart.timeframe.name) {
                        com.terminalwidget.core.AiAnalysis.stock(chart.symbol, chart.timeframe, s.currency, model, strategy, System.currentTimeMillis() / 1000)
                    }
                }
            }
        }

        // actions
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (chart.symbol !in app.watchlist) SecondaryButton("Watchlist", onAddToWatchlist, Modifier.weight(1f), icon = TwIcons.Watchlist)
            SecondaryButton("Position", onEditPosition, Modifier.weight(1f), icon = TwIcons.Depot)
            // with a chart on the screen the target is dragged there, without one the form opens
            SecondaryButton(tr("Alarm"), { if (onAlertAt != null && shown != null && price != null) { alarm = price; toTop() } else onAlert() }, Modifier.weight(1f), icon = TwIcons.Bell)
        }

        if (model != null && s != null && model.bars.isNotEmpty()) {
            val hi = model.bars.maxOf { it.high }
            val lo = model.bars.minOf { it.low }
            val periodPct = model.basePrice.takeIf { it > 0 }?.let { (model.bars.last().close - it) / it * 100 }
            SectionHeader(tr("Kennzahlen"))
            InfoCard(
                listOf(
                    Triple(tr("Zeitraum {0}", chart.timeframe.label), periodPct?.let { signedPct(it) } ?: "–", TwColors.forChange(periodPct)),
                    Triple(tr("Vortag"), quote?.prevClose?.let { Fmt.price(it) } ?: "–", TwColors.Text),
                    Triple(tr("Hoch"), Fmt.price(hi), TwColors.Text),
                    Triple(tr("Tief"), Fmt.price(lo), TwColors.Text),
                    Triple(tr("52W Hoch"), quote?.high52?.let { Fmt.price(it) } ?: "–", TwColors.Text),
                    Triple(tr("52W Tief"), quote?.low52?.let { Fmt.price(it) } ?: "–", TwColors.Text),
                    Triple("RSI 1h", quote?.rsi?.let { Fmt.number(it, 1) } ?: "–", quote?.rsi?.let { if (it >= 70) TwColors.Down else if (it <= 30) TwColors.Up else TwColors.Text } ?: TwColors.Text),
                    Triple(tr("Börse"), s.exchange.ifBlank { "–" }, TwColors.Text),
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
            SectionHeader(tr("Zielkurs, Notiz und Termine"), action = if (tgt == null && note == null) tr("Anlegen") else tr("Bearbeiten"), onAction = onMeta)
            TwCard {
                val dist = tgt?.let { com.terminalwidget.core.TickerMeta.targetDistPct(it, quote, app.fx) }
                StatGrid(listOf(
                    Triple(tr("Eigener Zielkurs"), tgt?.let { pMoney(it.price, it.currency) } ?: "–", TwColors.Text),
                    Triple(tr("Abstand"), dist?.let { signedPct(it, 1) } ?: "–", TwColors.forChange(dist)),
                    Triple(tr("Quartalszahlen"), ev?.earningsDate?.takeIf { it.isNotEmpty() }?.let { deDate(it) + (com.terminalwidget.core.Events.earningsBadge(it, windowDays = 30)?.let { b -> " ($b)" } ?: "") } ?: "–", TwColors.Text),
                    Triple(tr("Ex-Tag"), ev?.exDividendDate?.takeIf { it.isNotEmpty() }?.let { deDate(it) } ?: "–", TwColors.Text),
                ))
                if (note != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(note.text, style = TwType.Body, color = TwColors.Text)
                    if (note.updated.isNotBlank()) Text(tr("Notiz vom {0}", note.updated), style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }

        if (quote != null) {
            val own = app.targets[chart.symbol]
            val p0 = app.positions.firstOrNull { it.ticker == chart.symbol }
            val v0 = p0?.let { Portfolio.value(it, quote, app.fx, app.base) }
            val total = app.summary.marketValue
            val days = app.events[chart.symbol]?.earningsDate?.takeIf { it.isNotEmpty() }?.let {
                runCatching { java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), java.time.LocalDate.parse(it.take(10))).toInt() }.getOrNull()
            }
            val hints = androidx.compose.runtime.remember(quote, own, p0, app.summary, app.fx, days) {
                com.terminalwidget.core.Signals.hints(com.terminalwidget.core.Signals.Input(
                    quote, targetPct = own?.let { com.terminalwidget.core.TickerMeta.targetDistPct(it, quote, app.fx) },
                    gainPct = v0?.pnlPct, weightPct = v0?.marketValue?.takeIf { total > 0 && app.summary.incomplete == 0 }?.let { it / total * 100 }, earningsDays = days))
            }
            if (hints.isNotEmpty()) {
                SectionHeader(tr("Hinweise aus deinen Daten"))
                TwCard {
                    hints.forEachIndexed { i, h ->
                        if (i > 0) { Spacer(Modifier.height(8.dp)); Hairline(); Spacer(Modifier.height(8.dp)) }
                        Text(h.title, style = TwType.Label, color = when (h.tone) {
                            com.terminalwidget.core.Signals.Tone.POSITIVE -> TwColors.Up
                            com.terminalwidget.core.Signals.Tone.NEGATIVE -> TwColors.Warn
                            else -> TwColors.Text
                        })
                        Text(h.detail, style = TwType.Caption, color = TwColors.Muted)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(com.terminalwidget.core.Signals.DISCLAIMER, style = TwType.Caption, color = TwColors.Faint)
                }
            }
        }

        val pos = app.positions.firstOrNull { it.ticker == chart.symbol }
        if (pos != null) {
            val v = Portfolio.value(pos, quote, app.fx, app.base)
            SectionHeader(tr("Deine Position"), action = tr("Bearbeiten"), onAction = onEditPosition)
            InfoCard(
                listOf(
                    Triple(tr("Wert"), v.marketValue?.let { pMoney(it, app.base) } ?: "–", TwColors.Text),
                    Triple(tr("G/V"), v.pnl?.let { pSignedMoney(it, app.base) } ?: "–", TwColors.forChange(v.pnl)),
                    Triple(tr("Stück"), Fmt.number(pos.shares, if (pos.shares % 1.0 == 0.0) 0 else 4), TwColors.Text),
                    Triple(tr("Rendite"), v.pnlPct?.let { signedPct(it) } ?: "–", TwColors.forChange(v.pnlPct)),
                    Triple(tr("Ø Kaufkurs"), pMoney(pos.avgPrice, pos.currency), TwColors.Text),
                    Triple(tr("Heute"), v.dayPnl?.let { pSignedMoney(it, app.base) } ?: "–", TwColors.forChange(v.dayPnl)),
                ),
            )
            val px = quote?.let { q -> app.fx.convert(q.price, q.currency, pos.currency) }
            if (px != null && px > 0) AddOnCard(pos, px)
        }
        Spacer(Modifier.height(32.dp))
    }
    if (toolsSheet) ToolsSheet(o, onOptions, holdLine, if (lines != null) ({ holdLine = it }) else null, app.drawings[chart.symbol].orEmpty().size,
        onLines = if (lines != null) ({ toolsSheet = false; linesSheet = true }) else null, onCompare = if (onCompare != null) ({ toolsSheet = false; compareSheet = true }) else null, onDismiss = { toolsSheet = false })
    if (compareSheet && onCompare != null) CompareSheet(chart.symbol, chart.compareList, app, onDismiss = { compareSheet = false }) { onCompare(it); compareSheet = false }
    if (linesSheet && lines != null) LinesSheet(chart.symbol, price, cur, app, lines, chart.model?.bars.orEmpty(), onDismiss = { linesSheet = false })
}

/** The chart on the screen while the next one loads. */
private class Held { var chart: Triple<com.terminalwidget.core.ChartModel, Timeframe, com.terminalwidget.core.ChartSeries>? = null }

/** Under the chart while the alert line is being placed. The two step buttons do the same without dragging. */
@Composable
private fun AlarmPanel(target: Double, price: Double, currency: String, onMove: (Double) -> Unit, onCancel: () -> Unit, onMore: () -> Unit, onSet: () -> Unit) {
    val away = (target / price - 1) * 100
    val text = Fmt.price(target) + " " + currency
    TwCard {
        Text(tr("Zieh die Linie im Chart zum Zielkurs"), style = TwType.Label, color = TwColors.Muted)
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = TwType.Title, color = TwColors.Text, maxLines = 1)
            ChangePill(away)
        }
        Text(if (target >= price) tr("Meldung, sobald der Kurs auf {0} steigt", text) else tr("Meldung, sobald der Kurs auf {0} fällt", text), Modifier.padding(top = 4.dp), style = TwType.Caption, color = TwColors.Muted)
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("−1 %", { onMove(target - price * 0.01) }, Modifier.weight(1f).semantics { contentDescription = tr("Zielkurs ein Prozent tiefer") })
            SecondaryButton("+1 %", { onMove(target + price * 0.01) }, Modifier.weight(1f).semantics { contentDescription = tr("Zielkurs ein Prozent höher") })
            PrimaryButton(tr("Alarm setzen"), onSet, Modifier.weight(1.6f), enabled = target > 0 && target != price)
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            androidx.compose.material3.TextButton(onMore) { Text(tr("Andere Bedingung")) }
            androidx.compose.material3.TextButton(onCancel) { Text(tr("Abbrechen"), color = TwColors.Muted) }
        }
    }
}

/** Everything that can be switched on in the chart, sorted by what it is for. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ToolsSheet(o: ChartOptions, onOptions: (ChartOptions) -> Unit, holdLine: Boolean, onHoldLine: ((Boolean) -> Unit)?, drawn: Int, onLines: (() -> Unit)?, onCompare: (() -> Unit)?, onDismiss: () -> Unit) {
    @Composable fun chips(content: @Composable () -> Unit) =
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    TwSheet(onDismissRequest = onDismiss, title = { Text(tr("Werkzeuge")) }, text = {
        Column {
            Segmented(com.terminalwidget.core.ChartType.entries.map { it.label }, o.type.ordinal, { onOptions(o.copy(type = com.terminalwidget.core.ChartType.entries[it])) })
            SectionHeader(tr("Indikatoren"))
            chips {
                Chip("EMA 20", o.showEma) { onOptions(o.copy(showEma = !o.showEma)) }
                Chip("SMA", o.showSma, color = TwColors.Sma20) { onOptions(o.copy(showSma = !o.showSma)) }
                Chip("VWAP", o.showVwap, color = TwColors.Vwap) { onOptions(o.copy(showVwap = !o.showVwap)) }
                Chip("Bollinger", o.showBollinger) { onOptions(o.copy(showBollinger = !o.showBollinger)) }
                Chip("RSI", o.showRsi, color = TwColors.Violet) { onOptions(o.copy(showRsi = !o.showRsi)) }
                Chip("MACD", o.showMacd) { onOptions(o.copy(showMacd = !o.showMacd)) }
            }
            SectionHeader(tr("Im Chart zeigen"))
            chips {
                Chip(tr("Volumen"), o.showVolume) { onOptions(o.copy(showVolume = !o.showVolume)) }
                Chip(tr("Käufe"), o.showTrades, color = TwColors.Up) { onOptions(o.copy(showTrades = !o.showTrades)) }
                Chip(tr("Linien"), o.showDrawings) { onOptions(o.copy(showDrawings = !o.showDrawings)) }
                Chip(tr("Vor-/Nachbörse"), o.showExtended, color = TwColors.Warn) { onOptions(o.copy(showExtended = !o.showExtended)) }
                Chip(tr("Vortag"), o.showPrevClose) { onOptions(o.copy(showPrevClose = !o.showPrevClose)) }
                Chip(tr("Termine"), o.showEvents, color = TwColors.Warn) { onOptions(o.copy(showEvents = !o.showEvents)) }
                Chip(tr("Logarithmisch"), o.logScale) { onOptions(o.copy(logScale = !o.logScale)) }
            }
            if (onLines != null || onCompare != null) SectionHeader(tr("Zeichnen und vergleichen"))
            if (onHoldLine != null) SwitchRow(tr("Lange drücken setzt eine Linie"), holdLine, onChange = onHoldLine)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onLines != null) SecondaryButton(if (drawn == 0) tr("Linie zeichnen …") else tr("Linien ({0})", drawn), onLines, Modifier.weight(1f))
                if (onCompare != null) SecondaryButton(tr("Vergleichen mit …"), onCompare, Modifier.weight(1f))
            }
        }
    }, confirmButton = { androidx.compose.material3.TextButton(onDismiss) { Text(tr("Fertig")) } })
}

/** Add-on calculator (desktop Nachkauf-Simulation): new average cost for an amount, or the amount for a target cost. */
@Composable
private fun AddOnCard(pos: com.terminalwidget.core.Position, price: Double) {
    var amount by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    var target by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    val a = Fmt.input(amount)
    val t = Fmt.input(target)
    SectionHeader(tr("Nachkauf-Rechner"))
    TwCard {
        Text(tr("Kurs jetzt {0} {1}, dein Ø Kaufkurs {2}", Fmt.price(price), pos.currency, Fmt.price(pos.avgPrice)), style = TwType.Caption, color = TwColors.Muted)
        Spacer(Modifier.height(8.dp))
        androidx.compose.material3.OutlinedTextField(amount, { amount = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(tr("Nachkauf für ({0})", pos.currency)) },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
        val r = if (a != null && a > 0) com.terminalwidget.core.Planner.addOn(pos.shares, pos.avgPrice, price, a) else null
        if (r != null) Text("+" + Fmt.number(r.shares, 3) + tr(" Stück, dann ") + Fmt.number(r.newShares, 3) + tr(" Stück, neuer Ø ") + Fmt.price(r.newAvg) + " ${pos.currency} (" +
            (if (r.avgChange >= 0) "+" else "−") + Fmt.number(kotlin.math.abs(r.avgChange), 2) + ")", style = TwType.Body, color = TwColors.Text, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(10.dp))
        androidx.compose.material3.OutlinedTextField(target, { target = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(tr("Ziel-Ø Kaufkurs ({0})", pos.currency)) },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
        if (t != null && t > 0) {
            val r2 = com.terminalwidget.core.Planner.toTargetAvg(pos.shares, pos.avgPrice, price, t)
            Text(if (r2 != null) tr("Dafür brauchst du {0} {1} ({2} Stück zum Kurs {3})", Fmt.number(r2.amount, 2), pos.currency, Fmt.number(r2.shares, 3), Fmt.price(price))
            else tr("Dieses Ziel liegt nicht zwischen deinem Ø Kaufkurs und dem Kurs jetzt, mit einem Kauf zum aktuellen Kurs ist es nicht erreichbar."),
                style = TwType.Body, color = if (r2 != null) TwColors.Text else TwColors.Muted, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** What the chart's line sheet can do (VM actions). */
class ChartLineActions(
    val add: (symbol: String, price: Double, currency: String, text: String) -> Unit,
    val remove: (symbol: String, id: String) -> Unit,
    val alert: (symbol: String, drawing: com.terminalwidget.core.Drawing) -> Unit,
    val draw: (String, com.terminalwidget.core.Drawing) -> Unit,
)

/** The ticker's drawings with prices in the chart currency; drawings in a currency without a rate are left out. */
fun chartDrawings(app: AppState, symbol: String, currency: String): List<com.terminalwidget.core.Drawing> =
    app.drawings[symbol].orEmpty().mapNotNull { d ->
        val rate = if (d.currency.isBlank() || d.currency == currency) 1.0 else app.fx.convert(1.0, d.currency, currency) ?: return@mapNotNull null
        with(com.terminalwidget.core.Drawings) { d.scaled(rate) }
    }

/** Own buys and sells of the ticker for the chart markers. */
fun chartTrades(app: AppState, symbol: String, currency: String): List<TradeMark> =
    app.transactions.filter { it.ticker == symbol && it.isTrade }.mapNotNull { t ->
        val d = runCatching { java.time.LocalDate.parse(t.date.take(10)) }.getOrNull() ?: return@mapNotNull null
        TradeMark(d, t.type == com.terminalwidget.core.Transaction.BUY, if (t.currency == currency) t.price else app.fx.convert(t.price, t.currency, currency))
    }

/** Lines of the ticker: list with alarm / delete, and a new horizontal line at a price (desktop "Zeichnen"). */
@Composable
private fun LinesSheet(symbol: String, price: Double?, currency: String, app: AppState, lines: ChartLineActions, bars: List<com.terminalwidget.core.Bar>, onDismiss: () -> Unit) {
    var text by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(price?.let { Fmt.editable(it, Fmt.priceDecimals(it)) } ?: "") }
    var label by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    val value = Fmt.input(text)
    val list = app.drawings[symbol].orEmpty()
    val kinds = listOf("H", "T", "R", "F", "N")
    val names = listOf(tr("Linie"), "Trend", "Zone", "Fibonacci", tr("Notiz"))
    var kind by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var span by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(10) }
    var second by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    val p2 = Fmt.input(second)?.takeIf { it.isFinite() && it > 0 }
    val pair = kind in 1..3
    val end = bars.lastOrNull()?.time ?: 0L
    val start = bars.getOrNull((bars.lastIndex - span).coerceAtLeast(0))?.time ?: 0L
    val valid = value != null && value.isFinite() && value > 0 && currency.isNotEmpty() &&
        (!pair || p2 != null && start > 0 && end > start) && (kind != 4 || label.isNotBlank() && end > 0)
    TwSheet(
        onDismissRequest = onDismiss,
        title = { Text(tr("Linien {0}", symbol)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    names.forEachIndexed { index, name -> Chip(name, kind == index) { kind = index } }
                }
                if (pair) {
                    Text(tr("Start vor bis zu {0} Balken · Ende am letzten Balken", span), style = TwType.Caption)
                    Segmented(listOf("5", "10", "20", "50"), listOf(5, 10, 20, 50).indexOf(span), { span = listOf(5, 10, 20, 50)[it] })
                    Text("${marketStamp(start)} → ${marketStamp(end)}", style = TwType.Caption)
                    androidx.compose.material3.OutlinedTextField(second, { second = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(tr("Endkurs in {0}", currency)) })
                }
                androidx.compose.material3.OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(if (pair) tr("Startkurs in {0}", currency) else tr("Kurs in {0}", currency)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                androidx.compose.material3.OutlinedTextField(label, { label = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(if (kind == 4) tr("Notiz") else tr("Beschriftung (optional)")) })
                if (list.isNotEmpty()) {
                    Text(tr("Vorhanden"), style = TwType.Caption, color = TwColors.Muted)
                    list.forEach { d ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(com.terminalwidget.core.Drawings.label(d), style = TwType.Body, color = TwColors.Text, maxLines = 2, modifier = Modifier.weight(1f))
                            if (d.kind == "H" || d.kind == "T") androidx.compose.material3.TextButton(onClick = { lines.alert(symbol, d) }) { Text(tr("Alarm")) }
                            androidx.compose.material3.TextButton(onClick = { lines.remove(symbol, d.id) }) { Text(tr("Löschen"), color = TwColors.Down) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(enabled = valid, onClick = {
                if (kind == 0) lines.add(symbol, value!!, currency, label)
                else lines.draw(symbol, com.terminalwidget.core.Drawing(java.util.UUID.randomUUID().toString(), kinds[kind],
                    (if (pair) start else end) * 1000, value!!, if (pair) end * 1000 else 0L,
                    if (pair) p2!! else 0.0, currency, label.trim()))
                label = ""
            }) { Text(tr("{0} hinzufügen", names[kind])) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(tr("Schließen")) } },
    )
}

/** "yyyy-MM-dd" -> "dd.MM.yyyy" */
fun deDate(iso: String): String = com.terminalwidget.core.I18n.date(iso)

/** The own price target as a line in the chart currency. */
fun chartLevels(app: AppState, symbol: String, currency: String): List<Pair<Double, String>> =
    listOfNotNull(app.targets[symbol]?.let { t -> com.terminalwidget.core.TickerMeta.targetInQuote(t, currency, app.fx)?.let { it to tr("Ziel") } })

/** Up to 3 tickers drawn as % lines from the chart start (desktop "Vergleichen mit"). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CompareSheet(symbol: String, current: List<String>, app: AppState, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var text by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    val picks = androidx.compose.runtime.remember(symbol, app.quotes, app.watchlist, app.positions, text, current, Display.style.favorites) {
        val term = text.trim()
        (current + Display.style.favorites + listOf("^GSPC", "URTH", "^GDAXI", "^NDX", "^ATX") +
            app.watchlist + app.positions.map { it.ticker } + app.quotes.keys).distinct().filter {
            it != symbol && (it.contains(term, true) || app.quotes[it]?.name?.contains(term, true) == true ||
                Markets.names[it]?.contains(term, true) == true)
        }.take(24)
    }
    TwSheet(
        onDismissRequest = onDismiss,
        title = { Text(tr("Vergleichen mit")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Bis zu 3 Werte als Linie in % ab Chartbeginn. Antippen fügt hinzu oder entfernt."), style = TwType.Caption, color = TwColors.Muted)
                androidx.compose.material3.OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Symbol, z. B. ^GSPC oder MSFT")) })
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    picks.forEach { p -> Chip(com.terminalwidget.app.ui.Markets.names[p] ?: p, p in current) { onPick(p) } }
                }
                if (current.isNotEmpty()) androidx.compose.material3.TextButton(onClick = { onPick("") }) { Text(tr("Alle Vergleiche entfernen")) }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(enabled = com.terminalwidget.core.Yahoo.cleanSymbol(text).let { it.isNotBlank() && it != symbol }, onClick = { onPick(text) }) { Text(tr("Hinzufügen")) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(tr("Schließen")) } },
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
            Text(tr("52W Tief"), style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.weight(1f))
            Text(tr("52W Hoch"), style = TwType.Caption, color = TwColors.Faint)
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
        Modifier.fillMaxSize().backdrop()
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
            IconCircle(TwIcons.Close, tr("Vollbild schließen"), onClose)
        }
        chart.error?.let { error ->
            val last = s?.bars?.lastOrNull()?.let { tr("Letzter Balken {0}", marketStamp(it.time)) }
            Text(listOfNotNull(error, last).joinToString(" · "), style = TwType.Caption, color = TwColors.Warn)
        }
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(vertical = 6.dp)) {
            val model = chart.model
            if (model != null && s != null && model.bars.isNotEmpty()) TerminalChart(model, o, chart.timeframe, s.tp, s.gmtOffset, height = maxHeight,
                levels = chartLevels(app, chart.symbol, s.currency), earnings = app.events[chart.symbol]?.earningsDate?.takeIf { it.isNotEmpty() },
                drawings = chartDrawings(app, chart.symbol, s.currency), trades = chartTrades(app, chart.symbol, s.currency))
            else if (chart.loading) Skeleton(Modifier.fillMaxSize())
            else Text(tr("Chart nicht verfügbar"), style = TwType.Label, color = TwColors.Muted)
        }
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            TabStrip(Timeframe.entries.map { it.label }, Timeframe.entries.indexOf(chart.timeframe), { onTimeframe(Timeframe.entries[it]) }, Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Row(Modifier.weight(1.2f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(o.type.label, true, color = TwColors.Text) { onOptions(o.copy(type = o.type.next())) }
                Chip("EMA 20", o.showEma) { onOptions(o.copy(showEma = !o.showEma)) }
                Chip("SMA", o.showSma, color = TwColors.Sma20) { onOptions(o.copy(showSma = !o.showSma)) }
                Chip("Bollinger", o.showBollinger) { onOptions(o.copy(showBollinger = !o.showBollinger)) }
                Chip("RSI", o.showRsi, color = TwColors.Violet) { onOptions(o.copy(showRsi = !o.showRsi)) }
                Chip("MACD", o.showMacd, color = TwColors.Accent) { onOptions(o.copy(showMacd = !o.showMacd)) }
                Chip(tr("Volumen"), o.showVolume) { onOptions(o.copy(showVolume = !o.showVolume)) }
                Chip(tr("Linien"), o.showDrawings, color = TwColors.Accent) { onOptions(o.copy(showDrawings = !o.showDrawings)) }
                Chip("Log", o.logScale) { onOptions(o.copy(logScale = !o.logScale)) }
            }
        }
    }
}
