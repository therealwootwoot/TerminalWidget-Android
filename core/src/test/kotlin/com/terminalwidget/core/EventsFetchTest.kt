package com.terminalwidget.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Yahoo crumb / quoteSummary handling for the earnings and dividend calendar. */
class EventsFetchTest {
    @Test fun crumbRejectsHtmlJsonAndBlank() {
        assertTrue(Events.isCrumb("aB3.xY9/Kz"))
        assertTrue(Events.isCrumb("  aB3xY9Kz\n"))
        assertFalse(Events.isCrumb(""))
        assertFalse(Events.isCrumb(null))
        assertFalse(Events.isCrumb("<html><body>consent</body></html>"))
        assertFalse(Events.isCrumb("""{"finance":{"error":{"code":"Unauthorized"}}}"""))
        assertFalse(Events.isCrumb("Too Many Requests"))
        assertFalse(Events.isCrumb("x".repeat(60)))
    }

    @Test fun summaryUrlEncodesSymbolAndCrumb() {
        val u = Events.summaryUrl("^GDAXI", "a/b+c")
        assertTrue(u.contains("/quoteSummary/%5EGDAXI?"))
        assertTrue(u.endsWith("crumb=a%2Fb%2Bc"))
    }

    @Test fun repliesSteerTheRound() {
        assertEquals(Events.Reply.OK, Events.reply(200))
        assertEquals(Events.Reply.NO_DATA, Events.reply(404))
        assertEquals(Events.Reply.BAD_CRUMB, Events.reply(401))
        assertEquals(Events.Reply.BAD_CRUMB, Events.reply(403))
        assertEquals(Events.Reply.STOP, Events.reply(429))
        assertEquals(Events.Reply.STOP, Events.reply(503))
        assertEquals(Events.Reply.STOP, Events.reply(0))
        assertEquals(Events.Reply.SKIP, Events.reply(400))
    }

    @Test fun failedRoundWaitsSixHours() {
        val h = 3_600_000L
        assertTrue(Events.mayFetch(0, 10 * h))
        assertFalse(Events.mayFetch(10 * h, 15 * h))
        assertTrue(Events.mayFetch(10 * h, 16 * h))
        // a clock set back must not block the fetch for days
        assertTrue(Events.mayFetch(20 * h, 10 * h))
    }

    @Test fun errorResponsesGiveNull() {
        assertNull(Events.parseSummary("""{"quoteSummary":{"result":null,"error":{"code":"Not Found"}}}"""))
        assertNull(Events.parseSummary("<html>"))
        assertNull(Events.parseSummary(""))
    }

    @Test fun plainNumbersAndPastEarnings() {
        // ETFs: no calendar, dates as plain numbers; only past earnings -> the last one
        val body = """{"quoteSummary":{"result":[{"calendarEvents":{"earnings":{"earningsDate":[1735689600]},"exDividendDate":0},
            "summaryDetail":{"dividendRate":{},"exDividendDate":1767225600}}]}}"""
        val e = assertNotNull(Events.parseSummary(body, "2026-06-01", 5))
        assertEquals("2025-01-01", e.earningsDate)
        assertEquals("", e.earningsEnd)
        assertEquals("2026-01-01", e.exDividendDate)
        assertNull(e.dividendRate)
        assertEquals(5, e.fetchedAt)
    }

    @Test fun cacheRoundTripAndStaleness() {
        val m = mapOf("NVDA" to TickerEvents("2026-02-25", "", "2026-03-05", "2026-04-01", 0.04, 1_765_000_000_000))
        val back = assertNotNull(Events.decode(Events.encode(m)))
        assertEquals(m, back)
        assertTrue(Events.isStale(null, 0))
        assertFalse(Events.isStale(m["NVDA"], 1_765_000_000_000 + 3_600_000))
        assertTrue(Events.isStale(m["NVDA"], 1_765_000_000_000 + 21 * 3_600_000L))
        assertNull(Events.decode("[]"))
    }

    @Test fun badgeOnlyWithinTheWeek() {
        val today = LocalDate.parse("2026-12-18")
        assertEquals("heute", Events.earningsBadge("2026-12-18", today))
        assertEquals("in 7 T", Events.earningsBadge("2026-12-25", today))
        assertNull(Events.earningsBadge("2026-12-26", today))
        assertNull(Events.earningsBadge("2026-12-17", today))
        assertNull(Events.earningsBadge("", today))
    }
}
