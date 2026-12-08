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

private val SORTS = listOf("" to "Eigene", "Tag %" to "Tag %", "Ticker" to "A–Z", "Kurs" to "Kurs", "Ext %" to "Ext %", "RSI" to "RSI", "52W-H" to "52W", "Markt" to "Markt")

/**
 * The desktop watchlist (Ticker | 5D | Kurs | Tag % | Ext % | RSI | 52W-H | Markt) laid out for a phone:
 * one card row per value with the same data, colours and formats; sorting through the chips on top.
 */
@Composable
fun WatchlistScreen(state: AppState, vm: AppViewModel, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val now = System.currentTimeMillis() / 1000
    var sortCol by rememberSaveable { mutableStateOf("") }
    var desc by rememberSaveable { mutableStateOf(true) }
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
    LazyColumn(modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 88.dp)) {
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                SORTS.forEach { (col, label) ->
                    val on = sortCol == col
                    ToolButton(label + if (on && col.isNotEmpty()) (if (desc) " ↓" else " ↑") else "", on) {
                        if (on && col.isNotEmpty()) desc = !desc else { sortCol = col; desc = col != "Ticker" }
                    }
                }
            }
        }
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
        }
        if (state.watchlist.isEmpty()) {
            item { Text("Watchlist ist leer. Mit + einen Wert hinzufügen.", color = TwColors.Muted, modifier = Modifier.padding(16.dp)) }
        }
    }
}

private fun signedPct(v: Double, d: Int = 2) = (if (v >= 0) "+" else "−") + Fmt.number(kotlin.math.abs(v), d) + " %"

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WatchRow(
    symbol: String, quote: Quote?, held: Boolean, nowSec: Long,
    onClick: () -> Unit, onMove: ((Int) -> Unit)?, onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val day = quote?.changePct
    Box(Modifier.padding(horizontal = 10.dp, vertical = 3.dp)) {
        Column(
            Modifier.fillMaxWidth().background(TwColors.Card, androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                .combinedClickable(onClick = onClick, onLongClick = { menu = true })
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(symbol, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false))
                        if (held) Text("  ●", color = TwColors.Accent, fontSize = 9.sp)
                    }
                    Text(quote?.name ?: "", color = TwColors.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.width(72.dp).height(30.dp).padding(horizontal = 6.dp)) {
                    Sparkline(quote?.spark ?: emptyList(), TwColors.forChange(day), Modifier.fillMaxSize())
                }
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(112.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(quote?.let { Fmt.price(it.price) } ?: "–", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(quote?.let { " " + it.currency } ?: "", color = TwColors.Muted, fontSize = 11.sp, modifier = Modifier.padding(bottom = 2.dp))
                    }
                    Spacer(Modifier.height(3.dp))
                    Box(
                        Modifier.background(TwColors.forChange(day).copy(alpha = if (day == null) 0.1f else 0.18f), androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                        Text(day?.let { signedPct(it) } ?: "–", color = TwColors.forChange(day), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            // the remaining desktop columns as one quiet line
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val ext = quote?.extPct
                Metric("Ext", ext?.let { signedPct(it) } ?: "–", if (ext == null) TwColors.Muted else TwColors.forChange(ext))
                val rsi = quote?.rsi
                Metric("RSI", rsi?.let { Fmt.number(it, 0) } ?: "–", when {
                    rsi == null -> TwColors.Muted
                    rsi >= 70 -> TwColors.Down
                    rsi <= 30 -> TwColors.Up
                    else -> TwColors.Text
                })
                val dist = quote?.high52DistPct()
                Metric("52W-H", dist?.let { Fmt.number(it, 1) + " %" } ?: "–", TwColors.Text)
                Spacer(Modifier.weight(1f))
                val ms = quote?.tp?.state(nowSec)
                if (ms != null) MarketBadge(ms)
            }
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

@Composable
private fun Metric(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Text(label, color = TwColors.Muted, fontSize = 11.sp)
    Text(" $value", color = color, fontSize = 12.sp, modifier = Modifier.padding(end = 12.dp))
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
                            Text(h.symbol, fontWeight = FontWeight.Bold, fontFamily = TwFonts.Num)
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
