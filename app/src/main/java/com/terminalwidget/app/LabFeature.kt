package com.terminalwidget.app

import com.terminalwidget.app.data.YahooClient
import com.terminalwidget.core.DailyHistory
import com.terminalwidget.core.History
import com.terminalwidget.core.Yahoo
import com.terminalwidget.core.tr
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.LocalDate
import java.time.ZoneOffset

/** Long price histories for the lab: the crisis test and the savings plan in hindsight. */
class LabFeature(vm: AppViewModel) : Feature(vm) {
    data class CrisisData(
        val loading: Boolean = false, val prices: Map<String, DailyHistory> = emptyMap(), val index: DailyHistory? = null,
        val loadedAt: Long = 0, val symbols: List<String> = emptyList(),
    )

    data class TravelData(val symbol: String = "", val years: Int = 10, val loading: Boolean = false, val history: DailyHistory? = null, val error: String = "")

    private val _crisis = MutableStateFlow(CrisisData())
    val crisis: StateFlow<CrisisData> = _crisis.asStateFlow()
    private var crisisJob: Job? = null

    private val _travel = MutableStateFlow(TravelData())
    val travel: StateFlow<TravelData> = _travel.asStateFlow()
    private var travelJob: Job? = null

    private suspend fun history(symbol: String, from: LocalDate): DailyHistory? = runCatching {
        History.parseDaily(YahooClient.get(History.dailyUrl(symbol, from.atStartOfDay(ZoneOffset.UTC).toEpochSecond(), System.currentTimeMillis() / 1000 + 86_400)))
    }.getOrNull()

    /** Histories back to the year 2000 for today's positions and the S&P 500. Kept until the positions change or for a day. */
    fun loadCrisis(force: Boolean = false) {
        val cur = _crisis.value
        val symbols = store.positions.filter { it.shares > 0 }.map { it.ticker }.distinct().sorted()
        if (symbols.isEmpty()) return
        val same = cur.symbols == symbols
        if (!force && same && (cur.loading || System.currentTimeMillis() - cur.loadedAt in 0L until 86_400_000L)) return
        crisisJob?.cancel()
        _crisis.value = (if (same) cur else CrisisData(symbols = symbols)).copy(loading = true)
        crisisJob = viewModelScope.launch {
            val slots = Semaphore(4)
            val from = LocalDate.of(2000, 3, 1)
            val all = coroutineScope {
                (symbols + INDEX).distinct().map { s -> async { s to slots.withPermit { history(s, from) } } }.awaitAll()
            }.mapNotNull { (s, h) -> h?.let { s to it } }.toMap()
            // without the index nothing can be compared or estimated: try again on the next visit
            _crisis.value = CrisisData(false, all.filterKeys { it in symbols }, all[INDEX], if (all[INDEX] != null) System.currentTimeMillis() else 1, symbols)
        }
    }

    fun loadTravel(symbol: String, years: Int) {
        val s = Yahoo.cleanSymbol(symbol)
        if (s.isEmpty()) return
        val cur = _travel.value
        if (cur.symbol == s && cur.years == years && (cur.loading || cur.history != null)) return
        travelJob?.cancel()
        _travel.value = TravelData(s, years, loading = true)
        travelJob = viewModelScope.launch {
            val h = history(s, LocalDate.now().minusYears(years.toLong()))
            _travel.update { TravelData(s, years, history = h, error = if (h == null) tr("Für {0} konnten keine Kurse geladen werden.", s) else "") }
        }
    }

    companion object { const val INDEX = "^GSPC" }
}
