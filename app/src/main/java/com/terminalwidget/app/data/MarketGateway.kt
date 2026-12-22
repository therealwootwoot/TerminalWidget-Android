package com.terminalwidget.app.data

import android.content.Context
import com.terminalwidget.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/** Provider-specific circuit breakers shared by workers, charts and manual requests. */
internal object RateLimits {
    private data class Pause(val until: Long, val attempts: Int)
    private val pauses = ConcurrentHashMap<String, Pause>()
    private fun group(host: String) = if (host.endsWith(".yahoo.com")) "yahoo" else host
    fun blocked(host: String) = (pauses[group(host)]?.until ?: 0L) > System.currentTimeMillis()
    fun paused(): List<String> = pauses.filterValues { it.until > System.currentTimeMillis() }.keys.sorted()
    fun record(host: String, code: Int, retry: String?) {
        val key = group(host)
        if (code == 429 || code == 503) {
            pauses.compute(key) { _, last ->
                val now = System.currentTimeMillis()
                val n = last?.attempts ?: 0
                Pause(maxOf(last?.until ?: 0L, now + 1000 * FeedParser.retryDelaySeconds(retry, n)), n + 1)
            }
        } else if (code in 200..299) {
            pauses.computeIfPresent(key) { _, p -> p.takeIf { it.until > System.currentTimeMillis() } }
        }
    }
}

private suspend fun <T> attempt(block: suspend () -> T): T? = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) { null }

private class YahooFeed(
    val detail: Set<String>, val mirror: Boolean, val onSeries: ((ChartSeries) -> Unit)?,
) : QuoteProvider {
    override suspend fun fetch(symbols: List<String>): Map<String, Quote> = coroutineScope {
        val result = mutableMapOf<String, Quote>()
        for (batch in symbols.filterNot(detail::contains).chunked(15)) {
            if (batch.size < 2) continue
            val query = URLEncoder.encode(batch.joinToString(","), "UTF-8")
            val url = "https://query1.finance.yahoo.com/v7/finance/spark?symbols=$query&range=5d&interval=1h&includePrePost=true"
            attempt { FeedParser.yahooBatch(YahooClient.get(url)) }?.let { result.putAll(it.filterKeys(batch::contains)) }
        }
        for (batch in symbols.filterNot(result::containsKey).chunked(4)) {
            if (RateLimits.blocked("query1.finance.yahoo.com")) break
            batch.map { symbol ->
                async {
                    val primary = attempt { YahooClient.quote(symbol, onSeries = onSeries) }
                    val quote = primary ?: if (mirror) attempt {
                        YahooClient.quote(symbol, mirror = true, onSeries = onSeries)
                    } else null
                    quote?.takeIf { it.symbol == symbol }?.let { symbol to it }
                }
            }.awaitAll().filterNotNull().forEach { (key, q) -> result[key] = q }
        }
        result
    }
}

private object FxFeed : QuoteProvider {
    private val fx = Regex("[A-Z]{6}=X")
    override suspend fun fetch(symbols: List<String>): Map<String, Quote> {
        val out = mutableMapOf<String, Quote>()
        for ((base, pairs) in symbols.filter(fx::matches).groupBy { it.take(3) }) {
            val currencies = pairs.joinToString(",") { it.substring(3, 6) }
            val url = "https://api.frankfurter.dev/v1/latest?base=$base&symbols=$currencies"
            attempt { FeedParser.referenceRates(YahooClient.get(url), base) }?.let(out::putAll)
        }
        return out
    }
}

private object CryptoFeed : QuoteProvider {
    override suspend fun fetch(symbols: List<String>): Map<String, Quote> {
        val quotes = mutableMapOf<String, Quote>()
        for (symbol in symbols.filter { it in setOf("BTC-USD", "ETH-USD", "SOL-USD", "BTC-EUR", "ETH-EUR") }) {
            val url = "https://api.exchange.coinbase.com/products/$symbol/ticker"
            attempt { FeedParser.coinbase(YahooClient.get(url), symbol) }?.let { quotes[symbol] = it }
        }
        return quotes
    }
}

internal object MarketGateway {
    const val PREFS = "market_sources"
    const val MIRROR = "mirror"
    const val FX = "frankfurter"
    const val CRYPTO = "coinbase"
    private val mutex = Mutex()
    private data class Cached(val quote: Quote, val at: Long, val full: Boolean)
    private val cache = LinkedHashMap<String, Cached>(256, 0.75f, true)

    suspend fun load(context: Context, requested: Collection<String>, detail: Set<String> = emptySet(),
                     force: Boolean = false, onSeries: ((ChartSeries) -> Unit)? = null): Map<String, Quote> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val prefs = context.getSharedPreferences(PREFS, 0)
            val now = android.os.SystemClock.elapsedRealtime()
            val out = mutableMapOf<String, Quote>()
            val missing = requested.distinct().filter { symbol ->
                val cached = cache[symbol]
                if (!force && cached != null && !cached.quote.reference &&
                    (cached.full || symbol !in detail) && now - cached.at < 40_000L) {
                    out[symbol] = cached.quote
                    false
                } else true
            }
            val chain = QuoteChain(buildList {
                add(YahooFeed(detail, prefs.getBoolean(MIRROR, true), onSeries))
                if (prefs.getBoolean(FX, false)) add(FxFeed)
                if (prefs.getBoolean(CRYPTO, false)) add(CryptoFeed)
            })
            chain.fetch(missing).forEach { (symbol, q) ->
                out[symbol] = q
                cache[symbol] = Cached(q, now, symbol in detail)
            }
            while (cache.size > 256) cache.remove(cache.keys.first())
            out
        }
    }
}
