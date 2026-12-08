package com.terminalwidget.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.AppViewModel
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Quote

private val SORTS = listOf("" to "Eigene Reihenfolge", "Tag %" to "Tagesänderung", "Ticker" to "Name A–Z", "Kurs" to "Kurs", "Ext %" to "Vor-/Nachbörse", "RSI" to "RSI", "52W-H" to "Abstand 52W-Hoch", "Markt" to "Marktstatus")

/**
 * The desktop watchlist (Ticker | 5D | Kurs | Tag % | Ext % | RSI | 52W-H | Markt) for a phone:
 * one row per value with the same data, colours and formats; sorting from the menu on top.
 */
@Composable
fun WatchlistScreen(
    state: AppState,
    onOpen: (String) -> Unit,
    onMove: (String, Int) -> Unit,
    onRemove: (String) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    onDepot: (() -> Unit)? = null,
) {
    val now = System.currentTimeMillis() / 1000
    var sortCol by rememberSaveable { mutableStateOf("") }
    var desc by rememberSaveable { mutableStateOf(true) }
    var sortMenu by remember { mutableStateOf(false) }
    val list = remember(state.watchlist, state.quotes, sortCol, desc) {
        if (sortCol.isEmpty()) state.watchlist else {
            val key: (String) -> Comparable<*>? = { s ->
                val q = state.quotes[s]
                when (sortCol) {
                    "Ticker" -> s
                    "Kurs" -> q?.price
                    "Tag %" -> q?.changePct
                    "Ext %" -> q?.extPct
                    "RSI" -> q?.rsi
                    "52W-H" -> q?.high52DistPct()
                    "Markt" -> q?.tp?.state(now)?.ordinal
                    else -> null
                }
            }
            @Suppress("UNCHECKED_CAST")
            val cmp = Comparator<String> { a, b ->
                val ka = key(a) as Comparable<Any>?; val kb = key(b) as Comparable<Any>?
                when {
                    ka == null && kb == null -> 0
                    ka == null -> 1   // empty values always last
                    kb == null -> -1
                    else -> if (desc) kb.compareTo(ka) else ka.compareTo(kb)
                }
            }
            state.watchlist.sortedWith(cmp)
        }
    }
    if (state.watchlist.isEmpty()) {
        EmptyState(TwIcons.Watchlist, "Deine Watchlist ist leer", "Füge Aktien, ETFs, Indizes oder Kryptowährungen hinzu und verfolge sie live.",
            modifier.padding(top = 60.dp), "Wert hinzufügen", onAdd)
        return
    }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        if (state.positions.isNotEmpty() && onDepot != null) item(key = "hero") {
            DepotHeroCard(state, onDepot, Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp))
        }
        item(key = "movers") { MoversRow(state, onOpen) }
        item(key = "head") {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 22.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("WATCHLIST · ${state.watchlist.size}", style = TwType.Overline, color = TwColors.Muted, modifier = Modifier.weight(1f))
                Box {
                    val label = SORTS.first { it.first == sortCol }.second + if (sortCol.isNotEmpty()) (if (desc) "  ↓" else "  ↑") else ""
                    Text(label, style = TwType.Label, color = TwColors.Accent,
                        modifier = Modifier.clip(RoundedCornerShape(50)).pressable({ sortMenu = true }).padding(horizontal = 10.dp, vertical = 6.dp))
                    DropdownMenu(sortMenu, { sortMenu = false }, containerColor = TwColors.Elevated, shape = RoundedCornerShape(14.dp)) {
                        SORTS.forEach { (col, l) ->
                            DropdownMenuItem(
                                text = { Text(l, style = TwType.Body, color = if (col == sortCol) TwColors.Accent else TwColors.Text) },
                                onClick = {
                                    if (col == sortCol && col.isNotEmpty()) desc = !desc else { sortCol = col; desc = col != "Ticker" }
                                    sortMenu = false
                                },
                            )
                        }
                    }
                }
            }
        }
        items(list, key = { it }) { s ->
            SwipeToRemove(onRemove = { onRemove(s) }, modifier = Modifier.animateItem()) {
            WatchRow(
                symbol = s,
                quote = state.quotes[s],
                held = state.positions.any { it.ticker == s },
                nowSec = now,
                onClick = { onOpen(s) },
                onMove = if (sortCol.isEmpty()) ({ d -> onMove(s, d) }) else null,
                onRemove = { onRemove(s) },
                modifier = Modifier.background(TwColors.Bg),
            )
            }
        }
    }
}

@Composable
private fun WatchRow(
    symbol: String, quote: Quote?, held: Boolean, nowSec: Long,
    onClick: () -> Unit, onMove: ((Int) -> Unit)?, onRemove: () -> Unit, modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    val day = quote?.changePct
    // narrow phones or large font: drop the sparkline so price and change always fit
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / androidx.compose.ui.platform.LocalDensity.current.fontScale < 360
    val desc = buildString {
        append(symbol); quote?.let { append(", ").append(it.name).append(", ").append(Fmt.price(it.price)).append(" ").append(it.currency) }
        day?.let { append(", ").append(if (it >= 0) "plus " else "minus ").append(Fmt.number(kotlin.math.abs(it), 2)).append(" Prozent") }
    }
    Box(modifier) {
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = desc }.pressable(onClick, { menu = true }).padding(horizontal = 20.dp, vertical = 12.dp).animateContentSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TickerAvatar(symbol)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(symbol, style = TwType.Headline, color = TwColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (held) {
                            Spacer(Modifier.width(6.dp))
                            Box(Modifier.size(6.dp).clip(CircleShape).background(TwColors.Accent))
                        }
                    }
                    if (quote != null) Text(quote.name, style = TwType.Caption, color = TwColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    else Skeleton(Modifier.padding(top = 4.dp).width(90.dp).height(10.dp))
                }
                if (!compact) {
                    Box(Modifier.width(64.dp).height(30.dp)) {
                        Sparkline(quote?.spark ?: emptyList(), TwColors.forChange(day), Modifier.fillMaxSize(), baseline = quote?.prevClose)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.widthIn(min = 88.dp)) {
                    if (quote != null) {
                        LiveText(Fmt.price(quote.price), quote.price, TwType.Num.copy(fontSize = androidx.compose.ui.unit.TextUnit(16f, androidx.compose.ui.unit.TextUnitType.Sp)))
                        Spacer(Modifier.height(4.dp))
                        ChangePill(day)
                    } else {
                        Skeleton(Modifier.width(64.dp).height(14.dp))
                        Spacer(Modifier.height(6.dp))
                        Skeleton(Modifier.width(52.dp).height(18.dp))
                    }
                }
            }
            if (quote != null) {
                // the remaining desktop columns as one quiet line under the name
                Row(Modifier.padding(start = 52.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val ext = quote.extPct
                    if (ext != null) Metric(if (quote.extSession == "PRE") "Vorb." else "Nachb.", signedPct(ext), TwColors.forChange(ext))
                    val rsi = quote.rsi
                    if (rsi != null) Metric("RSI", Fmt.number(rsi, 0), when {
                        rsi >= 70 -> TwColors.Down
                        rsi <= 30 -> TwColors.Up
                        else -> TwColors.Muted
                    })
                    if (!compact) quote.high52DistPct()?.let { Metric("52W", signedPct(it, 1), TwColors.Muted) }
                    Spacer(Modifier.weight(1f))
                    quote.tp?.state(nowSec)?.takeIf { it != com.terminalwidget.core.MarketState.REGULAR }?.let { MarketDot(it) }
                }
            }
        }
        Hairline(Modifier.align(Alignment.BottomStart), start = 72.dp)
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = TwColors.Elevated, shape = RoundedCornerShape(14.dp)) {
            DropdownMenuItem(text = { Text("Chart öffnen", style = TwType.Body) }, onClick = { menu = false; onClick() })
            if (onMove != null) {
                DropdownMenuItem(text = { Text("Nach oben", style = TwType.Body) }, onClick = { menu = false; onMove(-1) })
                DropdownMenuItem(text = { Text("Nach unten", style = TwType.Body) }, onClick = { menu = false; onMove(1) })
            }
            DropdownMenuItem(text = { Text("Entfernen", style = TwType.Body, color = TwColors.Down) }, onClick = { menu = false; onRemove() })
        }
    }
}

@Composable
private fun Metric(label: String, value: String, color: Color) {
    Text(label, style = TwType.Caption, color = TwColors.Faint, maxLines = 1, softWrap = false)
    Text(" $value", maxLines = 1, softWrap = false, style = TwType.Caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = color, modifier = Modifier.padding(end = 12.dp))
}

/** Small coloured dot with the market state ("Offen", "Vorb." ...). */
@Composable
fun MarketDot(ms: com.terminalwidget.core.MarketState) {
    val c = marketColor(ms)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(5.dp))
        Text(ms.short, style = TwType.Caption, color = c)
    }
}

/** Symbol search with Yahoo suggestions; a typed symbol can also be added as is. */
@Composable
fun AddSymbolDialog(vm: AppViewModel, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    val hits by vm.search.collectAsState()
    LaunchedEffect(q) { vm.search(q) }
    TwSheet(
        onDismissRequest = onDismiss,
        containerColor = TwColors.Elevated,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Wert hinzufügen", style = TwType.Title) },
        text = {
            Column {
                OutlinedTextField(
                    q, { q = it }, singleLine = true, placeholder = { Text("Symbol, Name oder ISIN", color = TwColors.Faint) },
                    leadingIcon = { Icon(TwIcons.Search, null, tint = TwColors.Muted) },
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = TwColors.Border, focusedBorderColor = TwColors.Accent, unfocusedContainerColor = TwColors.Card, focusedContainerColor = TwColors.Card),
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(Modifier.heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(hits, key = { it.symbol }) { h ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable({ onPick(h.symbol) }).padding(vertical = 8.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            TickerAvatar(h.symbol, 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(h.symbol, style = TwType.BodyStrong)
                                Text("${h.name} · ${h.exchange}", style = TwType.Caption, color = TwColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (q.isNotBlank()) onPick(q) }, enabled = q.isNotBlank()) { Text(if (q.isBlank()) "Übernehmen" else "„${q.trim().uppercase().take(12)}“ übernehmen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen", color = TwColors.Muted) } },
    )
}

/** Swipe a row to the left to remove it (undo comes from the snackbar). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SwipeToRemove(onRemove: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val st = androidx.compose.material3.rememberSwipeToDismissBoxState(
        confirmValueChange = {
            if (it == androidx.compose.material3.SwipeToDismissBoxValue.EndToStart) {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onRemove(); true
            } else false
        },
        positionalThreshold = { it * 0.4f },
    )
    androidx.compose.material3.SwipeToDismissBox(
        state = st, modifier = modifier,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            val p = st.progress.coerceIn(0f, 1f)
            Box(Modifier.fillMaxSize().background(TwColors.Down.copy(alpha = 0.15f + 0.6f * p)).padding(end = 24.dp), contentAlignment = Alignment.CenterEnd) {
                Text("Entfernen", style = TwType.Label, color = TwColors.Text)
            }
        },
    ) { content() }
}
