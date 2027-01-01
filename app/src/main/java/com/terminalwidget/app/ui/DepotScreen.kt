package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Add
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
import com.terminalwidget.core.TerminalInsights
import com.terminalwidget.core.PositionValue
import com.terminalwidget.core.Position
import com.terminalwidget.core.Yahoo

@Composable
fun DepotScreen(
    state: AppState,
    onOpen: (String) -> Unit,
    onEdit: (Position) -> Unit,
    onAdd: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sum = state.summary
    if (sum.positions.isEmpty()) {
        Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            EmptyState(TwIcons.Depot, tr("Noch keine Positionen"), tr("Lege eine Position an oder übernimm dein Depot aus der Desktop-App (portfolio.json, Sicherung oder Broker-CSV)."),
                action = tr("Position anlegen"), onAction = onAdd)
            SecondaryButton(tr("Vom Desktop importieren"), onImport, icon = TwIcons.Import)
        }
        return
    }
    val prefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("tw_ui", 0)
    var sortBy by remember { mutableStateOf(prefs.getInt("depot_sort", 0)) }
    val byValue = sum.positions
    val sorted = remember(sum, sortBy) {
        when (sortBy) {
            1 -> sum.positions.sortedByDescending { it.quote?.changePct ?: Double.NEGATIVE_INFINITY }
            2 -> sum.positions.sortedByDescending { it.pnlPct ?: Double.NEGATIVE_INFINITY }
            3 -> sum.positions.sortedBy { it.position.ticker }
            else -> byValue
        }
    }
    val cashBase = state.cashInBase
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        item {
            val series = remember(sum) { depotSeries(sum) }
            var scrub by remember { mutableStateOf<Int?>(null) }
            val shown = scrub?.let { series.getOrNull(it) } ?: sum.marketValue
            Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (scrub != null) tr("DEPOTWERT · VERLAUF") else tr("DEPOTWERT"), style = TwType.Overline, color = TwColors.Muted)
                    PrivacyToggle(Modifier.padding(start = 2.dp))
                }
                Spacer(Modifier.height(4.dp))
                LiveAmount(shown, "depot ${state.activeDepot}", TwType.Hero.copy(fontSize = 38.sp), still = scrub != null) { pMoney(it, sum.base) }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ChangePill(sum.dayPct)
                    Spacer(Modifier.width(8.dp))
                    Text(signedMoneyText(sum.dayPnl, sum.base) + tr(" heute"), Modifier.weight(1f), style = TwType.Label, color = TwColors.forChange(sum.dayPnl))
                    PulsOf(state, width = 72.dp)
                }
            }
            if (series.size > 1) {
                val up = series.last() >= series.first()
                HeroChart(series, if (up) TwColors.Up else TwColors.Down, Modifier.fillMaxWidth().height(150.dp).padding(top = 14.dp).named(tr("Verlauf des Depotwerts")), onScrub = { scrub = it })
                Text(tr("5 Tage · zum Ansehen über den Verlauf fahren"), style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
            }
        }
        item {
            TwCard(Modifier.padding(top = 16.dp)) {
                Row {
                    Stat(tr("Offener G/V"), if (sum.incomplete == 0) signedMoneyText(sum.pnl, sum.base) else "–", Modifier.weight(1f), TwColors.forChange(sum.pnl))
                    Stat(tr("Rendite"), sum.pnlPct?.let { signedPct(it) } ?: "–", Modifier.weight(1f), TwColors.forChange(sum.pnlPct))
                }
                Spacer(Modifier.height(14.dp))
                Row {
                    Stat(tr("Einstand"), pMoney(sum.cost, sum.base), Modifier.weight(1f))
                    val ci = state.cashInfo
                    // in the currency of the depot like every figure beside it; the account's own amount stays readable
                    if (ci != null) Column(Modifier.weight(1f)) {
                        Stat("Cash", if (cashBase != null) pMoney(cashBase, sum.base) else pMoney(ci.balance, ci.currency))
                        if (cashBase != null && ci.currency != sum.base) Text(pMoney(ci.balance, ci.currency), style = TwType.Caption, color = TwColors.Faint, maxLines = 1)
                    }
                    else Stat(tr("Positionen"), sum.positions.size.toString(), Modifier.weight(1f))
                }
                if (cashBase != null) {
                    Spacer(Modifier.height(14.dp))
                    Stat(tr("Depot + Cash"), pMoney(sum.marketValue + cashBase, sum.base))
                }
                // allocation: the same colour per ticker as the avatars below
                val parts = byValue.mapNotNull { v -> v.marketValue?.let { TwColors.forKey(v.position.ticker) to it } } +
                    listOfNotNull(cashBase?.takeIf { it > 0 }?.let { TwColors.Faint to it })
                if (parts.size > 1) {
                    Spacer(Modifier.height(18.dp))
                    StackBar(parts)
                }
                if (sum.incomplete > 0) {
                    Spacer(Modifier.height(12.dp))
                    Text(tr("{0} Position(en) ohne Kurs oder Wechselkurs, nicht in der Summe.", sum.incomplete), style = TwType.Caption, color = TwColors.Warn)
                }
            }
        }
        item { SectionHeader(tr("Positionen · {0}", sum.positions.size), action = tr("Hinzufügen"), onAction = onAdd) }
        if (sum.positions.size > 2) item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(tr("Wert"), tr("Heute"), tr("G/V"), "A–Z").forEachIndexed { i, l ->
                    Chip(l, sortBy == i) { sortBy = i; prefs.edit().putInt("depot_sort", i).apply() }
                }
            }
        }
        items(sorted, contentType = { "position" }) { v ->
            TwCard(Modifier.padding(bottom = 4.dp), padding = 0.dp) {
                PositionRow(v, sum.marketValue.takeIf { sum.incomplete == 0 }, state.base,
                    onClick = { onOpen(v.position.ticker) }, onLong = { onEdit(v.position) })
            }
        }
        item {
            SecondaryButton(tr("Position hinzufügen"), onAdd, Modifier.fillMaxWidth().padding(top = 8.dp), icon = androidx.compose.material.icons.Icons.Filled.Add)
        }
        item {
            Text(tr("Tippen öffnet den Chart, lange drücken bearbeitet die Position."), style = TwType.Caption, color = TwColors.Faint,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        if (state.transactions.isNotEmpty()) item {
            TwCard(Modifier.padding(top = Display.style.gap)) {
                val income = remember(state.transactions, state.fx, state.base) {
                    TerminalInsights.income(state.transactions, state.fx, state.base)
                }
                Row {
                    Stat(tr("Realisiert"), income.realized?.let { signedMoneyText(it, sum.base) } ?: "–", Modifier.weight(1f))
                    Stat(tr("Nettodividenden"), income.dividends?.let { pMoney(it, sum.base) } ?: "–", Modifier.weight(1f))
                }
                Text(tr("Alle Buchungen · heutige Wechselkurse · – bei fehlender Buchung oder Währung"),
                    style = TwType.Caption, color = TwColors.Muted)
            }
        }
        item {
            val risk = TerminalInsights.exposure(sum, System.currentTimeMillis() / 1000)
            TwCard(Modifier.padding(top = Display.style.gap)) {
                Text(tr("Risikomonitor"), style = TwType.BodyStrong)
                if (risk == null) Text(tr("Vollständige Kurse der letzten 24 Stunden erforderlich."), style = TwType.Caption, color = TwColors.Muted)
                else {
                    Text(tr("Größtes Gewicht · {0}   {1} %", risk.symbol, Fmt.number(risk.weight, 1)),
                        style = TwType.Label, color = if (risk.concentrated) TwColors.Warn else TwColors.Text)
                    Text(tr("Heute") + "  " + (risk.day?.let { signedPct(it) } ?: "–"),
                        style = TwType.Label, color = if (risk.falling) TwColors.Warn else TwColors.Muted)
                }
                AiAction(tr("KI · Depotrisiko erklären"), state.activeDepot) {
                    com.terminalwidget.core.AiAnalysis.portfolio(sum, System.currentTimeMillis() / 1000)
                }
                if (state.activeDepot == com.terminalwidget.app.data.Store.HOME) {
                    var enabled by remember { mutableStateOf(prefs.getBoolean("risk_notify", false)) }
                    SwitchRow(tr("Risikowarnungen"), enabled, tr("Hauptdepot ohne Cash · ab 25 % Gewicht oder 3 % Tagesverlust · höchstens einmal täglich über Kursalarme.")) {
                        enabled = it
                        prefs.edit().putBoolean("risk_notify", it).apply()
                    }
                }
            }
        }
    }
}

private fun signedMoneyText(v: Double, cur: String) = (if (v >= 0) "+" else "−") + pMoney(kotlin.math.abs(v), cur)

@Composable
private fun PositionRow(v: PositionValue, total: Double?, base: String, onClick: () -> Unit, onLong: () -> Unit) {
    val p = v.position
    Row(
        Modifier.fillMaxWidth().pressable(onClick, onLong).padding(horizontal = 14.dp, vertical = Display.style.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TickerAvatar(p.ticker)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.ticker, style = TwType.BodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
            v.quote?.name?.takeIf { it.isNotBlank() && !it.equals(p.ticker, true) }?.let {
                Text(it, style = TwType.Caption, color = TwColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val share = if (total != null && total > 0) v.marketValue?.let { it / total * 100 } else null
            Text(
                tr("{0} Stk", Fmt.number(p.shares, if (p.shares % 1.0 == 0.0) 0 else 4)) + (share?.let { " · ${Fmt.number(it, 1)} %" } ?: ""),
                style = TwType.Caption, color = TwColors.Faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            if (v.marketValue != null) LiveText(pMoney(v.marketValue!!, base), v.marketValue, TwType.Num)
            else Skeleton(Modifier.width(80.dp).height(14.dp))
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(v.pnlPct?.let { tr("G/V ") + signedPct(it, 1) } ?: "", style = TwType.Caption, color = TwColors.forChange(v.pnl))
                Spacer(Modifier.width(6.dp))
                ChangePill(v.quote?.changePct, style = TwType.Caption)
            }
        }
    }
}

/** Add or edit a position (same fields as the desktop portfolio editor). */
@Composable
fun PositionDialog(initial: Position?, presetTicker: String?, defaultCurrency: String, onDismiss: () -> Unit, onSave: (Position) -> Unit, onDelete: (() -> Unit)?, quoteOf: (String) -> com.terminalwidget.core.Quote? = { null }) {
    var ticker by remember { mutableStateOf(initial?.ticker ?: presetTicker ?: "") }
    var shares by remember { mutableStateOf(initial?.shares?.let { Fmt.editable(it, if (it % 1.0 == 0.0) 0 else 4) } ?: "") }
    var avg by remember { mutableStateOf(initial?.avgPrice?.let { Fmt.editable(it, 4, 0) } ?: "") }
    var cur by remember { mutableStateOf(initial?.currency ?: defaultCurrency) }
    val sh = Fmt.input(shares)
    val ap = Fmt.input(avg)
    val sym = Yahoo.cleanSymbol(ticker)
    val ok = sym.isNotEmpty() && sh != null && sh > 0 && ap != null && ap >= 0
    TwSheet(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) tr("Position anlegen") else tr("Position bearbeiten")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(ticker, { ticker = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Symbol (Yahoo)") }, singleLine = true)
                val q = quoteOf(sym)
                if (q != null) Text(
                    listOf(q.name, pMoney(q.price, q.currency)).filter { it.isNotBlank() }.joinToString("  ·  "),
                    style = TwType.Caption, color = TwColors.Muted, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                OutlinedTextField(shares, { shares = it }, modifier = Modifier.fillMaxWidth(), label = { Text(tr("Stück")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(avg, { avg = it }, modifier = Modifier.fillMaxWidth(), label = { Text(tr("Ø Kaufkurs")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Text(tr("Währung des Kaufkurses"), color = TwColors.Muted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("EUR", "USD", "CHF", "GBP").forEach { c -> Chip(c, cur == c) { cur = c } }
                }
                if (sh != null && sh > 0 && ap != null && ap > 0) {
                    val cost = sh * ap
                    val q = quoteOf(sym)?.takeIf { it.currency.equals(cur, true) }
                    Hairline()
                    Row(Modifier.fillMaxWidth()) {
                        Stat(tr("Einstand"), pMoney(cost, cur), Modifier.weight(1f))
                        if (q != null) {
                            val value = sh * q.price
                            Stat(tr("Wert jetzt"), pMoney(value, cur), Modifier.weight(1f))
                            Column(Modifier.weight(1f)) {
                                Text(tr("G/V"), style = TwType.Caption, color = TwColors.Muted)
                                Text(pSignedMoney(value - cost, cur), style = TwType.BodyStrong, color = if (value >= cost) TwColors.Up else TwColors.Down, maxLines = 1)
                                Text(Fmt.pct((value / cost - 1) * 100), style = TwType.Caption, color = if (value >= cost) TwColors.Up else TwColors.Down)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = { onSave(Position(sym, sh!!, ap!!, cur)) }) { Text(tr("Speichern")) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text(tr("Löschen"), color = TwColors.Down) }
                TextButton(onClick = onDismiss) { Text(tr("Abbrechen")) }
            }
        },
    )
}
