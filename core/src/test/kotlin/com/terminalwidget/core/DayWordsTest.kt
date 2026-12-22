package com.terminalwidget.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DayWordsTest {
    private val tuesday = LocalDate.of(2026, 12, 22)
    private fun q(sym: String, pct: Double) = Quote(sym, sym, "USD", 100 + pct, 100.0)
    private fun date(sym: String, days: Long) = CalendarEntry(tuesday.plusDays(days), sym, Events.EARNINGS, days)

    @Test fun theBiggestMoveComesFirst() {
        val line = DayLine.of(listOf(q("A", 1.0), q("B", -4.0), q("C", 3.5)), listOf(date("A", 0)))!!
        assertEquals("B", line.symbol)
        assertEquals("Größte Bewegung: B", line.text)
        assertEquals(-4.0, line.changePct!!, 1e-9)
    }

    @Test fun thenTheNextDateThenQuiet() {
        val calm = listOf(q("A", 1.0), q("B", -2.9))
        assertEquals("C: Quartalszahlen morgen", DayLine.of(calm, listOf(date("D", 5), date("C", 1)))!!.text)
        assertEquals("Alles ruhig", DayLine.of(calm, listOf(date("D", 8)))!!.text)
        assertNull(DayLine.of(calm, emptyList())!!.symbol)
        // the depot as a whole fell: that is not a quiet day
        assertEquals("B", DayLine.of(calm, emptyList(), -2.4)!!.symbol)
        // without prices nobody knows whether it is quiet
        assertNull(DayLine.of(emptyList(), emptyList()))
        assertNull(DayLine.of(listOf(Quote("A", "A", "USD", 1.0, null)), emptyList()))
    }

    @Test fun wordsStayForTheDayAndFollowTheMood() {
        fun words(pct: Double?, tone: BadDayTone = BadDayTone.CHEER, play: Playfulness = Playfulness.CLEAR, day: LocalDate = tuesday) = DayWords.of(pct, play, tone, day)
        assertEquals(words(1.2), words(4.0))
        assertNotEquals(words(1.2), words(0.0))
        assertNotEquals(words(1.2), words(1.2, day = tuesday.plusDays(1)))
        assertNotEquals(words(-2.0), words(-2.0, BadDayTone.HUMOR))
        assertNotEquals(words(1.2), words(1.2, play = Playfulness.CRAZY))
        assertNull(words(null))
        assertNull(words(Double.NaN))
    }

    @Test fun onlyNumbersIsSilentInTheRedAlone() {
        for (day in 0L..6L) for (pct in listOf(-0.5, -3.0)) assertNull(DayWords.of(pct, Playfulness.CRAZY, BadDayTone.NUMBERS, tuesday.plusDays(day)))
        assertNotNull(DayWords.of(0.5, Playfulness.CRAZY, BadDayTone.NUMBERS, tuesday))
    }

    @Test fun withoutADepotNothingIsSaidAboutOne() {
        for (day in 0L..13L) for (play in Playfulness.entries) for (tone in listOf(BadDayTone.CHEER, BadDayTone.HUMOR)) for (pct in listOf(-3.0, -0.5, 0.0, 0.5, 3.0)) {
            val words = assertNotNull(DayWords.of(pct, play, tone, tuesday.plusDays(day), depot = false))
            assertTrue("Depot" !in words, words)
        }
    }

    @Test fun textsAreShortUniqueAndGiveNoAdvice() {
        val all = DayWords.all()
        assertEquals(all.size, all.toSet().size)
        assertTrue(all.all { it.length <= 60 }, all.filter { it.length > 60 }.toString())
        val advice = Regex("(?i)\\bkauf|[rh]kauf|nachleg|halten|aussteig|einsteig")
        assertEquals(emptyList(), all.filter { advice.containsMatchIn(it) })
    }
}
