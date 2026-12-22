package com.terminalwidget.core

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExchangesTest {
    private val vienna = ZoneId.of("Europe/Vienna")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int) = ZonedDateTime.of(y, m, d, h, min, 0, 0, vienna)
    private fun ex(id: String) = Exchanges.ALL.first { it.id == id }

    @Test fun easterDates() {
        assertEquals(LocalDate.of(2026, 4, 5), Exchanges.easter(2026))
        assertEquals(LocalDate.of(2025, 4, 20), Exchanges.easter(2025))
        assertEquals(LocalDate.of(2027, 3, 28), Exchanges.easter(2027))
    }

    @Test fun usHolidays2026() {
        val h = Exchanges.holidays(Exchanges.Cal.US, 2026)
        assertTrue(LocalDate.of(2026, 1, 1) in h)
        assertTrue(LocalDate.of(2026, 1, 19) in h)    // MLK
        assertTrue(LocalDate.of(2026, 4, 3) in h)     // Good Friday
        assertTrue(LocalDate.of(2026, 5, 25) in h)    // Memorial Day
        assertTrue(LocalDate.of(2026, 7, 3) in h)     // July 4 is a Saturday -> Friday
        assertTrue(LocalDate.of(2026, 11, 26) in h)   // Thanksgiving
        assertTrue(LocalDate.of(2026, 12, 25) in h)
    }

    @Test fun europeHolidays2026() {
        val x = Exchanges.holidays(Exchanges.Cal.XETRA, 2026)
        assertTrue(LocalDate.of(2026, 4, 6) in x)     // Easter Monday
        assertTrue(LocalDate.of(2026, 12, 24) in x)
        assertFalse(LocalDate.of(2026, 12, 27) in x)  // Sunday not listed
        val l = Exchanges.holidays(Exchanges.Cal.LONDON, 2026)
        assertTrue(LocalDate.of(2026, 12, 28) in l)   // Boxing Day moved (26th is a Saturday)
        assertTrue(LocalDate.of(2026, 8, 31) in l)
    }

    @Test fun openAndClosedInViennaTime() {
        // Monday 2026-12-21: Xetra 09:00-17:30, NYSE 15:30-22:00 Vienna
        val noon = at(2026, 12, 21, 12, 0)
        assertTrue(Exchanges.status(ex("xetra"), noon).open)
        assertFalse(Exchanges.status(ex("nyse"), noon).open)
        assertEquals("15:30–22:00", Exchanges.status(ex("nyse"), noon).hours)
        assertEquals("geschlossen, öffnet heute 15:30", Exchanges.status(ex("nyse"), noon).note)
        assertEquals("offen bis 22:00", Exchanges.status(ex("nyse"), at(2026, 12, 21, 16, 0)).note)
    }

    @Test fun weekendAndHolidayRollForward() {
        val sat = Exchanges.status(ex("wien"), at(2026, 12, 19, 11, 0))
        assertFalse(sat.open); assertEquals("geschlossen, öffnet Mo 09:00", sat.note)
        val xmasEve = Exchanges.status(ex("xetra"), at(2026, 12, 24, 11, 0))
        assertFalse(xmasEve.open)
        assertTrue(xmasEve.note.startsWith("geschlossen (Heiligabend)"))
        assertTrue(xmasEve.note.endsWith("öffnet Mo 09:00"))
    }

    @Test fun nyDstShiftsViennaHours() {
        // in winter the US open is 15:30 Vienna; across the US/EU DST gap (mid March) it is 14:30
        assertEquals("15:30–22:00", Exchanges.hoursVienna(ex("nyse"), LocalDate.of(2026, 3, 2)))
        assertEquals("14:30–21:00", Exchanges.hoursVienna(ex("nyse"), LocalDate.of(2026, 3, 16)))
    }
}
