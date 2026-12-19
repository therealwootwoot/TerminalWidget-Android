package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** MACD, chart drawings (desktop drawings.json), line alerts, trend and volume alerts. */
class ChartToolsTest {
    @Test fun macdMatchesTheEmaDefinition() {
        val p = List(60) { 100.0 + it * 0.5 + if (it % 3 == 0) 1.0 else 0.0 }
        val m = Indicators.macd(p)
        val ef = Indicators.ema(p, 12); val es = Indicators.ema(p, 26)
        assertTrue(m.macd[24].isNaN())
        assertEquals(ef[25] - es[25], m.macd[25], 1e-12)
        // the signal needs 9 MACD values: first at index 25 + 8
        assertTrue(m.signal[32].isNaN())
        val sig0 = (25..33).sumOf { m.macd[it] } / 9
        assertEquals(sig0, m.signal[33], 1e-12)
        assertEquals(m.macd[59] - m.signal[59], m.hist[59], 1e-12)
        // a steady rise keeps the MACD line above zero
        assertTrue(m.macd[59] > 0)
        assertTrue(Indicators.macd(List(20) { 1.0 }).signal.all { it.isNaN() })
    }

    @Test fun chartModelCarriesMacdThroughSlices() {
        val bars = List(80) { Bar(1_700_000_000L + it * 86_400L, 100.0 + it, 100.0 + it, 101.0 + it, 99.0 + it, 1000.0) }
        val s = ChartSeries("X", "X", "EUR", "", 179.0, null, bars.last().time, 0, bars)
        val m = Charts.build(s, Timeframe.M3, ChartOptions(showMacd = true))
        assertEquals(m.bars.size, m.macd.size)
        val cut = m.slice(5, 20)
        assertEquals(15, cut.macdHist.size)
        assertEquals(m.macd[10], cut.macd[5], 0.0)
    }

    @Test fun desktopDrawingsRoundTripAndBadRowsAreDropped() {
        val desk = """{"aapl":[{"Id":"a","Kind":"H","T1":1765000000000,"P1":182.5,"T2":0,"P2":0,"Cur":"USD","Text":"Support"},
            {"Id":"b","Kind":"T","T1":1760000000000,"P1":150,"T2":1765000000000,"P2":180,"Cur":"USD","Text":""},
            {"Id":"c","Kind":"T","T1":1,"P1":150,"T2":2,"P2":0},{"Kind":"X","P1":1},{"Id":"d","Kind":"F","T1":1,"P1":100,"T2":2,"P2":200,"Cur":"USD"}],
            "SAP.DE":[], "MSFT":{"Id":"m","Kind":"N","T1":5,"P1":400,"Text":"Zahlen"}}"""
        val m = assertNotNull(Drawings.decode("\uFEFF" + desk))
        assertEquals(setOf("AAPL", "MSFT"), m.keys)
        assertEquals(listOf("a", "b", "d"), m.getValue("AAPL").map { it.id })
        assertEquals("Support", m.getValue("AAPL")[0].text)
        assertEquals(m, Drawings.decode(Drawings.encode(m)))
        assertNull(Drawings.decode("[]"))
        assertNull(Drawings.decode("kaputt"))
    }

    @Test fun addAndRemoveLines() {
        val h = Drawings.horizontal(182.5, "usd", 1_765_000_000_000)
        assertEquals("USD", h.currency)
        var m = Drawings.put(emptyMap(), "AAPL", h)
        m = Drawings.put(m, "AAPL", h.copy(text = "neu"))
        assertEquals(1, m.getValue("AAPL").size)
        assertEquals("neu", m.getValue("AAPL")[0].text)
        assertTrue(Drawings.remove(m, "AAPL", h.id).isEmpty())
        assertEquals("Linie 182,50 · neu", Drawings.label(m.getValue("AAPL")[0]))
    }

    @Test fun fracIndexInterpolatesAndExtrapolates() {
        val t = listOf(100L, 200L, 400L, 500L)
        assertEquals(0.0, Drawings.fracIndex(t, 100))
        assertEquals(1.5, Drawings.fracIndex(t, 300), 1e-12)
        assertEquals(3.0, Drawings.fracIndex(t, 500))
        // average spacing 400 / 3
        assertEquals(-0.75, Drawings.fracIndex(t, 0), 1e-12)
        assertEquals(3.75, Drawings.fracIndex(t, 600), 1e-12)
        assertEquals(0.0, Drawings.fracIndex(emptyList(), 5))
    }

    @Test fun fibonacciLevelsRetraceFromTheEnd() {
        val f = Drawings.fibLevels(100.0, 200.0)
        assertEquals(200.0, f.first().second, 1e-9)
        assertEquals(161.8, f.first { it.first == 0.382 }.second, 1e-9)
        assertEquals(100.0, f.last().second, 1e-9)
    }

    @Test fun trendLineAlertFollowsTheLine() {
        val a = Alert("t", "AAPL", "Trend >=", 0.0, "USD", t1 = 0, p1 = 100.0, t2 = 1000, p2 = 110.0)
        assertEquals(105.0, Alerts.trendPriceAt(0, 100.0, 1000, 110.0, 500), 1e-9)
        assertTrue(Alerts.trendPriceAt(5, 1.0, 5, 2.0, 7).isNaN())
        val hit = Alerts.evaluate(a, AlertContext(price = 106.0, nowMs = 500))
        assertTrue(hit.ok); assertTrue(hit.met)
        assertTrue(hit.text.contains("Trendlinie 105,00"))
        assertFalse(Alerts.evaluate(a, AlertContext(price = 104.0, nowMs = 500)).met)
        // later the line is higher: the same price no longer meets it
        assertFalse(Alerts.evaluate(a, AlertContext(price = 106.0, nowMs = 1000)).met)
        assertFalse(Alerts.evaluate(a.copy(t2 = 0), AlertContext(price = 106.0, nowMs = 500)).ok)
        val back = assertNotNull(StateCodec.decodeAlerts(StateCodec.encodeAlerts(listOf(a)))).single()
        assertEquals(a.copy(), back)
    }

    @Test fun lineBecomesAlertOnTheRightSide() {
        val up = assertNotNull(Alerts.fromLine("x", "AAPL", Drawings.horizontal(200.0, "USD", 1), 180.0, "USD"))
        assertEquals(">=", up.condition); assertEquals(200.0, up.target)
        assertEquals("<=", assertNotNull(Alerts.fromLine("y", "AAPL", Drawings.horizontal(150.0, "USD", 1), 180.0, "USD")).condition)
        val now = System.currentTimeMillis()
        val trend = Drawing("t", "T", now - 1_000_000, 170.0, now, 190.0, "USD")
        val ta = assertNotNull(Alerts.fromLine("z", "AAPL", trend, 180.0, "USD"))
        assertEquals("Trend >=", ta.condition)
        assertEquals(AlertKind.TREND, ta.kind)
        assertNull(Alerts.fromLine("n", "AAPL", Drawing("n", "N", 1, 5.0), 180.0, "USD"))
    }

    @Test fun relativeVolumeComparesTheSameTimeOfDay() {
        val day = 86_400L
        val times = ArrayList<Long>(); val vols = ArrayList<Double>()
        // three earlier days with 100 per hour from 9 to 16, today 9..11 with 300 per hour
        for (d in 0 until 3) for (h in 9..16) { times += d * day + h * 3600L; vols += 100.0 }
        for (h in 9..11) { times += 3 * day + h * 3600L; vols += 300.0 }
        assertEquals(3.0, assertNotNull(Alerts.relativeVolume(times, vols, 0)), 1e-9)
        assertNull(Alerts.relativeVolume(times.take(8), vols.take(8), 0))
        val e = Alerts.evaluate("Volumen x", 2.0, "", 0.0, AlertContext(relVol = 3.0))
        assertTrue(e.ok && e.met)
        assertFalse(Alerts.evaluate("Volumen x", 2.0, "", 0.0, AlertContext()).ok)
        assertTrue("Volumen x" in Alerts.CONDITIONS)
    }
}
