package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.data.MarketGateway
import com.terminalwidget.app.data.RateLimits
import com.terminalwidget.app.data.ResearchData
import com.terminalwidget.app.data.ResearchData.Section
import com.terminalwidget.app.data.YahooClient
import com.terminalwidget.core.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException

private val stampFormat = com.terminalwidget.core.I18n.dates("dd.MM.yy HH:mm")
internal fun marketStamp(seconds: Long): String =
    if (seconds <= 0) tr("Zeit unbekannt") else Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()).format(stampFormat)

@Composable
internal fun SourceSettings() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences(MarketGateway.PREFS, 0) }
    Group(TwIcons.Globe, tr("Marktdaten"), tr("Yahoo Finance liefert die Primärdaten. Weitere Dienste erhalten nur die jeweils fehlenden Symbole. Referenzkurse lösen keine Alarme aus.")) {
        for ((key, label) in listOf(
            MarketGateway.MIRROR to tr("Yahoo · zweiter Server"),
            MarketGateway.FX to tr("Frankfurter · tägliche Devisenreferenz"),
            MarketGateway.CRYPTO to tr("Coinbase · BTC, ETH und SOL"),
        )) {
            var on by remember(key) { mutableStateOf(prefs.getBoolean(key, key == MarketGateway.MIRROR)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = TwType.Label)
                Switch(on, { on = it; prefs.edit().putBoolean(key, it).apply() },
                    Modifier.semantics { contentDescription = label })
            }
        }
        Text(tr("Gilt ab dem nächsten Abruf. Bereits gespeicherte Kurse behalten ihre Quellenangabe."), style = TwType.Caption, color = TwColors.Muted)
    }
}

@Composable
internal fun QuoteStamp(q: Quote?, modifier: Modifier = Modifier) {
    val state = q?.age(Instant.now().epochSecond)
    val age = when (state) {
        QuoteAge.RECENT -> tr("≤ 15 Min.")
        QuoteAge.DELAYED -> tr("verzögert")
        QuoteAge.OLD -> tr("älter als 24 h")
        QuoteAge.REFERENCE -> tr("Referenz")
        else -> tr("Zeit unbekannt")
    }
    val text = if (q == null) tr("Kurs nicht verfügbar") else {
        val time = if (q.source == "Frankfurter") Instant.ofEpochSecond(q.time).atZone(ZoneOffset.UTC).toLocalDate().toString()
            else marketStamp(q.time)
        listOfNotNull(q.source, time.takeIf { q.time > 0 }, age).joinToString(" · ")
    }
    Text(text, modifier, style = TwType.Caption, color = if (state == QuoteAge.OLD || q == null) TwColors.Warn else TwColors.Muted)
}

@Composable
internal fun ResearchChips(symbol: String, price: Double?) {
    var section by rememberSaveable(symbol) { mutableStateOf<Section?>(null) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        listOf(Section.PROFILE, Section.NEWS, Section.RISK, Section.OPTIONS).forEach { kind ->
            Chip(kind.label, false) { section = kind }
        }
    }
    section?.let { kind ->
        TwSheet(onDismissRequest = { section = null }, title = { Text("$symbol · ${kind.label}") },
            text = { ResearchContent(symbol, kind, price) },
            confirmButton = { TextButton(onClick = { section = null }) { Text(tr("Schließen")) } })
    }
}

@Composable
internal fun Economics() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp)) {
        ResearchContent("", Section.ECONOMY, null)
    }
}

@Composable
private fun ResearchContent(symbol: String, section: Section, price: Double?) {
    var refresh by remember { mutableIntStateOf(0) }
    var data by remember(symbol, section) { mutableStateOf<ResearchData.Snapshot?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var expiry by remember(symbol, section) { mutableStateOf<Long?>(null) }
    var loaded by remember { mutableIntStateOf(0) }
    LaunchedEffect(symbol, section, refresh, expiry) {
        loading = true
        error = null
        try {
            data = ResearchData.load(symbol, section, refresh > loaded, expiry)
            loaded = refresh
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = when {
                e is YahooClient.HttpException && e.code == 429 -> tr("Abruf pausiert · später erneut versuchen.")
                section != Section.ECONOMY && RateLimits.blocked("query1.finance.yahoo.com") -> tr("Yahoo begrenzt Anfragen. Bitte warten.")
                else -> tr("Quelle nicht erreichbar oder Daten nicht freigegeben.")
            }
        } finally { loading = false }
    }
    val source = if (section == Section.ECONOMY) tr("US Bureau of Labor Statistics · Ortszeit des Geräts") else "Yahoo Finance"
    val uri = LocalUriHandler.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(source + (data?.at?.let { tr(" · Abruf ") + marketStamp(it.epochSecond) } ?: ""), style = TwType.Caption, color = TwColors.Muted)
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, color = TwColors.Warn, style = TwType.Label) }
        val snapshot = data
        if (snapshot != null) {
            when (section) {
                Section.NEWS -> {
                    Text(tr("Ton der Überschrift · lokale Wortanalyse, geschätzt. Keine Prognose."), style = TwType.Caption, color = TwColors.Muted)
                    if (snapshot.news.isEmpty()) Text(tr("Keine zugeordneten Meldungen verfügbar."))
                    val tagged = remember(snapshot.news) {
                        snapshot.news.distinctBy { it.title.trim().lowercase() }.map { it to TerminalInsights.topics(it.title) }
                    }
                    var important by rememberSaveable { mutableStateOf(false) }
                    if (tagged.isNotEmpty()) {
                        val count = tagged.count { it.second.isNotEmpty() }
                        val topics = tagged.flatMap { it.second }.groupingBy { it.lowercase() }.eachCount()
                            .entries.sortedByDescending { it.value }.take(4)
                        if (topics.isNotEmpty()) Text(tr("Häufige Schlagwörter") + " · " +
                            topics.joinToString("  ·  ") { "${it.key} × ${it.value}" },
                            style = TwType.Label, color = TwColors.Text)
                        Chip(tr("Ereignisse im Titel · {0}/{1}", count, tagged.size), important) { important = !important }
                        if (important && count == 0) Text(tr("Keine passenden Meldungen."), style = TwType.Caption)
                    }
                    val shown = tagged.filter { !important || it.second.isNotEmpty() }
                    if (shown.isNotEmpty()) {
                        val label = if (shown.take(6).any { it.first.excerpt != null }) tr("KI · Meldungen zusammenfassen")
                            else tr("KI · Schlagzeilen zusammenfassen")
                        AiAction(label, symbol) { AiAnalysis.news(symbol, shown.map { it.first }, Instant.now().epochSecond) }
                    }
                    shown.forEach { (news, tags) ->
                        val tone = Research.tone(news.title)
                        TwCard(onClick = { runCatching { uri.openUri(news.url) } }) {
                            Text(news.publisher + " · " + marketStamp(news.time), color = TwColors.Accent, style = TwType.Caption)
                            if (tags.isNotEmpty()) Text(tags.joinToString(" · "), style = TwType.Label, color = TwColors.Warn)
                            Text(news.title, Modifier.padding(vertical = 5.dp), style = TwType.BodyStrong)
                            Text(tone?.let { it.label + " · " + it.words.joinToString() } ?: tr("Ton nicht bestimmbar"),
                                color = TwColors.Muted, style = TwType.Caption)
                        }
                    }
                }
                Section.PROFILE -> {
                    val p = snapshot.profile
                    if (p == null || p.name == null && p.metrics.isEmpty() && p.description == null) Text(tr("Keine Unternehmensdaten verfügbar."))
                    if (p != null) {
                        Text(listOfNotNull(p.name, p.sector, p.industry, p.country).joinToString(" · "), style = TwType.BodyStrong)
                        p.metrics.forEach { (name, value) ->
                            val cap = name == tr("Marktkapitalisierung")
                            Stat(name, if (cap) Fmt.compact(value) + " " + (p.currency ?: tr("Währung unbekannt")) else Fmt.number(value))
                        }
                        p.description?.let { Text(it, style = TwType.Body, color = TwColors.Muted) }
                    }
                }
                Section.OPTIONS -> {
                    val chain = snapshot.chain
                    if (chain == null || chain.contracts.isEmpty()) Text(tr("Keine Optionskette verfügbar."))
                    else OptionAnalysis(chain, price, snapshot.at) { expiry = it }
                }
                Section.RISK -> snapshot.risk?.let { AssetRiskView(it) } ?: Text(tr("Zu wenige Tageskurse für eine Auswertung."))
                Section.ECONOMY -> {
                    val dates = snapshot.dates.filter { it.instant >= Instant.now() }.take(30)
                    if (dates.isEmpty()) Text(tr("Keine kommenden US-Termine veröffentlicht."))
                    dates.forEach { event ->
                        TwCard {
                            Text(marketStamp(event.instant.epochSecond), color = TwColors.Accent, style = TwType.Label)
                            Text(event.title, style = TwType.BodyStrong)
                        }
                    }
                }
            }
        }
        TextButton(onClick = { refresh++ }, enabled = !loading) { Text(tr("Neu laden")) }
    }
}
