package com.terminalwidget.core

import kotlin.test.*

class IntelligenceTest {
    private val q = Quote("ABC", "Test", "EUR", 110.0, 100.0, time = 2_000)
    @Test fun batchIsPartialAndDoesNotInventOpenOrPreviousClose() {
        val batch = """{"spark":{"result":[{},{"symbol":"EURUSD=X","response":[{"meta":{"symbol":"EURUSD=X","currency":"USD","regularMarketPrice":1.12,"chartPreviousClose":1.0},"timestamp":[100,200],"indicators":{"quote":[{"close":[1.10,1.12]}]}}]}]}}"""
        val quote = FeedParser.yahooBatch(batch).getValue("EURUSD=X")
        assertEquals(1.12, quote.price)
        assertNull(quote.open)
        assertNull(quote.prevClose)
        assertNull(quote.relVol)
    }

    @Test fun fallbackSourceAndAgeRoundTrip() {
        val rate = FeedParser.referenceRates("""{"base":"EUR","date":"2026-03-05","rates":{"USD":1.1}}""", "EUR").values.single()
        assertEquals(rate, StateCodec.decodeQuotes(StateCodec.encodeQuotes(listOf(rate))).single())
        assertEquals(QuoteAge.REFERENCE, rate.age(rate.time + 200))
        assertEquals(QuoteAge.OLD, rate.age(rate.time + 90000))
        assertEquals(QuoteAge.UNKNOWN, q.copy(time = 0).age(10))
        assertNull(FeedParser.coinbase("""{"price":"-1"}""", "BTC-USD"))
        assertEquals(240L, FeedParser.retryDelaySeconds(null, 2))
        assertEquals(300L, FeedParser.retryDelaySeconds("300", 2))
    }

    @Test fun regimeNeedsCoverageAndRejectsStalePrices() {
        val names = (1..11).map(Int::toString)
        val observations = names.associateWith { q.copy(symbol = it) }
        assertEquals(11, Intelligence.breadth(names, observations, 2010).up)
        assertNull(Intelligence.breadth(names, observations, 100000).regime)
        assertNull(Intelligence.breadth(names, observations.toList().take(8).toMap(), 2010).regime)
        assertNotNull(Intelligence.breadth(names, observations, 2010).regime)
    }

    @Test fun emaTracksVisiblePricesThroughZoom() {
        val bars = (1L..40L).map { Bar(it * 3600, 100.0 + it) }
        val chart = ChartSeries("ABC", "Test", "EUR", "", 140.0, null, bars.last().time, 0, bars)
        val model = Charts.build(chart, Timeframe.M1, ChartOptions(showEma = true))
        assertEquals(TrendStudy.evaluate(bars, bars.last().time)!!.ema, model.ema20.last())
        assertEquals(model.ema20[30], model.slice(20, 31).ema20.last())
    }

    @Test fun studyUsesOnlyBarsThroughCutoff() {
        val bars = (1L..40L).map { Bar(it, 100.0 + it) }
        assertNull(TrendStudy.evaluate(bars, 21))
        val r = TrendStudy.evaluate(bars, 25)!!
        assertEquals(r, TrendStudy.evaluate(bars.take(25), 25))
        assertEquals(3, r.score)
        val flat = TrendStudy.evaluate(bars.map { it.copy(close = 12.0) }, 40)!!
        assertNull(flat.zScore)
        assertNull(flat.rsi)
        assertNull(TrendStudy.evaluate(bars.reversed(), 40))
    }

    @Test fun riskUsesMatchedSamplesAndAggregatesLots() {
        assertEquals(2.0, Intelligence.effectivePositions(listOf("A" to 10.0, "A" to 10.0, "B" to 20.0)))
        val a = doubleArrayOf(.01, .02, -.03)
        assertNull(Intelligence.relative(a, a.take(2).toDoubleArray()))
        assertEquals(0.0, Intelligence.relative(a,a)!!.trackingError)
        assertEquals(-1.0, Intelligence.strongestPair(mapOf("A" to a, "B" to a.map { -it }.toDoubleArray()))!!.third, 1e-8)
    }

    @Test fun screenerPersistsAndMissingFails() {
        val filter = CustomScreen(minChange = 5.0, maxRsi = 45.0, sort = "Tag %")
        assertEquals(filter, CustomScreen.decode(filter.encode()))
        assertFalse(filter.matches(q))
        assertTrue(filter.matches(q.copy(rsi = 44.0)))
    }

    @Test fun calendarResolvesDstAndIgnoresPastEvents() {
        val entries = listOf("20240105", "20260105", "20260705").joinToString("\n") {
            "BEGIN:VEVENT\nDTSTART;TZID=US-Eastern:${it}T083000\nSUMMARY:Jobs\nEND:VEVENT"
        }
        val dates = Research.calendar(entries, java.time.Instant.parse("2025-01-01T00:00:00Z"))
        assertEquals(listOf("2026-01-05T13:30:00Z", "2026-07-05T12:30:00Z"), dates.map { it.instant.toString() })
    }

    @Test fun researchSkipsIncompleteOrUntrustedData() {
        val body = """{"news":[{"title":"Test","publisher":"Source","link":"file:///bad","providerPublishTime":123},{"title":"Stock rises","publisher":"Source","link":"https://example.org/a","providerPublishTime":123}]}"""
        assertEquals("Source", Research.headlines(body, "ABC").single().publisher)
        assertNull(Research.tone("Quarterly report"))
        assertEquals("positiv", Research.tone("Stock rises")!!.label)
        val profile = Research.profile("""{"quoteSummary":{"result":[{"summaryDetail":{"trailingPE":{"raw":12.3}}}]}}""")!!
        assertEquals(listOf(12.3), profile.metrics.values.toList())
        val chain = """{"optionChain":{"result":[{"underlyingSymbol":"ABC","options":[{"calls":[{"contractSymbol":"A","strike":10,"expiration":1000}]}]}]}}"""
        assertNull(Research.contracts(chain, "ABC").single().bid)
        assertTrue(Research.contracts(chain, "BBB").isEmpty())
    }
}
