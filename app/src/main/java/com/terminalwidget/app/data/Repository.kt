package com.terminalwidget.app.data

import android.content.Context
import com.terminalwidget.core.AlertContext
import com.terminalwidget.core.AlertHit
import com.terminalwidget.core.AlertKind
import com.terminalwidget.core.Alerts
import com.terminalwidget.core.FxRates
import com.terminalwidget.core.Portfolio
import com.terminalwidget.core.Quote
import com.terminalwidget.core.StateCodec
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
    /** quotes per ticker are kept for the widget and the next start */

    data class Result(val loaded: Int, val failed: List<String>, val hits: List<AlertHit>)

    suspend fun refresh(context: Context): Result = mutex.withLock {
        val store = Store(context)
        // savings plans: due buys once a day, before the quotes so the new shares count
        if (store.plansChecked != java.time.LocalDate.now().toString() && store.savingsPlans.any { it.active }) {
            runCatching { SavingsData.run(context) }
        }
        val positions = store.positions
        val alerts = store.alerts
        val alertTickers = alerts.filterNot { it.kind.portfolio }.map { it.ticker }
        val symbols = (store.allWatchlistSymbols() + positions.map { it.ticker } + alertTickers).distinct()
        val old = store.quotes
        val failed = ArrayList<String>()

        val fresh: List<Pair<String, Quote?>> = coroutineScope {
            symbols.map { s ->
                async { parallel.withPermit { s to runCatching { YahooClient.quote(s) }.getOrNull() } }
            }.awaitAll()
        }
        val quotes = HashMap(old)
        fresh.forEach { (s, q) -> if (q != null) quotes[s] = q.copy(symbol = s) else failed.add(s) }
        quotes.keys.retainAll(symbols.toSet())
        val live = fresh.filter { it.second != null }.map { it.first }.toSet()

        var fx = store.fx
        val needed = Portfolio.neededCurrencies(positions, quotes, store.baseCurrency) +
            quotes.values.map { it.currency }.filter { it != "EUR" } +
            alerts.map { it.currency.uppercase() }.filter { it != "EUR" && it.length == 3 }
        coroutineScope {
            needed.map { c -> async { parallel.withPermit { c to runCatching { YahooClient.fxPerEur(c) }.getOrNull() } } }
                .awaitAll()
        }.forEach { (c, r) -> if (r != null && r > 0) fx = fx.withRate(c, r) }

        store.quotes = quotes
        store.fx = fx
        if (live.isNotEmpty()) store.lastUpdate = System.currentTimeMillis()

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
        val cross = crossMap(crossNew)

        // alerts: never fire on a cached quote from an earlier round
        val now = System.currentTimeMillis()
        val summary = Portfolio.summarize(positions, quotes, fx, store.baseCurrency)
        val pfLive = positions.isNotEmpty() && positions.all { it.ticker in live } && summary.incomplete == 0
        val (updated, hits) = Alerts.check(alerts, now) { a ->
            alertContext(a, quotes, live, fx, positions, if (pfLive) summary else null, cross, store.targets)
        }
        if (updated != alerts) store.alerts = updated
        if (hits.isNotEmpty()) {
            store.alertLog = store.alertLog + hits.map { StateCodec.LogEntry(now, it.alert.ticker, it.text) }
            hits.forEach { Notifier.alert(context, it) }
        }
        Result(live.size, failed, hits)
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
    ): AlertContext? {
        val cur = a.currency.uppercase()
        if (a.kind.portfolio) {
            val s = summary ?: return null
            return AlertContext(pfValue = fx.convert(s.marketValue, s.base, cur), pfDayPct = s.dayPct)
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
            avgCost = pos?.let { fx.convert(it.avgPrice, it.currency, cur) },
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
