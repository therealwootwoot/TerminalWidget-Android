package com.terminalwidget.app.data

import android.content.Context
import com.terminalwidget.core.AlertContext
import com.terminalwidget.core.TerminalInsights
import com.terminalwidget.core.tr
import com.terminalwidget.core.AlertHit
import com.terminalwidget.core.AlertKind
import com.terminalwidget.core.FxRates
import com.terminalwidget.core.Portfolio
import com.terminalwidget.core.Quote
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/**
 * Loads quotes and FX rates for everything the app shows and checks the alerts;
 * shared by the app and the background worker.
 */
object Repository {
    private val mutex = Mutex()
    private val parallel = Semaphore(6)
    const val RSI_PERIOD = 14
    const val SMA_PERIOD = 20

    data class Result(val loaded: Int, val failed: List<String>, val hits: List<AlertHit>)

    suspend fun refresh(context: Context): Result = mutex.withLock {
        val store = Store(context)
        // savings plans: due buys once a day, before the quotes so the new shares count
        runCatching { SavingsData.run(context, onlyUnchecked = true) }
        val positions = store.everyDepot().flatMap { it.positions }
        val alerts = store.alerts
        val alertTickers = alerts.filterNot { it.kind.portfolio }.map { it.ticker }
        val symbols = (store.allWatchlistSymbols() + positions.map { it.ticker } + alertTickers).distinct()
        // Extra widget tickers use the same bounded quote batch, never the events or ledger inputs.
        val widgets = com.terminalwidget.app.widget.WidgetOptions.requests(context)
        val ui = context.getSharedPreferences("tw_ui", 0)
        val favorites = ui.getString("favorites", null).orEmpty().split(',').filter { it.isNotBlank() }
        val requested = (symbols + favorites + widgets.map { it.first }).distinct()
        val full = symbols.toSet() + widgets.filter { it.second }.map { it.first }
        val old = store.quotes
        val failed = ArrayList<String>()

        // Preserve full OHLCV for watchlists, positions and alert checks. Widget-only rows use spark batches.
        val stories = ui.getBoolean("week_story", true)
        val ranges = java.util.concurrent.ConcurrentHashMap<String, List<com.terminalwidget.core.DayRange>>()
        val fresh = MarketGateway.load(context, requested, full, force = true) { series ->
            if (stories) runCatching { ranges[series.symbol] = com.terminalwidget.core.storyRanges(series) }
        }
        val quotes = HashMap(old)
        for (symbol in requested) {
            val q = fresh[symbol]
            if (q != null) quotes[symbol] = q else failed.add(symbol)
        }
        quotes.keys.retainAll(requested.toSet())
        val live = fresh.filterValues { !it.reference }.keys

        val priorFx = store.fx
        var fx = priorFx
        val needed = Portfolio.neededCurrencies(positions, quotes, store.baseCurrency) +
            quotes.values.map { it.currency }.filter { it != "EUR" } +
            store.targets.filterKeys { it in quotes }.values.map { it.currency.uppercase() }.filter { it != "EUR" && it.length == 3 } +
            alerts.map { it.currency.uppercase() }.filter { it != "EUR" && it.length == 3 }
        val pairs = needed.distinct().associateBy { FxRates.yahooSymbol(it) }
        val rates = fresh + MarketGateway.load(context, pairs.keys - fresh.keys)
        pairs.forEach { (symbol, currency) ->
            rates[symbol]?.takeUnless { it.reference }?.let { fx = fx.withRate(currency, it.price) }
        }
        if (quotes != old) store.quotes = quotes
        if (priorFx.asMap() != fx.asMap()) store.fx = fx
        if (fresh.isNotEmpty()) store.lastUpdate = System.currentTimeMillis()

        // earnings and dividend dates, about once a day (needs the Yahoo crumb)
        runCatching { EventsData.refresh(store, symbols) }

        // Golden / Death Cross: daily closes, once a day per symbol
        val today = java.time.LocalDate.now().toString()
        val crossOld = store.crossCache
        val crossSyms = alerts.filter { it.kind == AlertKind.CROSS || AlertKind.of(it.condition2 ?: "") == AlertKind.CROSS }.map { it.ticker }.distinct()
        val crossNew = HashMap<String, String>()
        coroutineScope {
            crossSyms.map { s ->
                async {
                    crossOld[s]?.takeIf { it.startsWith("$today|") }?.let { return@async s to it }
                    val c = parallel.withPermit {
                        runCatching { YahooClient.get(com.terminalwidget.core.Yahoo.chartUrl(s, "2y", "1d")) }.getOrNull()
                            ?.let { com.terminalwidget.core.Yahoo.parseChart(it) }
                            ?.let { cs -> com.terminalwidget.core.Indicators.smaCross(cs.bars.map { it.close }) }
                    }
                    s to (c?.let { "$today|${it.spread}|${it.goldenDays ?: ""}|${it.deathDays ?: ""}" } ?: crossOld[s])
                }
            }.awaitAll()
        }.forEach { (s, v) -> if (v != null) crossNew[s] = v }
        if (crossNew != crossOld) store.crossCache = crossNew
        val cross = crossMap(crossNew.filterValues { it.startsWith("$today|") })

        // alerts: never fire on a cached quote from an earlier round
        val now = System.currentTimeMillis()
        val current = store.positions // depot alerts follow the main depot, whatever the app shows
        val others = store.depots.flatMap { store.of(it.id).positions }
        val targets = store.targets
        val summary = Portfolio.summarize(current, quotes, fx, store.baseCurrency)
            .takeIf { it.incomplete == 0 && current.isNotEmpty() && current.all { p -> p.ticker in live } }
        // Read rules again after network I/O. Serialize the short read/check/write with UI edits.
        val hits = store.checkAlerts(now) { a ->
            alertContext(a, quotes, live, fx, current, summary, cross, targets, others)
        }
        hits.forEach { Notifier.alert(context, it) }
        if (summary != null && ui.getBoolean("risk_notify", false) && ui.getString("risk_day", null) != today) {
            val risk = TerminalInsights.exposure(summary, now / 1000)
            if (risk?.warning == true) {
                val reasons = listOfNotNull(
                    tr("Einzelgewicht ab 25 %").takeIf { risk.concentrated },
                    tr("Tagesverlust ab 3 %").takeIf { risk.falling },
                )
                Notifier.post(context, com.terminalwidget.core.NoteKind.ALERTS, 9310, tr("Risikowarnung · Hauptdepot")) {
                    setContentText(reasons.joinToString(" · "))
                    setSilent(com.terminalwidget.core.QuietHours.isQuiet(store.quietHours, now))
                    setContentIntent(Notifier.open(context, "depot:"))
                    addAction(Notifier.openButton(context, tr("Depot"), "depot:", 9310))
                    addAction(Notifier.openButton(context, tr("Risiko"), "mainRisk", 9310))
                }
                ui.edit().putString("risk_day", today).apply()
            }
        }
        if (stories && ranges.isNotEmpty()) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            // An optional cache failure must never affect refresh, alerts or sync.
            runCatching { WeekPrices.update(context, symbols.toSet(), ranges) }
        }
        Result(fresh.size, failed, hits)
    }

    fun alertContext(
        a: com.terminalwidget.core.Alert,
        quotes: Map<String, Quote>,
        live: Set<String>,
        fx: FxRates,
        positions: List<com.terminalwidget.core.Position>,
        summary: com.terminalwidget.core.PortfolioSummary?,
        cross: Map<String, com.terminalwidget.core.Indicators.Cross> = emptyMap(),
        targets: Map<String, com.terminalwidget.core.OwnTarget> = emptyMap(),
        /** positions of the further depots: the average price of a stock only held there */
        others: List<com.terminalwidget.core.Position> = emptyList(),
    ): AlertContext? {
        val cur = a.currency.uppercase()
        if (a.kind.portfolio) {
            val s = summary ?: return null
            return AlertContext(pfValue = fx.convert(s.marketValue, s.base, cur), pfDayPct = s.dayPct.takeIf { s.positions.all { v -> v.dayPnl != null } })
        }
        if (a.ticker !in live) return null
        val q = quotes[a.ticker] ?: return null
        val pos = positions.firstOrNull { it.ticker == a.ticker }
        return AlertContext(
            price = if (cur.length == 3) fx.convert(q.price, q.currency, cur) else q.price,
            quotePrice = q.price,
            changePct = q.changePct,
            high52 = q.high52,
            low52 = q.low52,
            rsi = q.rsi,
            sma = q.sma,
            avgCost = (pos ?: others.firstOrNull { it.ticker == a.ticker })?.let { fx.convert(it.avgPrice, it.currency, cur) },
            rsiPeriod = RSI_PERIOD,
            smaPeriod = SMA_PERIOD,
            gapPct = q.gapPct,
            crossSpread = cross[a.ticker]?.spread,
            crossGoldenDays = cross[a.ticker]?.goldenDays,
            crossDeathDays = cross[a.ticker]?.deathDays,
            relVol = q.relVol,
            targetPct = targets[a.ticker]?.let { com.terminalwidget.core.TickerMeta.targetDistPct(it, q, fx) },
            weightPct = summary?.let { s -> pos?.let { p -> s.positions.firstOrNull { it.position.ticker == p.ticker }?.marketValue?.takeIf { s.marketValue > 0 }?.let { it / s.marketValue * 100 } } },
            nowMs = System.currentTimeMillis(),
        )
    }

    /** "date|spread|golden|death" lines from [Store.crossCache] -> cross info. */
    fun crossMap(m: Map<String, String>): Map<String, com.terminalwidget.core.Indicators.Cross> = m.mapNotNull { (k, v) ->
        val p = v.split('|')
        val sp = p.getOrNull(1)?.toDoubleOrNull() ?: return@mapNotNull null
        k to com.terminalwidget.core.Indicators.Cross(sp, p.getOrNull(2)?.toIntOrNull(), p.getOrNull(3)?.toIntOrNull(), sp > 0)
    }.toMap()
}
