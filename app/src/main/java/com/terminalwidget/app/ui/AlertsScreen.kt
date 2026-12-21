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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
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
fun AlertsScreen(state: AppState, vm: AppViewModel, onEdit: (Alert) -> Unit, modifier: Modifier = Modifier, onAdd: (() -> Unit)? = null) {
    val now = System.currentTimeMillis()
    val df = remember { SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY) }
    if (state.alerts.isEmpty() && state.alertLog.isEmpty()) {
        EmptyState(TwIcons.Bell, "Keine Alarme", "Lass dich benachrichtigen, wenn ein Kurs, eine Tagesänderung oder dein Depot eine Marke erreicht. Auch im Chart über „Alarm“.",
            modifier.padding(top = 60.dp), "Alarm anlegen".takeIf { onAdd != null }, onAdd)
        return
    }
    val active = state.alerts.count { Alerts.status(it, now) == AlertStatus.Active }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
        if (state.alerts.isNotEmpty()) {
            item { SectionHeader("Alarme · $active aktiv", Modifier.padding(top = 0.dp)) }
            item {
                TwCard(padding = 0.dp) {
                    state.alerts.forEachIndexed { i, a ->
                        if (i > 0) Hairline(start = 68.dp)
                        AlertRow(a, Alerts.status(a, now), state, vm, onEdit = { onEdit(a) }, df = df)
                    }
                }
            }
        }
        if (state.alertLog.isNotEmpty()) {
            item { SectionHeader("Verlauf", action = "Leeren", onAction = vm::clearAlertLog) }
            item {
                TwCard(padding = 0.dp) {
                    state.alertLog.asReversed().take(100).forEachIndexed { i, e ->
                        if (i > 0) Hairline(start = 16.dp)
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text(df.format(Date(e.at)), style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.width(78.dp))
                            Text(e.text, style = TwType.Caption.copy(fontSize = 13.sp, lineHeight = 18.sp), color = TwColors.Text)
                        }
                    }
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
        AlertStatus.Expired -> TwColors.Faint
    }
    Box {
        Row(Modifier.fillMaxWidth().pressable({ menu = true }, onEdit).padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (a.kind.portfolio) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(TwColors.Accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                    Icon(TwIcons.Depot, null, tint = TwColors.Accent, modifier = Modifier.size(20.dp))
                }
            } else TickerAvatar(a.ticker)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (a.kind.portfolio) "Depot" else a.ticker, style = TwType.BodyStrong)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.clip(PillShape).background(badge.copy(alpha = 0.14f)).padding(horizontal = 7.dp, vertical = 1.dp)) {
                        Text(status.label, style = TwType.Caption.copy(fontSize = 11.sp), color = badge)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(prettyOps(Alerts.describe(a)), style = TwType.Body.copy(fontSize = 14.sp), color = TwColors.Text)
                val sub = buildList {
                    if (ev.ok) add(ev.text) else add("wartet auf Kurse")
                    if (a.triggered && a.triggeredAt > 0) add("ausgelöst ${df.format(Date(a.triggeredAt))}")
                    if (status == AlertStatus.Paused) add("Pause bis ${df.format(Date(a.snoozeUntil))}")
                    if (a.expiresAt.isNotEmpty()) add("gültig bis ${a.expiresAt}")
                    if (a.rearmMin > 0) add("scharf nach ${a.rearmMin} min")
                    if (a.note.isNotBlank()) add(a.note)
                }
                Text(prettyOps(sub.joinToString(" · ")), style = TwType.Caption, color = TwColors.Muted)
                // how close a price / depot-value alert is to its target
                val near = a.kind in setOf(com.terminalwidget.core.AlertKind.PRICE, com.terminalwidget.core.AlertKind.PFVAL)
                if (near && status == AlertStatus.Active && ev.ok && !ev.met && ev.value.isFinite() && ev.value > 0 && a.target > 0) {
                    val dist = kotlin.math.abs(a.target - ev.value) / ev.value * 100
                    val close = (1 - dist / 10).coerceIn(0.04, 1.0).toFloat()
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(90.dp).height(4.dp).clip(PillShape).background(TwColors.Stroke)) {
                            Box(Modifier.fillMaxWidth(close).height(4.dp).clip(PillShape).background(if (dist < 2) TwColors.Warn else TwColors.Accent))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("noch ${com.terminalwidget.core.Fmt.number(dist, 1)} %", style = TwType.Caption, color = if (dist < 2) TwColors.Warn else TwColors.Muted)
                    }
                }
            }
            if (ev.ok && ev.met && status == AlertStatus.Active) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(TwColors.Up))
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = TwColors.Elevated, shape = RoundedCornerShape(14.dp)) {
            DropdownMenuItem(text = { Text("Bearbeiten", style = TwType.Body) }, onClick = { menu = false; onEdit() })
            if (status != AlertStatus.Active) DropdownMenuItem(text = { Text("Wieder scharf schalten", style = TwType.Body) }, onClick = { menu = false; vm.rearmAlert(a.id) })
            listOf("1h" to "1 Stunde pausieren", "4h" to "4 Stunden pausieren", "Tomorrow" to "Bis morgen 8 Uhr", "Week" to "1 Woche pausieren").forEach { (k, l) ->
                DropdownMenuItem(text = { Text(l, style = TwType.Body) }, onClick = { menu = false; vm.snoozeAlert(a.id, k) })
            }
            DropdownMenuItem(text = { Text("Löschen", style = TwType.Body, color = TwColors.Down) }, onClick = { menu = false; vm.deleteAlert(a.id) })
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
    val noNumber = kind == AlertKind.SMA || kind == AlertKind.TREND
    val t = if (kind == AlertKind.TREND) initial?.target ?: 0.0 else if (noNumber) 0.0 else Fmt.parseDecimal(target)
    // a trend alert comes from a chart line; its condition stays selectable while editing it
    val conditions = Alerts.CONDITIONS + listOfNotNull(initial?.condition?.takeIf { AlertKind.of(it) == AlertKind.TREND })
    val t2 = if (AlertKind.of(cond2) == AlertKind.SMA) 0.0 else Fmt.parseDecimal(target2)
    val sym = if (kind.portfolio) Alerts.PORTFOLIO_TICKER else Yahoo.cleanSymbol(ticker)
    val comboErr = if (two) Alerts.combinationError(cond, cond2) else ""
    val needsTarget = kind == AlertKind.TARGET || (two && AlertKind.of(cond2) == AlertKind.TARGET)
    val missingTarget = needsTarget && sym !in state.targets
    val ok = sym.isNotEmpty() && !missingTarget && t != null && t.isFinite() && (kind != AlertKind.TARGET || t >= 0) &&
        (!two || (t2 != null && t2.isFinite() && (AlertKind.of(cond2) != AlertKind.TARGET || t2 >= 0) && comboErr.isEmpty()))

    TwSheet(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Alarm anlegen" else "Alarm bearbeiten") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!kind.portfolio) OutlinedTextField(ticker, { ticker = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Symbol") }, singleLine = true)
                Text("Bedingung", color = TwColors.Muted, fontSize = 12.sp)
                ChipRow(conditions, cond) {
                    if (cond != it && AlertKind.of(it) == AlertKind.TARGET) target = "0"
                    cond = it
                }
                if (missingTarget) Text("Bitte zuerst einen eigenen Zielkurs für dieses Symbol festlegen.", color = TwColors.Warn, fontSize = 12.sp)
                if (kind == AlertKind.TREND) Text(Alerts.targetHint(cond), color = TwColors.Muted, fontSize = 12.sp)
                if (!noNumber) OutlinedTextField(target, { target = it }, modifier = Modifier.fillMaxWidth(), label = { Text(Alerts.targetHint(cond)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                if (kind == AlertKind.PRICE || kind == AlertKind.TRAIL || kind == AlertKind.EKPCT || kind == AlertKind.PFVAL || kind == AlertKind.TREND) {
                    ChipRow(listOf("EUR", "USD", "CHF", "GBP"), cur) { cur = it }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(two, { two = it }); Text("Zweite Bedingung (UND)")
                }
                if (two) {
                    ChipRow(Alerts.CONDITIONS, cond2) {
                        if (cond2 != it && AlertKind.of(it) == AlertKind.TARGET) target2 = "0"
                        cond2 = it
                    }
                    if (AlertKind.of(cond2) != AlertKind.SMA) OutlinedTextField(target2, { target2 = it }, modifier = Modifier.fillMaxWidth(), label = { Text(Alerts.targetHint(cond2)) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    if (comboErr.isNotEmpty()) Text(comboErr, color = TwColors.Down, fontSize = 12.sp)
                }
                Text("Wieder scharf schalten", color = TwColors.Muted, fontSize = 12.sp)
                ChipRow(REARM.keys.toList(), REARM.entries.firstOrNull { it.value == rearm }?.key ?: "aus") { rearm = REARM[it] ?: 0 }
                Text("Gültig" + (initial?.expiresAt?.takeIf { it.isNotEmpty() && expiryDays < 0 }?.let { " (bis $it)" } ?: ""), color = TwColors.Muted, fontSize = 12.sp)
                ChipRow(Alerts.EXPIRY_CHOICES.keys.toList(), Alerts.EXPIRY_CHOICES.entries.firstOrNull { it.value == expiryDays }?.key ?: "") {
                    expiryDays = Alerts.EXPIRY_CHOICES[it] ?: 0
                }
                OutlinedTextField(note, { note = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Notiz") })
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
        options.forEach { o -> Chip(o, o == selected) { onPick(o) } }
    }
}

/** "<=" and ">=" as the real signs for display. */
fun prettyOps(t: String) = t.replace(">=", "≥").replace("<=", "≤").replace("!=", "≠")
