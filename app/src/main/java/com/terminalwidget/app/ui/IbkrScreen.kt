package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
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
import com.terminalwidget.app.IbkrFeature
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Ibkr
import com.terminalwidget.core.PlanState
import com.terminalwidget.core.CashPlanState
import com.terminalwidget.core.Transaction

/** Settings block for the IBKR connection (Flex Web Service, read only): status, fetch, daily sync, setup. */
@Composable
fun IbkrSection(
    ui: IbkrFeature.IbkrUi, conn: IbkrFeature.IbkrConn,
    onFetch: (String, String, Boolean) -> Unit, onFile: () -> Unit,
    onAuto: (Boolean) -> Unit, onDisconnect: () -> Unit, onPending: () -> Unit,
    depots: List<Pair<String, String>> = emptyList(), onDepot: (String) -> Unit = {},
) {
    var setup by remember { mutableStateOf(false) }
    var confirmOff by remember { mutableStateOf(false) }
    val df = remember { java.text.SimpleDateFormat(com.terminalwidget.core.I18n.pattern("dd.MM. HH:mm"), com.terminalwidget.core.I18n.locale) }
    if (!conn.connected) {
        PrimaryButton(tr("IBKR verbinden"), { setup = true }, Modifier.fillMaxWidth())
        SecondaryButton(tr("Flex-Bericht als XML-Datei"), onFile, Modifier.fillMaxWidth(), icon = TwIcons.Import)
        if (ui.status.isNotEmpty() && ui.report == null) Text(ui.status, style = TwType.Caption, color = if (ui.problem) TwColors.Warn else TwColors.Muted)
    } else {
        // status line
        val ok = conn.error.isEmpty()
        val dot = when { ui.busy -> TwColors.Accent; !ok -> TwColors.Warn; else -> TwColors.Up }
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(dot))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when { ui.busy -> tr("Abruf läuft …"); !ok -> tr("Letzter Abruf fehlgeschlagen"); else -> tr("Verbunden") } +
                        (if (conn.account.isNotEmpty() && !ui.busy) " · ${conn.account}" else ""),
                    style = TwType.BodyStrong, color = TwColors.Text,
                )
                Text(
                    when {
                        ui.busy -> ui.status
                        !ok -> conn.error
                        conn.lastSync > 0 -> tr("Zuletzt {0}", df.format(java.util.Date(conn.lastSync))) + when (conn.lastNew) { 0 -> tr(" · alles aktuell"); 1 -> tr(" · 1 neue Buchung"); else -> tr(" · {0} neue Buchungen", conn.lastNew) }
                        else -> tr("Noch nicht abgerufen · Query {0}", conn.query)
                    },
                    style = TwType.Caption, color = if (!ok && !ui.busy) TwColors.Warn else TwColors.Muted,
                )
            }
        }
        if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = TwColors.Accent, trackColor = TwColors.Elevated)
        if (conn.pending) PrimaryButton(tr("Neue Buchungen prüfen"), onPending, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!conn.pending) PrimaryButton(if (ui.busy) tr("Abbrechen") else tr("Jetzt abrufen"), { onFetch("", conn.query, true) }, Modifier.weight(1f))
            SecondaryButton(tr("XML-Datei"), onFile, Modifier.weight(1f), icon = TwIcons.Import)
        }
        Hairline()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Täglich automatisch abrufen"), style = TwType.BodyStrong)
                Text(tr("Meldet neue Trades und Cash-Buchungen. Übernommen wird erst nach deiner Prüfung."), style = TwType.Caption, color = TwColors.Muted)
            }
            Spacer(Modifier.width(8.dp))
            androidx.compose.material3.Switch(conn.auto, onAuto, Modifier.named(tr("Täglich automatisch abrufen")))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { setup = true }) { Text(tr("Zugang ändern"), color = TwColors.Accent) }
            TextButton(onClick = { confirmOff = true }) { Text(tr("Trennen"), color = TwColors.Muted) }
        }
    }
    if (depots.isNotEmpty()) {
        Text(tr("Importe buchen in"), style = TwType.Caption, color = TwColors.Muted)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            depots.forEach { (id, name) -> Chip(name, id == conn.depot) { onDepot(id) } }
        }
    }
    if (setup) IbkrSetupSheet(conn.query, onDismiss = { setup = false }, onConnect = { t, q -> setup = false; onFetch(t, q, true) })
    if (confirmOff) TwSheet(
        onDismissRequest = { confirmOff = false },
        title = { Text(tr("IBKR trennen?")) },
        text = { Text(tr("Token, Query-ID und automatischer Abruf werden auf diesem Gerät gelöscht. Deine Buchungen bleiben.")) },
        confirmButton = { TextButton(onClick = { confirmOff = false; onDisconnect() }) { Text(tr("Trennen"), color = TwColors.Down) } },
        dismissButton = { TextButton(onClick = { confirmOff = false }) { Text(tr("Abbrechen"), color = TwColors.Muted) } },
    )
}

/** Guided setup: where to find the two values, then connect (fetches once as the test). */
@Composable
private fun IbkrSetupSheet(savedQuery: String, onDismiss: () -> Unit, onConnect: (String, String) -> Unit) {
    var token by remember { mutableStateOf("") }
    var query by remember { mutableStateOf(savedQuery) }
    val tokenOk = com.terminalwidget.core.Ibkr.validToken(token)
    val queryOk = com.terminalwidget.core.Ibkr.validQuery(query)
    TwSheet(
        onDismissRequest = onDismiss,
        title = { Text(tr("IBKR verbinden")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(tr("Nur lesend über den Flex Web Service. Mit diesem Zugang lässt sich nicht handeln."), style = TwType.Caption, color = TwColors.Muted)
                Step(1, tr("Flex-Abfrage anlegen"), tr("Client Portal › Performance & Berichte › Flex-Abfragen › Aktivitäts-Flex-Abfrage. Abschnitte Trades, Cash-Transaktionen und Offene Positionen, Format XML, Zeitraum z. B. 365 Tage."))
                Step(2, tr("Query-ID kopieren"), tr("Sie steht in der Liste der Flex-Abfragen neben dem Namen."))
                Step(3, tr("Token erzeugen"), tr("Flex-Abfragen › Flex Web Service Konfiguration › Token erzeugen (bis zu 1 Jahr gültig)."))
                OutlinedTextField(
                    query, { query = it.filter(Char::isDigit) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Query-ID") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = query.isNotEmpty() && !queryOk, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                )
                OutlinedTextField(
                    token, { token = it.trim() }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(tr("Flex-Token")) }, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = token.isNotEmpty() && !tokenOk, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    supportingText = { Text(tr("Wird mit einem Schlüssel des Geräts verschlüsselt gespeichert."), style = TwType.Caption) },
                )
            }
        },
        confirmButton = { TextButton(enabled = tokenOk && queryOk, onClick = { onConnect(token, query) }) { Text(tr("Verbinden und abrufen")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Abbrechen"), color = TwColors.Muted) } },
    )
}

@Composable
private fun Step(n: Int, title: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        androidx.compose.foundation.layout.Box(
            Modifier.size(24.dp).clip(androidx.compose.foundation.shape.CircleShape).background(TwColors.Accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) { Text(n.toString(), style = TwType.Caption, color = TwColors.Accent) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = TwType.BodyStrong, color = TwColors.Text)
            Text(text, style = TwType.Caption, color = TwColors.Muted)
        }
    }
}

/** Preview of the report and, after the import, the comparison with IBKR's positions. */
@Composable
fun IbkrDialog(
    ui: IbkrFeature.IbkrUi, onToggle: (Int) -> Unit, onSymbol: (String, String) -> Unit, onImport: (Boolean) -> Unit, onClose: () -> Unit,
    onToggleCash: (Int) -> Unit = {}, onWithCash: (Boolean) -> Unit = {}, cashOn: Boolean = false,
) {
    val r = ui.report
    val checks = ui.checks
    if (r == null && checks == null) return
    var applyPos by remember(r) { mutableStateOf(r?.hasPositions == true) }
    var symFor by remember { mutableStateOf<Pair<String, String>?>(null) }
    TwSheet(
        onDismissRequest = onClose,
        title = { Text(if (r != null) tr("IBKR-Bericht") else tr("IBKR-Import fertig")) },
        text = {
            Column {
                Text(if (r != null) ui.status else ui.result, fontSize = 12.sp, color = if (ui.problem) TwColors.Warn else TwColors.Muted)
                Spacer(Modifier.padding(3.dp))
                // the query has no "Listing Exchange" column: symbols are only guessed from the currency
                if (r != null && (r.trades.isNotEmpty() || r.positions.isNotEmpty()) &&
                    r.trades.all { it.exchange.isBlank() } && r.positions.all { it.exchange.isBlank() }
                ) {
                    Text(tr("Tipp: Ergänze in deiner Flex-Abfrage bei „Trades“ und „Open Positions“ das Feld „Listing Exchange“. Dann ordnet die App jedes Symbol sicher der richtigen Börse zu, besonders bei Euro-Werten."),
                        style = TwType.Caption, color = TwColors.Accent,
                        modifier = Modifier.fillMaxWidth().background(TwColors.Accent.copy(alpha = 0.08f), androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).padding(10.dp))
                    Spacer(Modifier.padding(3.dp))
                }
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
                                Checkbox(i in ui.use && enabled, { if (enabled) onToggle(i) }, Modifier.named(shortDate(t.date) + " " + tr(t.type) + " " + row.symbol.ifEmpty { t.ident }), enabled = enabled)
                                Column(Modifier.weight(1f)) {
                                    Text("${shortDate(t.date)}  ${tr(t.type)}  ${row.symbol.ifEmpty { t.ident + " ?" }}", fontFamily = TwFonts.Num, fontSize = 12.sp, maxLines = 1)
                                    Text(
                                        (if (t.type == Transaction.DIVIDEND) pMoney(t.price, t.currency) + (if (t.fee > 0) tr(" − Steuer {0}", Fmt.number(t.fee, 2)) else "")
                                        else "${Fmt.number(t.shares, 4).trimEnd('0').trimEnd(Fmt.decimalSeparator)} × ${Fmt.price(t.price)} ${t.currency}" + (if (t.fee > 0) " + ${Fmt.number(t.fee, 2)}" else "")) +
                                            "  · " + row.state.label + (if (row.state == PlanState.NOSYM) tr(" (antippen)") else ""),
                                        color = if (row.state == PlanState.NOSYM || row.state == PlanState.DUP) TwColors.Warn else TwColors.Muted, fontSize = 11.sp,
                                    )
                                }
                            }
                            Spacer(Modifier.padding(1.dp))
                        }
                        if (ui.cashPlan.isNotEmpty()) {
                            item {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                                    Checkbox(ui.withCash, { onWithCash(it) }, Modifier.named(tr("Cash-Bewegungen ins Cash-Konto")))
                                    Text(tr("Cash-Bewegungen ins Cash-Konto") + if (!cashOn) tr(" (schaltet es ein)") else "", fontSize = 13.sp)
                                }
                            }
                            itemsIndexed(ui.cashPlan) { i, row ->
                                val c = row.item
                                val enabled = row.state == CashPlanState.NEW
                                Row(
                                    Modifier.fillMaxWidth().background(TwColors.Card).clickable(enabled = enabled) { onToggleCash(i) }.padding(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(i in ui.cashUse && enabled, { if (enabled) onToggleCash(i) }, Modifier.named(shortDate(c.date) + " " + tr(c.kind)), enabled = enabled)
                                    Column(Modifier.weight(1f)) {
                                        Text("${shortDate(c.date)}  ${tr(c.kind)}  ${pSignedMoney(c.amount, c.currency)}", fontFamily = TwFonts.Num, fontSize = 12.sp, maxLines = 1)
                                        Text((c.text.ifBlank { "" } + "  · " + row.state.label).trim(' ', '·'), color = if (row.state == CashPlanState.DUP) TwColors.Warn else TwColors.Muted, fontSize = 11.sp, maxLines = 2)
                                    }
                                }
                                Spacer(Modifier.padding(1.dp))
                            }
                        }
                    }
                    if (r.hasPositions) Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(applyPos, { applyPos = it }, Modifier.named(tr("Stückzahl und Einstand wie bei IBKR setzen"))); Text(tr("Stückzahl und Einstand wie bei IBKR setzen"), fontSize = 13.sp)
                    }
                } else if (checks != null && checks.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth()) {
                        listOf(tr("Wert") to 1.4f, "IBKR" to 1f, "App" to 1f).forEach { (h, w) ->
                            Text(h, color = TwColors.Muted, fontSize = 11.sp, modifier = Modifier.weight(w))
                        }
                        Spacer(Modifier.width(24.dp))
                    }
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        itemsIndexed(checks) { _, c ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                Text(c.ticker, fontFamily = TwFonts.Num, fontSize = 12.sp, modifier = Modifier.weight(1.4f), maxLines = 1)
                                Text(Fmt.number(c.ibkr, 4), fontFamily = TwFonts.Num, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                Text(Fmt.number(c.app, 4), fontFamily = TwFonts.Num, fontSize = 12.sp, modifier = Modifier.weight(1f))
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
                TextButton(enabled = n + nc > 0 || (r.hasPositions && applyPos), onClick = { onImport(applyPos) }) { Text(tr("{0} übernehmen", n + nc)) }
            } else TextButton(onClick = onClose) { Text(tr("Schließen")) }
        },
        dismissButton = { if (r != null) TextButton(onClick = onClose) { Text(tr("Abbrechen")) } },
    )
    symFor?.let { (key, ident) ->
        var text by remember(key) { mutableStateOf(ui.symbols[key] ?: "") }
        TwSheet(
            onDismissRequest = { symFor = null },
            title = { Text(tr("Symbol für {0}", ident)) },
            text = {
                Column {
                    Text(tr("Unbekannte Börse. Yahoo-Symbol eintragen, z. B. SAP.DE, VOW3.DE, NESN.SW."), fontSize = 12.sp, color = TwColors.Muted)
                    OutlinedTextField(text, { text = it.uppercase().trim() }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                }
            },
            confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onSymbol(key, text); symFor = null }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { symFor = null }) { Text(tr("Abbrechen")) } },
        )
    }
}
