package com.terminalwidget.core

import java.time.Instant
import java.time.LocalDate
import kotlin.math.sin
import kotlin.test.*

class OptionAnalyticsTest {
    private val now = Instant.parse("2026-12-21T18:00:00Z")
    private val expiry = Instant.parse("2027-01-20T00:00:00Z").epochSecond
    private fun contract(side: String, strike: Double, iv: Double, oi: Double, volume: Double = 10.0): Contract {
        val p = PaperEngine.modelLeg(100.0, strike, iv, 30, side == "Put")!!.price
        return Contract("$side$strike", side, strike, expiry, null, p * 0.99, p * 1.01, null, volume, oi)
    }
    private val chain = listOf(contract("Call", 95.0, 0.3, 10.0), contract("Call", 100.0, 0.3, 50.0), contract("Call", 105.0, 0.3, 100.0),
        contract("Put", 95.0, 0.3, 200.0), contract("Put", 100.0, 0.3, 80.0), contract("Put", 105.0, 0.3, 40.0))

    @Test fun summaryOfOneExpiry() {
        val s = assertNotNull(OptionAnalytics.summary(chain + contract("Call", 100.0, 0.9, 1.0).copy(expiry = expiry + 86_400), 100.0, now))
        assertEquals(30, s.days)
        assertEquals(100.0, s.atmStrike)
        assertEquals(0.3, s.atmIv!!, 1e-6)
        assertEquals(6.86, s.expectedMovePct!!, 0.01)
        assertEquals(2.0, s.putCallOpenInterest!!, 1e-9)
        assertEquals(1.0, s.putCallVolume!!, 1e-9)
        // 95: puts 5*80+10*40=800; 100: calls 5*10 + puts 5*40=250; 105: calls 10*10+5*50=350
        assertEquals(100.0, s.maxPain)
    }

    @Test fun contractFigures() {
        val r = OptionAnalytics.row(chain[5], 100.0, now)
        assertEquals(0.3, r.iv!!, 1e-6)
        assertTrue(r.greeks!!.delta < -0.5)
        assertEquals(105.0 - r.mid!!, r.breakEven!!, 1e-9)
    }

    @Test fun missingOrOldPricesStayEmpty() {
        val c = Contract("x", "Call", 100.0, expiry, 3.0, null, 0.0, now.epochSecond - 100_000)
        assertNull(OptionAnalytics.mid(c, now))
        assertEquals(3.0, OptionAnalytics.mid(c.copy(time = now.epochSecond - 60), now))
        assertNull(OptionAnalytics.mid(c.copy(bid = 4.0, ask = 3.0), now)) // crossed quote
        val s = OptionAnalytics.summary(listOf(c), 100.0, now)!!
        assertNull(s.atmIv); assertNull(s.expectedMove); assertNull(s.maxPain); assertNull(s.putCallOpenInterest)
        assertNull(OptionAnalytics.summary(emptyList(), 100.0, now))
        assertNull(OptionAnalytics.summary(chain, 0.0, now))
    }

    @Test fun chainKeepsExpiriesAndSpot() {
        val body = """{"optionChain":{"result":[{"underlyingSymbol":"ABC","expirationDates":[2000,1000],"quote":{"regularMarketPrice":12.5,"currency":"USD"},
            "options":[{"calls":[{"contractSymbol":"A","strike":10,"expiration":1000,"openInterest":7,"volume":3}],"puts":[]}]}]}}"""
        val c = assertNotNull(Research.optionChain(body, "ABC"))
        assertEquals(listOf(1000L, 2000L), c.expiries)
        assertEquals(12.5, c.spot)
        assertEquals(7.0, c.contracts.single().openInterest)
        assertNull(Research.optionChain(body, "XYZ"))
    }

    private fun history(n: Int, f: (Int) -> Double) = DailyHistory(List(n) { LocalDate.parse("2025-01-01").plusDays(it.toLong()).toString() }, List(n, f), "USD")

    @Test fun assetRiskAgainstBenchmark() {
        var b = 100.0
        var a = 100.0
        val bench = ArrayList<Double>()
        val asset = ArrayList<Double>()
        repeat(400) { val r = sin(it * 1.7) / 100; b *= 1 + r; a *= 1 + 2 * r; bench += b; asset += a }
        val r = assertNotNull(AssetRisks.of("A", history(400) { asset[it] }, "B", history(400) { bench[it] }))
        assertEquals(2.0, r.stats.beta, 1e-9)
        assertEquals(1.0, r.correlation!!, 1e-9)
        assertEquals(listOf("1 Monat", "3 Monate", "6 Monate", "1 Jahr"), r.returns.map { it.first })
        assertTrue(r.vol30!! > 0 && r.fromHigh <= 0)
        val short = assertNotNull(AssetRisks.of("A", history(60) { asset[it] }, "B", null))
        assertEquals(listOf("1 Monat"), short.returns.map { it.first })
        assertTrue(short.stats.beta.isNaN())
        assertNull(short.correlation)
        assertNull(AssetRisks.of("A", history(20) { asset[it] }, "B", null))
    }
}
