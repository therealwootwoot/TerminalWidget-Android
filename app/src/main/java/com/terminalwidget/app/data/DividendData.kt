package com.terminalwidget.app.data

import com.terminalwidget.core.DailyHistory
import com.terminalwidget.core.Dividends
import com.terminalwidget.core.History
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Loads the last year's dividend events of every position and builds the dividend center. */
object DividendData {
    suspend fun center(store: Store): Dividends.Center {
        val positions = store.positions
        val p1 = java.time.LocalDate.now().minusYears(1).minusDays(15).atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond()
        val p2 = System.currentTimeMillis() / 1000 + 86_400
        val sem = Semaphore(6)
        val hist: Map<String, DailyHistory> = coroutineScope {
            positions.map { it.ticker }.distinct().map { s ->
                async { sem.withPermit { s to runCatching { History.parseDaily(YahooClient.get(History.dailyUrl(s, p1, p2))) }.getOrNull() } }
            }.awaitAll()
        }.mapNotNull { (s, h) -> h?.let { s to it } }.toMap()
        return Dividends.build(positions, hist, store.quotes, store.fx, store.baseCurrency, store.transactions)
    }
}
