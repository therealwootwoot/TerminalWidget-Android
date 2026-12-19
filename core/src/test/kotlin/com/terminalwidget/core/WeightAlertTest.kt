package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WeightAlertTest {
    @Test fun weightAlertFiresAboveTarget() {
        val a = Alert("w", "NVDA", "Gewicht >=", 25.0, "EUR")
        assertEquals(AlertKind.WEIGHT, a.kind)
        val hit = Alerts.evaluate(a, AlertContext(weightPct = 31.2))
        assertTrue(hit.ok && hit.met)
        assertFalse(Alerts.evaluate(a, AlertContext(weightPct = 20.0)).met)
        assertFalse(Alerts.evaluate(a, AlertContext()).ok)
        assertTrue(Alerts.describe(a).startsWith("Gewicht >= 25"))
    }

    @Test fun weightBelowTarget() {
        val a = Alert("w", "AMD", "Gewicht <=", 5.0, "EUR")
        assertTrue(Alerts.evaluate(a, AlertContext(weightPct = 3.0)).met)
    }
}
