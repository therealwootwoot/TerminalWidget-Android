package com.terminalwidget.app.ui

import androidx.compose.foundation.layout.Arrangement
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
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Section("Depotwährung")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Currency.BASE_CHOICES.forEach { c -> FilterChip(selected = state.base == c, onClick = { onBase(c) }, label = { Text(c) }) }
        }

        Section("Vom Desktop übernehmen")
        Text(
            "Wähle portfolio.json (Depot), transactions.json (Buchungen), alerts.json (Alarme), cash.json (Cash-Konto) oder config.json (Watchlist) aus %LOCALAPPDATA%\\TerminalWidget, " +
                "z. B. nachdem du sie per Cloud oder USB aufs Handy kopiert hast. Eine CSV-Datei vom Broker wird als Buchungen eingelesen, ein IBKR-Flex-Bericht (XML) wie unten beim Abruf. Bestehende Einträge bleiben.",
            color = TwColors.Muted, fontSize = 13.sp,
        )
        Button(onClick = onImport) { Text("Datei wählen") }

        Section("Datensicherung")
        Text(
            "Speichert Watchlist, Depot, Buchungen, Alarme, Cash-Konto und Einstellungen in einer Datei, z. B. für ein neues Handy. " +
                "Laden über \"Datei wählen\" oben, die Sicherung ersetzt dann alle Daten. Der IBKR-Token ist nicht enthalten.",
            color = TwColors.Muted, fontSize = 13.sp,
        )
        Button(onClick = onExport) { Text("Sicherung speichern") }

        Section("IBKR (Interactive Brokers)")
        ibkr()

        Section("Homescreen-Widget")
        Text(
            "Lange auf den Homescreen tippen, Widgets, TerminalWidget. Es zeigt die ersten ${com.terminalwidget.app.widget.TickerWidget.MAX_ROWS} Werte der Watchlist " +
                "und aktualisiert sich etwa alle 15 Minuten (öfter erlaubt Android nicht). ⟳ im Widget lädt sofort neu.",
            color = TwColors.Muted, fontSize = 13.sp,
        )

        Section("Daten")
        val t = if (state.lastUpdate > 0) SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date(state.lastUpdate)) else "noch nie"
        Text("Kurse von Yahoo Finance, können verzögert sein. Zuletzt geladen: $t", color = TwColors.Muted, fontSize = 13.sp)
        Text("Nur zur persönlichen Information, keine Anlage- oder Steuerberatung.", color = TwColors.Muted, fontSize = 12.sp)
    }
}

@Composable
private fun Section(title: String) {
    Text(title, color = TwColors.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
}
