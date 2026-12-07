package com.terminalwidget.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.AppViewModel
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Quote

/** Column widths of the desktop watchlist grid (05-ChartViews.ps1), in dp. */
private object Col {
    val Sym = 72.dp
    val Spark = 46.dp
    val Price = 92.dp
    val Day = 60.dp
    val Ext = 56.dp
    val Rsi = 38.dp
    val Dist = 54.dp
    val Market = 48.dp
    val total = Sym + Spark + Price + Day + Ext + Rsi + Dist + Market + 12.dp
}

/**
 * The desktop watchlist: Ticker | 5D | Kurs | Tag % | Ext % | RSI | 52W-H | Markt,
 * same colours and formats. Swipe sideways when the screen is narrower than the grid.
 */
@Composable
fun WatchlistScreen(state: AppState, vm: AppViewModel, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val now = System.currentTimeMillis() / 1000
    // header click sorts like the desktop: ascending, descending, back to the own order
    var sortCol by rememberSaveable { mutableStateOf("") }
    var desc by rememberSaveable { mutableStateOf(false) }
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
    val onSort: (String) -> Unit = { c ->
        when {
            sortCol != c -> { sortCol = c; desc = c != "Ticker" }
            desc == (c != "Ticker") -> desc = !desc
            else -> sortCol = ""
        }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = if (maxWidth > Col.total) maxWidth else Col.total
        Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
            Column(Modifier.width(width)) {
                HeaderRow(sortCol, desc, onSort)
                LazyColumn(Modifier.fillMaxSize()) {
                    items(list, key = { it }) { s ->
                        WatchRow(
                            symbol = s,
                            quote = state.quotes[s],
                            held = state.positions.any { it.ticker == s },
                            nowSec = now,
                            onClick = { onOpen(s) },
                            onMove = if (sortCol.isEmpty()) ({ vm.moveSymbol(s, it) }) else null,
                            onRemove = { vm.removeSymbol(s) },
                        )
                        HorizontalDivider(color = TwColors.Grid, thickness = 0.5.dp)
                    }
                    if (state.watchlist.isEmpty()) {
                        item { Text("Watchlist ist leer. Mit + einen Wert hinzufügen.", color = TwColors.Muted, modifier = Modifier.padding(16.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderRow(sortCol: String, desc: Boolean, onSort: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().background(TwColors.Header).padding(horizontal = 6.dp, vertical = 6.dp)) {
        HCell("Ticker", Col.Sym, sortCol, desc, onSort, TextAlign.Start)
        HCell("5D", Col.Spark, sortCol, desc, null, TextAlign.Center)
        HCell("Kurs", Col.Price, sortCol, desc, onSort)
        HCell("Tag %", Col.Day, sortCol, desc, onSort)
        HCell("Ext %", Col.Ext, sortCol, desc, onSort)
        HCell("RSI", Col.Rsi, sortCol, desc, onSort)
        HCell("52W-H", Col.Dist, sortCol, desc, onSort)
        HCell("Markt", Col.Market, sortCol, desc, onSort)
    }
}

@Composable
private fun HCell(t: String, w: androidx.compose.ui.unit.Dp, sortCol: String, desc: Boolean, onSort: ((String) -> Unit)?, align: TextAlign = TextAlign.End) {
    val active = sortCol == t
    Text(
        t + if (active) (if (desc) "▼" else "▲") else "",
        color = if (active) TwColors.Accent else TwColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, textAlign = align, maxLines = 1,
        modifier = Modifier.width(w).then(if (onSort != null) Modifier.clickable { onSort(t) } else Modifier),
    )
}

@Composable
private fun Cell(t: String, w: androidx.compose.ui.unit.Dp, color: androidx.compose.ui.graphics.Color = TwColors.Text, align: TextAlign = TextAlign.End) {
    Text(t, color = color, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, textAlign = align, maxLines = 1, modifier = Modifier.width(w))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WatchRow(
    symbol: String, quote: Quote?, held: Boolean, nowSec: Long,
    onClick: () -> Unit, onMove: ((Int) -> Unit)?, onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val day = quote?.changePct
    Box {
        Row(
            Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = { menu = true })
                .padding(horizontal = 6.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.width(Col.Sym), verticalAlignment = Alignment.CenterVertically) {
                Text(symbol, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, fontSize = 13.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (held) Text(" ●", color = TwColors.Accent, fontSize = 8.sp)
            }
            Box(Modifier.width(Col.Spark).height(20.dp).padding(horizontal = 3.dp)) {
                Sparkline(quote?.spark ?: emptyList(), TwColors.forChange(day), Modifier.fillMaxSize())
            }
            Cell(quote?.let { Fmt.number(it.price, 2) + " " + it.currency } ?: "–", Col.Price)
            Cell(day?.let { (if (it >= 0) "+" else "") + Fmt.number(it, 2) + "%" } ?: "–", Col.Day, TwColors.forChange(day))
            val ext = quote?.extPct
            Cell(ext?.let { (if (it >= 0) "+" else "") + Fmt.number(it, 2) + "%" } ?: "-", Col.Ext, if (ext == null) TwColors.Muted else TwColors.forChange(ext))
            val rsi = quote?.rsi
            Cell(rsi?.let { Fmt.number(it, 1) } ?: "-", Col.Rsi, when {
                rsi == null -> TwColors.Muted
                rsi >= 70 -> TwColors.Down
                rsi <= 30 -> TwColors.Up
                else -> TwColors.Text
            })
            Cell(quote?.high52DistPct()?.let { Fmt.number(it, 1) + "%" } ?: "-", Col.Dist)
            val ms = quote?.tp?.state(nowSec)
            Cell(ms?.short ?: "-", Col.Market, ms?.let { marketColor(it) } ?: TwColors.Muted)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            quote?.name?.let { DropdownMenuItem(text = { Text(it, color = TwColors.Muted) }, onClick = { menu = false; onClick() }) }
            if (onMove != null) {
                DropdownMenuItem(text = { Text("Nach oben") }, onClick = { menu = false; onMove(-1) })
                DropdownMenuItem(text = { Text("Nach unten") }, onClick = { menu = false; onMove(1) })
            }
            DropdownMenuItem(text = { Text("Entfernen", color = TwColors.Down) }, onClick = { menu = false; onRemove() })
        }
    }
}

/** Symbol search with Yahoo suggestions; a typed symbol can also be added as is. */
@Composable
fun AddSymbolDialog(vm: AppViewModel, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    val hits by vm.search.collectAsState()
    LaunchedEffect(q) { vm.search(q) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wert hinzufügen") },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, singleLine = true, label = { Text("Symbol, Name oder ISIN") })
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(hits, key = { it.symbol }) { h ->
                        Column(Modifier.fillMaxWidth().clickable { onPick(h.symbol) }.padding(vertical = 6.dp)) {
                            Text(h.symbol, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            Text("${h.name} · ${h.exchange}", color = TwColors.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (q.isNotBlank()) onPick(q) }, enabled = q.isNotBlank()) { Text("So übernehmen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
