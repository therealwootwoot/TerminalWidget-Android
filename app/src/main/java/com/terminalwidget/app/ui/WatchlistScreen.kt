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
    // extras of the page and its rows, off at first so that ten values fit on one screen
    var movers by remember { mutableStateOf(uiPrefs.getBoolean("wl_movers", false)) }
    var metrics by remember { mutableStateOf(uiPrefs.getBoolean("wl_metrics", false)) }
    var sources by remember { mutableStateOf(uiPrefs.getBoolean("wl_source", false)) }
    fun keep(key: String, on: Boolean) = uiPrefs.edit().putBoolean(key, on).apply()
    var tools by remember { mutableStateOf(false) }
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
    val sortLabel = SORTS.firstOrNull { it.first == sortCol }?.second.orEmpty() + (if (desc) " ↓" else " ↑")
    if (tools) WatchTools(
        canEdit = onReorder != null, onAdd = { tools = false; onAdd() }, onEdit = { tools = false; editing = true; sortCol = ""; screen = "" },
        screen = screen, onScreen = { screen = it }, onCustom = { tools = false; options = true },
        sort = sortCol, sortLabel = sortLabel, onSort = { col -> if (col == sortCol && col.isNotEmpty()) desc = !desc else { sortCol = col; desc = col != "Ticker" } },
        tiles = tiles, onTiles = { tiles = it; keep("wl_tiles", it) },
        movers = movers, onMovers = { movers = it; keep("wl_movers", it) },
        metrics = metrics, onMetrics = { metrics = it; keep("wl_metrics", it) },
        sources = sources, onSources = { sources = it; keep("wl_source", it) },
        onDismiss = { tools = false },
    )
    Column(modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (lists != null) ListBar(state, lists, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
        if (editing) TextButton(onClick = { editing = false }) { Text(tr("Fertig")) }
        else IconCircle(TwIcons.Tune, tr("Filter, Sortieren, Hinzufügen"), { tools = true }, tint = if (screen.isNotEmpty() || sortCol.isNotEmpty()) TwColors.Accent else TwColors.Muted)
    }
    LazyColumn(Modifier.fillMaxSize().testTag("watchlist"), state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
        if (state.positions.isNotEmpty() && onDepot != null) item(key = "hero") { DepotLine(state, onDepot) }
        if (movers) item(key = "movers") { MoversRow(state, onOpen) }
        if (!editing && (screen.isNotEmpty() || sortCol.isNotEmpty())) item(key = "active") {
            // what is set behind the symbol stays in sight and goes away with one tap
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (screen.isNotEmpty()) Chip((if (screen == "custom") tr("Eigene Filter") else com.terminalwidget.core.Screener.PRESETS.firstOrNull { it.first == screen }?.second.orEmpty()) + "  ✕", true) { screen = "" }
                if (sortCol.isNotEmpty()) Chip("$sortLabel  ✕", true) { sortCol = "" }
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
        } else if (tiles) item(key = "tiles") {
            Heatmap(state, list, onOpen, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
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
                modifier = Modifier.background(pageColor),
                others = if (lists != null) state.lists.filter { it.id != state.activeList } else emptyList(),
                onCopy = { target, move -> lists?.copy?.invoke(s, target, move) },
                onAlert = onAlert?.let { f -> { f(s) } },
                onPosition = onPosition?.let { f -> { f(s) } },
                targetPct = state.targets[s]?.let { com.terminalwidget.core.TickerMeta.targetDistPct(it, state.quotes[s], state.fx) },
                target = state.targets[s],
                note = state.notes[s]?.text,
                onMeta = onMeta?.let { f -> { f(s) } },
                metrics = metrics || Display.style.expert, source = sources || Display.style.expert, sort = sortCol,
            )
            }
        }
        if (!editing) item(key = "add") {
            TextButton(onAdd, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) { Text(tr("Wert hinzufügen")) }
        }
    }
    }
}

/** The depot as one line above the list: value and today. */
@Composable
private fun DepotLine(state: AppState, onOpen: () -> Unit) {
    val sum = state.summary
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).pressable(onOpen).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (state.depots.isNotEmpty()) state.depotName else tr("Depot"), Modifier.weight(1f), style = TwType.Label, color = TwColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        LiveText(pMoney(sum.marketValue, sum.base), sum.marketValue, TwType.BodyStrong)
        if (sum.incomplete > 0) Text(tr(" · Teilsumme"), style = TwType.Caption, color = TwColors.Warn, maxLines = 1)
        Spacer(Modifier.width(10.dp))
        ChangePill(sum.dayPct)
        Text("›", Modifier.padding(start = 8.dp), style = TwType.Headline, color = TwColors.Muted)
    }
    Hairline()
}

/** Everything that used to stand between the depot and the list. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun WatchTools(
    canEdit: Boolean, onAdd: () -> Unit, onEdit: () -> Unit,
    screen: String, onScreen: (String) -> Unit, onCustom: () -> Unit,
    sort: String, sortLabel: String, onSort: (String) -> Unit,
    tiles: Boolean, onTiles: (Boolean) -> Unit,
    movers: Boolean, onMovers: (Boolean) -> Unit,
    metrics: Boolean, onMetrics: (Boolean) -> Unit,
    sources: Boolean, onSources: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) = TwSheet(
    onDismissRequest = onDismiss, title = { Text("Watchlist") },
    text = {
        Column {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(tr("Wert hinzufügen"), onAdd, Modifier.weight(1f))
                if (canEdit) SecondaryButton(tr("Bearbeiten"), onEdit, Modifier.weight(1f))
            }
            SectionHeader(tr("Ansicht"))
            Segmented(listOf(tr("Liste"), "Heatmap"), if (tiles) 1 else 0, { onTiles(it == 1) })
            SectionHeader(tr("Sortieren"))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SORTS.forEach { (col, label) -> Chip(if (col == sort && col.isNotEmpty()) sortLabel else label, col == sort) { onSort(col) } }
            }
            SectionHeader(tr("Filter"))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                com.terminalwidget.core.Screener.PRESETS.forEach { (key, label) -> Chip(label, key == screen) { onScreen(key) } }
                Chip(tr("Eigene Filter"), screen == "custom", onClick = onCustom)
            }
            SectionHeader(tr("Zusätzlich zeigen"))
            SwitchRow(tr("Größte Bewegungen heute"), movers, onChange = onMovers)
            SwitchRow(tr("RSI und Abstand zum 52W-Hoch"), metrics, onChange = onMetrics)
            SwitchRow(tr("Kursquelle und Uhrzeit"), sources, onChange = onSources)
        }
    },
    confirmButton = { TextButton(onDismiss) { Text(tr("Fertig")) } },
)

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
    metrics: Boolean = false, source: Boolean = false, sort: String = "",
) {
    var menu by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val favorite = symbol in Display.style.favorites
    val day = quote?.changePct
    // narrow phones or large font: drop the sparkline so price and change always fit
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / androidx.compose.ui.platform.LocalDensity.current.fontScale < 360
    val desc = buildString {
        append(symbol); if (favorite) append(", ").append(tr("Favorit"))
        quote?.let { append(", ").append(it.name).append(", ").append(Fmt.price(it.price)).append(" ").append(it.currency) }
        day?.let { append(", ").append(if (it >= 0) "plus " else "minus ").append(Fmt.number(kotlin.math.abs(it), 2)).append(tr(" Prozent")) }
    }
    Box(modifier) {
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = desc }.pressable(onClick, { menu = true }).padding(horizontal = 20.dp, vertical = if (Display.style.compact) 4.dp else 7.dp).animateContentSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TickerAvatar(symbol, 36.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (favorite) "★ $symbol" else symbol, style = TwType.Headline, color = TwColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (held) {
                            Spacer(Modifier.width(6.dp))
                            Box(Modifier.size(6.dp).clip(CircleShape).background(TwColors.Accent))
                        }
                        val style = Display.style
                        if (style.puls && style.watchPuls) TickerMood.of(day)?.let { mood ->
                            // No animation clock or tap handler per row. The row already announces the percentage.
                            PulsStill(style.figure, if (compact) 20.dp else 24.dp, mood.pose, mood.extreme, Modifier.padding(start = 5.dp))
                        }
                        if (!note.isNullOrBlank()) Text(" ✎", style = TwType.Caption, color = TwColors.Muted, maxLines = 1)
                    }
                    if (quote != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        val ext = quote.extPct
                        // before and after the market the move there is worth more than the name
                        if (ext != null) Metric(if (quote.extSession == "PRE") tr("Vorb.") else tr("Nachb."), signedPct(ext), TwColors.forChange(ext))
                        else Text(quote.name, style = TwType.Caption, color = TwColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else Text(tr("Kein Kurs"), style = TwType.Caption, color = TwColors.Muted)
                }
                if (!compact) {
                    Box(Modifier.width(60.dp).height(28.dp)) {
                        Sparkline(quote?.spark ?: emptyList(), TwColors.forChange(day), Modifier.fillMaxSize(), baseline = quote?.prevClose)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.widthIn(min = 88.dp)) {
                    if (quote != null) {
                        LiveText(Fmt.price(quote.price), quote.price, TwType.Num.copy(fontSize = 16.sp, lineHeight = 20.sp))
                        Spacer(Modifier.height(2.dp))
                        ChangePill(day)
                    } else {
                        Text("–", style = TwType.Num, color = TwColors.Muted)
                    }
                }
            }
            if (quote != null) {
                // one quiet line for what was asked for: the switches, the column the list is sorted by, a target within reach
                val rsi = quote.rsi?.takeIf { metrics || sort == "RSI" }
                val near = target != null && (metrics || sort == "Ziel" || targetPct != null && kotlin.math.abs(targetPct) <= 2)
                val high = quote.high52DistPct()?.takeIf { metrics || sort == "52W-H" }
                val gap = quote.gapPct?.takeIf { sort == "Gap" }
                val ms = quote.tp?.state(nowSec)?.takeIf { sort == "Markt" || metrics && it != com.terminalwidget.core.MarketState.REGULAR }
                if (rsi != null || near || high != null || gap != null || ms != null) Row(Modifier.fillMaxWidth().padding(start = 48.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    // scrolls sideways instead of clipping when the line is too long (large font, many values)
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                        if (rsi != null) Metric("RSI", Fmt.number(rsi, 0), if (rsi >= 70) TwColors.Down else if (rsi <= 30) TwColors.Up else TwColors.Muted)
                        // distance only: the price itself is in the chart and the editor
                        if (near) Metric(tr("Ziel"), targetPct?.let { signedPct(it, 1) } ?: Fmt.price(target!!.price),
                            if (targetPct != null && kotlin.math.abs(targetPct) <= 2) TwColors.Warn else TwColors.Accent)
                        if (high != null) Metric("52W", signedPct(high, 1), TwColors.Muted)
                        if (gap != null) Metric("Gap", signedPct(gap, 1), TwColors.forChange(gap))
                    }
                    if (ms != null) MarketDot(ms)
                }
            }
            if (quote != null && (source || quote.reference)) QuoteStamp(quote, Modifier.padding(start = 48.dp, top = 4.dp))
            if (!note.isNullOrBlank() && metrics) {
                Text(com.terminalwidget.core.TickerMeta.snippet(note, 70), style = TwType.Caption, color = TwColors.Muted, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 48.dp, top = 4.dp))
            }
        }
        Hairline(Modifier.align(Alignment.BottomStart), start = 68.dp)
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = TwColors.Elevated, shape = RoundedCornerShape(14.dp)) {
            DropdownMenuItem(text = { Text(tr("Chart öffnen"), style = TwType.Body) }, onClick = { menu = false; onClick() })
            DropdownMenuItem(text = { Text(if (favorite) tr("Favorit entfernen") else tr("Als Favorit merken"), style = TwType.Body) },
                onClick = { menu = false; Display.favorite(context, symbol) })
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
            // the row itself may be see-through, so nothing lies behind it while it rests
            if (st.dismissDirection != androidx.compose.material3.SwipeToDismissBoxValue.Settled) Box(Modifier.fillMaxSize().background(TwColors.Down.copy(alpha = 0.15f + 0.6f * p)).padding(end = 24.dp), contentAlignment = Alignment.CenterEnd) {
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
