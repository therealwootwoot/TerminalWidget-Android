package com.terminalwidget.app.data

import android.content.Context
import com.terminalwidget.core.AlertContext
import com.terminalwidget.core.AlertHit
import com.terminalwidget.core.AlertKind
import com.terminalwidget.core.Alerts
import com.terminalwidget.core.FxRates
import com.terminalwidget.core.Indicators
import com.terminalwidget.core.Portfolio
import com.terminalwidget.core.Quote
import com.terminalwidget.core.StateCodec
import com.terminalwidget.core.Yahoo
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

    /** Hourly RSI / SMA per ticker (only fetched for tickers with such alerts). */
    data class Hourly(val rsi: Double?, val sma: Double?)

    suspend fun refresh(context: Context): Result = mutex.withLock {
        val store = Store(context)
        val positions = store.positions
        val alerts = store.alerts
        val alertTickers = alerts.filterNot { it.kind.portfolio }.map { it.ticker }
        val symbols = (store.watchlist + positions.map { it.ticker } + alertTickers).distinct()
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

        val needHourly = alerts.filter { a ->
            listOfNotNull(a.condition, a.condition2).any { AlertKind.of(it) == AlertKind.RSI || AlertKind.of(it) == AlertKind.SMA }
        }.map { it.ticker }.distinct()
        val hourly: Map<String, Hourly> = coroutineScope {
            needHourly.map { s -> async { parallel.withPermit { s to runCatching { hourly(s) }.getOrNull() } } }.awaitAll()
        }.mapNotNull { (s, h) -> h?.let { s to it } }.toMap()

        store.quotes = quotes
        store.fx = fx
        if (live.isNotEmpty()) store.lastUpdate = System.currentTimeMillis()

        // alerts: never fire on a cached quote from an earlier round
        val now = System.currentTimeMillis()
        val summary = Portfolio.summarize(positions, quotes, fx, store.baseCurrency)
        val pfLive = positions.isNotEmpty() && positions.all { it.ticker in live } && summary.incomplete == 0
        val (updated, hits) = Alerts.check(alerts, now) { a ->
            alertContext(a, quotes, live, fx, hourly, positions, if (pfLive) summary else null)
        }
        if (updated != alerts) store.alerts = updated
        if (hits.isNotEmpty()) {
            store.alertLog = store.alertLog + hits.map { StateCodec.LogEntry(now, it.alert.ticker, it.text) }
            hits.forEach { Notifier.alert(context, it) }
        }
        Result(live.size, failed, hits)
    }

    private suspend fun hourly(symbol: String): Hourly? {
        val s = Yahoo.parseChart(YahooClient.get(Yahoo.chartUrl(symbol, "1mo", "1h"))) ?: return null
        val closes = s.bars.map { it.close }
        return Hourly(
            Indicators.lastValid(Indicators.rsi(closes, RSI_PERIOD)),
            Indicators.lastValid(Indicators.sma(closes, SMA_PERIOD)),
        )
    }

    fun alertContext(
        a: com.terminalwidget.core.Alert,
        quotes: Map<String, Quote>,
        live: Set<String>,
        fx: FxRates,
        hourly: Map<String, Hourly>,
        positions: List<com.terminalwidget.core.Position>,
        summary: com.terminalwidget.core.PortfolioSummary?,
    ): AlertContext? {
        val cur = a.currency.uppercase()
        if (a.kind.portfolio) {
            val s = summary ?: return null
            return AlertContext(pfValue = fx.convert(s.marketValue, s.base, cur), pfDayPct = s.dayPct)
        }
        if (a.ticker !in live) return null
        val q = quotes[a.ticker] ?: return null
        val h = hourly[a.ticker]
        val pos = positions.firstOrNull { it.ticker == a.ticker }
        return AlertContext(
            price = if (cur.length == 3) fx.convert(q.price, q.currency, cur) else q.price,
            quotePrice = q.price,
            changePct = q.changePct,
            high52 = q.high52,
            low52 = q.low52,
            rsi = h?.rsi,
            sma = h?.sma,
            avgCost = pos?.let { fx.convert(it.avgPrice, it.currency, cur) },
            rsiPeriod = RSI_PERIOD,
            smaPeriod = SMA_PERIOD,
        )
    }
}
