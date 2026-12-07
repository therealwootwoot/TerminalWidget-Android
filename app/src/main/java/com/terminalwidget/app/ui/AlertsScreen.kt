package com.terminalwidget.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.AppViewModel
import com.terminalwidget.core.Alert
import com.terminalwidget.core.AlertKind
import com.terminalwidget.core.AlertStatus
import com.terminalwidget.core.Alerts
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Yahoo
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun AlertsScreen(state: AppState, vm: AppViewModel, onEdit: (Alert) -> Unit, modifier: Modifier = Modifier) {
    val now = System.currentTimeMillis()
    val df = remember { SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY) }
    LazyColumn(modifier.fillMaxSize()) {
        if (state.alerts.isEmpty()) {
            item {
                Text("Keine Alarme. Mit + anlegen, im Chart über \"Alarm\" oder alerts.json vom Desktop importieren.",
                    color = TwColors.Muted, modifier = Modifier.padding(16.dp))
            }
        }
        items(state.alerts, key = { it.id }) { a ->
            AlertRow(a, Alerts.status(a, now), state, vm, onEdit = { onEdit(a) }, df = df)
            HorizontalDivider(color = TwColors.Grid)
        }
        if (state.alertLog.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Verlauf", color = TwColors.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = vm::clearAlertLog) { Text("Leeren") }
                }
            }
            items(state.alertLog.asReversed().take(100)) { e ->
                Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    Text(df.format(Date(e.at)), color = TwColors.Muted, fontSize = 11.sp)
                    Text(e.text, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun AlertRow(a: Alert, status: AlertStatus, state: AppState, vm: AppViewModel, onEdit: () -> Unit, df: SimpleDateFormat) {
    var menu by remember { mutableStateOf(false) }
    val ev = remember(a, state.quotes, state.fx) { state.evaluate(a) }
    val badge = when (status) {
        AlertStatus.Active -> TwColors.Accent
        AlertStatus.Hit -> TwColors.Up
        AlertStatus.Paused -> TwColors.Warn
        AlertStatus.Expired -> TwColors.Muted
    }
    Box {
        Row(Modifier.fillMaxWidth().clickable { menu = true }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (a.kind.portfolio) "Depot" else a.ticker, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.padding(4.dp))
                    Box(Modifier.background(badge.copy(alpha = 0.18f)).padding(horizontal = 5.dp)) {
                        Text(status.label, color = badge, fontSize = 11.sp)
                    }
                }
                Text(Alerts.describe(a), fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                val sub = buildList {
                    if (ev.ok) add(ev.text) else add("wartet auf Kurse")
                    if (a.triggered && a.triggeredAt > 0) add("ausgelöst ${df.format(Date(a.triggeredAt))}")
                    if (status == AlertStatus.Paused) add("Pause bis ${df.format(Date(a.snoozeUntil))}")
                    if (a.expiresAt.isNotEmpty()) add("gültig bis ${a.expiresAt}")
                    if (a.rearmMin > 0) add("scharf nach ${a.rearmMin} min")
                    if (a.note.isNotBlank()) add(a.note)
                }
                Text(sub.joinToString(" · "), color = TwColors.Muted, fontSize = 11.sp)
            }
            if (ev.ok && ev.met && status == AlertStatus.Active) Text("erfüllt", color = TwColors.Up, fontSize = 11.sp)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Bearbeiten") }, onClick = { menu = false; onEdit() })
            if (status != AlertStatus.Active) DropdownMenuItem(text = { Text("Wieder scharf schalten") }, onClick = { menu = false; vm.rearmAlert(a.id) })
            listOf("1h" to "1 Stunde pausieren", "4h" to "4 Stunden pausieren", "Tomorrow" to "Bis morgen 8 Uhr", "Week" to "1 Woche pausieren").forEach { (k, l) ->
                DropdownMenuItem(text = { Text(l) }, onClick = { menu = false; vm.snoozeAlert(a.id, k) })
            }
            DropdownMenuItem(text = { Text("Löschen", color = TwColors.Down) }, onClick = { menu = false; vm.deleteAlert(a.id) })
        }
    }
}

private val REARM = linkedMapOf("aus" to 0, "15 min" to 15, "1 h" to 60, "4 h" to 240, "1 Tag" to 1440)

/** Create or edit an alert; [preset] fills ticker and a price target for a new one. */
@Composable
fun AlertEditDialog(initial: Alert?, presetTicker: String?, state: AppState, onDismiss: () -> Unit, onSave: (Alert) -> Unit) {
    val q = state.quotes[initial?.ticker ?: presetTicker]
    var ticker by remember { mutableStateOf(initial?.ticker ?: presetTicker ?: "") }
    var cond by remember { mutableStateOf(initial?.condition ?: ">=") }
    var target by remember { mutableStateOf(initial?.target?.let { Fmt.number(it, 4).replace(".", "").trimEnd('0').trimEnd(',') } ?: q?.price?.let { Fmt.number(it, 2).replace(".", "") } ?: "") }
    var cur by remember { mutableStateOf(initial?.currency ?: q?.currency ?: state.base) }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var rearm by remember { mutableStateOf(initial?.rearmMin ?: 0) }
    var expiryDays by remember { mutableStateOf(-1) } // -1 = keep
    var two by remember { mutableStateOf(initial?.condition2 != null) }
    var cond2 by remember { mutableStateOf(initial?.condition2 ?: "Tag% >=") }
    var target2 by remember { mutableStateOf(initial?.target2?.let { Fmt.number(it, 2).replace(".", "") } ?: "") }

    val kind = AlertKind.of(cond)
    val noNumber = kind == AlertKind.SMA
    val t = if (noNumber) 0.0 else Fmt.parseDecimal(target)
    val t2 = if (AlertKind.of(cond2) == AlertKind.SMA) 0.0 else Fmt.parseDecimal(target2)
    val sym = if (kind.portfolio) Alerts.PORTFOLIO_TICKER else Yahoo.cleanSymbol(ticker)
    val comboErr = if (two) Alerts.combinationError(cond, cond2) else ""
    val ok = sym.isNotEmpty() && t != null && (!two || (t2 != null && comboErr.isEmpty()))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Alarm anlegen" else "Alarm bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!kind.portfolio) OutlinedTextField(ticker, { ticker = it }, label = { Text("Symbol") }, singleLine = true)
                Text("Bedingung", color = TwColors.Muted, fontSize = 12.sp)
                ChipRow(Alerts.CONDITIONS, cond) { cond = it }
                if (!noNumber) OutlinedTextField(target, { target = it }, label = { Text(Alerts.targetHint(cond)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                if (kind == AlertKind.PRICE || kind == AlertKind.TRAIL || kind == AlertKind.EKPCT || kind == AlertKind.PFVAL) {
                    ChipRow(listOf("EUR", "USD", "CHF", "GBP"), cur) { cur = it }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(two, { two = it }); Text("Zweite Bedingung (UND)")
                }
                if (two) {
                    ChipRow(Alerts.CONDITIONS, cond2) { cond2 = it }
                    if (AlertKind.of(cond2) != AlertKind.SMA) OutlinedTextField(target2, { target2 = it }, label = { Text(Alerts.targetHint(cond2)) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    if (comboErr.isNotEmpty()) Text(comboErr, color = TwColors.Down, fontSize = 12.sp)
                }
                Text("Wieder scharf schalten", color = TwColors.Muted, fontSize = 12.sp)
                ChipRow(REARM.keys.toList(), REARM.entries.firstOrNull { it.value == rearm }?.key ?: "aus") { rearm = REARM[it] ?: 0 }
                Text("Gültig" + (initial?.expiresAt?.takeIf { it.isNotEmpty() && expiryDays < 0 }?.let { " (bis $it)" } ?: ""), color = TwColors.Muted, fontSize = 12.sp)
                ChipRow(Alerts.EXPIRY_CHOICES.keys.toList(), Alerts.EXPIRY_CHOICES.entries.firstOrNull { it.value == expiryDays }?.key ?: "") {
                    expiryDays = Alerts.EXPIRY_CHOICES[it] ?: 0
                }
                OutlinedTextField(note, { note = it }, label = { Text("Notiz") })
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = {
                val base = initial ?: Alert(UUID.randomUUID().toString(), sym, cond, 0.0)
                val condChanged = initial != null && (initial.condition != cond || initial.target != t)
                onSave(
                    base.copy(
                        ticker = sym, condition = cond, target = t!!, currency = cur, note = note.trim(), rearmMin = rearm,
                        expiresAt = if (expiryDays >= 0) Alerts.expiryDate(expiryDays, LocalDate.now()) else base.expiresAt,
                        condition2 = if (two) cond2 else null, target2 = if (two) t2 ?: 0.0 else 0.0,
                        triggered = if (condChanged) false else base.triggered,
                        peak = if (condChanged) 0.0 else base.peak,
                    ),
                )
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun ChipRow(options: List<String>, selected: String, onPick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onPick(o) }, label = { Text(o, fontSize = 12.sp) }) }
    }
}
