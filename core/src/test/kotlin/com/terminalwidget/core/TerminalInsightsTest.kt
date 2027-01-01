package com.terminalwidget.core

import kotlin.test.*

class TerminalInsightsTest {
    private val now = 1_800_000_000L
    private val up = Quote("A", "A", "EUR", 104.0, 100.0, time = now, rsi = 61.0)
    private val down = up.copy(symbol = "B", price = 93.0)

    @Test fun rankingsIgnoreMissingStaleDuplicateAndReferencePrices() {
        val quotes = listOf(up, down, up, up.copy(symbol = "C", reference = true),
            down.copy(symbol = "D", time = now - 86_401), up.copy(symbol = "E", prevClose = null))
        assertEquals(listOf(down, up), TerminalInsights.movers(quotes, now, 0))
        assertEquals(listOf(up), TerminalInsights.movers(quotes, now, 1))
        assertEquals(listOf(down), TerminalInsights.movers(quotes, now, -1))
    }

    @Test fun onlyCompleteBasketsTriggerRisk() {
        fun risk(q: Quote?) = TerminalInsights.exposure(Portfolio.summarize(
            listOf(Position("B", 2.0, 90.0)), q?.let { mapOf("B" to it) }.orEmpty(), FxRates(), "EUR"), now)
        assertNull(risk(null))
        assertNull(risk(down.copy(time = 0)))
        assertNull(risk(down.copy(reference = true)))
        assertNull(risk(down.copy(currency = "USD")))
        assertNull(risk(down.copy(prevClose = null))?.day)
        assertTrue(risk(down)!!.falling)
        assertTrue(risk(down)!!.concentrated)
    }

    @Test fun incomeIsNetAndDoesNotInventMissingFxOrBookings() {
        val sale = Transaction("1", "2026-01-02", "A", Transaction.SELL, 2.0, 40.0, currency = "USD", realized = -6.0)
        val div = Transaction("2", "2026-01-03", "B", Transaction.DIVIDEND, 2.0, 10.0, 2.0)
        val ledger = listOf(sale, div)
        assertEquals(TerminalInsights.Income(null, 8.0), TerminalInsights.income(ledger, FxRates(), "EUR"))
        assertEquals(TerminalInsights.Income(-3.0, 8.0), TerminalInsights.income(ledger, FxRates(mapOf("USD" to 2.0)), "EUR"))
        assertNull(TerminalInsights.income(listOf(sale), FxRates(), "USD").dividends)
    }

    @Test fun compareOnlyFundedSimulationsWithCompletePrices() {
        val book = PaperEngine.Book(100.0, 0.0, listOf(PaperEngine.Position("A", 1.0, 100.0)), fees = 0.5)
        val a = DesktopVariant("a", "Alpha", true, book, 0, emptyList())
        val b = a.copy(name = "Beta", book = book.copy(cash = 3.0))
        val bots = listOf(DesktopSimulator("Bot", "", listOf(a,b,a.copy(book = book.copy(start = 0.0)))))
        val ranked = TerminalInsights.simulations(bots, mapOf("A" to up), now)
        assertEquals(listOf("Bot · Beta", "Bot · Alpha"), ranked.map { it.name })
        assertEquals(7.0, ranked.first().result, 0.00001)
        assertEquals(0.5, ranked.first().feesPct)
        assertTrue(TerminalInsights.simulations(bots, emptyMap(), now).isEmpty())
    }

    @Test fun longerChartsTrimWarmupAndAlignIndicators() {
        val bars = List(1500) { Bar(now - (1499 - it) * 86400L, 100.0 + it) }
        val s = ChartSeries("A", "A", "USD", "", bars.last().close, null, now, 0, bars)
        for (frame in listOf(Timeframe.Y2, Timeframe.Y3)) {
            val m = Charts.build(s, frame, ChartOptions(showMacd = true, showBollinger = true))
            assertEquals(frame.days + 1, m.bars.size)
            assertEquals(m.bars.size, m.macd.size)
            assertTrue(m.bbUpper.first().isFinite())
            assertEquals(now, m.bars.last().time)
            assertTrue(Yahoo.chartUrl("A", frame).contains("range=5y"))
        }
    }

    @Test fun topicMatchesAndSavedScreens() {
        assertEquals(listOf("Earnings", "guidance"), TerminalInsights.topics("Earnings and guidance, earnings"))
        assertTrue(TerminalInsights.topics("Premerger rumors").isEmpty())
        val old = CustomScreen.decode("""{"rsi":70,"sort":"Tag %","desc":true}""")!!
        assertTrue(old.matches(up))
        val range = old.copy(minRsi = 60.0, maxChange = 4.1)
        assertEquals(range, CustomScreen.decode(range.encode()))
        assertTrue(range.matches(up))
        assertFalse(range.matches(up.copy(rsi = null)))
        assertFalse(range.matches(up.copy(price = 106.0)))
    }
}
