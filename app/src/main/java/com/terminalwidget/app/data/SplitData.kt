package com.terminalwidget.app.data

import com.terminalwidget.core.History
import com.terminalwidget.core.Transaction
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Stock splits of the booked tickers from Yahoo's daily history (events=split), so positions rebuilt
 * from bookings match the shares the broker shows after a split (desktop Get-SplitMap).
 */
object SplitData {
    data class Result(val splits: Map<String, List<Pair<String, Double>>>, val failed: Set<String>)

    /** Splits per ticker (upper case) since the first booking of the tickers in [tickers]; unreachable tickers are in [Result.failed]. */
    suspend fun load(all: List<Transaction>, tickers: Set<String>): Result {
        val syms = tickers.map { it.uppercase() }.toSet()
        if (syms.isEmpty()) return Result(emptyMap(), emptySet())
        val sem = Semaphore(4)
        val p2 = System.currentTimeMillis() / 1000 + 86_400
        val got = coroutineScope {
            syms.map { s ->
                async {
                    val first = all.filter { it.isTrade && it.ticker.uppercase() == s }.minOfOrNull { it.date }
                        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now().minusYears(1)
                    val p1 = first.minusDays(10).atStartOfDay(ZoneOffset.UTC).toEpochSecond()
                    s to sem.withPermit { runCatching { History.parseDaily(YahooClient.get(History.dailyUrl(s, p1, p2))) }.getOrNull() }
                }
            }.awaitAll()
        }
        return Result(got.mapNotNull { (s, h) -> h?.let { s to it.splits } }.toMap(), got.filter { it.second == null }.map { it.first }.toSet())
    }
}
