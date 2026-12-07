package com.terminalwidget.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.AppViewModel
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Quote

@Composable
fun WatchlistScreen(state: AppState, vm: AppViewModel, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(modifier.fillMaxSize()) {
        items(state.watchlist, key = { it }) { s ->
            WatchRow(
                symbol = s,
                quote = state.quotes[s],
                held = state.positions.any { it.ticker == s },
                onClick = { onOpen(s) },
                onMove = { vm.moveSymbol(s, it) },
                onRemove = { vm.removeSymbol(s) },
            )
            HorizontalDivider(color = TwColors.Grid)
        }
        if (state.watchlist.isEmpty()) {
            item { Text("Watchlist ist leer. Mit + einen Wert hinzufügen.", color = TwColors.Muted, modifier = Modifier.padding(16.dp)) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WatchRow(symbol: String, quote: Quote?, held: Boolean, onClick: () -> Unit, onMove: (Int) -> Unit, onRemove: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val col = TwColors.forChange(quote?.changePct)
    Box {
        Row(
            Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = { menu = true })
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(symbol, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, fontSize = 15.sp)
                    if (held) Text("  ●", color = TwColors.Accent, fontSize = 10.sp)
                }
                Text(quote?.name ?: "", color = TwColors.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Sparkline(quote?.spark ?: emptyList(), col, Modifier.width(64.dp).height(28.dp), baseline = quote?.prevClose)
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(104.dp)) {
                Text(
                    quote?.let { Fmt.price(it.price) + " " + com.terminalwidget.core.Currency.symbol(it.currency) } ?: "–",
                    fontFamily = FontFamily.Monospace, fontSize = 14.sp,
                )
                Box(Modifier.background(col.copy(alpha = 0.15f)).padding(horizontal = 4.dp)) {
                    Text(quote?.changePct?.let { Fmt.pct(it) } ?: "", color = col, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Nach oben") }, onClick = { menu = false; onMove(-1) })
            DropdownMenuItem(text = { Text("Nach unten") }, onClick = { menu = false; onMove(1) })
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
