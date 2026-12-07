package com.terminalwidget.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.AppState
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.PositionValue
import com.terminalwidget.core.Position
import com.terminalwidget.core.Yahoo

@Composable
fun DepotScreen(state: AppState, onOpen: (String) -> Unit, onEdit: (Position) -> Unit, modifier: Modifier = Modifier) {
    val sum = state.summary
    LazyColumn(modifier.fillMaxSize()) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = TwColors.Card), modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text("Depotwert", color = TwColors.Muted, fontSize = 12.sp)
                    Text(Fmt.money(sum.marketValue, sum.base), fontSize = 28.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.height(6.dp))
                    Row {
                        Column(Modifier.weight(1f)) {
                            Text("Heute", color = TwColors.Muted, fontSize = 12.sp)
                            Text(Fmt.signedMoney(sum.dayPnl, sum.base) + (sum.dayPct?.let { "  " + Fmt.pct(it) } ?: ""),
                                color = TwColors.forChange(sum.dayPnl), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Gesamt G/V", color = TwColors.Muted, fontSize = 12.sp)
                            Text(Fmt.signedMoney(sum.pnl, sum.base) + (sum.pnlPct?.let { "  " + Fmt.pct(it) } ?: ""),
                                color = TwColors.forChange(sum.pnl), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                        }
                    }
                    state.cashInfo?.let { ci ->
                        val inBase = state.cashInBase
                        Spacer(Modifier.height(6.dp))
                        Row {
                            Column(Modifier.weight(1f)) {
                                Text("Cash", color = TwColors.Muted, fontSize = 12.sp)
                                Text(Fmt.money(ci.balance, ci.currency), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                            }
                            if (inBase != null) Column(Modifier.weight(1f)) {
                                Text("Depot + Cash", color = TwColors.Muted, fontSize = 12.sp)
                                Text(Fmt.money(sum.marketValue + inBase, sum.base), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                            }
                        }
                    }
                    if (sum.incomplete > 0) {
                        Text("${sum.incomplete} Position(en) ohne Kurs oder Wechselkurs, nicht in der Summe.",
                            color = TwColors.Warn, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
        items(sum.positions, key = { it.position.ticker }) { v ->
            PositionRow(v, sum.marketValue, state.base, onClick = { onOpen(v.position.ticker) }, onLong = { onEdit(v.position) })
            HorizontalDivider(color = TwColors.Grid)
        }
        if (sum.positions.isEmpty()) {
            item {
                Text("Noch keine Positionen. Mit + anlegen oder in den Einstellungen die portfolio.json vom Desktop importieren.",
                    color = TwColors.Muted, modifier = Modifier.padding(16.dp))
            }
        }
    }
}

@Composable
private fun PositionRow(v: PositionValue, total: Double, base: String, onClick: () -> Unit, onLong: () -> Unit) {
    val p = v.position
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(p.ticker, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Text(
                "${Fmt.number(p.shares, if (p.shares % 1.0 == 0.0) 0 else 4)} Stk · Ø ${Fmt.money(p.avgPrice, p.currency)}",
                color = TwColors.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val share = v.marketValue?.takeIf { total > 0 }?.let { it / total * 100 }
            if (share != null) Text("${Fmt.number(share, 1)} % vom Depot", color = TwColors.Muted, fontSize = 11.sp)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(v.marketValue?.let { Fmt.money(it, base) } ?: "–", fontFamily = FontFamily.Monospace, fontSize = 14.sp)
            Text(v.pnl?.let { Fmt.signedMoney(it, base) } ?: "", color = TwColors.forChange(v.pnl), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            Text(v.quote?.changePct?.let { "Heute " + Fmt.pct(it) } ?: "", color = TwColors.forChange(v.quote?.changePct), fontSize = 11.sp)
        }
        Spacer(Modifier.width(4.dp))
        TextButton(onClick = onLong) { Text("✎") }
    }
}

/** Add or edit a position (same fields as the desktop portfolio editor). */
@Composable
fun PositionDialog(initial: Position?, presetTicker: String?, defaultCurrency: String, onDismiss: () -> Unit, onSave: (Position) -> Unit, onDelete: (() -> Unit)?) {
    var ticker by remember { mutableStateOf(initial?.ticker ?: presetTicker ?: "") }
    var shares by remember { mutableStateOf(initial?.shares?.let { Fmt.number(it, if (it % 1.0 == 0.0) 0 else 4).replace(".", "") } ?: "") }
    var avg by remember { mutableStateOf(initial?.avgPrice?.let { Fmt.number(it, 4).replace(".", "").trimEnd('0').trimEnd(',') } ?: "") }
    var cur by remember { mutableStateOf(initial?.currency ?: defaultCurrency) }
    val sh = Fmt.parseDecimal(shares)
    val ap = Fmt.parseDecimal(avg)
    val sym = Yahoo.cleanSymbol(ticker)
    val ok = sym.isNotEmpty() && sh != null && sh > 0 && ap != null && ap >= 0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Position anlegen" else "Position bearbeiten") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(ticker, { ticker = it }, label = { Text("Symbol (Yahoo)") }, singleLine = true)
                OutlinedTextField(shares, { shares = it }, label = { Text("Stück") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(avg, { avg = it }, label = { Text("Ø Kaufkurs") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Text("Währung des Kaufkurses", color = TwColors.Muted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("EUR", "USD", "CHF", "GBP").forEach { c -> FilterChip(selected = cur == c, onClick = { cur = c }, label = { Text(c) }) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = { onSave(Position(sym, sh!!, ap!!, cur)) }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Löschen", color = TwColors.Down) }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}
