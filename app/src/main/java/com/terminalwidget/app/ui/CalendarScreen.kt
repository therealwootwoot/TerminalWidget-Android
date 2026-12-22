package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AppState
import com.terminalwidget.core.CalendarEntry
import com.terminalwidget.core.Events
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Upcoming earnings, ex-dates and pay dates of the watchlists and the depot (desktop "Kalender ..."). */
@Composable
fun CalendarView(
    state: AppState,
    estimatedEx: List<Pair<String, java.time.LocalDate>>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var depotOnly by rememberSaveable { mutableStateOf(false) }
    var days by rememberSaveable { mutableStateOf(60L) }
    var category by rememberSaveable { mutableStateOf(0) }
    val held = remember(state.positions) { state.positions.map { it.ticker }.toSet() }
    val symbols = remember(state.listSymbols, state.watchlist, held, depotOnly) {
        if (depotOnly) held else (state.listSymbols.values.flatten() + state.watchlist + held).toSet()
    }
    val entries = remember(state.events, symbols, estimatedEx, days, category, java.time.LocalDate.now()) {
        Events.calendar(state.events, symbols, days = days, estimatedEx = estimatedEx).filter {
            when (category) { 1 -> it.kind == Events.EARNINGS; 2 -> it.kind != Events.EARNINGS; else -> true }
        }
    }
    val fmt = remember { com.terminalwidget.core.I18n.dates("EE dd.MM.") }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
        item(key = "filter") {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip(tr("Alle Listen"), !depotOnly) { depotOnly = false }
                Chip(tr("Nur Depot"), depotOnly) { depotOnly = true }
                Spacer(Modifier.width(6.dp))
                Chip(tr("30 T"), days == 30L, color = TwColors.Muted) { days = 30 }
                Chip(tr("60 T"), days == 60L, color = TwColors.Muted) { days = 60 }
                Chip(tr("90 T"), days == 90L, color = TwColors.Muted) { days = 90 }
            }
        }
        item {
            Segmented(listOf(tr("Alle"), tr("Zahlen"), tr("Dividenden")), category, { category = it })
            Text(tr("Yahoo Finance · Termine können sich ändern. Geschätzte Ex-Tage beruhen auf Vorjahresdaten."),
                Modifier.padding(vertical = 8.dp), color = TwColors.Muted, style = TwType.Caption)
        }
        if (entries.isEmpty()) item(key = "empty") {
            EmptyState(TwIcons.Bell, tr("Keine Termine"), if (state.events.isEmpty())
                tr("Die Termine werden einmal am Tag von Yahoo geladen. Ist noch nichts da, ziehe die Watchlist nach unten zum Aktualisieren.")
            else tr("In den nächsten {0} Tagen stehen für diese Werte keine Quartalszahlen oder Dividendentermine an.", days), Modifier.padding(top = 40.dp))
        }
        val byDay = entries.groupBy { it.date }
        byDay.forEach { (d, list) ->
            item(key = "h$d") {
                val e = list.first()
                Text(fmt.format(d) + "  ·  " + e.whenText, style = TwType.Overline, color = if (e.days <= 1) TwColors.Warn else TwColors.Muted,
                    modifier = Modifier.padding(top = 16.dp, bottom = 6.dp, start = 4.dp))
            }
            items(list, key = { "${it.date}${it.ticker}${it.kind}" }) { e -> CalendarRow(e, state, e.ticker in held) { onOpen(e.ticker) } }
        }
        if (entries.any { it.estimated }) item(key = "note") {
            Text(tr("„erwartet“: aus den Ex-Tagen des letzten Jahres geschätzt."), style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.padding(top = 14.dp, start = 4.dp))
        }
    }
}

private fun kindColor(kind: String): Color = when (kind) {
    Events.EARNINGS -> TwColors.Warn
    Events.EX -> TwColors.Sky
    else -> TwColors.Up
}

@Composable
private fun CalendarRow(e: CalendarEntry, state: AppState, held: Boolean, onClick: () -> Unit) {
    val q = state.quotes[e.ticker]
    TwCard(Modifier.padding(vertical = 3.dp), onClick = onClick, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TickerAvatar(e.ticker, 34.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(e.ticker, style = TwType.BodyStrong, color = TwColors.Text, maxLines = 1)
                    if (held) { Spacer(Modifier.width(6.dp)); Box(Modifier.size(6.dp).clip(CircleShape).background(TwColors.Accent)) }
                }
                Text(q?.name ?: "", style = TwType.Caption, color = TwColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val c = kindColor(e.kind)
            Text(tr(e.kind) + if (e.estimated) tr(" (erwartet)") else "", style = TwType.Label, color = c,
                modifier = Modifier.clip(PillShape).background(c.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 4.dp))
        }
        val metadata = state.events[e.ticker]
        val end = metadata?.earningsEnd.orEmpty()
        if (e.kind == Events.EARNINGS && end.isNotBlank()) {
            Text(tr("Veröffentlichungsfenster bis {0}", deDate(end)), color = TwColors.Warn, style = TwType.Caption)
        }
        if (!e.estimated && metadata != null && metadata.fetchedAt > 0) {
            Text(tr("Quelle · Yahoo · Abruf {0}", marketStamp(metadata.fetchedAt / 1000)), style = TwType.Caption, color = TwColors.Muted)
        }
    }
}
