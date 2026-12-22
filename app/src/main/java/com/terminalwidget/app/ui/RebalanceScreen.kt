package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Planner

/**
 * Rebalancing (desktop "Rebalancing"): target weights in % per position, then what to buy or sell to reach them,
 * optionally with new money and without sales. The targets stay on the phone.
 */
@Composable
fun RebalanceView(state: AppState, onTarget: (String, Double) -> Unit, modifier: Modifier = Modifier) {
    val sum = state.summary
    var moneyText by rememberSaveable { mutableStateOf("") }
    var buyOnly by rememberSaveable { mutableStateOf(false) }
    var editSym by remember { mutableStateOf<String?>(null) }
    val money = Fmt.input(moneyText) ?: 0.0
    val holdings = remember(sum) {
        sum.positions.mapNotNull { p ->
            val v = p.marketValue ?: return@mapNotNull null
            val price = p.quote?.let { q -> state.fx.convert(q.price, q.currency, sum.base) } ?: 0.0
            Planner.Holding(p.position.ticker.uppercase(), v, price)
        }
    }
    val plan = remember(holdings, state.rebalance, money, buyOnly) { Planner.rebalance(holdings, state.rebalance, money, buyOnly) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var csv by remember { mutableStateOf<String?>(null) }
    val saver = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val text = csv
        if (uri != null && text != null) {
            val ok = runCatching { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null }.getOrDefault(false)
            android.widget.Toast.makeText(context, if (ok) tr("Plan gespeichert") else tr("Speichern fehlgeschlagen"), android.widget.Toast.LENGTH_LONG).show()
        }
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        if (holdings.isEmpty()) {
            EmptyState(TwIcons.Depot, tr("Noch keine Positionen mit Kurs"), tr("Sobald das Depot Kurse hat, legst du hier Zielgewichte fest."), Modifier.padding(top = 40.dp))
            return@Column
        }
        TwCard {
            Text(tr("Zielgewichte"), style = TwType.Caption, color = TwColors.Muted)
            Text(
                if (state.rebalance.isEmpty()) tr("Tippe eine Position an und gib ihr Ziel in %.")
                else tr("Summe ") + Fmt.number(plan.targetSum, 1) + " %" + if (kotlin.math.abs(plan.targetSum - 100) > 0.05) tr(" – das Depot hat dann ") + Fmt.number(100 - plan.targetSum, 1) + tr(" % ohne Ziel") else "",
                style = TwType.Body, color = if (state.rebalance.isNotEmpty() && kotlin.math.abs(plan.targetSum - 100) > 0.05) TwColors.Warn else TwColors.Text,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(moneyText, { moneyText = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(tr("Neues Geld in {0} (optional)", sum.base)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Checkbox(buyOnly, { buyOnly = it }, Modifier.named(tr("Nur kaufen, nichts verkaufen")))
                Text(tr("Nur kaufen, nichts verkaufen"))
            }
        }
        Spacer(Modifier.height(12.dp))
        TwCard(padding = 0.dp) {
            holdings.sortedByDescending { it.value }.forEachIndexed { i, h ->
                if (i > 0) Hairline(start = 16.dp)
                val line = plan.lines.firstOrNull { it.symbol == h.symbol }
                val target = state.rebalance[h.symbol]
                Row(Modifier.fillMaxWidth().pressable({ editSym = h.symbol }).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TickerAvatar(h.symbol, 32.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(h.symbol, style = TwType.BodyStrong, maxLines = 1)
                        val pct = if (plan.lines.isNotEmpty() && line != null) line.pct else null
                        Text(
                            (if (target != null) tr("Ziel {0} %", Fmt.number(target, 1)) else tr("kein Ziel")) + (pct?.let { tr(" · jetzt {0} %", Fmt.number(it, 1)) } ?: "") + " · " + pMoney(h.value, sum.base),
                            style = TwType.Caption, color = TwColors.Muted, maxLines = 2,
                        )
                    }
                    if (line != null && line.trade != 0.0) Column(horizontalAlignment = Alignment.End) {
                        Text((if (line.trade > 0) tr("Kaufen ") else tr("Verkaufen ")) + pMoney(kotlin.math.abs(line.trade), sum.base),
                            style = TwType.Label, color = if (line.trade > 0) TwColors.Up else TwColors.Down)
                        if (line.shares != 0.0) Text("≈ " + Fmt.number(kotlin.math.abs(line.shares), 2) + tr(" Stück"), style = TwType.Caption, color = TwColors.Faint)
                    } else if (line != null) Text(tr("im Ziel"), style = TwType.Caption, color = TwColors.Faint)
                }
            }
        }
        if (plan.lines.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            TwCard {
                StatGrid(listOf(
                    Triple(tr("Gesamt nach Plan"), pMoney(plan.base, sum.base), TwColors.Text),
                    Triple(if (plan.invest >= 0) tr("Netto investieren") else tr("Netto freigesetzt"), pMoney(kotlin.math.abs(plan.invest), sum.base), TwColors.Text),
                    Triple(tr("Von neuem Geld übrig"), pMoney(maxOf(0.0, plan.left), sum.base), TwColors.Text),
                ))
                Spacer(Modifier.height(10.dp))
                SecondaryButton(tr("Plan als CSV speichern"), { csv = Planner.planCsv(plan, sum.base); saver.launch("Rebalancing.csv") }, Modifier.fillMaxWidth())
            }
        }
        Text(tr("Nur eine Rechenhilfe, die Käufe und Verkäufe führst du selbst aus. Gebühren und Steuern sind nicht berücksichtigt."), style = TwType.Caption, color = TwColors.Faint,
            modifier = Modifier.padding(vertical = 16.dp))
        Spacer(Modifier.height(80.dp))
    }
    editSym?.let { sym ->
        var text by remember(sym) { mutableStateOf(state.rebalance[sym]?.let { Fmt.editable(it, 1) } ?: "") }
        val v = Fmt.input(text)
        TwSheet(
            onDismissRequest = { editSym = null },
            title = { Text(tr("Ziel für {0}", sym)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(tr("Anteil am Depot in %, z. B. 25. Leer lassen oder 0 entfernt das Ziel."), style = TwType.Caption, color = TwColors.Muted)
                    OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Ziel in %")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(enabled = text.isBlank() || (v != null && v in 0.0..100.0), onClick = { onTarget(sym, if (text.isBlank()) 0.0 else v ?: 0.0); editSym = null }) { Text(tr("Speichern")) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { editSym = null }) { Text(tr("Abbrechen")) } },
        )
    }
}
