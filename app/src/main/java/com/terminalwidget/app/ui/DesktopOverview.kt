package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.AppState
import com.terminalwidget.app.data.CloudManager
import com.terminalwidget.app.data.MarketGateway
import com.terminalwidget.core.*
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException

/** Every desktop depot and both simulators as in the last cloud snapshot. This view is read-only, also offline. */
@Composable
internal fun DesktopOverview(state: AppState) {
    val context = LocalContext.current
    val connected = CloudManager.status.collectAsState().value.connected
    var request by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var data by remember { mutableStateOf(CloudManager.Desktop()) }
    var extra by remember { mutableStateOf(emptyMap<String, Quote>()) }
    LaunchedEffect(request, connected) {
        busy = request > 0
        try {
            data = CloudManager.desktop(context, online = request > 0)
            val missing = data.view?.symbols.orEmpty().filter { it !in state.quotes }.take(60)
            if (request > 0 && missing.isNotEmpty()) extra = MarketGateway.load(context, missing)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // prices are optional here: missing ones are marked in the list
        } finally { busy = false }
    }
    if (!connected) return
    Group(TwIcons.Depot, tr("Desktop im Überblick"), tr("Alle Depots und beide Simulatoren aus dem letzten Cloud-Stand, nur zum Ansehen. Bearbeiten kannst du die Depots im Tab Depot. Das Handy sendet keine Aufträge.")) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (data.error.isNotEmpty()) Text(data.error, style = TwType.Label, color = TwColors.Warn)
        data.view?.let { DesktopContent(it, data.at, state.base, state.fx, state.quotes + extra) }
        SecondaryButton(if (data.view == null) tr("Vom Desktop laden") else tr("Aktualisieren"), { if (!busy) request++ }, Modifier.fillMaxWidth())
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
internal fun DesktopContent(view: DesktopView, at: Long, base: String, fx: FxRates, quotes: Map<String, Quote>) {
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tr("Revision {0} · geladen {1}", view.revision.number, marketStamp(Instant.ofEpochMilli(at).epochSecond)), style = TwType.Caption, color = TwColors.Muted)
        view.depots.forEach { d ->
            Hairline()
            Text(d.name, style = TwType.BodyStrong)
            val positions = d.positions
            if (positions == null) Text(tr("Depot nicht lesbar"), style = TwType.Label, color = TwColors.Warn)
            else {
                val sum = Portfolio.summarize(positions, quotes, fx, base)
                Text(tr("{0} Positionen · {1} Buchungen", positions.size, d.bookings), style = TwType.Caption, color = TwColors.Muted)
                if (positions.isNotEmpty()) Text(pMoney(sum.marketValue, base), style = TwType.Num)
                if (sum.incomplete > 0) Text(tr("{0} ohne Kurs, Summe unvollständig", sum.incomplete), style = TwType.Caption, color = TwColors.Warn)
            }
        }
        view.simulators.forEach { s ->
            Hairline()
            Text("${s.label} · ${s.status}", style = TwType.BodyStrong)
            val variants = s.variants
            if (variants == null) Text(tr("Simulator-Konto nicht lesbar"), style = TwType.Label, color = TwColors.Warn)
            else if (variants.isEmpty()) Text(tr("Noch kein Konto"), style = TwType.Caption, color = TwColors.Muted)
            else variants.forEach { VariantCard(it, quotes) }
        }
    }
}

@Composable
private fun VariantCard(v: DesktopVariant, quotes: Map<String, Quote>) {
    val b = PaperEngine.balance(v.book, quotes.mapValues { it.value.price })
    val pct = if (v.book.start > 0) b.netPnl / v.book.start * 100 else null
    val color = if (b.netPnl >= 0) TwColors.Up else TwColors.Down
    TwCard {
        Text(v.name + if (v.enabled) "" else tr(" · aus"), style = TwType.BodyStrong)
        Spacer(Modifier.height(10.dp))
        StatGrid(listOf(
            Triple(tr("Spielgeld-Konto"), Fmt.number(b.equity), TwColors.Text),
            Triple(tr("Ergebnis"), signedNum(b.netPnl) + (pct?.let { " (" + signedPct(it, 1) + ")" } ?: ""), color),
            Triple(tr("Offen"), signedNum(b.unrealized), TwColors.Text),
            Triple(tr("Abgeschlossen"), signedNum(b.realized), TwColors.Text),
            Triple(tr("Positionen / Aufträge"), "${v.book.positions.size} / ${v.pending}", TwColors.Text),
            Triple(tr("Gebühren"), Fmt.number(v.book.fees), TwColors.Text),
        ))
        if (b.missing.isNotEmpty()) Text(tr("Ohne Kurs, zum Einstand gerechnet: {0}", b.missing.joinToString()), Modifier.padding(top = 8.dp), style = TwType.Caption, color = TwColors.Warn)
        if (v.lastFills.isNotEmpty()) Text(tr("Zuletzt: ") + v.lastFills.take(3).joinToString("\n") {
            val side = when (it.side) { "BUY" -> tr("Kauf"); "SELL" -> tr("Verkauf"); "SHORT" -> tr("Leerverkauf"); "COVER" -> tr("Eindeckung"); else -> it.side }
            tr("{0} {1} {2} × {3} zu {4}", it.time.take(16), side, Fmt.number(it.qty), it.symbol, Fmt.price(it.price))
        }, Modifier.padding(top = 8.dp), style = TwType.Caption, color = TwColors.Muted)
    }
}
