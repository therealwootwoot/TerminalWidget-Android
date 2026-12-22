package com.terminalwidget.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BookingsTest {
    private fun tx(date: String, type: String, sh: Double, px: Double, fee: Double = 0.0, cur: String = "USD", id: String = date + type) =
        Transaction(id, date, "NVDA", type, sh, px, fee, cur)

    @Test fun replay() {
        val l = listOf(
            tx("2025-01-10", "Kauf", 10.0, 100.0, 5.0),
            tx("2025-03-01", "Kauf", 10.0, 120.0, 5.0),
            tx("2025-06-01", "Verkauf", 5.0, 150.0, 2.0),
            tx("2025-07-01", "Kauf", 1.0, 1.0, 0.0, cur = "EUR"), // other currency: skipped
            tx("2025-08-01", "Dividende", 0.0, 10.0, 1.5),
        )
        val p = assertNotNull(Bookings.position(l, "nvda"))
        assertEquals(15.0, p.shares, 1e-9)
        assertEquals(2210.0 / 20, p.avgPrice, 1e-9)
        assertEquals((150 - 110.5) * 5 - 2, p.realized, 1e-9)
        assertEquals(1, p.skipped)
        assertEquals(listOf(Position("NVDA", 15.0, 110.5, "USD")), Bookings.positions(l))
    }

    @Test fun sellClampedAndRealizedStored() {
        val l = listOf(tx("2025-01-10", "Kauf", 2.0, 100.0))
        val s = Bookings.withRealized(l, tx("2025-02-01", "Verkauf", 2.0, 130.0, 1.0))
        assertEquals(59.0, s.realized, 1e-9)
        val p = Bookings.position(l + tx("2025-02-01", "Verkauf", 5.0, 130.0), "NVDA")!!
        assertTrue(p.clamped)
        assertEquals(0.0, p.shares)
    }

    @Test fun duplicates() {
        val l = listOf(tx("2025-01-10", "Kauf", 10.0, 100.0))
        assertTrue(Bookings.isDuplicate(l, tx("2025-01-10", "Kauf", 10.0, 100.4, id = "x")))
        assertFalse(Bookings.isDuplicate(l, tx("2025-01-10", "Kauf", 10.0, 101.0, id = "x")))
    }

    @Test fun years() {
        val fx = FxRates(mapOf("USD" to 1.25))
        val l = listOf(
            tx("2025-01-10", "Kauf", 10.0, 100.0, 5.0),
            tx("2025-06-01", "Verkauf", 5.0, 150.0, 2.0).copy(realized = 248.0),
            tx("2025-08-01", "Dividende", 0.0, 10.0, 1.5),
        )
        val y = Bookings.yearSummaries(l, fx, "EUR").single()
        assertEquals(2025, y.year)
        assertEquals(248.0 / 1.25, y.realized, 1e-9)
        assertEquals(8.0, y.dividendsGross, 1e-9)
        assertEquals(1.2, y.dividendTax, 1e-9)
        assertEquals(7.0 / 1.25, y.fees, 1e-9)
    }

    @Test fun monthlyDividendsAndPayers() {
        val fx = FxRates(mapOf("USD" to 1.25))
        val l = listOf(
            tx("2025-08-01", "Dividende", 0.0, 10.0, 1.5),
            tx("2025-08-20", "Dividende", 0.0, 5.0, 0.0),
            tx("2025-11-03", "Dividende", 0.0, 2.5, 0.0).copy(ticker = "MSFT"),
            tx("2024-08-01", "Dividende", 0.0, 99.0, 0.0),
        )
        val m = Bookings.monthlyDividends(l, fx, "EUR", 2025)
        assertEquals(13.5 / 1.25, m[7], 1e-9)
        assertEquals(2.5 / 1.25, m[10], 1e-9)
        assertEquals(0.0, m[0], 1e-9)
        val top = Bookings.topPayers(l, fx, "EUR", 2025)
        assertEquals(2, top.size)
        assertEquals("MSFT", top[1].first)
    }

    @Test fun unexplainedShares() {
        val pos = listOf(Position("NVDA", 40.0, 100.0, "USD"), Position("ABBN.SW", 40.0, 50.0, "CHF"), Position("SAP.DE", 5.0, 200.0, "EUR"))
        val l = listOf(tx("2025-01-10", "Kauf", 10.0, 100.0), tx("2025-02-10", "Kauf", 5.0, 100.0).copy(ticker = "SAP.DE"))
        val u = Analysis.unexplained(pos, l)
        assertEquals(2, u.size)
        assertEquals(30.0, u.first { it.ticker == "NVDA" }.shares, 1e-9)
        assertEquals(40.0, u.first { it.ticker == "ABBN.SW" }.shares, 1e-9)
    }

    @Test fun dates() {
        assertEquals("2025-11-24", Bookings.isoDate("24.11.2025"))
        assertEquals("2025-11-24", Bookings.isoDate("24.11.25"))
        assertEquals("2025-11-24", Bookings.isoDate("2025-11-24"))
        assertEquals("2025-01-04", Bookings.isoDate("4.1.2025"))
        assertEquals("", Bookings.isoDate("gestern"))
    }

    @Test fun desktopTransactionsJson() {
        val text = """[{"Id":"a","Date":"2025-01-10","Ticker":"nvda","Type":"Kauf","Shares":10,"Price":100,"Fee":5,"Currency":"USD","Realized":0,"Note":"","Broker":"IBKR","MarketPrice":0},
            {"Id":"b","Date":"2025-02-10","Ticker":"X","Type":"Einzahlung","Shares":0,"Price":1}]"""
        val l = StateCodec.decodeTransactions(text)!!
        assertEquals(1, l.size)
        assertEquals("NVDA", l[0].ticker)
        assertEquals("IBKR", l[0].broker)
        assertEquals(l, StateCodec.decodeTransactions(StateCodec.encodeTransactions(l)))
    }

    @Test fun csvGermanBroker() {
        val csv = "﻿Depot 123\n" +
            "Datum;Typ;ISIN;Name;Stück;Kurs;Gebühren;Währung\n" +
            "24.11.2025;Kauf;US67066G1040;NVIDIA;10;\"1.234,50\";4,90;EUR\n" +
            "25.11.2025;Verkauf;US67066G1040;NVIDIA;-5;1300;4,90;EUR\n" +
            "26.11.2025;Einzahlung;;;;;;EUR\n" +
            "27.11.2025;Ausschüttung;IE00B4L5Y983;ETF;;;;EUR\n"
        val t = CsvImport.parse(csv)
        assertEquals(';', t.delimiter)
        assertEquals("Datum", t.headers[0])
        val map = CsvImport.guessColumns(t.headers)
        assertEquals(2, map["Ident"])
        assertEquals(5, map["Price"])
        val rows = CsvImport.rows(t, map)
        assertEquals(4, rows.size)
        assertTrue(rows[2].cash); assertEquals(CashAccount.DEPOSIT, rows[2].type); assertFalse(rows[2].ok) // no amount
        assertEquals(Transaction.BUY, rows[0].type)
        assertEquals(1234.5, rows[0].price)
        assertEquals(4.9, rows[0].fee)
        assertEquals(5.0, rows[1].shares)
        assertTrue(rows[0].ok)
        assertFalse(rows[3].ok) // dividend without amount
        assertTrue(CsvImport.isIsin(rows[0].ident))
    }

    @Test fun csvEnglishAmountOnly() {
        val csv = "Trade Date,Action,Symbol,Quantity,Amount,Commission,Currency\n2025-03-01,BUY,AAPL,3,\"-603.00\",3,USD\n"
        val t = CsvImport.parse(csv)
        assertEquals(',', t.delimiter)
        val r = CsvImport.rows(t, CsvImport.guessColumns(t.headers)).single()
        assertEquals(200.0, r.price, 1e-9) // (603 - 3) / 3
        assertEquals("2025-03-01", r.date)
    }

    @Test fun numbers() {
        assertEquals(1234.56, CsvImport.number("1.234,56"))
        assertEquals(1234.56, CsvImport.number("1,234.56"))
        assertEquals(-12.5, CsvImport.number("-12,5"))
        assertEquals(12.0, CsvImport.number("12 EUR"))
        assertTrue(CsvImport.number("").isNaN())
    }

    @Test fun splitsMultiplyHoldingAndDivideAverage() {
        val l = listOf(
            tx("2024-01-10", "Kauf", 10.0, 600.0),
            tx("2024-06-10", "Kauf", 20.0, 120.0), // on the split date: already after the split
            tx("2024-09-01", "Verkauf", 30.0, 130.0),
        )
        val sp = listOf("2024-06-10" to 10.0)
        val p = assertNotNull(Bookings.position(l, "NVDA", sp))
        assertEquals(90.0, p.shares, 1e-9)
        assertEquals(70.0, p.avgPrice, 1e-9)
        assertEquals(1800.0, p.realized, 1e-9)
        assertEquals(1, p.splits)
        assertEquals(1800.0, Bookings.withRealized(l.dropLast(1), l.last(), sp).realized, 1e-9)
        // after the last booking, before the first one, and with nonsense ratios
        val one = l.take(1)
        assertEquals(listOf(Position("NVDA", 40.0, 150.0, "USD")), Bookings.positions(one, mapOf("NVDA" to listOf("2024-07-01" to 4.0))))
        assertEquals(10.0, Bookings.position(one, "NVDA", listOf("2023-01-01" to 10.0, "2024-02-01" to 0.0, "2024-03-01" to Double.NaN))!!.shares, 1e-9)
    }

    @Test fun rebuildKeepsHeldPositionWhenSplitsAreUnknown() {
        val held = Position("NVDA", 100.0, 60.0, "USD")
        val other = Position("SAP.DE", 1.0, 100.0, "EUR")
        val l = listOf(tx("2024-01-10", "Kauf", 10.0, 600.0))
        val splits = mapOf("NVDA" to listOf("2024-06-10" to 10.0))
        assertEquals(listOf(held, other), Bookings.rebuild(listOf(held, other), l, setOf("NVDA"), emptyMap(), setOf("NVDA")))
        assertEquals(listOf(other, Position("NVDA", 10.0, 600.0, "USD")), Bookings.rebuild(listOf(other), l, setOf("NVDA"), emptyMap(), setOf("NVDA")))
        assertEquals(listOf(other, Position("NVDA", 100.0, 60.0, "USD")), Bookings.rebuild(listOf(held.copy(shares = 10.0), other), l, setOf("nvda"), splits, emptySet()))
    }
}
