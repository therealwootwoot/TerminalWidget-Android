package com.terminalwidget.app.ui

import androidx.compose.foundation.layout.*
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
internal fun Dashboard(state: AppState, vm: AppViewModel, open: (String) -> Unit, navigate: (Tab, Boolean) -> Unit) {
    val style = Display.style
    var editing by rememberSaveable { mutableStateOf(false) }
    if (editing) DashboardEditor { editing = false }
    val market by vm.market.collectAsStateWithLifecycle()
    val cloud by CloudManager.status.collectAsStateWithLifecycle()
    val showMarket = Module.MARKET in style.modules || Module.REGIME in style.modules
    val sectors = Module.REGIME in style.modules
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext
    LaunchedEffect(state) { CloudManager.observe(app) }
    LaunchedEffect(showMarket, sectors) { if (showMarket) vm.loadMarket(overview = true, sectors = sectors) }
    Refreshable(state.refreshing, { vm.refresh(); if (showMarket) vm.loadMarket(true, overview = true, sectors = sectors) }) {
        LazyVerticalGrid(GridCells.Adaptive(320.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(style.gap), verticalArrangement = Arrangement.spacedBy(style.gap)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(todayLabel(), Modifier.weight(1f), style = TwType.Label, color = TwColors.Muted)
                    TextButton(onClick = { editing = true }) { Text("Anpassen") }
                }
            }
            items(style.modules, key = { it.name }) { tile ->
                when (tile) {
                    Module.DEPOT -> if (state.positions.isEmpty()) {
                        Panel(tile.label, TwIcons.Depot, { navigate(Tab.Depot, false) }) {
                            Hint("Position anlegen oder Buchungen importieren")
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
                                symbols.isEmpty() -> Hint("Ersten Wert zur Watchlist hinzufügen")
                                quotes.isEmpty() && loading -> repeat(3) { Skeleton(Modifier.fillMaxWidth().height(36.dp)) }
                                else -> symbols.forEach { symbol ->
                                    val q = quotes[symbol] ?: state.quotes[symbol]
                                    Row(Modifier.fillMaxWidth().pressable({ open(symbol) }).heightIn(min = 48.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Text(Markets.names[symbol] ?: symbol, Modifier.weight(1f), style = TwType.BodyStrong,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (q != null) {
                                            if (!style.compact) {
                                                Sparkline(q.spark, TwColors.forChange(q.changePct), Modifier.width(48.dp).height(22.dp))
                                            }
                                            Text(Fmt.price(q.price), Modifier.padding(horizontal = 8.dp), style = TwType.Num)
                                            ChangePill(q.changePct)
                                        } else Hint("Kein Kurs")
                                    }
                                }
                            }
                        }
                    }
                    Module.ALERTS -> Panel(tile.label, TwIcons.Bell, { navigate(Tab.Alerts, false) }) {
                        val now = System.currentTimeMillis()
                        val active = state.alerts.count { Alerts.status(it, now) == AlertStatus.Active }
                        val hits = state.alerts.filter { Alerts.status(it, now) == AlertStatus.Hit }
                        Text("$active aktiv  ·  ${hits.size} ausgelöst", style = TwType.Headline,
                            color = if (hits.isEmpty()) TwColors.Text else TwColors.Warn)
                        val last = hits.maxByOrNull { it.triggeredAt }
                        Hint(if (last == null) "Alarme ansehen oder anlegen" else
                            last.ticker.ifBlank { "Depot" } + " · " + Privacy.mask(Alerts.describe(last)))
                    }
                    Module.EVENTS -> Panel("Nächste Termine", TwIcons.Receipt, { navigate(Tab.Market, true) }) {
                        val events = remember(state.events, state.watchlist, state.listSymbols, state.positions, LocalDate.now()) {
                            val symbols = state.listSymbols.values.flatten() + state.watchlist + state.positions.map { it.ticker }
                            Events.calendar(state.events, symbols.distinct(), days = 60).take(3)
                        }
                        if (events.isEmpty()) Hint("Keine bekannten Termine in den nächsten 60 Tagen")
                        events.forEach { e ->
                            Row(Modifier.fillMaxWidth().pressable({ open(e.ticker) }).heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(e.ticker, Modifier.weight(1f), style = TwType.BodyStrong, maxLines = 1)
                                Hint("${e.kind} · ${e.whenText}")
                            }
                        }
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
                            !cloud.connected -> "Nur lokal"
                            cloud.paused -> "Vorschau prüfen"
                            else -> "Revision ${cloud.revision} · " + if (cloud.auto) "Automatisch" else "Manuell"
                        }, style = TwType.Headline)
                        if (cloud.connected) Hint("${cloud.pending.size} Bereiche ausstehend · ${cloud.message}")
                        else Hint("Supabase oder Ordner einrichten")
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun Panel(title: String, icon: ImageVector, onOpen: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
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
private fun Hint(text: String) = Text(text, style = TwType.Label, color = TwColors.Muted)
