package com.terminalwidget.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.background
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.data.Store
import com.terminalwidget.core.Alerts
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.GlobalSearch
import com.terminalwidget.core.I18n
import com.terminalwidget.core.SearchItem
import com.terminalwidget.core.SearchItem.Group
import com.terminalwidget.core.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Everything the search can find. The targets are the ones of [com.terminalwidget.app.MainActivity.EXTRA_TAB]. */
internal object SearchIndex {
    private fun page(title: String, where: String, target: String, words: String) = SearchItem(Group.PAGE, title, where, target, words)
    private fun setting(title: String, page: SettingsPage, words: String) = SearchItem(Group.SETTING, title, page.title, "settings:${page.name}", words)

    val pages = listOf(
        page(tr("Übersicht"), tr("Start"), "home", "dashboard home overview"),
        page("Watchlist", tr("Listen"), "watchlist", "listen favoriten kurse quotes"),
        page(tr("Positionen"), tr("Depot"), "section:Positions", "portfolio aktien holdings"),
        page(tr("Entwicklung"), tr("Depot"), "section:Analysis", "analyse rendite performance analysis"),
        page(tr("Risiko"), tr("Depot"), "section:Risk", "analyse volatilität drawdown beta korrelation risk volatility"),
        page(tr("Rückblick"), tr("Depot"), "section:History", "analyse vergangenheit history"),
        page(tr("Depot-Check"), tr("Labor"), "lab:Check", "note punkte bewertung gesundheit score health check"),
        page(tr("Krisentest"), tr("Labor"), "lab:Crisis", "crash corona finanzkrise dotcom stresstest crisis stress test"),
        page(tr("Finanzplanung"), tr("Labor"), "lab:Future", "zukunft ziel rente entnahme prognose monte carlo planning retirement goal"),
        page(tr("Zeitreise"), tr("Labor"), "lab:Travel", "sparplan rückrechnung was wäre wenn time travel dca backtest"),
        page(tr("Rückspielung"), tr("Labor"), "lab:Replay", "replay film verlauf vergangenheit abspielen history"),
        page(tr("Dividenden"), tr("Depot"), "section:Dividends", "ausschüttung income yield ex-tag"),
        page(tr("Buchungen"), tr("Depot"), "section:Bookings", "transaktionen käufe verkäufe transactions trades csv"),
        page(tr("Sparpläne"), tr("Depot"), "section:Plans", "sparplan savings plan rate"),
        page("Rebalancing", tr("Depot"), "section:Rebalance", "zielgewichtung allocation target"),
        page("Cash", tr("Depot"), "section:Cash", "konto kontostand einzahlung zinsen balance deposit"),
        page(tr("Jahre & Steuer"), tr("Depot"), "section:Years", "kest steuern jahresergebnis tax realized"),
        page(tr("Märkte"), tr("Markt"), "market", "indizes devisen rohstoffe krypto indices fx crypto"),
        page(tr("Termine"), tr("Markt"), "events", "quartalszahlen earnings kalender calendar ex-tag"),
        page(tr("US-Konjunktur"), tr("Markt"), "economy", "inflation zinsen leitzins arbeitsmarkt economy cpi fed"),
        page(tr("Alarme"), tr("Alarme"), "alerts", "kursalarm benachrichtigung alerts"),
    )
    val settings = listOf(
        setting(tr("Farbschema"), SettingsPage.DESIGN, "hell dunkel light dark oled theme schwarz gold akzent farbe design schrift accent"),
        setting(tr("Hell, wenn Android hell ist"), SettingsPage.DESIGN, "automatisch auto tag nacht light day"),
        setting(tr("Informationsdichte"), SettingsPage.DESIGN, "kompakt komfort compact density"),
        setting(tr("Feine Vibration"), SettingsPage.DESIGN, "haptik haptic vibrate"),
        setting(tr("Startseite"), SettingsPage.START, "ein blick übersicht kacheln home tiles"),
        setting(tr("Wochenstory am Sonntag (Test)"), SettingsPage.START, "woche story week"),
        setting(tr("Maskottchen Puls"), SettingsPage.PULS, "komet roboter rakete figur mascot comet robot rocket"),
        setting(tr("Puls begrüßt dich"), SettingsPage.PULS, "begrüßung greeting hallo"),
        setting(tr("Wie verspielt?"), SettingsPage.PULS, "dezent deutlich verrückt animation spaß fun subtle crazy"),
        setting(tr("An schlechten Tagen"), SettingsPage.PULS, "aufmuntern humor sprüche bad days"),
        setting(tr("Sprache"), SettingsPage.LANGUAGE, "language deutsch english englisch german"),
        setting(tr("Depotwährung"), SettingsPage.CURRENCY, "euro dollar franken currency base"),
        setting(tr("Daten übernehmen"), SettingsPage.IMPORT, "import csv datei broker portfolio.json"),
        setting(tr("Sicherung"), SettingsPage.IMPORT, "backup zip export wiederherstellen restore passwort verschlüsseln encrypt"),
        setting("Cloud-Sync · Supabase", SettingsPage.SYNC, "anmelden konto login synchronisierung pc"),
        setting(tr("Gerät und Sync-Verlauf"), SettingsPage.SYNC, "gerätename protokoll history device name"),
        setting(tr("Desktop-Sync"), SettingsPage.SYNC, "ordner onedrive kopie folder pc"),
        setting("Interactive Brokers", SettingsPage.IBKR, "ibkr flex token broker"),
        setting(tr("KI-Analyse"), SettingsPage.AI, "AI Gemini Nano Google Ollama API model KI intelligence strategy"),
        setting(tr("Datenquellen"), SettingsPage.SOURCES, "yahoo quelle api key source kurse"),
        setting(tr("Benachrichtigungen"), SettingsPage.NOTES, "notifications ton test zustellung sound"),
        setting(tr("Tagesbericht"), SettingsPage.NOTES, "morgens abends report uhrzeit time"),
        setting(tr("Ruhezeit für Alarme"), SettingsPage.NOTES, "nacht stumm quiet hours silent"),
        setting(tr("App-Sperre"), SettingsPage.LOCK, "fingerabdruck gesicht pin lock fingerprint biometric"),
        setting("Widgets", SettingsPage.WIDGETS, "homescreen startbildschirm transparenz"),
        setting(tr("Diagnose"), SettingsPage.DIAGNOSTICS, "fehler problem diagnostics health"),
    )

    /** Names and notes only, no amounts: hidden amounts must not turn up here. */
    fun items(s: AppState): List<SearchItem> = buildList {
        val names = Markets.names
        fun name(t: String) = s.quotes[t]?.name?.takeIf { it.isNotBlank() } ?: names[t].orEmpty()
        val depots = listOf(Store.HOME) + s.depots.map { it.id }
        val watched = s.listSymbols.values.flatten().distinct()
        val held = depots.associateWith(s::positionsOf)
        (watched + held.values.flatten().map { it.ticker } + s.quotes.keys + names.keys).distinct()
            .forEach { add(SearchItem(Group.SYMBOL, it, name(it), "chart:$it")) }
        held.forEach { (id, list) -> list.forEach { p ->
            add(SearchItem(Group.POSITION, p.ticker, listOf(name(p.ticker), if (s.depots.isEmpty()) "" else s.depotName(id)).filter { it.isNotEmpty() }.joinToString(" · "), "depot:$id"))
        } }
        s.depots.forEach { add(SearchItem(Group.PAGE, it.name, tr("Depot"), "depot:${it.id}")) }
        s.lists.forEach { l -> add(SearchItem(Group.WATCHLIST, l.name, s.listSymbols[l.id].orEmpty().joinToString(", ").take(80), "list:${l.id}")) }
        s.alerts.forEach { a -> add(SearchItem(Group.ALERT, a.ticker.ifEmpty { tr("Depot") }, listOf(Alerts.describe(a), a.note).filter { it.isNotBlank() }.joinToString(" · "), "alert:${a.id}", name(a.ticker))) }
        s.transactions.sortedByDescending { it.date }.forEach { t ->
            add(SearchItem(Group.BOOKING, t.ticker, listOf(I18n.date(t.date), tr(t.type), t.broker, t.note).filter { it.isNotBlank() }.joinToString(" · "), "booking:${t.id}", name(t.ticker)))
        }
        s.notes.forEach { (t, n) -> if (n.text.isNotBlank()) add(SearchItem(Group.NOTE, t, n.text, "chart:$t", name(t))) }
        addAll(pages)
        addAll(settings)
    }
}

/** Search over everything on the phone, as its own screen above the app. */
@Composable
internal fun SearchScreen(state: AppState, onClose: () -> Unit, onOpen: (String) -> Unit, onOnline: () -> Unit) {
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val hits by produceState(emptyList<Pair<Group, List<SearchItem>>>(), query, state.lists, state.positions, state.transactions, state.alerts) {
        value = if (query.isBlank()) emptyList() else withContext(Dispatchers.Default) { GlobalSearch.find(query, SearchIndex.items(state)) }
    }
    Column(Modifier.fillMaxSize().backdrop().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(end = 16.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconCircle(Icons.AutoMirrored.Filled.ArrowBack, tr("Zurück"), onClose)
            OutlinedTextField(query, { query = it }, Modifier.weight(1f).focusRequester(focus).testTag("search"), singleLine = true,
                placeholder = { Text(tr("Werte, Buchungen, Seiten, Einstellungen")) },
                leadingIcon = { Icon(TwIcons.Search, null) },
                trailingIcon = if (query.isEmpty()) null else ({ IconCircle(TwIcons.Close, tr("Eingabe löschen"), { query = "" }) }),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search))
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(16.dp)) {
            if (query.isBlank()) item {
                Text(tr("Durchsucht alles auf diesem Handy: Werte, Positionen, Listen, Alarme, Buchungen, Notizen, Seiten und Einstellungen."), style = TwType.Body, color = TwColors.Muted)
            }
            hits.forEach { (group, list) ->
                item { Text(group.label, Modifier.padding(top = 14.dp, bottom = 4.dp).semantics { heading() }, style = TwType.Overline, color = TwColors.Accent) }
                items(list) { hit ->
                    Column(Modifier.fillMaxWidth().heightIn(min = 52.dp).pressable({ onOpen(hit.target) }).padding(vertical = 8.dp), verticalArrangement = Arrangement.Center) {
                        Text(hit.title, style = TwType.BodyStrong, color = TwColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (hit.detail.isNotEmpty()) Text(hit.detail, style = TwType.Caption, color = TwColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (query.isNotBlank()) item {
                Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (hits.isEmpty()) Text(tr("Nichts gefunden."), style = TwType.Body, color = TwColors.Muted)
                    SecondaryButton(tr("Neuen Wert online suchen"), onOnline, Modifier.fillMaxWidth(), icon = TwIcons.Globe)
                }
            }
        }
    }
}
