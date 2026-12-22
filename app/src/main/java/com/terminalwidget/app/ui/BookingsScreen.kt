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
import androidx.compose.runtime.collectAsState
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
fun BookingsList(state: AppState, onAdd: () -> Unit, onEdit: (Transaction) -> Unit, onRebuild: () -> Unit, onImport: () -> Unit, modifier: Modifier = Modifier) {
    if (state.transactions.isEmpty()) {
        Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            EmptyState(TwIcons.Receipt, tr("Noch keine Buchungen"), tr("Buche Käufe, Verkäufe und Dividenden oder importiere eine Broker-CSV bzw. transactions.json vom Desktop."), action = tr("Neue Buchung"), onAction = onAdd)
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
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        item { PrimaryButton(tr("Neue Buchung"), onAdd, Modifier.fillMaxWidth().padding(top = 4.dp)) }
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
        Spacer(Modifier.height(16.dp))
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

/** Search and prices for the booking form. */
class BookingLookup(
    val hits: kotlinx.coroutines.flow.StateFlow<List<com.terminalwidget.core.SearchHit>>,
    val search: (String) -> Unit,
    /** Price and currency of a symbol on a day, null when it is not known. */
    val price: suspend (String, LocalDate) -> Pair<Double, String>?,
)

/** Book a buy, sell or dividend. */
@Composable
fun TransactionDialog(initial: Transaction?, presetTicker: String?, state: AppState, onDismiss: () -> Unit, onSave: (Transaction, Boolean) -> Unit, onDelete: (() -> Unit)?, lookup: BookingLookup? = null) {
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
    var calendar by remember { mutableStateOf(false) }
    // a price typed by hand is never replaced
    var typed by remember { mutableStateOf(initial != null) }
    var filled by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf(initial != null || presetTicker != null) }
    val iso = Bookings.isoDate(date)
    val sh = Fmt.input(shares) ?: 0.0
    val px = Fmt.input(price)
    val fe = Fmt.input(fee) ?: 0.0
    val sym = Yahoo.cleanSymbol(ticker)
    val div = type == Transaction.DIVIDEND
    val ok = iso.isNotEmpty() && sym.isNotEmpty() && px != null && px > 0 && (div || sh > 0)
    val number = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    if (lookup != null) androidx.compose.runtime.LaunchedEffect(sym, iso, div) {
        filled = null
        if (typed || div || sym.isEmpty() || iso.isEmpty()) return@LaunchedEffect
        val day = LocalDate.parse(iso)
        val now = state.quotes[sym]?.takeIf { day == LocalDate.now() }?.let { it.price to it.currency }
        if (now == null) kotlinx.coroutines.delay(400)
        val (value, currency) = now ?: lookup.price(sym, day) ?: return@LaunchedEffect
        if (typed) return@LaunchedEffect
        price = Fmt.editable(value, Fmt.priceDecimals(value))
        cur = currency
        filled = if (day == LocalDate.now()) tr("Aktueller Kurs eingesetzt") else tr("Schlusskurs vom {0} eingesetzt, um Splits bereinigt", com.terminalwidget.core.I18n.date(iso))
    }
    TwSheet(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) tr("Neue Buchung") else tr("Buchung bearbeiten")) },
        text = {
            // TwSheet scrolls already, a second vertical scroll inside it crashes
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Segmented(Transaction.TYPES.map { tr(it) }, Transaction.TYPES.indexOf(type), { type = Transaction.TYPES[it] })
                OutlinedTextField(ticker, { ticker = it; picked = false; if (it.length > 1) lookup?.search?.invoke(it) }, modifier = Modifier.fillMaxWidth(),
                    label = { Text(tr("Symbol oder Name")) }, singleLine = true, leadingIcon = { androidx.compose.material3.Icon(TwIcons.Search, null, tint = TwColors.Muted) })
                if (!picked) Suggestions(ticker, state, lookup) { ticker = it; picked = true; typed = false }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(date, { date = it }, modifier = Modifier.weight(1f), label = { Text(tr("Datum"), maxLines = 1) }, singleLine = true, isError = iso.isEmpty(),
                        trailingIcon = { IconCircle(TwIcons.Calendar, if (calendar) tr("Kalender schließen") else tr("Kalender öffnen"), { calendar = !calendar }, tint = TwColors.Accent) })
                    if (!div) OutlinedTextField(shares, { shares = it }, modifier = Modifier.weight(0.8f), label = { Text(tr("Stück"), maxLines = 1) }, singleLine = true, keyboardOptions = number)
                }
                val held = state.positions.filter { it.ticker == sym }.sumOf { it.shares }
                if (type == Transaction.SELL && held > 0 && initial == null) Chip(tr("Alle {0} Stück", Fmt.editable(held, 4, 0)), sh == held) { shares = Fmt.editable(held, 4, 0) }
                // inside the sheet: a dialog of its own would have to fight for the place above it
                androidx.compose.animation.AnimatedVisibility(calendar) {
                    MonthGrid(runCatching { LocalDate.parse(iso) }.getOrDefault(LocalDate.now())) { date = com.terminalwidget.core.I18n.date(it.toString()); calendar = false }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(price, { price = it; typed = it.isNotBlank(); filled = null }, modifier = Modifier.weight(1f), label = { Text(if (div) tr("Betrag brutto") else tr("Kurs je Stück"), maxLines = 1) }, singleLine = true, keyboardOptions = number)
                    OutlinedTextField(fee, { fee = it }, modifier = Modifier.weight(0.8f), label = { Text(if (div) tr("Quellensteuer") else tr("Gebühren"), maxLines = 1) }, singleLine = true, keyboardOptions = number)
                }
                filled?.let { Text(it, style = TwType.Caption, color = TwColors.Muted) }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf("EUR", "USD", "CHF", "GBP") + cur).distinct().forEach { c -> Chip(c, cur == c) { cur = c } }
                }
                val total = px?.let { p -> when (type) { Transaction.DIVIDEND -> p - fe; Transaction.SELL -> sh * p - fe; else -> sh * p + fe } }?.takeIf { div || sh > 0 }
                Row(Modifier.fillMaxWidth().background(TwColors.Card, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(when (type) { Transaction.BUY -> tr("Du zahlst"); else -> tr("Du bekommst") }, Modifier.weight(1f), style = TwType.Label, color = TwColors.Muted)
                    Column(horizontalAlignment = Alignment.End) {
                        Text(total?.let { pMoney(it, cur) } ?: "–", style = TwType.Headline, color = TwColors.Text, maxLines = 1)
                        val home = total?.takeIf { cur != state.base }?.let { state.fx.convert(it, cur, state.base) }
                        if (home != null) Text(tr("rund {0}", pMoney(home, state.base)), style = TwType.Caption, color = TwColors.Muted, maxLines = 1)
                    }
                }
                if (!div && initial == null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(apply, { apply = it }, Modifier.named(tr("Position im Depot anpassen"))); Text(tr("Position im Depot anpassen"), fontSize = 13.sp)
                }
                OutlinedTextField(note, { note = it }, modifier = Modifier.fillMaxWidth(), label = { Text(tr("Notiz")) })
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


/** One month to pick a day from, up to today: a booking lies in the past. */
@Composable
private fun MonthGrid(selected: LocalDate, onPick: (LocalDate) -> Unit) {
    var month by remember { mutableStateOf(java.time.YearMonth.from(selected)) }
    val today = LocalDate.now()
    val locale = com.terminalwidget.core.I18n.locale
    val first = java.time.temporal.WeekFields.of(locale).firstDayOfWeek
    Column(Modifier.fillMaxWidth().background(TwColors.Card, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconCircle(TwIcons.Left, tr("Voriger Monat"), { month = month.minusMonths(1) })
            Text(month.format(com.terminalwidget.core.I18n.dates("MMMM yyyy")), Modifier.weight(1f), style = TwType.BodyStrong, color = TwColors.Text, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (month < java.time.YearMonth.from(today)) IconCircle(TwIcons.Right, tr("Nächster Monat"), { month = month.plusMonths(1) })
            else Spacer(Modifier.width(48.dp))
        }
        Row { for (i in 0L..6L) Text(first.plus(i).getDisplayName(java.time.format.TextStyle.SHORT_STANDALONE, locale).take(2), Modifier.weight(1f), style = TwType.Caption, color = TwColors.Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        val lead = (month.atDay(1).dayOfWeek.value - first.value + 7) % 7
        for (week in 0 until (lead + month.lengthOfMonth() + 6) / 7) Row {
            for (k in 0..6) {
                val day = (week * 7 + k - lead + 1).takeIf { it in 1..month.lengthOfMonth() }?.let(month::atDay)
                val open = day != null && !day.isAfter(today)
                androidx.compose.foundation.layout.Box(Modifier.weight(1f).height(48.dp).then(if (open) Modifier.pressable({ onPick(day!!) }) else Modifier), contentAlignment = Alignment.Center) {
                    if (day == selected) androidx.compose.foundation.layout.Box(Modifier.height(36.dp).width(36.dp).background(TwColors.Accent, androidx.compose.foundation.shape.CircleShape))
                    if (day != null) Text(day.dayOfMonth.toString(), style = if (day == today) TwType.BodyStrong else TwType.Body,
                        color = when { day == selected -> TwColors.Header; !open -> TwColors.Faint.copy(alpha = 0.5f); day == today -> TwColors.Accent; else -> TwColors.Text })
                }
            }
        }
    }
}

/** Own values first, then what the search finds online. */
@Composable
private fun Suggestions(text: String, state: AppState, lookup: BookingLookup?, onPick: (String) -> Unit) {
    val q = text.trim()
    val mine = remember(q, state.positions, state.watchlist, state.quotes) {
        (state.positions.map { it.ticker } + state.watchlist).distinct().map { it to state.quotes[it]?.name.orEmpty() }
            .filter { (s, n) -> q.isEmpty() || s.contains(q, true) || n.contains(q, true) }.take(if (q.isEmpty()) 6 else 4)
    }
    if (q.isEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { mine.forEach { (s, _) -> Chip(s, false) { onPick(s) } } }
        return
    }
    val online = if (lookup != null && q.length > 1) lookup.hits.collectAsState().value.map { it.symbol to it.name } else emptyList()
    (mine + online).distinctBy { it.first }.take(4).forEach { (s, n) ->
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).pressable({ onPick(s) }).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TickerAvatar(s, 28.dp)
            Spacer(Modifier.width(10.dp))
            Text(s, style = TwType.BodyStrong, color = TwColors.Text, maxLines = 1)
            Spacer(Modifier.width(8.dp))
            Text(n, Modifier.weight(1f), style = TwType.Caption, color = TwColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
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
