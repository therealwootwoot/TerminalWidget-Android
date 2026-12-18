package com.terminalwidget.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AppState
import com.terminalwidget.core.Costs
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.FxHistory
import com.terminalwidget.core.Kest
import com.terminalwidget.core.SavingsPlan
import com.terminalwidget.core.SavingsPlans
import com.terminalwidget.core.Yahoo
import java.time.LocalDate

/** Savings plans of the depot (desktop "Sparpläne ..."): list, next date, amount now, edit sheet. */
@Composable
fun SavingsPlansView(
    state: AppState,
    onSave: (SavingsPlan) -> Unit,
    onDelete: (String) -> Unit,
    onRun: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var edit by remember { mutableStateOf<SavingsPlan?>(null) }
    var adding by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "head") {
            TwCard {
                val monthly = SavingsPlans.monthly(state.plans, today)
                Text("Pro Monat", style = TwType.Caption, color = TwColors.Muted)
                Text(if (monthly.isEmpty()) "–" else monthly.entries.joinToString(" + ") { pMoney(it.value, it.key) }, style = TwType.Title)
                Spacer(Modifier.height(8.dp))
                Text("Jeden Monat am Stichtag wird ein Kauf zum Schlusskurs dieses Tages gebucht (Wochenende: letzter Handelstag davor). Verpasste Monate werden nachgebucht. " +
                    "Dynamik = Betrag steigt jedes volle Jahr um x %, Pause = diese Monate auslassen.", style = TwType.Caption, color = TwColors.Muted)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("+ Sparplan", { adding = true }, Modifier.weight(1f))
                    SecondaryButton("Jetzt prüfen", onRun, Modifier.weight(1f))
                }
            }
        }
        if (state.plans.isEmpty()) item(key = "empty") {
            EmptyState(TwIcons.Depot, "Noch kein Sparplan", "Lege einen Sparplan an, dann bucht die App die monatlichen Käufe automatisch ins Depot.", Modifier.padding(top = 24.dp))
        }
        items(state.plans, key = { it.id }) { p ->
            val next = SavingsPlans.nextDate(p, today)
            TwCard(onClick = { edit = p }, onLongClick = { onOpen(p.ticker) }, padding = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TickerAvatar(p.ticker, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.ticker, style = TwType.BodyStrong, color = TwColors.Text, maxLines = 1)
                        Text(
                            "am ${p.day}. · " + (next?.let { "nächster Kauf ${deDate(it.toString())}" } ?: if (p.active) "–" else "pausiert") +
                                (if (p.pause.isNotBlank()) " · Pause ${SavingsPlans.formatPause(SavingsPlans.pauseMonths(p.pause))}" else ""),
                            style = TwType.Caption, color = TwColors.Muted, maxLines = 2,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(pMoney(SavingsPlans.amountOn(p, today), p.currency), style = TwType.Num, color = if (p.active) TwColors.Text else TwColors.Faint)
                        if (p.increase != 0.0) Text("+" + Fmt.number(p.increase, 1) + " % p. a.", style = TwType.Caption, color = TwColors.Accent)
                        if (p.lastBooked.isNotEmpty()) Text("zuletzt " + deDate(p.lastBooked), style = TwType.Caption, color = TwColors.Faint)
                    }
                }
                state.planWaiting[p.id]?.takeIf { p.active }?.let { why ->
                    Spacer(Modifier.height(8.dp))
                    Text("Wartet: $why", style = TwType.Caption, color = TwColors.Warn, maxLines = 3)
                }
            }
        }
    }
    if (adding || edit != null) {
        PlanSheet(edit, state, onDismiss = { adding = false; edit = null },
            onSave = { onSave(it); adding = false; edit = null },
            onDelete = edit?.let { e -> { onDelete(e.id); edit = null } })
    }
}

@Composable
private fun PlanSheet(initial: SavingsPlan?, state: AppState, onDismiss: () -> Unit, onSave: (SavingsPlan) -> Unit, onDelete: (() -> Unit)?) {
    val nextMonth = LocalDate.now().plusMonths(1).withDayOfMonth(1)
    var ticker by remember { mutableStateOf(initial?.ticker ?: "") }
    var amount by remember { mutableStateOf(initial?.amount?.let { Fmt.number(it, 2).replace(".", "") } ?: "100") }
    var cur by remember { mutableStateOf(initial?.currency ?: state.base) }
    var fee by remember { mutableStateOf(initial?.fee?.let { Fmt.number(it, 2).replace(".", "") } ?: "0") }
    var day by remember { mutableStateOf((initial?.day ?: 1).toString()) }
    var start by remember { mutableStateOf(initial?.start ?: nextMonth.toString()) }
    var inc by remember { mutableStateOf(initial?.increase?.let { Fmt.number(it, 1).replace(".", "") } ?: "0") }
    var pause by remember { mutableStateOf(initial?.pause ?: "") }
    var active by remember { mutableStateOf(initial?.active ?: true) }
    val a = Fmt.parseDecimal(amount)
    val f = Fmt.parseDecimal(fee.ifBlank { "0" })
    val d = day.toIntOrNull()
    val st = runCatching { LocalDate.parse(start.trim()) }.getOrNull()
    val i = Fmt.parseDecimal(inc.ifBlank { "0" })
    val sym = Yahoo.cleanSymbol(ticker)
    val ok = sym.isNotEmpty() && a != null && a > 0 && f != null && f >= 0 && f < a && d != null && d in 1..28 && st != null && i != null
    TwSheet(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Sparplan anlegen" else "Sparplan bearbeiten") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(ticker, { ticker = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Yahoo-Symbol, z. B. EUNL.DE") })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(amount, { amount = it }, Modifier.weight(1f), singleLine = true, label = { Text("Betrag") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(fee, { fee = it }, Modifier.weight(1f), singleLine = true, label = { Text("Gebühr") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("EUR", "USD", "CHF", "GBP").forEach { c -> Chip(c, c == cur) { cur = c } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(day, { day = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f), singleLine = true, label = { Text("Tag (1–28)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(start, { start = it }, Modifier.weight(1.4f), singleLine = true, label = { Text("Start JJJJ-MM-TT") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(inc, { inc = it }, Modifier.weight(1f), singleLine = true, label = { Text("Dynamik % p. a.") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(pause, { pause = it }, Modifier.weight(1.4f), singleLine = true, label = { Text("Pause, z. B. 7, 8") })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Aktiv", style = TwType.Body, color = TwColors.Text, modifier = Modifier.weight(1f))
                    Switch(active, { active = it })
                }
                if (initial != null && onDelete != null) TextButton(onClick = onDelete) { Text("Sparplan löschen", color = TwColors.Down) }
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = {
                onSave(SavingsPlan(
                    id = initial?.id ?: java.util.UUID.randomUUID().toString().replace("-", ""), ticker = sym, amount = a!!, currency = cur, fee = f!!,
                    day = d!!, start = st!!.toString(), lastBooked = initial?.lastBooked ?: "", active = active,
                    increase = i!!.coerceIn(-50.0, 100.0), pause = SavingsPlans.formatPause(SavingsPlans.pauseMonths(pause)),
                ))
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/**
 * KESt estimate of one year (desktop "Steuer-Schätzung (KESt)") plus the year-end hints for the
 * current year. Historical FX rates are used once the analysis has loaded them.
 */
@Composable
fun KestCard(state: AppState, fxh: FxHistory?) {
    val years = remember(state.transactions) { Kest.years(state.transactions, LocalDate.now().year) }
    var year by rememberSaveable { mutableStateOf(LocalDate.now().year) }
    val base = state.base
    val conv: (Double, String, String) -> Double = { v, c, d ->
        if (v == 0.0 || c == base) v else fxh?.convert(v, c, base, d) ?: state.fx.convert(v, c, base) ?: v
    }
    val est = remember(state.transactions, year, base, fxh, state.fx) { Kest.estimate(Kest.realized(state.transactions, year, base, conv)) }
    val all = remember(state.transactions, years, base, fxh, state.fx) { years.map { Kest.estimate(Kest.realized(state.transactions, it, base, conv)) } }
    val context = androidx.compose.ui.platform.LocalContext.current
    var exportText by remember { mutableStateOf<String?>(null) }
    val saver = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val text = exportText
        if (uri != null && text != null) {
            val ok = runCatching { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null }.getOrDefault(false)
            android.widget.Toast.makeText(context, if (ok) "Steuer-Export gespeichert" else "Speichern fehlgeschlagen", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    SectionHeader("Steuer-Schätzung (KESt)")
    TwCard {
        if (years.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                years.reversed().forEach { y -> Chip(y.toString(), y == year) { year = y } }
            }
            Spacer(Modifier.height(12.dp))
        }
        Text("Geschätzte Nachzahlung $year", style = TwType.Caption, color = TwColors.Muted)
        Text(pMoney(est.taxDue, base), style = TwType.Title, color = if (est.taxDue > 0.005) TwColors.Warn else TwColors.Text)
        Spacer(Modifier.height(12.dp))
        StatGrid(listOf(
            Triple("Gewinne aus Verkäufen", pSignedMoney(est.gains, base), TwColors.forChange(est.gains)),
            Triple("Verluste aus Verkäufen", pSignedMoney(est.losses, base), TwColors.forChange(est.losses)),
            Triple("Dividenden brutto", pMoney(est.dividendsGross, base), TwColors.Text),
            Triple("Quellensteuer gezahlt", pMoney(est.withholding, base), TwColors.Text),
            Triple("Steuerpflichtig", pSignedMoney(est.taxableBase, base), TwColors.Text),
            Triple("KESt " + Fmt.number(est.rate * 100, 1) + " %", pMoney(est.taxGross, base), TwColors.Text),
            Triple("Anrechenbare QSt", pMoney(est.creditApplied, base), TwColors.Text),
            Triple("Zurückfordern (über 15 %)", pMoney(est.excess, base), if (est.excess > 0.005) TwColors.Warn else TwColors.Text),
        ))
        if (est.saleFees > 0.005) Text("Verkaufsgebühren (${pMoney(est.saleFees, base)}) sind nicht abzugsfähig und schon dazugerechnet.",
            style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.padding(top = 8.dp))
        if (est.lossUnused > 0.005) Text("Netto-Verlust ${pMoney(est.lossUnused, base)}: kein Vortrag ins nächste Jahr, aber Verlustausgleich mit anderen Kapitalerträgen bei der Veranlagung.",
            style = TwType.Caption, color = TwColors.Muted, modifier = Modifier.padding(top = 8.dp))
        if (est.byTicker.size >= 2) {
            val best = est.byTicker.maxByOrNull { it.third }
            val worst = est.byTicker.minByOrNull { it.third }
            if (best != null && worst != null && best.first != worst.first) {
                Spacer(Modifier.height(10.dp))
                Text("Beste Verkäufe: ${best.first} ${pSignedMoney(best.third, base)}  ·  Schwächste: ${worst.first} ${pSignedMoney(worst.third, base)}",
                    style = TwType.Caption, color = TwColors.Muted)
            }
        }
        if (est.byTicker.isNotEmpty()) {
            Spacer(Modifier.height(12.dp)); Hairline(); Spacer(Modifier.height(10.dp))
            est.byTicker.forEach { (sym, n, r) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text(sym, style = TwType.Label, color = TwColors.Text, modifier = Modifier.weight(1f))
                    Text("$n Verk.", style = TwType.Caption, color = TwColors.Muted, modifier = Modifier.padding(end = 12.dp))
                    Text(pSignedMoney(r, base), style = TwType.Label, color = TwColors.forChange(r))
                }
            }
        }
        // year end: what would selling open positions do?
        if (year == LocalDate.now().year) {
            val pos = state.summary.positions.mapNotNull { p ->
                val v = p.marketValue ?: return@mapNotNull null
                val c = state.fx.convert(p.position.avgPrice * p.position.shares, p.position.currency, base) ?: return@mapNotNull null
                Triple(p.position.ticker, v, c)
            }
            val h = Kest.yearEndHints(est, pos)
            Spacer(Modifier.height(12.dp)); Hairline(); Spacer(Modifier.height(10.dp))
            Text("JAHRESENDE", style = TwType.Overline, color = TwColors.Muted)
            Spacer(Modifier.height(6.dp))
            when (h.mode) {
                "Losses" -> if (h.items.isEmpty()) Text("Es gibt Steuer, aber keine offene Position mit Buchverlust, die sie senken könnte.", style = TwType.Caption, color = TwColors.Muted)
                else {
                    Text("Verluste realisieren würde die Steuer um höchstens ${pMoney(h.saving, base)} senken:", style = TwType.Caption, color = TwColors.Muted)
                    h.items.take(6).forEach { HintRow(it.symbol, "Buchverlust " + pSignedMoney(it.unrealized, base), "−" + pMoney(it.effect, base)) }
                }
                "Gains" -> {
                    Text("Der Netto-Verlust von ${pMoney(h.room, base)} verfällt am Jahresende. Gewinne bis zu dieser Höhe wären steuerfrei:", style = TwType.Caption, color = TwColors.Muted)
                    if (h.items.isEmpty()) Text("keine offene Position mit Buchgewinn.", style = TwType.Caption, color = TwColors.Faint)
                    h.items.take(6).forEach { HintRow(it.symbol, "Buchgewinn " + pSignedMoney(it.unrealized, base), "bis " + pMoney(it.effect, base)) }
                }
                else -> Text("Steuerbasis ist null: ein Verkauf ändert vorerst nichts.", style = TwType.Caption, color = TwColors.Muted)
            }
            Text("Ein Rückkauf kurz nach dem Verkauf kann als Scheingeschäft gewertet werden.", style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.padding(top = 6.dp))
        }
        if (all.size > 1) {
            Spacer(Modifier.height(12.dp)); Hairline(); Spacer(Modifier.height(10.dp))
            Text("ALLE JAHRE", style = TwType.Overline, color = TwColors.Muted)
            all.filter { it.taxableBase != 0.0 || it.taxDue != 0.0 }.reversed().forEach { e ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(e.year.toString(), style = TwType.Label, color = TwColors.Muted, modifier = Modifier.width(48.dp))
                    Text("Basis " + pSignedMoney(e.taxableBase, base), style = TwType.Caption, color = TwColors.Text, modifier = Modifier.weight(1f))
                    Text(pMoney(e.taxDue, base), style = TwType.Label, color = if (e.taxDue > 0.005) TwColors.Warn else TwColors.Text)
                }
            }
            Text("Summe Nachzahlung " + pMoney(all.sumOf { it.taxDue }, base), style = TwType.Label, modifier = Modifier.padding(top = 4.dp))
        }
        val costs = remember(state.transactions, year, base, fxh, state.fx) { Costs.report(state.transactions, year, conv) }
        if (costs.trades > 0 && costs.fees > 0.005) {
            Spacer(Modifier.height(12.dp)); Hairline(); Spacer(Modifier.height(10.dp))
            Text("HANDELSKOSTEN $year", style = TwType.Overline, color = TwColors.Muted)
            Spacer(Modifier.height(6.dp))
            Text("${pMoney(costs.fees, base)} Gebühren bei ${costs.trades} Trades (Ø ${pMoney(costs.avgFee, base)}), ${Fmt.number(costs.feePct, 2)} % vom Umsatz.",
                style = TwType.Caption, color = TwColors.Text)
            costs.byTicker.take(4).forEach {
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text(it.first, style = TwType.Label, color = TwColors.Text, modifier = Modifier.weight(1f))
                    Text("${it.second} Trades", style = TwType.Caption, color = TwColors.Muted, modifier = Modifier.padding(end = 12.dp))
                    Text(pMoney(it.third, base), style = TwType.Label, color = TwColors.Text)
                }
            }
            if (costs.byBroker.size > 1) Text(costs.byBroker.joinToString("  ·  ") { "${it.first} ${pMoney(it.second, base)}" },
                style = TwType.Caption, color = TwColors.Muted, modifier = Modifier.padding(top = 4.dp))
            if (costs.expensive.isNotEmpty()) Text("Teuer (Gebühr ab 1 % des Werts): " +
                costs.expensive.take(4).joinToString { "${it.first} ${it.second} ${Fmt.number(it.third, 1)} %" } +
                ". Größere, seltenere Käufe sparen Gebühren.", style = TwType.Caption, color = TwColors.Warn, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(10.dp))
        SecondaryButton("$year als CSV exportieren", {
            exportText = Kest.csv(Kest.realized(state.transactions, year, base, conv), est)
            saver.launch("Steuer_$year.csv")
        }, Modifier.fillMaxWidth())
        Text("Nur eine Schätzung, keine Steuerberatung (Durchschnittskosten, Wechselkurs am Buchungstag" +
            (if (fxh == null) ", solange die Analyse nicht geladen ist mit heutigen Kursen" else "") + "). Gebühren beim Kauf stecken im Einstand.",
            style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun HintRow(sym: String, what: String, effect: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(sym, style = TwType.Label, color = TwColors.Text, modifier = Modifier.width(84.dp), maxLines = 1)
        Text(what, style = TwType.Caption, color = TwColors.Muted, modifier = Modifier.weight(1f))
        Text(effect, style = TwType.Label, color = TwColors.Up)
    }
}
