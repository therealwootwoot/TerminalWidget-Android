package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FmtTest {
    @Test fun numbers() {
        assertEquals("1.234,56", Fmt.number(1234.56, 2))
        assertEquals("0,1234", Fmt.price(0.12341))
        assertEquals("+1,50 %", Fmt.pct(1.5))
        assertEquals("−2,00 %", Fmt.pct(-2.0))
        assertEquals("1.000,00 €", Fmt.money(1000.0, "EUR"))
        assertEquals("−5,00 $", Fmt.signedMoney(-5.0, "USD"))
        assertEquals("3,4 Mio", Fmt.compact(3_400_000.0))
    }

    @Test fun parsing() {
        assertEquals(1234.5, Fmt.parseDecimal("1.234,5"))
        assertEquals(1234.5, Fmt.parseDecimal("1,234.5"))
        assertEquals(12.75, Fmt.parseDecimal(" 12,75 "))
        assertEquals(12.75, Fmt.parseDecimal("12.75"))
        assertNull(Fmt.parseDecimal("abc"))
        assertNull(Fmt.parseDecimal(""))
    }
}
