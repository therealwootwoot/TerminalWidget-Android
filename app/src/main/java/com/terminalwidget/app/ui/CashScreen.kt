package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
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
@OptIn(ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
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
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp)) {
        item {
            TwCard {
                if (info == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(TwColors.Accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                            Icon(TwIcons.Wallet, null, tint = TwColors.Accent, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(tr("Cash-Konto führen"), style = TwType.BodyStrong, modifier = Modifier.weight(1f))
                        Switch(cash.enabled, { on -> if (on) ask = CashAsk("on") else onSwitch(false, 0.0) }, Modifier.named(tr("Cash-Konto führen")))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(tr("Führt den Kontostand aus Ein- und Auszahlungen, Zinsen, Gebühren und auf Wunsch aus deinen Käufen und Verkäufen mit."),
                        style = TwType.Caption.copy(fontSize = 13.sp, lineHeight = 19.sp), color = TwColors.Muted)
                } else {
                    Row(verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("KONTOSTAND"), style = TwType.Overline, color = TwColors.Muted)
                            Spacer(Modifier.height(4.dp))
                            Text(pMoney(info.balance, info.currency), style = TwType.Hero.copy(fontSize = 30.sp),
                                color = if (info.balance < 0) TwColors.Down else TwColors.Text)
                        }
                        Switch(cash.enabled, { on -> if (on) ask = CashAsk("on") else onSwitch(false, 0.0) }, Modifier.named(tr("Cash-Konto führen")))
                    }
                    if (info.missing.isNotEmpty()) Text(tr("Ohne {0} (kein Wechselkurs)", info.missing.joinToString(", ")), style = TwType.Caption, color = TwColors.Warn)
                    Spacer(Modifier.height(14.dp))
                    Segmented(Currency.BASE_CHOICES, Currency.BASE_CHOICES.indexOf(cash.currency).coerceAtLeast(0), { onCurrency(Currency.BASE_CHOICES[it]) })
                    Spacer(Modifier.height(14.dp))
                    Hairline()
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("Käufe und Verkäufe abbuchen"), style = TwType.BodyStrong)
                            Text(tr("Neue Käufe, Verkäufe und Dividenden verändern den Kontostand"), style = TwType.Caption, color = TwColors.Muted)
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(cash.fromTrades, onFromTrades, Modifier.named(tr("Käufe und Verkäufe abbuchen")))
                    }
                }
            }
        }
        if (info != null) {
            item {
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CashAccount.MANUAL.forEach { (k, _) -> Chip("+ ${tr(k)}", false) { ask = CashAsk(k) } }
                    Chip(tr("Stand setzen"), false) { ask = CashAsk("set") }
                }
            }
            item { SectionHeader(tr("Bewegungen")) }
            if (info.movements.isEmpty()) item {
                Text(tr("Noch keine Bewegungen."), style = TwType.Caption, color = TwColors.Muted, modifier = Modifier.padding(8.dp))
            } else item {
                TwCard(padding = 0.dp) {
                    info.movements.reversed().forEachIndexed { i, m ->
                        if (i > 0) Hairline(start = 16.dp)
                        Row(
                            Modifier.fillMaxWidth().pressable({}, { if (!m.fromTrade) delete = m }).padding(vertical = 12.dp, horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(tr(m.kind) + if (m.ticker.isNotEmpty()) "  ·  ${m.ticker}" else "",
                                    style = TwType.BodyStrong.copy(fontSize = 14.sp), color = if (m.fromTrade) TwColors.Muted else TwColors.Text)
                                val n = notes[m.id].orEmpty()
                                Text(shortDate(m.date) + if (!m.fromTrade && n.isNotBlank()) "  ·  $n" else "", style = TwType.Caption, color = TwColors.Faint, maxLines = 1)
                            }
                            Text(pSignedMoney(m.amount, m.currency), style = TwType.Num.copy(fontSize = 14.sp), color = TwColors.forChange(m.amount))
                        }
                    }
                }
            }
            item {
                Text(
                    tr("Lange drücken löscht einen Kassen-Eintrag. Käufe und Verkäufe werden unter Buchungen geändert. Fremdwährungen zum aktuellen Kurs umgerechnet."),
                    style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.padding(vertical = 14.dp),
                )
            }
        }
    }

    ask?.let { a ->
        var amount by remember(a) { mutableStateOf(if (a.kind == "set") info?.balance?.let { Fmt.editable(it, 2) } ?: "" else "") }
        var note by remember(a) { mutableStateOf("") }
        var date by remember(a) { mutableStateOf(java.time.LocalDate.now().toString()) }
        val v = Fmt.input(amount)
        val title = when (a.kind) { "on" -> tr("Cash-Konto einschalten"); "set" -> tr("Kontostand setzen"); else -> tr(a.kind) }
        TwSheet(
            onDismissRequest = { ask = null },
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    when (a.kind) {
                        "on" -> Text(tr("Aktueller Kontostand in {0} (leer = 0). Bisherige Buchungen zählen nicht mit.", cash.currency), fontSize = 12.sp, color = TwColors.Muted)
                        "set" -> Text(tr("Kontostand laut Bank in {0}. Die Differenz wird als Korrektur gebucht.", cash.currency), fontSize = 12.sp, color = TwColors.Muted)
                        else -> Text(tr("Betrag in {0}", cash.currency), fontSize = 12.sp, color = TwColors.Muted)
                    }
                    OutlinedTextField(amount, { amount = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Betrag")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    if (a.kind != "on" && a.kind != "set") {
                        OutlinedTextField(date, { date = it.take(10) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Datum (JJJJ-MM-TT)")) })
                        OutlinedTextField(note, { note = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Notiz")) })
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
            dismissButton = { TextButton(onClick = { ask = null }) { Text(tr("Abbrechen")) } },
        )
    }
    delete?.let { m ->
        TwSheet(
            onDismissRequest = { delete = null },
            title = { Text(tr("Eintrag löschen?")) },
            text = { Text("${shortDate(m.date)} ${tr(m.kind)} ${pSignedMoney(m.amount, m.currency)}") },
            confirmButton = { TextButton(onClick = { onDelete(m.id); delete = null }) { Text(tr("Löschen"), color = TwColors.Down) } },
            dismissButton = { TextButton(onClick = { delete = null }) { Text(tr("Abbrechen")) } },
        )
    }
}
