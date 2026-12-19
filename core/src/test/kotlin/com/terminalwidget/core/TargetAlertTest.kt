package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TargetAlertTest {
    @Test fun firesWhenCloseOrReached() {
        val a = Alert("t", "NVDA", "Eigenes Ziel <=", 3.0, "EUR")
        assertEquals(AlertKind.TARGET, a.kind)
        assertTrue(Alerts.evaluate(a, AlertContext(targetPct = 2.5)).met)
        assertTrue(Alerts.evaluate(a, AlertContext(targetPct = -1.0)).met)
        assertFalse(Alerts.evaluate(a, AlertContext(targetPct = 8.0)).met)
        assertFalse(Alerts.evaluate(a, AlertContext()).ok)
    }

    @Test fun describesZeroAsReached() {
        assertEquals("Eigenes Ziel erreicht", Alerts.describe(Alert("t", "X", "Eigenes Ziel <=", 0.0)))
        assertEquals("Eigenes Ziel in ≤ 3,0 %", Alerts.describe(Alert("t", "X", "Eigenes Ziel <=", 3.0)))
    }
}
