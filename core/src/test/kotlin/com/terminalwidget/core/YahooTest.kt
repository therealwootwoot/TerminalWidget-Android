package com.terminalwidget.core

import com.terminalwidget.core.Yahoo.toQuote
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class YahooTest {
    private val chart1d = """
        {"chart":{"result":[{"meta":{"currency":"USD","symbol":"nvda","exchangeName":"NMS",
        "regularMarketPrice":120.5,"chartPreviousClose":118.0,"regularMarketTime":1733500000,
        "gmtoffset":-18000,"shortName":"NVIDIA Corporation"},
        "timestamp":[1733490000,1733490300,1733490600],
        "indicators":{"quote":[{"close":[119.0,null,120.5]}]}}],"error":null}}
    """.trimIndent()

    @Test fun parsesChart() {
        val s = assertNotNull(Yahoo.parseChart(chart1d))
        assertEquals("NVDA", s.symbol)
        assertEquals("NVIDIA Corporation", s.name)
        assertEquals(120.5, s.price)
        assertEquals(118.0, s.prevClose)
        assertEquals(2, s.bars.size) // null close skipped
        assertEquals(-18000, s.gmtOffset)
    }

    @Test fun quoteChange() {
        val q = Yahoo.parseChart(chart1d)!!.toQuote()
        assertEquals(2.5, q.change!!, 1e-9)
        assertEquals(2.5 / 118.0 * 100, q.changePct!!, 1e-9)
    }

    @Test fun normalizesPence() {
        val body = """{"chart":{"result":[{"meta":{"currency":"GBp","symbol":"SHEL.L","regularMarketPrice":2650.0,
            "chartPreviousClose":2600.0},"timestamp":[1],"indicators":{"quote":[{"close":[2640.0]}]}}]}}"""
        val s = Yahoo.parseChart(body)!!
        assertEquals("GBP", s.currency)
        assertEquals(26.5, s.price, 1e-9)
        assertEquals(26.0, s.prevClose!!, 1e-9)
        assertEquals(26.4, s.bars[0].close, 1e-9)
    }

    @Test fun badResponses() {
        assertNull(Yahoo.parseChart("not json"))
        assertNull(Yahoo.parseChart("""{"chart":{"result":null,"error":{"code":"Not Found"}}}"""))
        assertNull(Yahoo.parseChart("""{"chart":{"result":[]}}"""))
    }

    @Test fun searchFiltersTypes() {
        val body = """{"quotes":[
            {"symbol":"abbn.sw","shortname":"ABB Ltd","exchDisp":"Swiss","quoteType":"EQUITY"},
            {"symbol":"XYZ","quoteType":"OPTION"},
            {"symbol":"BTC-USD","longname":"Bitcoin USD","exchange":"CCC","quoteType":"CRYPTOCURRENCY"}]}"""
        val hits = Yahoo.parseSearch(body)
        assertEquals(listOf("ABBN.SW", "BTC-USD"), hits.map { it.symbol })
        assertEquals("Bitcoin USD", hits[1].name)
        assertEquals("CCC", hits[1].exchange)
    }

    @Test fun urlsKeepEqualsAndEncodeCaret() {
        assertTrue(Yahoo.chartUrl("EURUSD=X", Timeframe.M1).contains("/chart/EURUSD=X?interval=1h&range=3mo"))
        assertTrue(Yahoo.chartUrl("NVDA", Timeframe.D1).endsWith("interval=2m&range=5d&includePrePost=true&events=div"))
        assertTrue(Yahoo.quoteUrl("^GDAXI").contains("/chart/%5EGDAXI?interval=1h&range=5d&includePrePost=true"))
        assertTrue(Yahoo.searchUrl("ABB Ltd").endsWith("search?q=ABB+Ltd&quotesCount=10&newsCount=0"))
    }

    @Test fun sparklineDownsample() {
        val v = (0 until 100).map { it.toDouble() }
        val d = Sparkline.downsample(v, 10)
        assertEquals(10, d.size)
        assertEquals(0.0, d.first())
        assertEquals(99.0, d.last())
        assertEquals(listOf(1.0, 2.0), Sparkline.downsample(listOf(1.0, 2.0), 10))
    }
}
