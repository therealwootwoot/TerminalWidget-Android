package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StateCodecTest {
    @Test fun readsDesktopPortfolio() {
        // as written by Save-JsonState on Windows: BOM, extra fields, a zero position
        val text = "﻿" + """{
          "nvda": {"Ticker":"NVDA","Shares":12,"AvgPrice":95.5,"Currency":"USD","BuyAmount":1146,"TargetAvg":0},
          "ABBN.SW": {"Shares":"20","AvgPrice":"41,20","Currency":"chf"},
          "OLD": {"Shares":0,"AvgPrice":1,"Currency":"EUR"},
          "SAP.DE": {"Shares":3,"AvgPrice":180,"Currency":""}
        }"""
        val p = StateCodec.decodePositions(text)!!
        assertEquals(listOf("NVDA", "ABBN.SW", "SAP.DE"), p.map { it.ticker })
        assertEquals(41.2, p[1].avgPrice, 1e-9)
        assertEquals("CHF", p[1].currency)
        assertEquals("EUR", p[2].currency)
    }

    @Test fun positionsRoundTrip() {
        val l = listOf(Position("NVDA", 1.5, 100.25, "USD"), Position("SAP.DE", 3.0, 180.0, "EUR"))
        assertEquals(l, StateCodec.decodePositions(StateCodec.encodePositions(l)))
    }

    @Test fun watchlist() {
        assertEquals(listOf("NVDA", "MSFT"), StateCodec.decodeWatchlist("""[" nvda","MSFT","nvda",""]"""))
        assertNull(StateCodec.decodeWatchlist("{}"))
        assertEquals(
            listOf("NVDA", "ABBN.SW"),
            StateCodec.watchlistFromDesktopConfig("""{"Theme":"Dark","Watchlist":["NVDA","ABBN.SW"]}"""),
        )
        assertNull(StateCodec.watchlistFromDesktopConfig("""{"Theme":"Dark"}"""))
    }

    @Test fun quotesAndFxRoundTrip() {
        val q = listOf(Quote("NVDA", "NVIDIA", "USD", 120.0, 118.0, "NMS", 5, listOf(1.0, 2.0)), Quote("X", "X", "EUR", 1.0, null))
        assertEquals(q, StateCodec.decodeQuotes(StateCodec.encodeQuotes(q)))
        val fx = StateCodec.decodeFx(StateCodec.encodeFx(FxRates(mapOf("USD" to 1.1))))
        assertEquals(1.1, fx.rate("USD"))
        assertEquals(1.0, fx.rate("EUR"))
    }
}
