package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.setValue

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terminalwidget.core.Fmt
import com.terminalwidget.core.Quote

/** What the market tab shows: symbol and a German short name, grouped. */
object Markets {
    data class Item(val symbol: String, val name: String)
    data class Group(val title: String, val items: List<Item>, val style: Style)
    enum class Style { CARDS, TILES, ROWS }

    val groups = listOf(
        Group(tr("Indizes"), listOf(
            Item("^GDAXI", "DAX"), Item("^ATX", "ATX"), Item("^STOXX50E", "Euro Stoxx 50"), Item("^SSMI", "SMI"),
            Item("^GSPC", "S&P 500"), Item("^NDX", "Nasdaq 100"), Item("^DJI", "Dow Jones"), Item("^N225", "Nikkei 225"),
        ), Style.CARDS),
        Group(tr("Sektoren USA"), listOf(
            Item("XLK", tr("Technologie")), Item("XLC", tr("Kommunikation")), Item("XLY", tr("Zykl. Konsum")), Item("XLF", tr("Finanzen")),
            Item("XLV", tr("Gesundheit")), Item("XLI", tr("Industrie")), Item("XLE", tr("Energie")), Item("XLP", tr("Basiskonsum")),
            Item("XLU", tr("Versorger")), Item("XLB", tr("Rohstoffe")), Item("XLRE", tr("Immobilien")), Item("SMH", tr("Halbleiter")),
        ), Style.TILES),
        Group(tr("Währungen"), listOf(
            Item("EURUSD=X", "EUR/USD"), Item("EURCHF=X", "EUR/CHF"), Item("EURGBP=X", "EUR/GBP"), Item("USDJPY=X", "USD/JPY"),
        ), Style.ROWS),
        Group(tr("Rohstoffe"), listOf(
            Item("GC=F", "Gold"), Item("SI=F", tr("Silber")), Item("BZ=F", tr("Öl Brent")), Item("NG=F", tr("Erdgas")), Item("HG=F", tr("Kupfer")),
        ), Style.ROWS),
        Group(tr("Krypto"), listOf(Item("BTC-USD", "Bitcoin"), Item("ETH-USD", "Ethereum"), Item("SOL-USD", "Solana")), Style.ROWS),
        Group(tr("Anleihen & Volatilität"), listOf(Item("^TNX", tr("US 10J Rendite")), Item("^VIX", "VIX")), Style.ROWS),
    )
    val sectors = groups[1].items.map { it.symbol }.filterNot { it == "SMH" }
    val overview = listOf("^GDAXI", "^GSPC", "^NDX", "EURUSD=X")
    val symbols = groups.flatMap { g -> g.items.map { it.symbol } }
    val names = groups.flatMap { it.items }.associate { it.symbol to it.name }
}

@Composable
fun MarketScreen(quotes: Map<String, Quote>, loading: Boolean, updated: Long, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
        item {
            if (loading && quotes.isEmpty()) Skeleton(Modifier.fillMaxWidth().height(80.dp))
            else TwCard { RegimeSummary(quotes, explain = true) }
            if (com.terminalwidget.app.data.RateLimits.blocked("query1.finance.yahoo.com")) {
                Text(tr("Yahoo begrenzt Abrufe · vorhandene Kurse bleiben sichtbar."), color = TwColors.Warn, style = TwType.Caption)
            }
            if (!loading) {
                val stamp = if (updated > 0) tr("Stand ") + java.text.SimpleDateFormat(com.terminalwidget.core.I18n.pattern("HH:mm"), com.terminalwidget.core.I18n.locale).format(java.util.Date(updated))
                    else tr("Kurse fehlen oder sind veraltet. Zum Aktualisieren nach unten ziehen.")
                Text(stamp, style = TwType.Caption, color = if (updated > 0) TwColors.Muted else TwColors.Warn)
            }
        }
        item(key = "leaders") {
            val ranked = androidx.compose.runtime.remember(quotes, updated) {
                com.terminalwidget.core.TerminalInsights.movers(Markets.symbols.mapNotNull(quotes::get), System.currentTimeMillis() / 1000, 0)
            }
            SectionHeader(tr("Gewinner und Verlierer"))
            TwCard {
                Text(tr("Aus der Marktübersicht · Tagesänderung · max. 24 h"), style = TwType.Caption, color = TwColors.Muted)
                for (sign in listOf(1, -1)) {
                    val rows = ranked.filter { sign * it.changePct!! > 0 }.take(3)
                    Text(if (sign > 0) tr("Gewinner") else tr("Verlierer"), Modifier.padding(top = 8.dp), style = TwType.Label)
                    if (rows.isEmpty()) Text(tr("Keine passenden Kurse"), style = TwType.Caption, color = TwColors.Muted)
                    rows.forEach { QuoteRow(it.symbol, it, onOpen) }
                }
            }
        }
        item(key = "heatmap") {
            SectionHeader(tr("Heatmap · Indizes nach Tagesänderung"))
            Text(tr("Yahoo Finance · Marktzeit in lokaler Zeitzone"), style = TwType.Caption, color = TwColors.Muted)
            val ranked = Markets.groups.first().items.sortedByDescending { quotes[it.symbol]?.changePct }
            ranked.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    pair.forEach { item -> SectorTile(item, quotes[item.symbol], Modifier.weight(1f)) { onOpen(item.symbol) } }
                }
            }
        }
        item(key = "exchanges") { ExchangesCard() }
        Markets.groups.forEach { g ->
            item(key = "h" + g.title) { SectionHeader(g.title) }
            when (g.style) {
                Markets.Style.CARDS -> items(g.items.chunked(2), key = { "c" + it.first().symbol }) { row ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { IndexCard(it, quotes[it.symbol], Modifier.weight(1f)) { onOpen(it.symbol) } }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                Markets.Style.TILES -> items(g.items.chunked(3), key = { "t" + it.first().symbol }) { row ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { SectorTile(it, quotes[it.symbol], Modifier.weight(1f)) { onOpen(it.symbol) } }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Markets.Style.ROWS -> item(key = "r" + g.title) {
                    TwCard(padding = 0.dp) {
                        g.items.forEachIndexed { i, it ->
                            if (i > 0) Hairline(start = 16.dp)
                            MarketRow(it, quotes[it.symbol]) { onOpen(it.symbol) }
                        }
                    }
                }
            }
        }
        item {
            Text(
                if (loading) tr("Lade Marktdaten …") else tr("Quellen und Zeit je Kurs · Sektoren über ETFs. SMH ist in der Marktbreite nicht enthalten."),
                style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun IndexCard(it: Markets.Item, q: Quote?, modifier: Modifier, onClick: () -> Unit) {
    val pct = q?.changePct
    TwCard(modifier, onClick = onClick) {
        Text(it.name, style = TwType.Label, color = TwColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        if (q == null) Text("–", color = TwColors.Muted)
        else LiveText(Fmt.price(q.price), q.price, TwType.Num.copy(fontSize = 18.sp))
        Spacer(Modifier.height(6.dp))
        val spark = q?.spark.orEmpty()
        if (spark.size > 1) Sparkline(spark, TwColors.forChange(pct ?: 0.0).let { c -> if (c == TwColors.Muted) TwColors.Accent else c }, Modifier.fillMaxWidth().height(32.dp))
        else Spacer(Modifier.height(32.dp))
        Spacer(Modifier.height(6.dp))
        ChangePill(pct, style = TwType.Caption)
        QuoteStamp(q)
    }
}

@Composable
private fun SectorTile(it: Markets.Item, q: Quote?, modifier: Modifier, onClick: () -> Unit) {
    val pct = q?.changePct
    val base = when { pct == null || pct == 0.0 -> TwColors.Muted; pct > 0 -> TwColors.Up; else -> TwColors.Down }
    val strength = ((kotlin.math.abs(pct ?: 0.0) / 2.0).coerceIn(0.0, 1.0) * 0.55 + 0.12).toFloat()
    Column(
        modifier.height(86.dp).clip(RoundedCornerShape(14.dp)).background(base.copy(alpha = strength)).pressable(onClick).padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(it.name, style = TwType.Label, color = TwColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(q?.let { marketStamp(it.time) } ?: tr("Keine Daten"), style = TwType.Caption, color = TwColors.Muted, maxLines = 1)
        Text(pct?.let { signedPct(it) } ?: "–", style = TwType.Num.copy(fontSize = 15.sp), color = TwColors.Text, maxLines = 1)
    }
}

@Composable
private fun MarketRow(it: Markets.Item, q: Quote?, onClick: () -> Unit) {
    val pct = q?.changePct
    Row(Modifier.fillMaxWidth().pressable(onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(it.name, style = TwType.BodyStrong, color = TwColors.Text, maxLines = 1)
            QuoteStamp(q)
        }
        val spark = q?.spark.orEmpty()
        if (spark.size > 1) Sparkline(spark, TwColors.forChange(pct ?: 0.0).let { c -> if (c == TwColors.Muted) TwColors.Accent else c }, Modifier.width(64.dp).height(26.dp), fill = false)
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(96.dp)) {
            if (q == null) Text("–", color = TwColors.Muted)
            else LiveText(Fmt.price(q.price), q.price, TwType.Num.copy(fontSize = 14.sp))
            Spacer(Modifier.height(3.dp))
            ChangePill(pct, style = TwType.Caption)
        }
    }
}

/** Opening status of the big exchanges in Vienna time, with holidays (static calendar). */
@Composable
private fun ExchangesCard() {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var now by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(java.time.ZonedDateTime.now()) }
    androidx.compose.runtime.LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                now = java.time.ZonedDateTime.now()
                kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L)
            }
        }
    }
    val rows = androidx.compose.runtime.remember(now.toLocalDate(), now.hour, now.minute) { com.terminalwidget.core.Exchanges.statusAll(now) }
    SectionHeader(tr("Börsen · Wiener Zeit"))
    TwCard(padding = 0.dp) {
        rows.forEachIndexed { i, st ->
            if (i > 0) Hairline(start = 16.dp)
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (st.open) TwColors.Up else TwColors.Faint))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(st.exchange.name, style = TwType.Label, color = TwColors.Text)
                    Text(st.note, style = TwType.Caption, color = if (st.open) TwColors.Up else TwColors.Muted)
                }
                Text(st.hours, style = TwType.Caption, color = TwColors.Muted)
            }
        }
    }
    Text(tr("Reguläre Handelszeiten ohne Vor- und Nachbörse. Halbtage und Sonderschließungen sind nicht berücksichtigt."),
        style = TwType.Caption, color = TwColors.Faint, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
}
