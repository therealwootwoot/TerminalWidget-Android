package com.terminalwidget.core

import com.terminalwidget.core.Yahoo.toQuote
import java.time.ZonedDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MarketChartTest {
    private val ny = ZoneId.of("America/New_York")
    private fun t(d: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, d, h, m, 0, 0, ny).toEpochSecond()

    /** two US days with pre and post bars, like the desktop quote request (5d, 1h, includePrePost) */
    private fun usResponse(): String {
        val bars = listOf(
            t(3, 9, 0) to 99.0, t(3, 10, 0) to 100.0, t(3, 15, 0) to 101.0, t(3, 17, 0) to 101.5,
            t(4, 8, 0) to 102.0, t(4, 10, 0) to 103.0, t(4, 15, 0) to 104.0, t(4, 18, 0) to 105.0,
        )
        val ts = bars.joinToString(",") { it.first.toString() }
        val cl = bars.joinToString(",") { it.second.toString() }
        val vol = bars.joinToString(",") { "1000" }
        return """{"chart":{"result":[{"meta":{"currency":"USD","symbol":"NVDA","regularMarketPrice":104.0,
            "chartPreviousClose":90.0,"gmtoffset":-18000,"exchangeTimezoneName":"America/New_York","instrumentType":"EQUITY",
            "fiftyTwoWeekHigh":110.0,"fiftyTwoWeekLow":60.0,
            "currentTradingPeriod":{"pre":{"start":${t(4, 4)},"end":${t(4, 9, 30)}},
              "regular":{"start":${t(4, 9, 30)},"end":${t(4, 16)},"gmtoffset":-18000},
              "post":{"start":${t(4, 16)},"end":${t(4, 20)}}}},
            "timestamp":[$ts],"indicators":{"quote":[{"close":[$cl],"open":[$cl],"high":[$cl],"low":[$cl],"volume":[$vol]}]}}]}}"""
    }

    @Test fun sessions() {
        val s = Yahoo.parseChart(usResponse())!!
        val tp = assertNotNull(s.tp)
        assertEquals("PRE", tp.session(t(4, 8)))
        assertEquals("R", tp.session(t(4, 10)))
        assertEquals("POST", tp.session(t(4, 18)))
        assertEquals(MarketState.REGULAR, tp.state(t(4, 11)))
        assertEquals(MarketState.POST, tp.state(t(4, 17)))
        assertEquals(MarketState.CLOSED, tp.state(t(4, 21)))
        assertEquals(listOf(true, false, false, true, true, false, false, true), s.bars.map { it.ext })
    }

    @Test fun quoteLikeDesktop() {
        val q = Yahoo.parseChart(usResponse())!!.toQuote()
        assertEquals(101.0, q.prevClose) // last regular close of the day before, not chartPreviousClose
        assertEquals(105.0, q.extPrice)
        assertEquals("POST", q.extSession)
        assertEquals((105.0 - 104.0) / 104.0 * 100, q.extPct!!, 1e-9)
        assertEquals(listOf(100.0, 101.0, 103.0, 104.0), q.spark) // regular bars only
        assertEquals((104.0 / 110.0 - 1) * 100, q.high52DistPct()!!, 1e-9)
        val back = StateCodec.decodeQuotes(StateCodec.encodeQuotes(listOf(q)))[0]
        assertEquals(q, back)
    }

    @Test fun chartWindowAndPrevClose() {
        val s = Yahoo.parseChart(usResponse())!!
        val m = Charts.build(s, Timeframe.D1, ChartOptions())
        assertEquals(4, m.bars.size) // only the last exchange day, incl. pre/post
        assertEquals(101.0, m.prevClose) // regular close of the day before (post-market bars don't count)
    }

    @Test fun windowRegularOnly() {
        val s = Yahoo.parseChart(usResponse())!!
        val m = Charts.build(s, Timeframe.D1, ChartOptions(showExtended = false))
        assertEquals(listOf(103.0, 104.0), m.bars.map { it.close })
        assertEquals(101.0, m.prevClose)
        assertTrue(m.isPositive)
        val m5 = Charts.build(s, Timeframe.D5, ChartOptions(showExtended = false))
        assertEquals(4, m5.bars.size)
        assertNull(m5.prevClose)
    }

    @Test fun heikinAshiAndVwap() {
        val bars = listOf(Bar(1, 11.0, 10.0, 12.0, 9.0, 100.0), Bar(2, 12.0, 11.0, 13.0, 10.0, 300.0))
        val ha = Charts.heikinAshi(bars)
        assertEquals(10.5, ha[0].close)
        assertEquals(10.5, ha[0].open)
        assertEquals((10.5 + 10.5) / 2, ha[1].open)
        val vw = Charts.vwap(bars) { 0L }
        assertEquals(((32.0 / 3) * 100 + (35.0 / 3) * 300) / 400, vw[1], 1e-9)
        assertFalse(vw[0].isNaN())
    }

    @Test fun chartTypeCycle() {
        assertEquals(ChartType.CANDLE, ChartType.LINE.next())
        assertEquals(ChartType.LINE, ChartType.HA.next())
    }

    @Test fun sliceKeepsIndicatorsAligned() {
        val bars = (0 until 10).map { Bar(it.toLong(), it.toDouble()) }
        val arr = DoubleArray(10) { it * 10.0 }
        val m = ChartModel(bars, bars, arr, arr, arr, arr, arr, arr, null, 0.0)
        val s = m.slice(3, 7)
        kotlin.test.assertEquals(4, s.bars.size)
        kotlin.test.assertEquals(3.0, s.bars.first().close)
        kotlin.test.assertEquals(60.0, s.rsi.last())
        kotlin.test.assertSame(m, m.slice(0, 10))
    }
}
