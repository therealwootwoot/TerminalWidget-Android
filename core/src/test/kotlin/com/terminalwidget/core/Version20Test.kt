package com.terminalwidget.core

import kotlin.test.*

class Version20Test {
    @Test fun moodFollowsTheDay() {
        assertEquals(PulsMood.DANCE, PulsMood.of(1.0))
        assertEquals(PulsMood.HAPPY, PulsMood.of(0.4))
        assertEquals(PulsMood.DOZE, PulsMood.of(0.1))
        assertEquals(PulsMood.DOZE, PulsMood.of(-0.1))
        assertEquals(PulsMood.NERVOUS, PulsMood.of(-0.4))
        assertEquals(PulsMood.SHIVER, PulsMood.of(-1.0))
        assertEquals(PulsMood.DOZE, PulsMood.of(null))
        assertEquals(PulsMood.DOZE, PulsMood.of(Double.NaN))
    }

    @Test fun watchlistDecidesOnlyWithoutADepot() {
        assertEquals(PulsMood.SHIVER, PulsMood.of(-2.0, listOf(5.0, 5.0)))
        assertEquals(PulsMood.DANCE, PulsMood.of(null, listOf(3.0, null, 1.0)))
        assertEquals(PulsMood.DOZE, PulsMood.of(null, listOf(null)))
    }

    private fun hit(a: Alert, ctx: AlertContext) = Alerts.check(listOf(a), 1_000) { ctx }.second.single()

    @Test fun alertReadsLikeASentence() {
        val h = hit(Alert("1", "NVDA", ">=", 135.0, "USD"), AlertContext(price = 135.52))
        assertEquals("Alarm: NVDA", h.title)
        assertEquals("Kurs 135,52 USD, Ziel 135,00 erreicht", h.text)
        assertEquals("Kurs 130,00 USD, Ziel 135,00", Alerts.evaluate(">=", 135.0, "USD", 0.0, AlertContext(price = 130.0)).text)
        assertEquals("Kurs 124,00 USD, Ziel 125,00 erreicht\nNachkaufen", hit(Alert("2", "NVDA", "<=", 125.0, "USD", note = "Nachkaufen"), AlertContext(price = 124.0)).text)
        assertEquals("Tagesänderung +5,20 %, Ziel 5,00 % erreicht", hit(Alert("3", "NVDA", "Tag% >=", 5.0, "USD"), AlertContext(changePct = 5.2)).text)
    }
}
