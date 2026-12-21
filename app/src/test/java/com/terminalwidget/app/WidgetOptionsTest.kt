package com.terminalwidget.app

import com.terminalwidget.app.widget.WidgetOptions
import com.terminalwidget.core.Quote
import org.junit.Assert.*
import org.junit.Test

class WidgetOptionsTest {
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
