package com.terminalwidget.core

import java.time.LocalDate
import kotlin.test.*

class WeekStoryTest {
    private val sunday = LocalDate.of(2027, 1, 3)
    private fun day(offset: Long, last: Double) = DayRange(sunday.toEpochDay() + offset, 100.0, last)

    @Test fun sundayThroughSaturdayAcrossNewYear() {
        for (i in 0L..6L) {
            val today = sunday.plusDays(i)
            assertEquals(sunday, storySunday(today))
            assertTrue(storyAvailable(today, null, true))
            assertFalse(storyAvailable(today, sunday.toString(), true))
            assertFalse(storyAvailable(today, null, false))
        }
        assertTrue(storyAvailable(sunday.plusWeeks(1), sunday.toString(), true))
        assertEquals(sunday.minusWeeks(1), storySunday(sunday.minusDays(1)))
    }

    @Test fun onlyRegularHoursAndExchangeDateCount() {
        val bars = listOf(Bar(86300, 101.0, 100.0), Bar(86500, 103.0), Bar(86800, 120.0, ext = true))
        val s = ChartSeries("TEST", "", "", "", 103.0, null, 86500, 3600, bars)
        assertEquals(listOf(DayRange(1, 100.0, 103.0)), storyRanges(s))
    }

    @Test fun ignoresWeekendAndFollowingWeekAndMarksGaps() {
        val prices = mapOf("A" to listOf(day(-7, 52.0), day(-6, 102.0), day(-2, 95.0), day(-1, 120.0), day(1, 130.0)),
            "B" to listOf(day(-6, 100.0), day(-2, 103.0)))
        val story = WeekStory(sunday, listOf("B", "B"), listOf("B", "A", "C"), prices)
        assertEquals(WeekMove("A", -5.0, 2), story.leader)
        assertEquals(1, story.up)
        assertTrue(story.partial)
        val pages = story.pages(Playfulness.CRAZY, BadDayTone.NUMBERS)
        assertEquals(3, pages.size)
        assertFalse(pages.last().text.contains("Puls"))
        assertNotEquals(pages.last(), story.pages(Playfulness.CRAZY, BadDayTone.HUMOR).last())
    }

    @Test fun noStoryFromOneDayOrInvalidPrices() {
        val story = WeekStory(sunday, emptyList(), listOf("A"), mapOf("A" to listOf(day(-3, 10.0), day(-3, 11.0), day(-2, Double.NaN))))
        assertFalse(story.available)
        assertNull(story.leader)
    }

    @Test fun watchlistOnlyAndHolidayWeek() {
        val story = WeekStory(sunday, emptyList(), listOf("A"), mapOf("A" to (-5L..-2L).map { day(it, 102.0) }))
        assertTrue(story.available)
        assertTrue(story.partial)
        assertEquals(4, story.leader?.days)
        assertEquals(1, story.up)
        assertEquals(3, story.pages(Playfulness.CLEAR, BadDayTone.CHEER).size)
    }
}
