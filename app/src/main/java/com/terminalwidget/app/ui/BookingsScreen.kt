package com.terminalwidget.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import com.terminalwidget.app.AppViewModel
import com.terminalwidget.core.Bookings
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Transaction
import com.terminalwidget.core.Yahoo
import java.time.LocalDate
import java.util.UUID

internal fun shortDate(iso: String): String = if (iso.length == 10) "${iso.substring(8, 10)}.${iso.substring(5, 7)}.${iso.substring(2, 4)}" else iso

/** All bookings, newest first; tap to edit. */
@Composable
fun BookingsList(state: AppState, onEdit: (Transaction) -> Unit, onRebuild: () -> Unit, onImport: () -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ToolButton("CSV / JSON importieren", false, onClick = onImport)
                if (state.transactions.any { it.isTrade }) ToolButton("Positionen neu berechnen", false, onClick = onRebuild)
            }
        }
        if (state.transactions.isEmpty()) {
            item {
                Text("Noch keine Buchungen. Mit + buchen, eine Broker-CSV oder transactions.json vom Desktop importieren.",
                    color = TwColors.Muted, modifier = Modifier.padding(16.dp))
            }
        }
        items(state.transactions.asReversed(), key = { it.id }) { t ->
            val col = when (t.type) {
                Transaction.BUY -> TwColors.Up
                Transaction.SELL -> TwColors.Down
                else -> TwColors.Accent
            }
            Row(Modifier.fillMaxWidth().clickable { onEdit(t) }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(shortDate(t.date), color = TwColors.Muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(66.dp))
                Column(Modifier.weight(1f)) {
                    Row {
                        Text(t.type, color = col, fontSize = 12.sp, modifier = Modifier.width(68.dp))
                        Text(t.ticker, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                    }
                    val detail = if (t.type == Transaction.DIVIDEND) "brutto ${Fmt.money(t.price, t.currency)}" + (if (t.fee > 0) ", Steuer ${Fmt.money(t.fee, t.currency)}" else "")
                    else "${Fmt.number(t.shares, if (t.shares % 1.0 == 0.0) 0 else 4)} × ${Fmt.price(t.price)} ${t.currency}" + (if (t.fee > 0) " + ${Fmt.number(t.fee, 2)}" else "")
                    Text(detail, color = TwColors.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(Fmt.signedMoney(t.cashAmount, t.currency), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    if (t.type == Transaction.SELL && t.realized != 0.0) {
                        Text("G/V " + Fmt.signedMoney(t.realized, t.currency), color = TwColors.forChange(t.realized), fontSize = 11.sp)
                    }
                }
            }
            HorizontalDivider(color = TwColors.Grid, thickness = 0.5.dp)
        }
    }
}

/** Realized gains, dividends and fees per year (in the depot currency at today's rates). */
@Composable
fun YearsView(state: AppState, modifier: Modifier = Modifier) {
    val years = remember(state.transactions, state.fx, state.base) { Bookings.yearSummaries(state.transactions, state.fx, state.base) }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (years.isEmpty()) Text("Keine Buchungen.", color = TwColors.Muted)
        years.forEach { y ->
            InfoCard(
                listOf(
                    "Realisiert" to Fmt.signedMoney(y.realized, state.base),
                    "Dividenden brutto" to Fmt.money(y.dividendsGross, state.base),
                    "Quellensteuer" to Fmt.money(y.dividendTax, state.base),
                    "Dividenden netto" to Fmt.money(y.dividendsGross - y.dividendTax, state.base),
                    "Gebühren" to Fmt.money(y.fees, state.base),
                    "Summe" to Fmt.signedMoney(y.realized + y.dividendsGross - y.dividendTax, state.base),
                ),
                title = y.year.toString(),
            )
        }
        Text("Hilfsrechnung zu heutigen Wechselkursen. Maßgeblich sind die Abrechnungen von Bank oder Broker.", color = TwColors.Muted, fontSize = 11.sp)
    }
}

/** Book a buy, sell or dividend. */
@Composable
fun TransactionDialog(initial: Transaction?, presetTicker: String?, state: AppState, onDismiss: () -> Unit, onSave: (Transaction, Boolean) -> Unit, onDelete: (() -> Unit)?) {
    val q = state.quotes[initial?.ticker ?: presetTicker]
    var type by remember { mutableStateOf(initial?.type ?: Transaction.BUY) }
    var date by remember { mutableStateOf(initial?.date?.let(::shortDate)?.let { it.substring(0, 6) + "20" + it.substring(6) } ?: LocalDate.now().let { "%02d.%02d.%d".format(it.dayOfMonth, it.monthValue, it.year) }) }
    var ticker by remember { mutableStateOf(initial?.ticker ?: presetTicker ?: "") }
    var shares by remember { mutableStateOf(initial?.shares?.takeIf { it > 0 }?.let { Fmt.number(it, 4).replace(".", "").trimEnd('0').trimEnd(',') } ?: "") }
    var price by remember { mutableStateOf(initial?.price?.let { Fmt.number(it, 4).replace(".", "").trimEnd('0').trimEnd(',') } ?: q?.price?.let { Fmt.number(it, 2).replace(".", "") } ?: "") }
    var fee by remember { mutableStateOf(initial?.fee?.takeIf { it > 0 }?.let { Fmt.number(it, 2).replace(".", "") } ?: "") }
    var cur by remember { mutableStateOf(initial?.currency ?: q?.currency ?: state.base) }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var apply by remember { mutableStateOf(initial == null) }
    val iso = Bookings.isoDate(date)
    val sh = Fmt.parseDecimal(shares) ?: 0.0
    val px = Fmt.parseDecimal(price)
    val fe = Fmt.parseDecimal(fee) ?: 0.0
    val sym = Yahoo.cleanSymbol(ticker)
    val div = type == Transaction.DIVIDEND
    val ok = iso.isNotEmpty() && sym.isNotEmpty() && px != null && px > 0 && (div || sh > 0)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Buchung" else "Buchung bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Transaction.TYPES.forEach { t -> FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t) }) }
                }
                OutlinedTextField(date, { date = it }, label = { Text("Datum (TT.MM.JJJJ)") }, singleLine = true, isError = iso.isEmpty())
                OutlinedTextField(ticker, { ticker = it }, label = { Text("Symbol") }, singleLine = true)
                if (!div) OutlinedTextField(shares, { shares = it }, label = { Text("Stück") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(price, { price = it }, label = { Text(if (div) "Betrag brutto" else "Kurs je Stück") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(fee, { fee = it }, label = { Text(if (div) "Quellensteuer" else "Gebühren") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("EUR", "USD", "CHF", "GBP").forEach { c -> FilterChip(selected = cur == c, onClick = { cur = c }, label = { Text(c) }) }
                }
                OutlinedTextField(note, { note = it }, label = { Text("Notiz") })
                if (!div && initial == null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(apply, { apply = it }); Text("Position im Depot anpassen", fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = {
                onSave(
                    Transaction(initial?.id ?: UUID.randomUUID().toString(), iso, sym, type, if (div) sh else sh, px!!, fe, cur, note = note.trim(), broker = initial?.broker ?: ""),
                    apply && !div && initial == null,
                )
            }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Löschen", color = TwColors.Down) }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}

/** Review of a broker CSV before booking (like the desktop import dialog). */
@Composable
fun CsvReviewDialog(review: AppViewModel.CsvReview, cashOn: Boolean, onDismiss: () -> Unit, onImport: (Boolean, Boolean) -> Unit) {
    var updatePos by remember { mutableStateOf(true) }
    val hasCash = review.rows.any { it.cash && it.ok }
    var withCash by remember { mutableStateOf(cashOn) }
    val ok = review.rows.count { it.ok && (!it.cash || withCash) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("CSV-Import: $ok von ${review.rows.size} Zeilen") },
        text = {
            Column {
                val missing = listOf("Date" to "Datum", "Type" to "Art", "Ident" to "Ticker/ISIN", "Shares" to "Stück", "Price" to "Kurs")
                    .filter { (review.columns[it.first] ?: -1) < 0 }.map { it.second }
                if (missing.isNotEmpty()) Text("Nicht erkannt: " + missing.joinToString(", "), color = TwColors.Warn, fontSize = 12.sp)
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(review.rows) { r ->
                        Row(Modifier.fillMaxWidth().background(if (r.ok) TwColors.Card else TwColors.Down.copy(alpha = 0.08f)).padding(6.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("${shortDate(r.date)}  ${r.type.ifEmpty { "?" }}  ${review.symbols[r.ident] ?: r.ident}",
                                    fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 1)
                                Text(
                                    if (r.ok && r.cash) Fmt.signedMoney(r.amount, r.currency) + (if (withCash) "  · Cash-Konto" else "  · nicht übernommen")
                                    else if (r.ok) (if (r.type == Transaction.DIVIDEND) Fmt.money(r.price, r.currency) else "${Fmt.number(r.shares, 4).trimEnd('0').trimEnd(',')} × ${Fmt.price(r.price)} ${r.currency}") +
                                        (if (r.fee > 0) " + ${Fmt.number(r.fee, 2)}" else "")
                                    else r.note,
                                    color = if (r.ok) TwColors.Muted else TwColors.Down, fontSize = 11.sp,
                                )
                            }
                        }
                        Spacer(Modifier.padding(1.dp))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(updatePos, { updatePos = it }); Text("Positionen aus den Buchungen neu berechnen", fontSize = 13.sp)
                }
                if (hasCash) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(withCash, { withCash = it })
                    Text("Ein-/Auszahlungen und Zinsen ins Cash-Konto" + if (!cashOn) " (schaltet es ein)" else "", fontSize = 13.sp)
                }
            }
        },
        confirmButton = { TextButton(enabled = ok > 0, onClick = { onImport(updatePos, withCash) }) { Text("$ok buchen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
