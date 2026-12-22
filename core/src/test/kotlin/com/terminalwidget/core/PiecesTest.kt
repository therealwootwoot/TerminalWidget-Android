package com.terminalwidget.core

import org.junit.Assert.*
import org.junit.Test

class PiecesTest {
    private fun rows(text: String) = Pieces.of(text).also { assertEquals(text, it.join()) }

    @Test fun oneRowPerElement() {
        assertEquals(listOf("""{"a":[1,2]}""", """{"b":"x,]\"}"}"""), rows("""[{"a":[1,2]},{"b":"x,]\"}"}]""").parts)
        assertEquals(listOf(""""SAP.DE":{"n":1}""", """"MSFT":{}"""), rows("""{"SAP.DE":{"n":1},"MSFT":{}}""").parts)
        assertTrue(rows("[]").parts.isEmpty())
        assertTrue(rows("{}").parts.isEmpty())
    }

    @Test fun everyTextComesBackUnchanged() {
        for (t in listOf("", "[", "{", "[ ]", "[1, 2 ]\n", "[1,]", "[,]", "[1]]", "[1],[2]", "[}", "[\"a]", "[\"\\\"]", "{\"a\\\\\":1,\"b\":2}", "main|Liste, eins\nx|[y]", "22-7"))
            rows(t)
        assertEquals(Pieces.TEXT, Pieces.of("[1],[2]").form)
    }

    @Test fun noRowIsTooLong() {
        val emoji = "a" + "\uD83D\uDE80".repeat(Pieces.LIMIT)
        for (t in listOf(emoji, "[\"$emoji\"]", "[" + "1,".repeat(400_000) + "1]")) {
            val p = rows(t)
            assertTrue(p.parts.all { it.length <= Pieces.LIMIT && !it.last().isHighSurrogate() })
        }
    }

    @Test fun realDataStaysIdentical() {
        val bookings = StateCodec.encodeTransactions(List(5) { Transaction("t$it", "2026-01-0${it + 1}", "SAP.DE", "Kauf", 1.5, 100.0 + it) })
        assertEquals(5, rows(bookings).parts.size)
        assertEquals(2, rows(StateCodec.encodeWatchlist(listOf("SAP.DE", "MSFT"))).parts.size)
    }
}
