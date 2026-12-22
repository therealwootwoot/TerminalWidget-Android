package com.terminalwidget.core

import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BookingPriceTest {
    private fun bar(day: String, close: Double) = LocalDate.parse(day).atTime(14, 30).toEpochSecond(ZoneOffset.UTC).let { Bar(it, close, close, close, close, 0.0) }
    private val series = ChartSeries("A", "A", "USD", "", 0.0, null, 0, -18000, listOf(bar("2026-12-17", 10.0), bar("2026-12-18", 11.0), bar("2026-12-21", 12.0)))

    @Test fun takesTheCloseOfTheDay() = assertEquals(10.0, Bookings.closeOn(series, LocalDate.parse("2026-12-17")))
    @Test fun weekendTakesFriday() = assertEquals(11.0, Bookings.closeOn(series, LocalDate.parse("2026-12-20")))
    @Test fun unknownDaysStayEmpty() {
        assertNull(Bookings.closeOn(series, LocalDate.parse("2026-12-01")))
        assertNull(Bookings.closeOn(series, LocalDate.parse("2027-03-01")))
    }
}
