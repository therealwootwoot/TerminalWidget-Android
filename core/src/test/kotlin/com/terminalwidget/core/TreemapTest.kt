package com.terminalwidget.core

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

class TreemapTest {
    private val cells = Treemap.layout(listOf("a" to 50.0, "b" to 25.0, "c" to 15.0, "d" to 10.0), 200.0, 100.0)

    @Test fun areasFollowTheWeights() {
        assertEquals(listOf("a", "b", "c", "d"), cells.map { it.item })
        for ((cell, share) in cells.zip(listOf(0.50, 0.25, 0.15, 0.10))) assertEquals(share * 20_000, cell.w * cell.h, 0.01)
    }

    @Test fun fillsTheBoxWithoutOverlap() {
        for (c in cells) assertTrue(c.x >= -1e-9 && c.y >= -1e-9 && c.x + c.w <= 200 + 1e-6 && c.y + c.h <= 100 + 1e-6)
        for ((i, a) in cells.withIndex()) for (b in cells.drop(i + 1))
            assertTrue(a.x + a.w <= b.x + 1e-6 || b.x + b.w <= a.x + 1e-6 || a.y + a.h <= b.y + 1e-6 || b.y + b.h <= a.y + 1e-6)
    }

    @Test fun leavesOutWhatHasNoWeight() {
        assertTrue(Treemap.layout(listOf("a" to 0.0, "b" to Double.NaN), 10.0, 10.0).isEmpty())
        assertEquals(1, Treemap.layout(listOf("a" to 0.0, "b" to 3.0), 10.0, 10.0).size)
    }
}
