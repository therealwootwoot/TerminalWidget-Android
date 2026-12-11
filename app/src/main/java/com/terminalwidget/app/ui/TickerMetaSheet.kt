package com.terminalwidget.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AppState
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.TickerMeta

/**
 * Own price target and free-text note of one ticker (desktop: "Zielkurs ..." and the note
 * column). An empty target or note removes it.
 */
@Composable
fun TickerMetaSheet(symbol: String, state: AppState, onDismiss: () -> Unit, onSave: (Double, String, String) -> Unit) {
    val q = state.quotes[symbol]
    val old = state.targets[symbol]
    var target by remember { mutableStateOf(old?.price?.let { Fmt.number(it, Fmt.priceDecimals(it)).replace(".", "") } ?: "") }
    var cur by remember { mutableStateOf(old?.currency ?: q?.currency ?: state.base) }
    var note by remember { mutableStateOf(state.notes[symbol]?.text ?: "") }
    val t = target.trim().takeIf { it.isNotEmpty() }?.let { Fmt.parseDecimal(it) }
    val ok = target.isBlank() || (t != null && t > 0)
    TwSheet(
        onDismissRequest = onDismiss,
        title = { Text("Zielkurs und Notiz · $symbol") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(target, { target = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Eigener Zielkurs in $cur (leer = entfernen)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOfNotNull(q?.currency) + listOf("EUR", "USD", "CHF", "GBP")).distinct().forEach { c -> Chip(c, c == cur) { cur = c } }
                }
                if (t != null && t > 0 && q != null) {
                    TickerMeta.targetDistPct(com.terminalwidget.core.OwnTarget(t, cur), q, state.fx)?.let {
                        Text("Abstand zum aktuellen Kurs: " + signedPct(it, 1), style = TwType.Caption, color = TwColors.forChange(it))
                    }
                }
                OutlinedTextField(note, { note = it }, modifier = Modifier.fillMaxWidth(), minLines = 3,
                    label = { Text("Notiz (These, Kaufgrund, leer = entfernen)") })
                state.notes[symbol]?.updated?.takeIf { it.isNotBlank() }?.let { Text("Zuletzt geändert $it", style = TwType.Caption, color = TwColors.Faint) }
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onSave(t ?: 0.0, cur, note) }) { Text("Speichern") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
