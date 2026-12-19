package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals

class BarIndexTest {
    @Test fun mapsTouchToBar() {
        assertEquals(0, Drawings.barIndexAt(6f, 6f, 300f, 101))
        assertEquals(50, Drawings.barIndexAt(156f, 6f, 300f, 101))
        assertEquals(100, Drawings.barIndexAt(306f, 6f, 300f, 101))
    }

    @Test fun clampsOutsideAndDegenerate() {
        assertEquals(0, Drawings.barIndexAt(-50f, 6f, 300f, 101))
        assertEquals(100, Drawings.barIndexAt(900f, 6f, 300f, 101))
        assertEquals(0, Drawings.barIndexAt(100f, 6f, 300f, 1))
        assertEquals(0, Drawings.barIndexAt(100f, 6f, 0f, 50))
    }
}
