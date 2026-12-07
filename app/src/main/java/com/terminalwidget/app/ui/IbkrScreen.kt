package com.terminalwidget.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.AppViewModel
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Ibkr
import com.terminalwidget.core.PlanState
import com.terminalwidget.core.CashPlanState
import com.terminalwidget.core.Transaction

/** Settings block for the IBKR Flex import (desktop: Depot > IBKR). */
@Composable
fun IbkrSection(ui: AppViewModel.IbkrUi, savedQuery: String, hasToken: Boolean, onFetch: (String, String, Boolean) -> Unit, onFile: () -> Unit) {
    var token by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf(savedQuery) }
    var remember by rememberSaveable { mutableStateOf(true) }
    var help by remember { mutableStateOf(false) }
    Text(
        "Liest Käufe, Verkäufe und Dividenden über einen Flex-Bericht. Der Zugang kann nur Berichte abrufen, nicht handeln.",
        color = TwColors.Muted, fontSize = 13.sp,
    )
    OutlinedTextField(
        token, { token = it.trim() }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        label = { Text(if (hasToken && token.isEmpty()) "Flex-Token (gespeichert)" else "Flex-Token") },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
    OutlinedTextField(
        query, { query = it.filter(Char::isDigit) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        label = { Text("Query-ID") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(remember, { remember = it }); Text("Token verschlüsselt merken", fontSize = 13.sp)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { onFetch(token, query, remember); token = "" }) { Text(if (ui.busy) "Abbrechen" else "Abrufen") }
        OutlinedButton(enabled = !ui.busy, onClick = onFile) { Text("XML-Datei") }
        TextButton(onClick = { help = !help }) { Text("Anleitung") }
    }
    if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (ui.status.isNotEmpty() && ui.report == null) Text(ui.status, color = if (ui.problem) TwColors.Warn else TwColors.Muted, fontSize = 12.sp)
    if (help) {
        Text(
            "1. Im IBKR Client Portal: Performance & Berichte > Flex-Abfragen > Aktivitäts-Flex-Abfrage erstellen.\n" +
                "2. Abschnitte Trades (Ausführung), Cash-Transaktionen und Offene Positionen (Zusammenfassung) wählen, Format XML, Datumsformat yyyyMMdd, Zeitraum z. B. letzte 365 Tage.\n" +
                "3. Die Query-ID steht in der Liste der Abfragen.\n" +
                "4. Unter Flex Web Service Konfiguration einen Token erzeugen (Gültigkeit bis 1 Jahr).\n" +
                "Schon importierte Zeilen erkennt die App beim nächsten Abruf wieder.",
            fontSize = 12.sp, color = TwColors.Muted,
        )
    }
}

/** Preview of the report and, after the import, the comparison with IBKR's positions. */
@Composable
fun IbkrDialog(
    ui: AppViewModel.IbkrUi, onToggle: (Int) -> Unit, onSymbol: (String, String) -> Unit, onImport: (Boolean) -> Unit, onClose: () -> Unit,
    onToggleCash: (Int) -> Unit = {}, onWithCash: (Boolean) -> Unit = {}, cashOn: Boolean = false,
) {
    val r = ui.report
    val checks = ui.checks
    if (r == null && checks == null) return
    var applyPos by remember(r) { mutableStateOf(r?.hasPositions == true) }
    var symFor by remember { mutableStateOf<Pair<String, String>?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (r != null) "IBKR-Bericht" else "IBKR-Import fertig") },
        text = {
            Column {
                Text(if (r != null) ui.status else ui.result, fontSize = 12.sp, color = if (ui.problem) TwColors.Warn else TwColors.Muted)
                Spacer(Modifier.padding(3.dp))
                if (r != null) {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        itemsIndexed(ui.plan) { i, row ->
                            val t = row.item
                            val enabled = row.state != PlanState.KNOWN && row.symbol.isNotEmpty()
                            Row(
                                Modifier.fillMaxWidth().background(if (row.state == PlanState.NOSYM) TwColors.Warn.copy(alpha = 0.08f) else TwColors.Card)
                                    .clickable { if (row.state == PlanState.NOSYM || row.symbol.isEmpty()) symFor = Ibkr.key(t) to t.ident else if (enabled) onToggle(i) }
                                    .padding(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(i in ui.use && enabled, { if (enabled) onToggle(i) }, enabled = enabled)
                                Column(Modifier.weight(1f)) {
                                    Text("${shortDate(t.date)}  ${t.type}  ${row.symbol.ifEmpty { t.ident + " ?" }}", fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 1)
                                    Text(
                                        (if (t.type == Transaction.DIVIDEND) Fmt.money(t.price, t.currency) + (if (t.fee > 0) " − Steuer ${Fmt.number(t.fee, 2)}" else "")
                                        else "${Fmt.number(t.shares, 4).trimEnd('0').trimEnd(',')} × ${Fmt.price(t.price)} ${t.currency}" + (if (t.fee > 0) " + ${Fmt.number(t.fee, 2)}" else "")) +
                                            "  · " + row.state.label + (if (row.state == PlanState.NOSYM) " (antippen)" else ""),
                                        color = if (row.state == PlanState.NOSYM || row.state == PlanState.DUP) TwColors.Warn else TwColors.Muted, fontSize = 11.sp,
                                    )
                                }
                            }
                            Spacer(Modifier.padding(1.dp))
                        }
                        if (ui.cashPlan.isNotEmpty()) {
                            item {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                                    Checkbox(ui.withCash, { onWithCash(it) })
                                    Text("Cash-Bewegungen ins Cash-Konto" + if (!cashOn) " (schaltet es ein)" else "", fontSize = 13.sp)
                                }
                            }
                            itemsIndexed(ui.cashPlan) { i, row ->
                                val c = row.item
                                val enabled = row.state == CashPlanState.NEW
                                Row(
                                    Modifier.fillMaxWidth().background(TwColors.Card).clickable(enabled = enabled) { onToggleCash(i) }.padding(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(i in ui.cashUse && enabled, { if (enabled) onToggleCash(i) }, enabled = enabled)
                                    Column(Modifier.weight(1f)) {
                                        Text("${shortDate(c.date)}  ${c.kind}  ${Fmt.signedMoney(c.amount, c.currency)}", fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 1)
                                        Text((c.text.ifBlank { "" } + "  · " + row.state.label).trim(' ', '·'), color = if (row.state == CashPlanState.DUP) TwColors.Warn else TwColors.Muted, fontSize = 11.sp, maxLines = 2)
                                    }
                                }
                                Spacer(Modifier.padding(1.dp))
                            }
                        }
                    }
                    if (r.hasPositions) Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(applyPos, { applyPos = it }); Text("Stückzahl und Einstand wie bei IBKR setzen", fontSize = 13.sp)
                    }
                } else if (checks != null && checks.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth()) {
                        listOf("Wert" to 1.4f, "IBKR" to 1f, "App" to 1f).forEach { (h, w) ->
                            Text(h, color = TwColors.Muted, fontSize = 11.sp, modifier = Modifier.weight(w))
                        }
                        Spacer(Modifier.width(24.dp))
                    }
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        itemsIndexed(checks) { _, c ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                Text(c.ticker, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.weight(1.4f), maxLines = 1)
                                Text(Fmt.number(c.ibkr, 4), fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                Text(Fmt.number(c.app, 4), fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                Text(if (c.ok) "✓" else "≠", color = if (c.ok) TwColors.Up else TwColors.Down, modifier = Modifier.width(24.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (r != null) {
                val n = ui.use.count { ui.plan.getOrNull(it)?.let { p -> p.state != PlanState.KNOWN && p.symbol.isNotEmpty() } == true }
                val nc = if (ui.withCash) ui.cashUse.count { ui.cashPlan.getOrNull(it)?.state == CashPlanState.NEW } else 0
                TextButton(enabled = n + nc > 0 || (r.hasPositions && applyPos), onClick = { onImport(applyPos) }) { Text("${n + nc} übernehmen") }
            } else TextButton(onClick = onClose) { Text("Schließen") }
        },
        dismissButton = { if (r != null) TextButton(onClick = onClose) { Text("Abbrechen") } },
    )
    symFor?.let { (key, ident) ->
        var text by remember(key) { mutableStateOf(ui.symbols[key] ?: "") }
        AlertDialog(
            onDismissRequest = { symFor = null },
            title = { Text("Symbol für $ident") },
            text = {
                Column {
                    Text("Unbekannte Börse. Yahoo-Symbol eintragen, z. B. SAP.DE, VOW3.DE, NESN.SW.", fontSize = 12.sp, color = TwColors.Muted)
                    OutlinedTextField(text, { text = it.uppercase().trim() }, singleLine = true)
                }
            },
            confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onSymbol(key, text); symFor = null }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { symFor = null }) { Text("Abbrechen") } },
        )
    }
}
