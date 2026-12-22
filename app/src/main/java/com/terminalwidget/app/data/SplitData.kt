package com.terminalwidget.app.data

import com.terminalwidget.core.History
import com.terminalwidget.core.Transaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.LocalDate
import java.time.ZoneOffset

/** Stock splits of the booked tickers from Yahoo's daily history (desktop Get-SplitMap). */
object SplitData {
    /** Keys are upper-case tickers. [failed] tickers could not be loaded, so their splits are unknown. */
    data class Result(val splits: Map<String, List<Pair<String, Double>>>, val failed: Set<String>)

    suspend fun load(
        bookings: List<Transaction>, tickers: Set<String>,
        fetch: suspend (String) -> String = { YahooClient.get(it) },
    ): Result {
        val until = System.currentTimeMillis() / 1000 + 86_400
        val parallel = Semaphore(4)
        val loaded = coroutineScope {
            tickers.map { it.uppercase() }.distinct().map { symbol ->
                async {
                    val first = bookings.filter { it.isTrade && it.ticker.equals(symbol, true) }.minOfOrNull { it.date }
                        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now().minusYears(1)
                    val from = first.minusDays(10).atStartOfDay(ZoneOffset.UTC).toEpochSecond()
                    symbol to parallel.withPermit {
                        try {
                            History.parseDaily(fetch(History.dailyUrl(symbol, from, until)))?.splits
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) { null }
                    }
                }
            }.awaitAll()
        }
        return Result(loaded.mapNotNull { (s, l) -> l?.let { s to it } }.toMap(), loaded.filter { it.second == null }.map { it.first }.toSet())
    }
}
