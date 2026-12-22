package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.horizontalScroll

import sh.calvin.reorderable.ReorderableItem
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.AppViewModel
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Quote
import com.terminalwidget.core.TickerMood

private val SORTS = listOf("" to tr("Eigene Reihenfolge"), "Tag %" to tr("Tagesänderung"), "Ticker" to "Name A–Z", "Kurs" to tr("Kurs"), "Ext %" to tr("Vor-/Nachbörse"), "RSI" to "RSI", "52W-H" to tr("Abstand 52W-Hoch"), "Markt" to tr("Marktstatus"), "Ziel" to tr("Abstand Zielkurs"), "Gap" to tr("Eröffnungslücke"))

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
    lists: ListActions? = null,
    onReorder: ((List<String>) -> Unit)? = null,
    onAlert: ((String) -> Unit)? = null,
    onPosition: ((String) -> Unit)? = null,
    onMeta: ((String) -> Unit)? = null,
) {
    val now = System.currentTimeMillis() / 1000
    var editing by rememberSaveable { mutableStateOf(false) }
    val uiPrefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("tw_ui", 0)
    var tiles by remember { mutableStateOf(uiPrefs.getBoolean("wl_tiles", false)) }
    var order by remember(state.activeList, state.watchlist) { mutableStateOf(state.watchlist) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val reorder = sh.calvin.reorderable.rememberReorderableLazyListState(listState) { from, to ->
        val a = order.indexOf(from.key as? String); val b = order.indexOf(to.key as? String)
        if (a >= 0 && b >= 0) {
            order = order.toMutableList().apply { add(b, removeAt(a)) }
            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
        }
    }
    var sortCol by rememberSaveable { mutableStateOf("") }
    var desc by rememberSaveable { mutableStateOf(true) }
    var sortMenu by remember { mutableStateOf(false) }
    var screen by rememberSaveable { mutableStateOf("") }
    val list0 = remember(state.watchlist, state.quotes, state.targets, state.fx, sortCol, desc, if (sortCol == "Markt") now / 60 else 0L) {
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
                    "Ziel" -> state.targets[s]?.let { com.terminalwidget.core.TickerMeta.targetDistPct(it, q, state.fx) }
                    "Gap" -> q?.gapPct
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
    var custom by rememberSaveable { mutableStateOf("") }
    var options by rememberSaveable { mutableStateOf(false) }
    val filter = remember(custom) { com.terminalwidget.core.CustomScreen.decode(custom) }
    if (options) FilterSheet((filter ?: com.terminalwidget.core.CustomScreen()).copy(sort = sortCol, descending = desc), {
        custom = it.encode()
        screen = "custom"
        sortCol = it.sort
        desc = it.descending
        editing = false
    }, { options = false })
    val list = remember(list0, screen, state.quotes, filter) {
        if (screen == "custom" && filter != null) list0.filter { filter.matches(state.quotes[it]) }
        else com.terminalwidget.core.Screener.filter(screen, list0, state.quotes)
    }
    if (state.watchlist.isEmpty()) {
        Column(modifier.fillMaxSize()) {
            if (lists != null) ListBar(state, lists, Modifier.padding(top = 4.dp))
            val name = state.lists.firstOrNull { it.id == state.activeList }?.name ?: "Watchlist"
            EmptyState(TwIcons.Watchlist, tr("„{0}“ ist leer", name), tr("Füge Aktien, ETFs, Indizes oder Kryptowährungen hinzu und verfolge sie live."),
                Modifier.padding(top = 40.dp), tr("Wert hinzufügen"), onAdd)
        }
        return
    }
    LazyColumn(modifier.fillMaxSize().testTag("watchlist"), state = listState, contentPadding = PaddingValues(bottom = 96.dp)) {
        if (state.positions.isNotEmpty() && onDepot != null) item(key = "hero") {
            DepotHeroCard(state, onDepot, Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp))
        }
        item(key = "movers") { MoversRow(state, onOpen) }
        if (lists != null) item(key = "lists") { ListBar(state, lists, Modifier.padding(top = 18.dp)) }
        item(key = "screener") {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(tr("Eigene Filter"), screen == "custom") { options = true }
                com.terminalwidget.core.Screener.PRESETS.forEach { (key, label) -> Chip(label, key == screen) { screen = key } }
            }
        }
        item(key = "head") {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = if (lists != null) 6.dp else 22.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (lists != null) tr("{0} WERTE", state.watchlist.size) else "WATCHLIST · ${state.watchlist.size}", style = TwType.Overline, color = TwColors.Muted, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
                if (onReorder != null && (sortCol.isEmpty() || editing)) {
                    Text(if (editing) tr("Fertig") else tr("Bearbeiten"), style = TwType.Label, color = if (editing) TwColors.Accent else TwColors.Muted, maxLines = 1, softWrap = false,
                        modifier = Modifier.clip(RoundedCornerShape(50)).pressable({ editing = !editing; sortCol = "" }).padding(horizontal = 10.dp, vertical = 6.dp))
                }
                if (!editing) {
                    Icon(if (tiles) TwIcons.More else TwIcons.Widget, if (tiles) tr("Als Liste") else tr("Als Kacheln"), tint = TwColors.Muted,
                        modifier = Modifier.clip(CircleShape).pressable({ tiles = !tiles; uiPrefs.edit().putBoolean("wl_tiles", tiles).apply() }).padding(8.dp).size(18.dp))
                }
                if (!editing) Box {
                    val label = if (sortCol.isEmpty()) tr("Sortieren") else SORTS.first { it.first == sortCol }.second + (if (desc) "  ↓" else "  ↑")
                    Text(label, style = TwType.Label, color = TwColors.Accent, maxLines = 1, overflow = TextOverflow.Ellipsis,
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
        if (!editing && list.isEmpty()) item {
            EmptyState(TwIcons.Search, tr("Keine Treffer"), tr("Filter ändern oder Kurse aktualisieren."), action = tr("Alle anzeigen"), onAction = { screen = "" })
        }
        if (editing) items(order, key = { it }) { s ->
            ReorderableItem(reorder, key = s) { dragging ->
                val lift by androidx.compose.animation.core.animateDpAsState(if (dragging) 8.dp else 0.dp, label = "lift")
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)
                        .shadow(lift, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp))
                        .background(if (dragging) TwColors.Elevated else TwColors.Card).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(26.dp).clip(CircleShape).background(TwColors.Down.copy(alpha = 0.16f)).pressable({ onRemove(s) }),
                        contentAlignment = Alignment.Center,
                    ) { Text("−", style = TwType.Headline, color = TwColors.Down) }
                    Spacer(Modifier.width(12.dp))
                    TickerAvatar(s, 34.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s, style = TwType.BodyStrong, maxLines = 1)
                        Text(state.quotes[s]?.name ?: "", style = TwType.Caption, color = TwColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    // drag handle: three bars
                    Column(
                        Modifier.draggableHandle(onDragStopped = { onReorder?.invoke(order) }).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) { repeat(3) { Box(Modifier.width(18.dp).height(2.dp).clip(RoundedCornerShape(1.dp)).background(TwColors.Faint)) } }
                }
            }
        } else if (tiles) items(list.chunked(3), key = { "t" + it.joinToString() }) { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { s -> HeatTile(s, state.quotes[s], Modifier.weight(1f)) { onOpen(s) } }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        } else items(list, key = { it }) { s ->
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
                others = if (lists != null) state.lists.filter { it.id != state.activeList } else emptyList(),
                onCopy = { target, move -> lists?.copy?.invoke(s, target, move) },
                onAlert = onAlert?.let { f -> { f(s) } },
                onPosition = onPosition?.let { f -> { f(s) } },
                targetPct = state.targets[s]?.let { com.terminalwidget.core.TickerMeta.targetDistPct(it, state.quotes[s], state.fx) },
                target = state.targets[s],
                note = state.notes[s]?.text,
                onMeta = onMeta?.let { f -> { f(s) } },
            )
            }
        }
    }
}

@Composable
private fun WatchRow(
    symbol: String, quote: Quote?, held: Boolean, nowSec: Long,
    onClick: () -> Unit, onMove: ((Int) -> Unit)?, onRemove: () -> Unit, modifier: Modifier = Modifier,
    others: List<com.terminalwidget.app.data.WatchlistRef> = emptyList(),
    onCopy: (String, Boolean) -> Unit = { _, _ -> },
    onAlert: (() -> Unit)? = null,
    onPosition: (() -> Unit)? = null,
    targetPct: Double? = null,
    target: com.terminalwidget.core.OwnTarget? = null,
    note: String? = null,
    onMeta: (() -> Unit)? = null,
) {
    var menu by remember { mutableStateOf(false) }
    val day = quote?.changePct
    // narrow phones or large font: drop the sparkline so price and change always fit
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / androidx.compose.ui.platform.LocalDensity.current.fontScale < 360
    val desc = buildString {
        append(symbol); quote?.let { append(", ").append(it.name).append(", ").append(Fmt.price(it.price)).append(" ").append(it.currency) }
        day?.let { append(", ").append(if (it >= 0) "plus " else "minus ").append(Fmt.number(kotlin.math.abs(it), 2)).append(tr(" Prozent")) }
    }
    Box(modifier) {
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = desc }.pressable(onClick, { menu = true }).padding(horizontal = 20.dp, vertical = Display.style.gap).animateContentSize()) {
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
                    if (quote != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(quote.name, Modifier.weight(1f, fill = false), style = TwType.Caption, color = TwColors.Muted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val style = Display.style
                        if (style.puls && style.watchPuls) TickerMood.of(day)?.let { mood ->
                            // No animation clock or tap handler per row. The row already announces the percentage.
                            PulsStill(style.figure, if (compact) 22.dp else 28.dp, mood.pose, mood.extreme, Modifier.padding(start = 3.dp))
                        }
                    } else Text(tr("Kein Kurs"), style = TwType.Caption, color = TwColors.Muted)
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
                        Text("–", style = TwType.Num, color = TwColors.Muted)
                    }
                }
            }
            if (quote != null) {
                // the remaining desktop columns as one quiet line under the name
                Row(Modifier.fillMaxWidth().padding(start = 52.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                  // scrolls sideways instead of clipping when the line is too long (large font, many values)
                  Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    val ext = quote.extPct
                    if (ext != null) Metric(if (quote.extSession == "PRE") tr("Vorb.") else tr("Nachb."), signedPct(ext), TwColors.forChange(ext))
                    val rsi = quote.rsi
                    if (rsi != null) Metric("RSI", Fmt.number(rsi, 0), when {
                        rsi >= 70 -> TwColors.Down
                        rsi <= 30 -> TwColors.Up
                        else -> TwColors.Muted
                    })
                    // distance only: the price itself is in the chart and the editor
                    if (target != null) Metric(tr("Ziel"), targetPct?.let { signedPct(it, 1) } ?: Fmt.price(target.price),
                        if (targetPct != null && kotlin.math.abs(targetPct) <= 2) TwColors.Warn else TwColors.Accent)
                    else if (!compact) quote.high52DistPct()?.let { Metric("52W", signedPct(it, 1), TwColors.Muted) }
                  }
                    quote.tp?.state(nowSec)?.takeIf { it != com.terminalwidget.core.MarketState.REGULAR }?.let { MarketDot(it) }
                }
            }
            if (quote != null && (!Display.style.compact || quote.reference)) QuoteStamp(quote, Modifier.padding(start = 52.dp, top = 4.dp))
            if (!note.isNullOrBlank()) {
                Text("✎ " + com.terminalwidget.core.TickerMeta.snippet(note, 70), style = TwType.Caption, color = TwColors.Muted, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 52.dp, top = 4.dp))
            }
        }
        Hairline(Modifier.align(Alignment.BottomStart), start = 72.dp)
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = TwColors.Elevated, shape = RoundedCornerShape(14.dp)) {
            DropdownMenuItem(text = { Text(tr("Chart öffnen"), style = TwType.Body) }, onClick = { menu = false; onClick() })
            if (onAlert != null) DropdownMenuItem(text = { Text(tr("Alarm anlegen"), style = TwType.Body) }, onClick = { menu = false; onAlert() })
            if (onPosition != null) DropdownMenuItem(text = { Text(if (held) tr("Position bearbeiten") else tr("Position anlegen"), style = TwType.Body) }, onClick = { menu = false; onPosition() })
            if (onMeta != null) DropdownMenuItem(text = { Text(tr("Zielkurs und Notiz"), style = TwType.Body) }, onClick = { menu = false; onMeta() })
            if (onMove != null) {
                DropdownMenuItem(text = { Text(tr("Nach oben"), style = TwType.Body) }, onClick = { menu = false; onMove(-1) })
                DropdownMenuItem(text = { Text(tr("Nach unten"), style = TwType.Body) }, onClick = { menu = false; onMove(1) })
            }
            others.forEach { o ->
                DropdownMenuItem(text = { Text(tr("Nach „{0}“ verschieben", o.name), style = TwType.Body) }, onClick = { menu = false; onCopy(o.id, true) })
                DropdownMenuItem(text = { Text(tr("In „{0}“ kopieren", o.name), style = TwType.Body) }, onClick = { menu = false; onCopy(o.id, false) })
            }
            DropdownMenuItem(text = { Text(tr("Entfernen"), style = TwType.Body, color = TwColors.Down) }, onClick = { menu = false; onRemove() })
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
        title = { Text(tr("Wert hinzufügen"), style = TwType.Title) },
        text = {
            Column {
                OutlinedTextField(
                    q, { q = it }, singleLine = true, placeholder = { Text(tr("Symbol, Name oder ISIN"), color = TwColors.Faint) },
                    leadingIcon = { Icon(TwIcons.Search, null, tint = TwColors.Muted) },
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = TwColors.Border, focusedBorderColor = TwColors.Accent, unfocusedContainerColor = TwColors.Card, focusedContainerColor = TwColors.Card),
                )
                Spacer(Modifier.height(10.dp))
                val state by vm.state.collectAsState()
                val have = remember(state.watchlist) { state.watchlist.toSet() }
                if (q.isBlank()) {
                    // quick picks while the search is empty
                    SUGGESTIONS.forEach { (title, picks) ->
                        val left = picks.filter { it.first !in have }
                        if (left.isNotEmpty()) {
                            Text(title.uppercase(), style = TwType.Overline, color = TwColors.Muted, modifier = Modifier.padding(start = 2.dp, top = 6.dp, bottom = 8.dp))
                            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                left.forEach { (sym, label) -> Chip(label, false) { onPick(sym) } }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
                LazyColumn(Modifier.heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(hits, key = { it.symbol }) { h ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable({ onPick(h.symbol) }).padding(vertical = 8.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            TickerAvatar(h.symbol, 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(h.symbol, style = TwType.BodyStrong)
                                Text("${h.name} · ${h.exchange}", style = TwType.Caption, color = TwColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (h.symbol in have) Text(tr("in Liste"), style = TwType.Caption, color = TwColors.Faint)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (q.isNotBlank()) onPick(q) }, enabled = q.isNotBlank()) { Text(if (q.isBlank()) tr("Übernehmen") else tr("„{0}“ übernehmen", q.trim().uppercase().take(12))) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Abbrechen"), color = TwColors.Muted) } },
    )
}

/** Heatmap tile: the stronger today's move, the stronger the colour. */
@Composable
private fun HeatTile(symbol: String, q: Quote?, modifier: Modifier, onClick: () -> Unit) {
    val pct = q?.changePct
    val base = when { pct == null || pct == 0.0 -> TwColors.Muted; pct > 0 -> TwColors.Up; else -> TwColors.Down }
    val strength = ((kotlin.math.abs(pct ?: 0.0) / 3.0).coerceIn(0.0, 1.0) * 0.55 + 0.12).toFloat()
    Column(
        modifier.height(84.dp).clip(RoundedCornerShape(14.dp)).background(base.copy(alpha = strength)).pressable(onClick).padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(symbol, style = TwType.BodyStrong, color = TwColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Column {
            Text(pct?.let { signedPct(it) } ?: "–", style = TwType.Num.copy(fontSize = 15.sp), color = TwColors.Text, maxLines = 1)
            Text(q?.let { Fmt.price(it.price) } ?: "", style = TwType.Caption, color = TwColors.Text.copy(alpha = 0.7f), maxLines = 1)
        }
    }
}

private val SUGGESTIONS = listOf(
    tr("Beliebt") to listOf("NVDA" to "NVDA", "AAPL" to "AAPL", "MSFT" to "MSFT", "AMZN" to "AMZN", "GOOGL" to "GOOGL", "TSLA" to "TSLA", "SAP.DE" to "SAP", "ASML.AS" to "ASML"),
    tr("Indizes, Krypto, Rohstoffe") to listOf("^GDAXI" to "DAX", "^GSPC" to "S&P 500", "^NDX" to "Nasdaq 100", "^ATX" to "ATX", "BTC-USD" to "Bitcoin", "EURUSD=X" to "EUR/USD", "GC=F" to "Gold"),
)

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
                Text(tr("Entfernen"), style = TwType.Label, color = TwColors.Text)
            }
        },
    ) { content() }
}

/** What the watchlist switcher can do. */
class ListActions(
    val switch: (String) -> Unit,
    val create: (String) -> Unit,
    val rename: (String, String) -> Unit,
    val delete: (String) -> Unit,
    val move: (String, Int) -> Unit,
    val widget: (String) -> Unit,
    val copy: (String, String, Boolean) -> Unit,
)

/** The watchlists as tabs: tap to switch, long press for rename / order / widget / delete, + for a new one. */
@Composable
fun ListBar(state: AppState, a: ListActions, modifier: Modifier = Modifier) {
    var menuFor by remember { mutableStateOf<String?>(null) }
    var nameAsk by remember { mutableStateOf<Pair<String?, String>?>(null) } // (id or null = new, current name)
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    androidx.compose.foundation.lazy.LazyRow(
        modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        items(state.lists, key = { it.id }) { w ->
            val on = w.id == state.activeList
            val n = state.listSymbols[w.id]?.size ?: 0
            Box {
                val bg by androidx.compose.animation.animateColorAsState(if (on) TwColors.Text else TwColors.Card, label = "lb")
                val fg by androidx.compose.animation.animateColorAsState(if (on) TwColors.Bg else TwColors.Muted, label = "lf")
                Row(
                    Modifier.clip(PillShape).background(bg).pressable({ if (!on) a.switch(w.id) }, { menuFor = w.id })
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(w.name, style = TwType.Label, color = fg, maxLines = 1)
                    Spacer(Modifier.width(6.dp))
                    Text(n.toString(), style = TwType.Caption, color = fg.copy(alpha = 0.6f))
                    if (w.id == state.widgetList && state.lists.size > 1) {
                        Spacer(Modifier.width(6.dp))
                        Icon(TwIcons.Widget, tr("im Widget"), tint = fg.copy(alpha = 0.6f), modifier = Modifier.size(12.dp))
                    }
                }
                DropdownMenu(menuFor == w.id, { menuFor = null }, containerColor = TwColors.Elevated, shape = RoundedCornerShape(14.dp)) {
                    DropdownMenuItem(text = { Text(tr("Umbenennen"), style = TwType.Body) }, onClick = { menuFor = null; nameAsk = w.id to w.name })
                    if (state.lists.size > 1) {
                        DropdownMenuItem(text = { Text(tr("Im Widget zeigen"), style = TwType.Body) }, onClick = { menuFor = null; a.widget(w.id) })
                        DropdownMenuItem(text = { Text(tr("Nach links"), style = TwType.Body) }, onClick = { menuFor = null; a.move(w.id, -1) })
                        DropdownMenuItem(text = { Text(tr("Nach rechts"), style = TwType.Body) }, onClick = { menuFor = null; a.move(w.id, 1) })
                        DropdownMenuItem(text = { Text(tr("Löschen"), style = TwType.Body, color = TwColors.Down) }, onClick = { menuFor = null; confirmDelete = w.id })
                    }
                }
            }
        }
        item(key = "+") {
            Box(
                Modifier.size(36.dp).clip(PillShape).background(TwColors.Card).border(1.dp, TwColors.Stroke, PillShape).pressable({ nameAsk = null to "" }),
                contentAlignment = Alignment.Center,
            ) { Text("+", style = TwType.Headline, color = TwColors.Accent) }
        }
    }
    nameAsk?.let { (id, current) ->
        var t by remember(id) { mutableStateOf(current) }
        TwSheet(
            onDismissRequest = { nameAsk = null },
            title = { Text(if (id == null) tr("Neue Watchlist") else tr("Watchlist umbenennen")) },
            text = {
                OutlinedTextField(t, { t = it.take(30) }, singleLine = true, placeholder = { Text(tr("z. B. Tech, Dividenden, Krypto"), color = TwColors.Faint) },
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(enabled = t.isNotBlank(), onClick = { if (id == null) a.create(t) else a.rename(id, t); nameAsk = null }) {
                    Text(if (id == null) tr("Anlegen") else tr("Speichern"))
                }
            },
            dismissButton = { TextButton(onClick = { nameAsk = null }) { Text(tr("Abbrechen"), color = TwColors.Muted) } },
        )
    }
    confirmDelete?.let { id ->
        val w = state.lists.firstOrNull { it.id == id }
        TwSheet(
            onDismissRequest = { confirmDelete = null },
            title = { Text(tr("„{0}“ löschen?", w?.name)) },
            text = { Text(tr("Die Watchlist mit {0} Werten wird gelöscht. Positionen und Alarme bleiben.", state.listSymbols[id]?.size ?: 0)) },
            confirmButton = { TextButton(onClick = { a.delete(id); confirmDelete = null }) { Text(tr("Löschen"), color = TwColors.Down) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(tr("Abbrechen"), color = TwColors.Muted) } },
        )
    }
}
