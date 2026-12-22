package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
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
import com.terminalwidget.app.ImportFeature
import com.terminalwidget.core.Bookings
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Transaction
import com.terminalwidget.core.Yahoo
import java.time.LocalDate
import java.util.UUID

internal fun shortDate(iso: String): String = com.terminalwidget.core.I18n.date(iso, short = true)

private val MONTHS = listOf(tr("Januar"), tr("Februar"), tr("März"), "April", tr("Mai"), tr("Juni"), tr("Juli"), "August", "September", tr("Oktober"), "November", tr("Dezember"))

/** All bookings, newest first and grouped by month; tap to edit. */
@Composable
fun BookingsList(state: AppState, onEdit: (Transaction) -> Unit, onRebuild: () -> Unit, onImport: () -> Unit, modifier: Modifier = Modifier) {
    if (state.transactions.isEmpty()) {
        Column(modifier.fillMaxSize().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            EmptyState(TwIcons.Receipt, tr("Noch keine Buchungen"), tr("Buche Käufe, Verkäufe und Dividenden mit + oder importiere eine Broker-CSV bzw. transactions.json vom Desktop."))
            SecondaryButton(tr("CSV / JSON importieren"), onImport, icon = TwIcons.Import)
        }
        return
    }
    var kind by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    val groups = remember(state.transactions, kind, query) {
        val q = query.trim().uppercase()
        state.transactions.asReversed().filter { t ->
            (when (kind) { 1 -> t.type == Transaction.BUY; 2 -> t.type == Transaction.SELL; 3 -> t.type == Transaction.DIVIDEND; else -> true }) &&
                (q.isEmpty() || t.ticker.uppercase() == q)
        }.groupBy { it.date.take(7) }.toList()
    }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(tr("Importieren"), onImport, Modifier.weight(1f), icon = TwIcons.Import)
                if (state.transactions.any { it.isTrade }) SecondaryButton(tr("Neu berechnen"), onRebuild, Modifier.weight(1f), icon = TwIcons.Depot)
            }
        }
        if (state.transactions.size > 3) item {
            Column(Modifier.padding(top = 10.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(tr("Alle"), tr("Käufe"), tr("Verkäufe"), tr("Dividenden")).forEachIndexed { i, l -> Chip(l, kind == i) { kind = i } }
                }
                val symbols = remember(state.transactions) { state.transactions.map { it.ticker }.distinct().sorted() }
                if (symbols.size > 1) {
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        symbols.forEach { sym -> Chip(sym, query == sym, color = TwColors.forKey(sym)) { query = if (query == sym) "" else sym } }
                    }
                }
            }
        }
        if (groups.isEmpty()) item {
            Text(tr("Keine Buchungen für diesen Filter."), style = TwType.Caption, color = TwColors.Muted,
                modifier = Modifier.fillMaxWidth().padding(top = 28.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        groups.forEach { (ym, list) ->
            item(key = "h$ym") {
                val label = ym.split("-").let { if (it.size == 2) (MONTHS.getOrNull((it[1].toIntOrNull() ?: 0) - 1) ?: it[1]) + " " + it[0] else ym }
                SectionHeader(label)
            }
            item(key = "g$ym") {
                TwCard(padding = 0.dp) {
                    list.forEachIndexed { i, t ->
                        if (i > 0) Hairline(start = 66.dp)
                        BookingRow(t) { onEdit(t) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookingRow(t: Transaction, onClick: () -> Unit) {
    val col = when (t.type) {
        Transaction.BUY -> TwColors.Up
        Transaction.SELL -> TwColors.Down
        else -> TwColors.Accent
    }
    Row(Modifier.fillMaxWidth().pressable(onClick).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(t.date.takeLast(2), style = TwType.Headline, color = TwColors.Text)
            Text(when (t.type) { Transaction.BUY -> tr("KAUF"); Transaction.SELL -> tr("VERK."); Transaction.DIVIDEND -> "DIV."; else -> tr(t.type).take(4).uppercase() }, style = TwType.Overline.copy(fontSize = 9.sp), color = col)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.ticker, style = TwType.BodyStrong, maxLines = 1)
            val detail = if (t.type == Transaction.DIVIDEND) tr("{0} · brutto {1}", tr(t.type), pMoney(t.price, t.currency)) + (if (t.fee > 0) tr(" · Steuer {0}", pMoney(t.fee, t.currency)) else "")
            else "${tr(t.type)} · ${Fmt.number(t.shares, if (t.shares % 1.0 == 0.0) 0 else 4)} × ${Fmt.price(t.price)}" + (if (t.fee > 0) " + ${Fmt.number(t.fee, 2)}" else "")
            Text(detail, style = TwType.Caption, color = TwColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(pSignedMoney(t.cashAmount, t.currency), style = TwType.Num.copy(fontSize = 14.sp), color = if (t.cashAmount >= 0) TwColors.Up else TwColors.Text)
            if (t.type == Transaction.SELL && t.realized != 0.0) {
                Text(tr("G/V ") + pSignedMoney(t.realized, t.currency), style = TwType.Caption, color = TwColors.forChange(t.realized))
            }
        }
    }
}

/** Realized gains, dividends and fees per year (in the depot currency at today's rates). */
@Composable
fun YearsView(state: AppState, modifier: Modifier = Modifier, fxh: com.terminalwidget.core.FxHistory? = null) {
    val years = remember(state.transactions, state.fx, state.base) { Bookings.yearSummaries(state.transactions, state.fx, state.base) }
    if (years.isEmpty()) {
        EmptyState(TwIcons.Receipt, tr("Noch keine Jahre"), tr("Sobald Buchungen da sind, siehst du hier realisierte Gewinne, Dividenden und Gebühren pro Jahr."), modifier.padding(top = 40.dp))
        return
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        KestCard(state, fxh)
        years.forEach { y ->
            val total = y.realized + y.dividendsGross - y.dividendTax
            SectionHeader(y.year.toString())
            TwCard {
                Text(tr("Ergebnis"), style = TwType.Caption, color = TwColors.Muted)
                Text(pSignedMoney(total, state.base), style = TwType.Title, color = TwColors.forChange(total))
                Spacer(Modifier.height(14.dp))
                StatGrid(
                    listOf(
                        Triple(tr("Realisiert"), pSignedMoney(y.realized, state.base), TwColors.forChange(y.realized)),
                        Triple(tr("Dividenden netto"), pMoney(y.dividendsGross - y.dividendTax, state.base), TwColors.Text),
                        Triple(tr("Dividenden brutto"), pMoney(y.dividendsGross, state.base), TwColors.Text),
                        Triple(tr("Quellensteuer"), pMoney(y.dividendTax, state.base), TwColors.Text),
                        Triple(tr("Gebühren"), pMoney(y.fees, state.base), TwColors.Text),
                    ),
                )
                if (y.dividendsGross > 0) {
                    val months = remember(state.transactions, state.fx, state.base, y.year) { Bookings.monthlyDividends(state.transactions, state.fx, state.base, y.year) }
                    val top = remember(state.transactions, state.fx, state.base, y.year) { Bookings.topPayers(state.transactions, state.fx, state.base, y.year) }
                    Spacer(Modifier.height(18.dp))
                    Hairline()
                    Spacer(Modifier.height(14.dp))
                    Text(tr("DIVIDENDEN PRO MONAT"), style = TwType.Overline, color = TwColors.Muted)
                    Spacer(Modifier.height(10.dp))
                    DividendBars(months)
                    if (top.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        top.forEach { (sym, v) ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                TickerAvatar(sym, 26.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(sym, style = TwType.Label, modifier = Modifier.weight(1f))
                                Text(pMoney(v, state.base), style = TwType.Num.copy(fontSize = 14.sp), color = TwColors.Up)
                            }
                        }
                    }
                }
            }
        }
        Text(tr("Hilfsrechnung zu heutigen Wechselkursen. Maßgeblich sind die Abrechnungen von Bank oder Broker."), style = TwType.Caption, color = TwColors.Faint,
            modifier = Modifier.padding(vertical = 16.dp))
        Spacer(Modifier.height(80.dp))
    }
}

/** Twelve slim month bars (Jan–Dec), the highest month labelled. */
@Composable
private fun DividendBars(months: DoubleArray) {
    val max = months.maxOrNull()?.takeIf { it > 0 } ?: return
    val labels = "JFMAMJJASOND"
    Row(Modifier.fillMaxWidth().height(86.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        months.forEachIndexed { i, v ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                val h = (v / max * 60).toFloat().coerceAtLeast(if (v > 0) 3f else 2f)
                androidx.compose.foundation.layout.Box(
                    Modifier.fillMaxWidth().height(h.dp)
                        .background(if (v > 0) TwColors.Up.copy(alpha = if (v == max) 1f else 0.55f) else TwColors.Stroke,
                            androidx.compose.foundation.shape.RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)),
                )
                Spacer(Modifier.height(5.dp))
                Text(labels[i].toString(), style = TwType.Caption.copy(fontSize = 10.sp), color = if (v > 0) TwColors.Muted else TwColors.Faint)
            }
        }
    }
}

/** Book a buy, sell or dividend. */
@Composable
fun TransactionDialog(initial: Transaction?, presetTicker: String?, state: AppState, onDismiss: () -> Unit, onSave: (Transaction, Boolean) -> Unit, onDelete: (() -> Unit)?) {
    val q = state.quotes[initial?.ticker ?: presetTicker]
    var type by remember { mutableStateOf(initial?.type ?: Transaction.BUY) }
    var date by remember { mutableStateOf(com.terminalwidget.core.I18n.date(initial?.date ?: LocalDate.now().toString())) }
    var ticker by remember { mutableStateOf(initial?.ticker ?: presetTicker ?: "") }
    var shares by remember { mutableStateOf(initial?.shares?.takeIf { it > 0 }?.let { Fmt.editable(it, 4, 0) } ?: "") }
    var price by remember { mutableStateOf(initial?.price?.let { Fmt.editable(it, 4, 0) } ?: q?.price?.let { Fmt.editable(it, 2) } ?: "") }
    var fee by remember { mutableStateOf(initial?.fee?.takeIf { it > 0 }?.let { Fmt.editable(it, 2) } ?: "") }
    var cur by remember { mutableStateOf(initial?.currency ?: q?.currency ?: state.base) }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var apply by remember { mutableStateOf(initial == null) }
    val iso = Bookings.isoDate(date)
    val sh = Fmt.input(shares) ?: 0.0
    val px = Fmt.input(price)
    val fe = Fmt.input(fee) ?: 0.0
    val sym = Yahoo.cleanSymbol(ticker)
    val div = type == Transaction.DIVIDEND
    val ok = iso.isNotEmpty() && sym.isNotEmpty() && px != null && px > 0 && (div || sh > 0)
    TwSheet(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) tr("Buchung") else tr("Buchung bearbeiten")) },
        text = {
            // TwSheet scrolls already, a second vertical scroll inside it crashes
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Transaction.TYPES.forEach { t -> Chip(tr(t), type == t) { type = t } }
                }
                OutlinedTextField(date, { date = it }, modifier = Modifier.fillMaxWidth(), label = { Text(tr("Datum (TT.MM.JJJJ)")) }, singleLine = true, isError = iso.isEmpty())
                OutlinedTextField(ticker, { ticker = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Symbol") }, singleLine = true)
                if (!div) OutlinedTextField(shares, { shares = it }, modifier = Modifier.fillMaxWidth(), label = { Text(tr("Stück")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(price, { price = it }, modifier = Modifier.fillMaxWidth(), label = { Text(if (div) tr("Betrag brutto") else tr("Kurs je Stück")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(fee, { fee = it }, modifier = Modifier.fillMaxWidth(), label = { Text(if (div) tr("Quellensteuer") else tr("Gebühren")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("EUR", "USD", "CHF", "GBP").forEach { c -> Chip(c, cur == c) { cur = c } }
                }
                OutlinedTextField(note, { note = it }, modifier = Modifier.fillMaxWidth(), label = { Text(tr("Notiz")) })
                if (!div && initial == null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(apply, { apply = it }, Modifier.named(tr("Position im Depot anpassen"))); Text(tr("Position im Depot anpassen"), fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = {
                onSave(
                    Transaction(initial?.id ?: UUID.randomUUID().toString(), iso, sym, type, if (div) sh else sh, px!!, fe, cur, note = note.trim(), broker = initial?.broker ?: ""),
                    apply && !div && initial == null,
                )
            }) { Text(tr("Speichern")) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text(tr("Löschen"), color = TwColors.Down) }
                TextButton(onClick = onDismiss) { Text(tr("Abbrechen")) }
            }
        },
    )
}

/** Review of a broker CSV before booking (like the desktop import dialog). */
@Composable
fun CsvReviewDialog(review: ImportFeature.CsvReview, cashOn: Boolean, onDismiss: () -> Unit, onImport: (Boolean, Boolean) -> Unit) {
    var updatePos by remember { mutableStateOf(true) }
    val hasCash = review.rows.any { it.cash && it.ok }
    var withCash by remember { mutableStateOf(cashOn) }
    val ok = review.rows.count { it.ok && (!it.cash || withCash) }
    TwSheet(
        onDismissRequest = onDismiss,
        title = { Text(tr("CSV-Import: {0} von {1} Zeilen", ok, review.rows.size)) },
        text = {
            Column {
                val missing = listOf("Date" to tr("Datum"), "Type" to tr("Art"), "Ident" to "Ticker/ISIN", "Shares" to tr("Stück"), "Price" to tr("Kurs"))
                    .filter { (review.columns[it.first] ?: -1) < 0 }.map { it.second }
                if (missing.isNotEmpty()) Text(tr("Nicht erkannt: ") + missing.joinToString(", "), color = TwColors.Warn, fontSize = 12.sp)
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(review.rows) { r ->
                        Row(Modifier.fillMaxWidth().background(if (r.ok) TwColors.Card else TwColors.Down.copy(alpha = 0.08f)).padding(6.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("${shortDate(r.date)}  ${tr(r.type).ifEmpty { "?" }}  ${review.symbols[r.ident] ?: r.ident}",
                                    fontFamily = TwFonts.Num, fontSize = 12.sp, maxLines = 1)
                                Text(
                                    if (r.ok && r.cash) pSignedMoney(r.amount, r.currency) + (if (withCash) tr("  · Cash-Konto") else tr("  · nicht übernommen"))
                                    else if (r.ok) (if (r.type == Transaction.DIVIDEND) pMoney(r.price, r.currency) else "${Fmt.number(r.shares, 4).trimEnd('0').trimEnd(Fmt.decimalSeparator)} × ${Fmt.price(r.price)} ${r.currency}") +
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
                    Checkbox(updatePos, { updatePos = it }, Modifier.named(tr("Positionen aus den Buchungen neu berechnen"))); Text(tr("Positionen aus den Buchungen neu berechnen"), fontSize = 13.sp)
                }
                if (hasCash) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(withCash, { withCash = it }, Modifier.named(tr("Ein-/Auszahlungen und Zinsen ins Cash-Konto")))
                    Text(tr("Ein-/Auszahlungen und Zinsen ins Cash-Konto") + if (!cashOn) tr(" (schaltet es ein)") else "", fontSize = 13.sp)
                }
            }
        },
        confirmButton = { TextButton(enabled = ok > 0, onClick = { onImport(updatePos, withCash) }) { Text(tr("{0} buchen", ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Abbrechen")) } },
    )
}
