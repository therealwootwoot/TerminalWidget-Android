package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.terminalwidget.app.*
import com.terminalwidget.app.data.CloudManager
import com.terminalwidget.core.*
import java.time.LocalDate

@Composable
internal fun Dashboard(state: AppState, vm: AppViewModel, open: (String) -> Unit, quick: (String) -> Unit, navigate: (Tab, Boolean) -> Unit) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext
    LaunchedEffect(state) { CloudManager.observe(app) }
    if (Display.style.glance) Glance(state, vm, open, quick, navigate) else Overview(state, vm, open, quick, navigate)
}

/** The tiles, chosen and sorted by the person. */
@Composable
private fun Overview(state: AppState, vm: AppViewModel, open: (String) -> Unit, quick: (String) -> Unit, navigate: (Tab, Boolean) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val style = Display.style
    var editing by rememberSaveable { mutableStateOf(false) }
    if (editing) DashboardEditor { editing = false }
    val market by vm.markets.market.collectAsStateWithLifecycle()
    val cloud by CloudManager.status.collectAsStateWithLifecycle()
    val showMarket = Module.MARKET in style.modules || Module.REGIME in style.modules
    val sectors = Module.REGIME in style.modules
    LaunchedEffect(showMarket, sectors) { if (showMarket) vm.markets.loadMarket(overview = true, sectors = sectors) }
    Refreshable(state.refreshing, { vm.refresh(); if (showMarket) vm.markets.loadMarket(true, overview = true, sectors = sectors) }) {
        LazyVerticalGrid(GridCells.Adaptive(320.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(style.gap), verticalArrangement = Arrangement.spacedBy(style.gap)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulsOf(state, Modifier.padding(end = 12.dp))
                    Text(todayLabel(), Modifier.weight(1f), style = TwType.Label, color = TwColors.Muted)
                    TextButton(onClick = { editing = true }) { Text(tr("Anpassen")) }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { QuickAccess(state, open, quick) }
            item(span = { GridItemSpan(maxLineSpan) }) { WeekCard(state) }
            items(style.modules, key = { it.name }) { tile ->
                when (tile) {
                    Module.DEPOT -> if (state.positions.isEmpty()) {
                        Panel(tile.label, TwIcons.Depot, { navigate(Tab.Depot, false) }) {
                            Hint(tr("Position anlegen oder Buchungen importieren"))
                        }
                    } else DepotHeroCard(state, { navigate(Tab.Depot, false) })
                    Module.LIST, Module.MARKET -> {
                        val indices = tile == Module.MARKET
                        val symbols = if (indices) Markets.overview else state.watchlist.take(4)
                        val quotes = if (indices) market.quotes else state.quotes
                        val loading = if (indices) market.loading else state.refreshing
                        Panel(if (indices) tile.label else state.lists.find { it.id == state.activeList }?.name ?: tile.label,
                            if (indices) TwIcons.Globe else TwIcons.Watchlist,
                            { navigate(if (indices) Tab.Market else Tab.Watchlist, false) }) {
                            when {
                                symbols.isEmpty() -> Hint(tr("Ersten Wert zur Watchlist hinzufügen"))
                                quotes.isEmpty() && loading -> repeat(3) { Skeleton(Modifier.fillMaxWidth().height(36.dp)) }
                                else -> symbols.forEach { symbol ->
                                    val q = quotes[symbol] ?: state.quotes[symbol]
                                    QuoteRow(symbol, q, open)
                                }
                            }
                        }
                    }
                    Module.ALERTS -> Panel(tile.label, TwIcons.Bell, { navigate(Tab.Alerts, false) }) {
                        val now = System.currentTimeMillis()
                        val active = state.alerts.count { Alerts.status(it, now) == AlertStatus.Active }
                        val hits = state.alerts.filter { Alerts.status(it, now) == AlertStatus.Hit }
                        Text(tr("{0} aktiv  ·  {1} ausgelöst", active, hits.size), style = TwType.Headline,
                            color = if (hits.isEmpty()) TwColors.Text else TwColors.Warn)
                        val last = hits.maxByOrNull { it.triggeredAt }
                        Hint(if (last == null) tr("Alarme ansehen oder anlegen") else
                            last.ticker.ifBlank { tr("Depot") } + " · " + Privacy.mask(Alerts.describe(last)))
                    }
                    Module.EVENTS -> Panel(tr("Nächste Termine"), TwIcons.Receipt, { navigate(Tab.Market, true) }) {
                        val events = nextDates(state).take(3)
                        if (events.isEmpty()) Hint(tr("Keine bekannten Termine in den nächsten 60 Tagen"))
                        events.forEach { e ->
                            Row(Modifier.fillMaxWidth().pressable({ open(e.ticker) }).heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(e.ticker, Modifier.weight(1f), style = TwType.BodyStrong, maxLines = 1)
                                Hint("${tr(e.kind)} · ${e.whenText}")
                            }
                        }
                    }
                    Module.SIGNALS -> Panel(tile.label, TwIcons.Chart, { navigate(Tab.Watchlist, false) }) {
                        val now = System.currentTimeMillis() / 1000
                        val quotes = state.watchlist.mapNotNull { state.quotes[it] }.filter { TerminalInsights.current(it, now) }
                        val hints = quotes.asSequence().mapNotNull { q ->
                            val target = state.targets[q.symbol]?.let { TickerMeta.targetDistPct(it, q, state.fx) }
                            val input = Signals.Input(q, targetPct = target)
                            Signals.hints(input).firstOrNull()?.let { q.symbol to it }
                        }.take(4).toList()
                        if (quotes.isEmpty()) Hint(tr("Keine passenden Kurse"))
                        else if (hints.isEmpty()) Hint(tr("Keine Auffälligkeiten in den verfügbaren Kennzahlen."))
                        hints.forEach { (symbol, hint) ->
                            Column(Modifier.fillMaxWidth().pressable({ open(symbol) }).heightIn(min = 48.dp).padding(vertical = 6.dp)) {
                                Text("$symbol · " + hint.title, style = TwType.Label, color = when (hint.tone) {
                                    Signals.Tone.POSITIVE -> TwColors.Up
                                    Signals.Tone.NEGATIVE -> TwColors.Warn
                                    Signals.Tone.NEUTRAL -> TwColors.Accent
                                })
                                Text(hint.detail, style = TwType.Caption, color = TwColors.Muted)
                            }
                        }
                        Text(tr("{0}/{1} Kurse · max. 24 h", quotes.size, state.watchlist.size) + " · " + Signals.DISCLAIMER,
                            style = TwType.Caption, color = TwColors.Muted)
                    }
                    Module.REGIME -> Panel(tile.label, TwIcons.Chart, { navigate(Tab.Market, false) }) {
                        RegimeSummary(market.quotes)
                    }
                    Module.RISK -> Panel(tile.label, TwIcons.Wallet, { navigate(Tab.Depot, false) }) {
                        PortfolioInsight(state)
                    }
                    Module.SYNC -> Panel(tile.label, TwIcons.Link, { navigate(Tab.Settings, true) }) {
                        if (cloud.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(when {
                            !cloud.connected -> tr("Nur lokal")
                            cloud.paused -> tr("Vorschau prüfen")
                            else -> "Revision ${cloud.revision} · " + if (cloud.auto) tr("Automatisch") else tr("Manuell")
                        }, style = TwType.Headline)
                        if (cloud.connected) Hint(tr("{0} Bereiche ausstehend · {1}", cloud.pending.size, cloud.message))
                        else Hint(tr("Supabase oder Ordner einrichten"))
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                TextButton(onClick = { Display.save(context, Display.style.copy(glance = true)) }, Modifier.padding(bottom = 24.dp)) { Text(tr("Zur Startseite „Ein Blick“")) }
            }
        }
    }
}

/** One symbol with its price; [name] adds the name of the company below the symbol. */
@Composable
internal fun QuoteRow(symbol: String, q: Quote?, open: (String) -> Unit, modifier: Modifier = Modifier, name: Boolean = false) {
    Row(modifier.fillMaxWidth().pressable({ open(symbol) }).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(Markets.names[symbol] ?: symbol, style = TwType.BodyStrong, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (name && q != null && q.name.isNotBlank() && q.name != symbol) Text(q.name, style = TwType.Caption, color = TwColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (q != null) {
            if (!Display.style.compact) {
                Sparkline(q.spark, TwColors.forChange(q.changePct), Modifier.width(48.dp).height(22.dp))
            }
            LiveText(Fmt.price(q.price), q.price, TwType.Num, Modifier.padding(horizontal = 6.dp))
            ChangePill(q.changePct)
        } else Hint(tr("Kein Kurs"))
    }
}

/** Known dates of everything in the depot and the lists. */
@Composable
internal fun nextDates(state: AppState): List<CalendarEntry> =
    remember(state.events, state.watchlist, state.listSymbols, state.positions, LocalDate.now()) {
        val symbols = state.listSymbols.values.flatten() + state.watchlist + state.positions.map { it.ticker }
        Events.calendar(state.events, symbols.distinct(), days = 60)
    }

@Composable
internal fun Panel(title: String, icon: ImageVector, onOpen: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    TwCard(onClick = onOpen) {
        Row(Modifier.fillMaxWidth().semantics { heading() }, verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(19.dp), tint = TwColors.Accent)
            Text(title, Modifier.padding(horizontal = 10.dp).weight(1f), style = TwType.BodyStrong)
            Text("›", style = TwType.Headline, color = TwColors.Muted)
        }
        Hairline(Modifier.padding(vertical = Display.style.gap))
        body()
    }
}

@Composable
internal fun Hint(text: String) = Text(text, style = TwType.Label, color = TwColors.Muted)

@Composable
internal fun QuickAccess(state: AppState, open: (String) -> Unit, quick: (String) -> Unit) {
    val style = Display.style
    Column {
        if (style.shortcuts) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("+ " + tr("Buchung"), false, Modifier.heightIn(min = 48.dp)) { quick("booking") }
            Chip("+ " + tr("Alarm"), false, Modifier.heightIn(min = 48.dp)) { quick("newAlert") }
            Chip(tr("Termine"), false, Modifier.heightIn(min = 48.dp)) { quick("events") }
        }
        if (style.favorites.isNotEmpty()) androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(style.favorites.size) { i ->
                val symbol = style.favorites[i]
                val day = state.quotes[symbol]?.takeIf { TerminalInsights.current(it, System.currentTimeMillis() / 1000) }?.changePct
                Chip("★ $symbol  " + (day?.let { signedPct(it) } ?: "–"), true,
                    Modifier.heightIn(min = 48.dp), color = TwColors.forChange(day)) { open(symbol) }
            }
        }
    }
}
