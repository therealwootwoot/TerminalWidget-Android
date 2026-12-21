package com.terminalwidget.app

import com.terminalwidget.app.widget.WidgetOptions
import com.terminalwidget.core.Quote
import com.terminalwidget.core.QuoteChain
import com.terminalwidget.core.QuoteProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WidgetOptionsTest {
    @Test fun smallMarketShowsFxAndTransparencyIsOptIn() {
        assertTrue("EURUSD=X" in WidgetOptions.marketDefaults.take(2))
        assertEquals(0f, WidgetOptions(palette = 3).background.alpha, 0f)
        assertTrue(WidgetOptions().background.alpha > 0.9f)
    }

    @Test fun fallbackReceivesOnlyMissingValidSymbols() = runBlocking {
        val q = Quote("ABC", "Test", "EUR", 12.0, null)
        val primary = QuoteProvider {
            mapOf("ABC" to q, "BAD" to q, "INVALID" to q.copy(symbol = "INVALID", price = Double.NaN))
        }
        val fallback = QuoteProvider { requested ->
            assertEquals(listOf("BAD", "INVALID"), requested)
            mapOf("BAD" to q.copy(symbol = "BAD"), "ABC" to q.copy(price = 123.0))
        }
        val result = QuoteChain(listOf(primary, fallback)).fetch(listOf("ABC", "ABC", "BAD", "INVALID"))
        assertEquals(setOf("ABC", "BAD"), result.keys)
        assertEquals(12.0, result.getValue("ABC").price, 0.0)
    }

    @Test fun symbolsPreserveOrderAndDeduplicate() {
        val symbols = WidgetOptions.parse("aapl, ^gdaxi EURUSD=X, AAPL")
        assertEquals(listOf("AAPL", "^GDAXI", "EURUSD=X"), symbols)
        assertTrue(symbols.all(WidgetOptions.symbolPattern::matches))
        assertFalse(WidgetOptions.symbolPattern.matches("AAPL?token"))
        assertTrue(WidgetOptions().includes("ABC"))
        assertFalse(WidgetOptions(symbols).includes("ABC"))
    }

    @Test fun metricSelectionDoesNotSubstituteMissingData() {
        val q = Quote("ABC", "Test", "EUR", 110.0, 100.0, high52 = 220.0)
        assertEquals(10.0, WidgetOptions().value(q)!!, 0.001)
        assertEquals(-50.0, WidgetOptions(metric = 1).value(q)!!, 0.001)
        assertNull(WidgetOptions(metric = 2).value(q))
    }
}
