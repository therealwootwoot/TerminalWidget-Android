package com.terminalwidget.core

import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuietHoursTest {
    private val z = ZoneId.of("Europe/Vienna")
    private fun at(h: Int) = ZonedDateTime.of(2026, 12, 19, h, 30, 0, 0, z).toInstant().toEpochMilli()

    @Test fun wrapsPastMidnight() {
        assertTrue(QuietHours.isQuiet("22-7", at(23), z))
        assertTrue(QuietHours.isQuiet("22-7", at(3), z))
        assertFalse(QuietHours.isQuiet("22-7", at(7), z))
        assertFalse(QuietHours.isQuiet("22-7", at(12), z))
        assertTrue(QuietHours.isQuiet("22-7", at(22), z))
    }

    @Test fun sameDayWindowAndInvalid() {
        assertTrue(QuietHours.isQuiet("13-15", at(14), z))
        assertFalse(QuietHours.isQuiet("13-15", at(15), z))
        assertFalse(QuietHours.isQuiet("", at(3), z))
        assertFalse(QuietHours.isQuiet("5-5", at(5), z))
        assertNull(QuietHours.parse("x-7"))
        assertEquals(22 to 7, QuietHours.parse("22-7"))
    }
}
