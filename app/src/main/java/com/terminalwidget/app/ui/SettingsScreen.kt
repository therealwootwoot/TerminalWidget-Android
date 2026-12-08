package com.terminalwidget.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.app.AppState
import com.terminalwidget.core.Currency
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    state: AppState, onBase: (String) -> Unit, onImport: () -> Unit, modifier: Modifier = Modifier,
    onExport: () -> Unit = {},
    ibkr: @Composable () -> Unit = {},
) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Group("Depotwährung") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Currency.BASE_CHOICES.forEach { c -> ToolButton(c, state.base == c) { onBase(c) } }
            }
        }
        Group("Daten übernehmen", "Dateien vom Desktop (portfolio, transactions, alerts, cash, config), eine Broker-CSV, ein IBKR-Bericht oder eine Sicherung. Vorhandenes bleibt, eine Sicherung ersetzt alles.") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onImport) { Text("Datei wählen") }
                OutlinedButton(onClick = onExport) { Text("Sicherung speichern") }
            }
        }
        Group("IBKR (Interactive Brokers)") { ibkr() }
        Group("Homescreen-Widget", "Lange auf den Homescreen tippen, Widgets, TerminalWidget. Zeigt die ersten ${com.terminalwidget.app.widget.TickerWidget.MAX_ROWS} Werte der Watchlist und lädt etwa alle 15 Minuten neu.") {}
        val t = if (state.lastUpdate > 0) SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date(state.lastUpdate)) else "noch nie"
        Text("Kurse von Yahoo Finance, teils verzögert. Zuletzt geladen: $t\nNur zur persönlichen Information, keine Anlageberatung.",
            color = TwColors.Muted, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
    }
}

/** A settings block on a card, like the desktop option groups. */
@Composable
private fun Group(title: String, hint: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(TwColors.Card, RoundedCornerShape(8.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, color = TwColors.Accent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        if (hint != null) Text(hint, color = TwColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
        content()
    }
}
