package com.terminalwidget.app

import com.terminalwidget.app.data.YahooClient
import com.terminalwidget.core.FxRates
import com.terminalwidget.core.Position
import com.terminalwidget.core.DailyHistory
import com.terminalwidget.core.FxHistory
import com.terminalwidget.core.History
import com.terminalwidget.core.Transaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit

/** Dividends, development and risk of the depot. Everything here loads price histories. */
class AnalysisFeature(vm: AppViewModel) : Feature(vm) {
    // ---- Dividend center ----
    data class DividendState(val loading: Boolean = false, val center: com.terminalwidget.core.Dividends.Center? = null, val loadedAt: Long = 0, val failed: Boolean = false)

    internal val _dividends = MutableStateFlow(DividendState())
    val dividends: StateFlow<DividendState> = _dividends.asStateFlow()

    fun loadDividends(force: Boolean = false) {
        val cur = _dividends.value
        if (cur.loading) return
        if (!force && cur.center != null && System.currentTimeMillis() - cur.loadedAt < 60 * 60_000) return
        _dividends.update { it.copy(loading = true) }
        val s = store
        viewModelScope.launch {
            val c = runCatching { com.terminalwidget.app.data.DividendData.center(s) }.getOrNull()
            if (s !== store) return@launch
            _dividends.value = if (c != null) DividendState(false, c, System.currentTimeMillis()) else cur.copy(loading = false, failed = true)
        }
    }

    // ---- Analysis ----
    data class AnalysisData(
        val loading: Boolean = false,
        val prices: Map<String, DailyHistory> = emptyMap(),
        val fx: FxHistory? = null,
        val bench: DailyHistory? = null,
        val benchSymbol: String = "",
        /** true when there are no buy bookings: today's shares are shown over the last year */
        val synthetic: Boolean = false,
        val transactions: List<Transaction> = emptyList(),
        val loadedAt: Long = 0,
        val source: AnalysisSource? = null,
    )

    data class AnalysisSource(val transactions: List<Transaction>, val positions: List<Position>, val base: String)

    private val _analysis = MutableStateFlow(AnalysisData())
    val analysis: StateFlow<AnalysisData> = _analysis.asStateFlow()
    private var analysisJob: Job? = null

    /** Loads daily histories for all booked and held tickers, FX histories and the benchmark. */
    fun loadAnalysis(benchSymbol: String = _analysis.value.benchSymbol, force: Boolean = false) {
        val cur = _analysis.value
        val source = AnalysisSource(store.transactions, store.positions, store.baseCurrency)
        if (!force && cur.source == source && cur.benchSymbol == benchSymbol &&
            (cur.loading || System.currentTimeMillis() - cur.loadedAt in 0L until 1_800_000L)) return
        analysisJob?.cancel()
        _analysis.value = AnalysisData(loading = true, benchSymbol = benchSymbol, source = source)
        analysisJob = viewModelScope.launch(Dispatchers.Default) {
            val (tx, positions, base) = source
            // positions the bookings don't explain (e.g. taken over from IBKR) count as held since the start
            val gaps = com.terminalwidget.core.Analysis.unexplained(positions, tx)
            val synthetic = gaps.isNotEmpty()
            val today = java.time.LocalDate.now()
            val firstTx = tx.filter { it.type in Transaction.TYPES }.minOfOrNull { it.date }?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
            val startDate = when {
                firstTx == null -> today.minusYears(1)
                synthetic -> minOf(firstTx, today.minusYears(1))
                else -> firstTx
            }
            val p1 = startDate.minusDays(10).atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond()
            val p2 = System.currentTimeMillis() / 1000 + 86_400
            val syms = (tx.filter { it.type != Transaction.DIVIDEND }.map { it.ticker } + positions.map { it.ticker }).distinct()
            val sem = kotlinx.coroutines.sync.Semaphore(6)
            suspend fun hist(sym: String): DailyHistory? = sem.withPermit {
                runCatching { History.parseDaily(YahooClient.get(History.dailyUrl(sym, p1, p2))) }.getOrNull()
            }
            val prices = kotlinx.coroutines.coroutineScope {
                syms.map { s -> async { s to hist(s) } }.awaitAll()
            }.mapNotNull { (s, h) -> h?.let { s to it } }.toMap()
            val bench = if (benchSymbol.isNotEmpty()) hist(benchSymbol) else null
            val curs = (prices.values.map { it.currency } + tx.map { it.currency } + listOfNotNull(bench?.currency) + base)
                .map { it.uppercase() }.filter { it != "EUR" && it.length == 3 }.distinct()
            val fxh = kotlinx.coroutines.coroutineScope {
                curs.map { c -> async { c to hist(FxRates.yahooSymbol(c)) } }.awaitAll()
            }.mapNotNull { (c, h) -> h?.let { c to it } }.toMap()
            val bookings = if (synthetic) {
                val d = prices.values.asSequence().flatMap { it.dates }.filter { it >= startDate.toString() }.minOrNull() ?: startDate.toString()
                com.terminalwidget.core.Analysis.openingBookings(gaps, prices, d) + tx
            } else tx
            val complete = prices.size == syms.size && fxh.size == curs.size && (benchSymbol.isEmpty() || bench != null)
            withContext(Dispatchers.Main.immediate) {
                _analysis.value = AnalysisData(false, prices, FxHistory(fxh, store.fx), bench, benchSymbol, synthetic, bookings,
                    if (complete) System.currentTimeMillis() else 0L, source)
            }
        }
    }

    // ---- Risiko / Rückblick (desktop Labor > Risiko, 28.3 Rückblick) ----
    data class RiskData(
        val loading: Boolean = false,
        val years: Int = 3,
        val benchSymbol: String = "URTH",
        val prices: Map<String, DailyHistory> = emptyMap(),
        val bench: DailyHistory? = null,
        val loadedAt: Long = 0,
        val symbols: List<String> = emptyList(),
    )

    internal val _risk = MutableStateFlow(RiskData())
    val risk: StateFlow<RiskData> = _risk.asStateFlow()
    internal var riskJob: Job? = null

    /** Daily histories of today's positions (and the benchmark) over [years]: the risk view works on today's weights. */
    fun loadRisk(years: Int = _risk.value.years, benchSymbol: String = _risk.value.benchSymbol, force: Boolean = false) {
        val cur = _risk.value
        val syms = store.positions.filter { it.shares > 0 }.map { it.ticker }.distinct().sorted()
        val fresh = cur.loadedAt > 0 && cur.years == years && cur.benchSymbol == benchSymbol && cur.symbols == syms &&
            System.currentTimeMillis() - cur.loadedAt < 30 * 60_000
        if (!force && (fresh || (cur.loading && cur.years == years && cur.benchSymbol == benchSymbol))) return
        riskJob?.cancel()
        _risk.update { it.copy(loading = true, years = years, benchSymbol = benchSymbol) }
        riskJob = viewModelScope.launch {
            val p2 = System.currentTimeMillis() / 1000 + 86_400
            val p1 = java.time.LocalDate.now().minusYears(years.toLong()).minusDays(10).atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond()
            val sem = kotlinx.coroutines.sync.Semaphore(6)
            suspend fun hist(sym: String): DailyHistory? = sem.withPermit {
                runCatching { History.parseDaily(YahooClient.get(History.dailyUrl(sym, p1, p2))) }.getOrNull()
            }
            val all = kotlinx.coroutines.coroutineScope {
                (syms + listOf(benchSymbol).filter { it.isNotEmpty() && it !in syms }).distinct().map { s -> async { s to hist(s) } }.awaitAll()
            }.mapNotNull { (s, h) -> h?.let { s to it } }.toMap()
            _risk.value = RiskData(false, years, benchSymbol, all.filterKeys { it in syms }, all[benchSymbol], System.currentTimeMillis(), syms)
        }
    }
}
