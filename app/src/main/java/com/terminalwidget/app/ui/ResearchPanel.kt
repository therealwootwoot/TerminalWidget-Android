package com.terminalwidget.app.ui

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
import kotlin.math.abs

private val stampFormat = DateTimeFormatter.ofPattern("dd.MM.yy HH:mm")
internal fun marketStamp(seconds: Long): String =
    if (seconds <= 0) "Zeit unbekannt" else Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()).format(stampFormat)

@Composable
internal fun SourceSettings() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences(MarketGateway.PREFS, 0) }
    Spacer(Modifier.height(12.dp))
    Group(TwIcons.Globe, "Marktdaten", "Yahoo Finance liefert die Primärdaten. Weitere Dienste erhalten nur die jeweils fehlenden Symbole. Referenzkurse lösen keine Alarme aus.") {
        for ((key, label) in listOf(
            MarketGateway.MIRROR to "Yahoo · zweiter Server",
            MarketGateway.FX to "Frankfurter · tägliche Devisenreferenz",
            MarketGateway.CRYPTO to "Coinbase · BTC, ETH und SOL",
        )) {
            var on by remember(key) { mutableStateOf(prefs.getBoolean(key, key == MarketGateway.MIRROR)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = TwType.Label)
                Switch(on, { on = it; prefs.edit().putBoolean(key, it).apply() },
                    Modifier.semantics { contentDescription = label })
            }
        }
        Text("Gilt ab dem nächsten Abruf. Bereits gespeicherte Kurse behalten ihre Quellenangabe.", style = TwType.Caption, color = TwColors.Muted)
    }
}

@Composable
internal fun QuoteStamp(q: Quote?, modifier: Modifier = Modifier) {
    val state = q?.age(Instant.now().epochSecond)
    val age = when (state) {
        QuoteAge.RECENT -> "≤ 15 Min."
        QuoteAge.DELAYED -> "verzögert"
        QuoteAge.OLD -> "älter als 24 h"
        QuoteAge.REFERENCE -> "Referenz"
        else -> "Zeit unbekannt"
    }
    val text = if (q == null) "Kurs nicht verfügbar" else {
        val time = if (q.source == "Frankfurter") Instant.ofEpochSecond(q.time).atZone(ZoneOffset.UTC).toLocalDate().toString()
            else marketStamp(q.time)
        listOfNotNull(q.source, time.takeIf { q.time > 0 }, age).joinToString(" · ")
    }
    Text(text, modifier, style = TwType.Caption, color = if (state == QuoteAge.OLD || q == null) TwColors.Warn else TwColors.Muted)
}

@Composable
internal fun ResearchChips(symbol: String, price: Double?) {
    var section by rememberSaveable(symbol) { mutableStateOf<Section?>(null) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(Section.PROFILE, Section.NEWS, Section.OPTIONS).forEach { kind ->
            Chip(kind.label, false) { section = kind }
        }
    }
    section?.let { kind ->
        TwSheet(onDismissRequest = { section = null }, title = { Text("$symbol · ${kind.label}") },
            text = { ResearchContent(symbol, kind, price) },
            confirmButton = { TextButton(onClick = { section = null }) { Text("Schließen") } })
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
    LaunchedEffect(symbol, section, refresh) {
        loading = true
        error = null
        try {
            data = ResearchData.load(symbol, section, refresh > 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = when {
                e is YahooClient.HttpException && e.code == 429 -> "Abruf pausiert · später erneut versuchen."
                section != Section.ECONOMY && RateLimits.blocked("query1.finance.yahoo.com") -> "Yahoo begrenzt Anfragen. Bitte warten."
                else -> "Quelle nicht erreichbar oder Daten nicht freigegeben."
            }
        } finally { loading = false }
    }
    val source = if (section == Section.ECONOMY) "US Bureau of Labor Statistics · Ortszeit des Geräts" else "Yahoo Finance"
    val uri = LocalUriHandler.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(source + (data?.at?.let { " · Abruf " + marketStamp(it.epochSecond) } ?: ""), style = TwType.Caption, color = TwColors.Muted)
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, color = TwColors.Warn, style = TwType.Label) }
        val snapshot = data
        if (snapshot != null) {
            when (section) {
                Section.NEWS -> {
                    Text("Ton der Überschrift · lokale Wortanalyse, geschätzt. Keine Prognose.", style = TwType.Caption, color = TwColors.Muted)
                    if (snapshot.news.isEmpty()) Text("Keine zugeordneten Meldungen verfügbar.")
                    snapshot.news.forEach { news ->
                        val tone = Research.tone(news.title)
                        TwCard(onClick = { runCatching { uri.openUri(news.url) } }) {
                            Text(news.publisher + " · " + marketStamp(news.time), color = TwColors.Accent, style = TwType.Caption)
                            Text(news.title, Modifier.padding(vertical = 5.dp), style = TwType.BodyStrong)
                            Text(tone?.let { it.label + " · " + it.words.joinToString() } ?: "Ton nicht bestimmbar",
                                color = TwColors.Muted, style = TwType.Caption)
                        }
                    }
                }
                Section.PROFILE -> {
                    val p = snapshot.profile
                    if (p == null || p.name == null && p.metrics.isEmpty() && p.description == null) Text("Keine Unternehmensdaten verfügbar.")
                    if (p != null) {
                        Text(listOfNotNull(p.name, p.sector, p.industry, p.country).joinToString(" · "), style = TwType.BodyStrong)
                        p.metrics.forEach { (name, value) ->
                            val cap = name == "Marktkapitalisierung"
                            Stat(name, if (cap) Fmt.compact(value) + " " + (p.currency ?: "Währung unbekannt") else Fmt.number(value))
                        }
                        p.description?.let { Text(it, style = TwType.Body, color = TwColors.Muted) }
                    }
                }
                Section.OPTIONS -> {
                    if (snapshot.options.isEmpty()) Text("Keine Optionskette verfügbar.")
                    else {
                        Text("Gelieferter Verfall · bis zu 12 Strikes je Seite. Letzter Handel, Geld und Brief können verzögert sein.",
                            style = TwType.Caption, color = TwColors.Muted)
                        var side by remember { mutableIntStateOf(0) }
                        val names = listOf("Call", "Put")
                        Segmented(names, side, { side = it })
                        val rows = snapshot.options.filter { it.side == names[side] }
                            .sortedBy { abs(it.strike - (price ?: 0.0)) }.take(12).sortedBy { it.strike }
                        if (rows.isEmpty()) Text("Keine Kontrakte für diese Seite.")
                        rows.forEach { option ->
                            val date = Instant.ofEpochSecond(option.expiry).atZone(ZoneOffset.UTC).toLocalDate()
                            TwCard {
                                Text("${option.side} · ${Fmt.price(option.strike)} · $date", style = TwType.BodyStrong)
                                Text(option.symbol, color = TwColors.Muted, style = TwType.Caption)
                                Text("Letzter / Geld / Brief", style = TwType.Caption)
                                Text(listOf(option.last, option.bid, option.ask).joinToString(" / ") { it?.let(Fmt::price) ?: "–" }, style = TwType.Num)
                                Text(option.time?.let(::marketStamp) ?: "Handelszeit unbekannt", style = TwType.Caption)
                            }
                        }
                    }
                }
                Section.ECONOMY -> {
                    val dates = snapshot.dates.filter { it.instant >= Instant.now() }.take(30)
                    if (dates.isEmpty()) Text("Keine kommenden US-Termine veröffentlicht.")
                    dates.forEach { event ->
                        TwCard {
                            Text(marketStamp(event.instant.epochSecond), color = TwColors.Accent, style = TwType.Label)
                            Text(event.title, style = TwType.BodyStrong)
                        }
                    }
                }
            }
        }
        TextButton(onClick = { refresh++ }, enabled = !loading) { Text("Neu laden") }
    }
}
