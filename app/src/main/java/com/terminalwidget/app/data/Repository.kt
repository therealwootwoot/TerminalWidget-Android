package com.terminalwidget.app.data

import android.content.Context
import com.terminalwidget.core.Portfolio
import com.terminalwidget.core.Quote
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/** Loads quotes and FX rates for everything the app shows; shared by the app and the widget worker. */
object Repository {
    private val mutex = Mutex()
    private val parallel = Semaphore(6)

    data class Result(val loaded: Int, val failed: List<String>)

    suspend fun refresh(context: Context): Result = mutex.withLock {
        val store = Store(context)
        val positions = store.positions
        val symbols = (store.watchlist + positions.map { it.ticker }).distinct()
        val old = store.quotes
        val failed = ArrayList<String>()

        val fresh: List<Pair<String, Quote?>> = coroutineScope {
            symbols.map { s ->
                async { parallel.withPermit { s to runCatching { YahooClient.quote(s) }.getOrNull() } }
            }.awaitAll()
        }
        val quotes = HashMap(old)
        fresh.forEach { (s, q) -> if (q != null) quotes[s] = q.copy(symbol = s) else failed.add(s) }
        // drop quotes nobody shows any more
        quotes.keys.retainAll(symbols.toSet())

        var fx = store.fx
        val needed = Portfolio.neededCurrencies(positions, quotes, store.baseCurrency) +
            quotes.values.map { it.currency }.filter { it != "EUR" }
        coroutineScope {
            needed.map { c -> async { parallel.withPermit { c to runCatching { YahooClient.fxPerEur(c) }.getOrNull() } } }
                .awaitAll()
        }.forEach { (c, r) -> if (r != null && r > 0) fx = fx.withRate(c, r) }

        store.quotes = quotes
        store.fx = fx
        if (fresh.any { it.second != null }) store.lastUpdate = System.currentTimeMillis()
        Result(fresh.count { it.second != null }, failed)
    }
}
