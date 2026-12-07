package com.terminalwidget.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.AppState
import com.terminalwidget.core.CashAccount
import com.terminalwidget.core.CashMovement
import com.terminalwidget.core.Currency
import com.terminalwidget.core.Fmt

/** What a cash dialog is for: a ledger kind, "set" (balance as the bank shows it) or "on" (switch on with a start balance). */
private data class CashAsk(val kind: String)

/** Cash account of the depot (desktop: Cash-Konto dialog). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CashView(
    state: AppState,
    onSwitch: (Boolean, Double) -> Unit,
    onCurrency: (String) -> Unit,
    onFromTrades: (Boolean) -> Unit,
    onAdd: (String, Double, String, String) -> Unit,
    onSetBalance: (Double) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cash = state.cash
    val info = state.cashInfo
    var ask by remember { mutableStateOf<CashAsk?>(null) }
    var delete by remember { mutableStateOf<CashMovement?>(null) }
    val notes = remember(cash.entries) { cash.entries.associate { it.id to it.note } }
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        item {
            Column(Modifier.fillMaxWidth().background(TwColors.Card, RoundedCornerShape(6.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Cash-Konto führen", modifier = Modifier.weight(1f))
                    Switch(cash.enabled, { on -> if (on) ask = CashAsk("on") else onSwitch(false, 0.0) })
                }
                if (info == null) {
                    Text("Aus. Einschalten, um den Kontostand aus Ein- und Auszahlungen, Zinsen und Gebühren mitzuführen.", color = TwColors.Muted, fontSize = 12.sp)
                } else {
                    Text("Kontostand", color = TwColors.Muted, fontSize = 12.sp)
                    Text(Fmt.money(info.balance, info.currency), fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
                        color = if (info.balance < 0) TwColors.Down else TwColors.Text)
                    if (info.missing.isNotEmpty()) Text("Ohne ${info.missing.joinToString(", ")} (kein Wechselkurs)", color = TwColors.Warn, fontSize = 11.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Währung", color = TwColors.Muted, fontSize = 12.sp)
                        Currency.BASE_CHOICES.forEach { c -> ToolButton(c, c == cash.currency) { onCurrency(c) } }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Käufe / Verkäufe abbuchen", fontSize = 13.sp)
                            Text("Neue Käufe, Verkäufe und Dividenden verändern den Kontostand", color = TwColors.Muted, fontSize = 11.sp)
                        }
                        Switch(cash.fromTrades, onFromTrades)
                    }
                }
            }
        }
        if (info != null) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    CashAccount.MANUAL.forEach { (k, _) -> ToolButton(k, false) { ask = CashAsk(k) } }
                    ToolButton("Stand setzen", false) { ask = CashAsk("set") }
                }
            }
            if (info.movements.isEmpty()) item { Text("Noch keine Bewegungen.", color = TwColors.Muted, modifier = Modifier.padding(8.dp)) }
            items(info.movements.reversed(), key = { (if (it.fromTrade) "t" else "c") + it.id }) { m ->
                Row(
                    Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = { if (!m.fromTrade) delete = m }).padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("${shortDate(m.date)}  ${m.kind}" + if (m.ticker.isNotEmpty()) "  ${m.ticker}" else "",
                            color = if (m.fromTrade) TwColors.Muted else TwColors.Text, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                        val n = notes[m.id].orEmpty()
                        if (!m.fromTrade && n.isNotBlank()) Text(n, color = TwColors.Muted, fontSize = 11.sp, maxLines = 1)
                    }
                    Text(Fmt.signedMoney(m.amount, m.currency), color = TwColors.forChange(m.amount), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                }
                HorizontalDivider(color = TwColors.Grid)
            }
            item {
                Text(
                    "Lange tippen löscht einen Kassen-Eintrag. Käufe und Verkäufe werden unter Buchungen geändert. Fremdwährungen zum aktuellen Kurs umgerechnet.",
                    color = TwColors.Muted, fontSize = 11.sp, modifier = Modifier.padding(vertical = 10.dp),
                )
            }
        }
    }

    ask?.let { a ->
        var amount by remember(a) { mutableStateOf(if (a.kind == "set") info?.balance?.let { Fmt.number(it, 2) } ?: "" else "") }
        var note by remember(a) { mutableStateOf("") }
        var date by remember(a) { mutableStateOf(java.time.LocalDate.now().toString()) }
        val v = Fmt.parseDecimal(amount)
        val title = when (a.kind) { "on" -> "Cash-Konto einschalten"; "set" -> "Kontostand setzen"; else -> a.kind }
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    when (a.kind) {
                        "on" -> Text("Aktueller Kontostand in ${cash.currency} (leer = 0). Bisherige Buchungen zählen nicht mit.", fontSize = 12.sp, color = TwColors.Muted)
                        "set" -> Text("Kontostand laut Bank in ${cash.currency}. Die Differenz wird als Korrektur gebucht.", fontSize = 12.sp, color = TwColors.Muted)
                        else -> Text("Betrag in ${cash.currency}", fontSize = 12.sp, color = TwColors.Muted)
                    }
                    OutlinedTextField(amount, { amount = it }, singleLine = true, label = { Text("Betrag") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    if (a.kind != "on" && a.kind != "set") {
                        OutlinedTextField(date, { date = it.take(10) }, singleLine = true, label = { Text("Datum (JJJJ-MM-TT)") })
                        OutlinedTextField(note, { note = it }, singleLine = true, label = { Text("Notiz") })
                    }
                }
            },
            confirmButton = {
                val dateOk = a.kind == "on" || a.kind == "set" || runCatching { java.time.LocalDate.parse(date) }.isSuccess
                val ok = when (a.kind) { "on" -> amount.isBlank() || v != null; "set" -> v != null; else -> v != null && v > 0 && dateOk }
                TextButton(enabled = ok, onClick = {
                    when (a.kind) {
                        "on" -> onSwitch(true, v ?: 0.0)
                        "set" -> onSetBalance(v ?: 0.0)
                        else -> onAdd(a.kind, v ?: 0.0, note, date)
                    }
                    ask = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Abbrechen") } },
        )
    }
    delete?.let { m ->
        AlertDialog(
            onDismissRequest = { delete = null },
            title = { Text("Eintrag löschen?") },
            text = { Text("${shortDate(m.date)} ${m.kind} ${Fmt.signedMoney(m.amount, m.currency)}") },
            confirmButton = { TextButton(onClick = { onDelete(m.id); delete = null }) { Text("Löschen", color = TwColors.Down) } },
            dismissButton = { TextButton(onClick = { delete = null }) { Text("Abbrechen") } },
        )
    }
}
