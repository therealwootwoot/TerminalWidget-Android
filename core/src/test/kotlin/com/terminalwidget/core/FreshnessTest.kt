package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals

class FreshnessTest {
    private val now = 1_800_000_000_000L
    private val clock = { _: Long -> "20:27" }

    @Test fun levelsFollowTheAge() {
        assertEquals(Freshness.Level.NONE, Freshness.level(0, now))
        assertEquals(Freshness.Level.LIVE, Freshness.level(now - 59_000, now))
        assertEquals(Freshness.Level.LATE, Freshness.level(now - 4 * 60_000, now))
        assertEquals(Freshness.Level.STALE, Freshness.level(now - 15 * 60_000, now))
    }

    @Test fun agoReadsInGerman() {
        assertEquals("", Freshness.ago(now - 30_000, now))
        assertEquals("vor 7 Min", Freshness.ago(now - 7 * 60_000, now))
        assertEquals("vor 3 Std", Freshness.ago(now - 190 * 60_000, now))
        assertEquals("vor 1 Tag", Freshness.ago(now - 25 * 3_600_000L, now))
        assertEquals("vor 2 Tagen", Freshness.ago(now - 50 * 3_600_000L, now))
        assertEquals("", Freshness.ago(0, now))
    }

    @Test fun labelShowsAgeOnlyWhenNotLive() {
        assertEquals("Stand 20:27", Freshness.label(now - 20_000, now, clock))
        assertEquals("Stand 20:27", Freshness.label(now - 90_000, now, clock))
        assertEquals("Stand 20:27 · vor 5 Min", Freshness.label(now - 5 * 60_000, now, clock))
        assertEquals("", Freshness.label(0, now, clock))
    }

    @Test fun chartsReloadFasterWhenIntraday() {
        assertEquals(60, Freshness.chartReloadSeconds(Timeframe.D1))
        assertEquals(300, Freshness.chartReloadSeconds(Timeframe.Y1))
    }
}
