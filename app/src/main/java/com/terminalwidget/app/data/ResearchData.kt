package com.terminalwidget.app.data

import com.terminalwidget.core.tr
import com.terminalwidget.core.*
import java.net.URLEncoder
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Loaded only on demand. The cache keeps no account data, URLs containing crumbs or order state. */
internal object ResearchData {
    enum class Section(val label: String) {
        PROFILE(tr("Unternehmen")), NEWS(tr("Nachrichten")), OPTIONS(tr("Optionen")), RISK(tr("Risiko")), ECONOMY(tr("US-Konjunktur"))
    }

    data class Snapshot(
        val at: Instant, val profile: Profile? = null, val news: List<Headline> = emptyList(),
        val chain: OptionChain? = null, val risk: AssetRisk? = null, val dates: List<ReleaseEvent> = emptyList(),
    )
    private val cache = LinkedHashMap<Triple<String, Section, Long?>, Snapshot>()
    const val BENCHMARK = "SPY"
    private val lock = Mutex()

    suspend fun load(symbol: String, section: Section, force: Boolean, expiry: Long? = null): Snapshot = withContext(Dispatchers.IO) {
        lock.withLock {
            val key = Triple(symbol, section, expiry)
            val lifetime = when (section) {
                Section.OPTIONS -> 180L
                Section.NEWS -> 900L
                else -> 21600L
            }
            val now = Instant.now()
            cache[key]?.takeIf { !force && it.at.plusSeconds(lifetime) > now }?.let { return@withLock it }
            val id = URLEncoder.encode(symbol, "UTF-8")
            suspend fun authenticated(path: String): String {
                val crumb = EventsData.crumb().takeIf { it.isNotBlank() } ?: throw YahooClient.HttpException(401)
                return YahooClient.get("https://query2.finance.yahoo.com/$path&crumb=" + URLEncoder.encode(crumb, "UTF-8"))
            }
            val data = when (section) {
                Section.NEWS -> {
                    val response = YahooClient.get("https://query1.finance.yahoo.com/v1/finance/search?q=$id&quotesCount=0&newsCount=10")
                    Snapshot(now, news = Research.headlines(response, symbol).filter { it.time <= now.epochSecond })
                }
                Section.PROFILE -> {
                    val body = authenticated("v10/finance/quoteSummary/$id?modules=assetProfile,summaryDetail,financialData,price")
                    Snapshot(now, profile = Research.profile(body))
                }
                Section.OPTIONS -> {
                    val body = authenticated("v7/finance/options/$id?formatted=false" + (expiry?.let { "&date=$it" } ?: ""))
                    fun open(time: Long) = time >= now.epochSecond - 86400
                    Snapshot(now, chain = Research.optionChain(body, symbol)?.let { c ->
                        c.copy(contracts = c.contracts.filter { open(it.expiry) }, expiries = c.expiries.filter(::open))
                    })
                }
                Section.RISK -> {
                    val from = now.epochSecond - 3 * 366 * 86_400L
                    suspend fun history(s: String) = History.parseDaily(YahooClient.get(History.dailyUrl(s, from, now.epochSecond + 86_400)))
                    val own = history(symbol)
                    // the comparison is optional: without it only beta and correlation are missing
                    val bench = if (symbol == BENCHMARK) null else try { history(BENCHMARK) }
                        catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
                    Snapshot(now, risk = own?.let { AssetRisks.of(symbol, it, BENCHMARK, bench) })
                }
                Section.ECONOMY -> {
                    val body = YahooClient.get("https://www.bls.gov/schedule/news_release/bls.ics")
                    Snapshot(now, dates = Research.calendar(body, now))
                }
            }
            cache[key] = data
            if (cache.size > 24) cache.remove(cache.keys.first())
            data
        }
    }
}
