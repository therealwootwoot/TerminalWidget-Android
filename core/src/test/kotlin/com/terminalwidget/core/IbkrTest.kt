package com.terminalwidget.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IbkrTest {
    private val xml = """
<FlexQueryResponse queryName="TW" type="AF"><FlexStatements count="1">
<FlexStatement accountId="U0000001" fromDate="20260101" toDate="20261127">
<AccountInformation accountId="U0000001" currency="EUR"/>
<Trades>
<Trade assetCategory="STK" symbol="MSFT" listingExchange="NASDAQ" currency="USD" fxRateToBase="0.9" tradeDate="20260302" dateTime="20260302;101500" buySell="BUY" quantity="10" tradePrice="400" ibCommission="-0.9" ibCommissionCurrency="EUR" taxes="0" tradeID="1001" levelOfDetail="EXECUTION"/>
<Trade assetCategory="STK" symbol="MSFT" listingExchange="NASDAQ" currency="USD" tradeDate="20260302" buySell="BUY" quantity="10" tradePrice="400" levelOfDetail="ORDER"/>
<Trade assetCategory="STK" symbol="MSFT" listingExchange="NASDAQ" currency="USD" tradeDate="20260601" buySell="SELL" quantity="-4" tradePrice="450" ibCommission="-1" ibCommissionCurrency="USD" tradeID="1002" levelOfDetail="EXECUTION"/>
<Trade assetCategory="STK" symbol="SAP" listingExchange="IBIS" currency="EUR" tradeDate="20260401" buySell="BUY" quantity="2" tradePrice="200" ibCommission="-1.25" ibCommissionCurrency="EUR" tradeID="1003" levelOfDetail="EXECUTION"/>
<Trade assetCategory="STK" symbol="SAP" listingExchange="IBIS" currency="EUR" tradeDate="20260401" buySell="BUY (Ca.)" quantity="2" tradePrice="200" tradeID="1004" levelOfDetail="EXECUTION"/>
<Trade assetCategory="OPT" symbol="MSFT  261218C00500000" currency="USD" tradeDate="20260401" buySell="BUY" quantity="1" tradePrice="5" tradeID="1005" levelOfDetail="EXECUTION"/>
</Trades>
<CashTransactions>
<CashTransaction type="Dividends" symbol="MSFT" currency="USD" settleDate="20260610" amount="5.46" transactionID="2001" levelOfDetail="DETAIL"/>
<CashTransaction type="Withholding Tax" symbol="MSFT" currency="USD" settleDate="20260610" amount="-0.82" transactionID="2002" levelOfDetail="DETAIL"/>
<CashTransaction type="Dividends" symbol="MSFT" currency="USD" settleDate="20260610" amount="5.46" levelOfDetail="SUMMARY"/>
<CashTransaction type="Deposits/Withdrawals" currency="EUR" settleDate="20260201" amount="5000" transactionID="2003" levelOfDetail="DETAIL"/>
<CashTransaction type="Broker Interest Received" currency="EUR" settleDate="20260705" amount="1.1" transactionID="2004" levelOfDetail="DETAIL"/>
</CashTransactions>
<OpenPositions><OpenPosition assetCategory="STK" symbol="MSFT" listingExchange="NASDAQ" position="6" costBasisMoney="2400.6" currency="USD" levelOfDetail="SUMMARY"/></OpenPositions>
</FlexStatement></FlexStatements></FlexQueryResponse>
""".trimIndent()
    private val flex = Ibkr.parseReport(xml)

    @Test fun urlsAndAnswers() {
        assertEquals("https://ndcdyn.interactivebrokers.com/AccountManagement/FlexWebService/SendRequest?t=123456789012&q=42&v=3", Ibkr.flexUrl(true, " 123456789012 ", "42"))
        assertTrue(Ibkr.flexUrl(false, "1", "7").endsWith("/GetStatement?t=1&q=7&v=3"))
        val s = Ibkr.step("<FlexStatementResponse><Status>Success</Status><ReferenceCode>123</ReferenceCode><url>https://example.org/x</url></FlexStatementResponse>", send = true)
        assertEquals(FlexAction.GET, s.action); assertEquals("123", s.reference)
        assertEquals(FlexAction.RETRY, Ibkr.step("<FlexStatementResponse><Status>Warn</Status><ErrorCode>1019</ErrorCode></FlexStatementResponse>", false).action)
        assertEquals(FlexAction.FAIL, Ibkr.step("<FlexStatementResponse><Status>Warn</Status><ErrorCode>1019</ErrorCode></FlexStatementResponse>", false, attempt = 8).action)
        assertEquals(20, Ibkr.step("<FlexStatementResponse><Status>Fail</Status><ErrorCode>1018</ErrorCode></FlexStatementResponse>", true).waitSec)
        val f = Ibkr.step("<FlexStatementResponse><Status>Fail</Status><ErrorCode>1012</ErrorCode><ErrorMessage>Token has expired.</ErrorMessage></FlexStatementResponse>", true)
        assertEquals(FlexAction.FAIL, f.action); assertTrue(f.message.contains("abgelaufen"))
        assertEquals(FlexAction.DONE, Ibkr.step(xml, false).action)
        assertEquals(FlexAction.FAIL, Ibkr.step("<html>maintenance", false).action)
    }

    @Test fun refusesDtd() {
        assertNull(Ibkr.document("<!DOCTYPE x [<!ENTITY a \"b\">]><x>&a;</x>"))
        assertFalse(Ibkr.parseReport("<other/>").ok)
    }

    @Test fun datesAndSymbols() {
        assertEquals("2026-03-02", Ibkr.date("20260302;101500"))
        assertEquals("2026-03-02", Ibkr.date("2026-03-02, 10:15:00"))
        assertEquals("", Ibkr.date("03/02/2026"))
        assertEquals("2026-02-03", Ibkr.date("03/02/2026", dayFirst = true))
        assertEquals("SOFI", Ibkr.symbol("SOFI", "", "USD"))
        assertEquals("ABBN.SW", Ibkr.symbol("ABBN", "", "CHF"))
        assertEquals("", Ibkr.symbol("SAP", "", "EUR"))
        assertEquals("2026-03-02", Ibkr.date("03/02/2026", dayFirst = false))
        assertEquals("2026-12-09", Ibkr.date("09/12/2026;004912", dayFirst = true))
        assertEquals("2026-12-31", Ibkr.date("12/31/2026"))
        assertEquals("2026-12-09", Ibkr.date("09.12.2026"))
        assertEquals("2025-12-09", Ibkr.date("09-Dec-25"))
        assertEquals(true, Ibkr.slashOrder("<X fromDate=\"31/01/2026\" toDate=\"09/12/2026\"/>"))
        assertEquals(false, Ibkr.slashOrder("<X fromDate=\"01/31/2026\"/>"))
        assertEquals("", Ibkr.date("20261340"))
        assertEquals("BRK-B", Ibkr.symbol("BRK B", "NYSE"))
        assertEquals("SAP.DE", Ibkr.symbol("SAP", "IBIS"))
        assertEquals("BP.L", Ibkr.symbol("BP.", "LSE"))
        assertEquals("0005.HK", Ibkr.symbol("5", "SEHK"))
        assertEquals("", Ibkr.symbol("X", "UNKNOWN"))
    }

    @Test fun tradesDividendsCash() {
        assertTrue(flex.ok)
        assertEquals(3, flex.trades.size)
        val buy = flex.trades[0]
        assertEquals(Transaction.BUY, buy.type); assertEquals(10.0, buy.shares, 0.0); assertEquals(1.0, buy.fee, 1e-4)
        assertEquals(Transaction.SELL, flex.trades[1].type); assertEquals(4.0, flex.trades[1].shares, 0.0)
        assertTrue(flex.trades.none { it.ident == "SAP" })
        assertEquals(1, flex.skipped["OPT"])
        val d = flex.trades[2]
        assertEquals(Transaction.DIVIDEND, d.type); assertEquals(5.46, d.price, 1e-9); assertEquals(0.82, d.fee, 1e-9)
        assertEquals("C2001,C2002", d.ids.joinToString(","))
        assertEquals(2, flex.cash.size)
        assertEquals("Einzahlung", flex.cash[0].kind); assertEquals("Zinsen", flex.cash[1].kind)
    }

    @Test fun stalePreviewAndRepeatedRowsPreserveDistinctFills() {
        val first = flex.trades.first()
        val cash = flex.cash.first()
        val ids = Ibkr.ImportIds(listOf(Ibkr.toTransaction(first, "MSFT", "a")), listOf(Ibkr.toCashEntry(cash, "b")))
        assertFalse(ids.accept(first.ids))
        assertFalse(ids.accept(cash.ids))
        assertTrue(ids.accept(flex.trades[1].ids))
        assertFalse(ids.accept(flex.trades[1].ids))
        assertFalse(ids.accept(emptyList()))
    }

    @Test fun knownRows() {
        val tx = listOf(Transaction("a", "", "", "", 0.0, 0.0, note = Ibkr.note(flex.trades[0])), Transaction("b", "", "", "", 0.0, 0.0, note = Ibkr.note(flex.trades[2])),
            Transaction("c", "", "", "", 0.0, 0.0, note = "IBKR #" + flex.cash[0].ids.joinToString(",")))
        val again = Ibkr.parseReport(xml, Ibkr.knownIds(tx))
        assertEquals(1, again.trades.count { !it.known })
        assertEquals(0, again.trades.count { it.type == Transaction.DIVIDEND })
        assertEquals(1, again.cash.count { it.known })
        assertEquals(3, again.known)
    }

    @Test fun lateTaxCorrection() {
        val r = Ibkr.parseReport("<FlexQueryResponse><FlexStatements><FlexStatement accountId=\"U1\"><CashTransactions><CashTransaction type=\"Withholding Tax\" symbol=\"MSFT\" currency=\"USD\" settleDate=\"20260710\" amount=\"-0.10\" transactionID=\"9\"/></CashTransactions></FlexStatement></FlexStatements></FlexQueryResponse>")
        assertEquals(0, r.trades.size)
        assertEquals("Gebühr", r.cash[0].kind); assertEquals(-0.1, r.cash[0].amount, 1e-9)
    }

    @Test fun planKeepsPartialFills() {
        assertEquals(3, Ibkr.plan(flex, emptyList(), emptyMap()).count { it.use })
        val manual = Transaction("m", "2026-03-02", "MSFT", Transaction.BUY, 10.0, 400.0, currency = "USD")
        assertEquals(PlanState.DUP, Ibkr.plan(flex, listOf(manual), emptyMap())[0].state)
        assertEquals(PlanState.NEW, Ibkr.plan(flex, listOf(manual.copy(note = "IBKR #T999")), emptyMap())[0].state)
        assertEquals("MSF.DE", Ibkr.plan(flex, emptyList(), mapOf("MSFT@NASDAQ" to "MSF.DE"))[0].symbol)
    }

    @Test fun compareAndTarget() {
        val tx = flex.trades.map { Transaction(it.ids[0], it.date, it.ident, it.type, it.shares, it.price, it.fee, it.currency) }
        val cmp = Ibkr.compare(flex.positions, tx) { Ibkr.symbol(it.ident, it.exchange) }
        assertEquals(1, cmp.size); assertTrue(cmp[0].ok)
        assertEquals(4.0, Ibkr.compare(flex.positions, listOf(tx[0])) { it.ident }[0].diff, 1e-9)
        val t = Ibkr.targetPositions(flex.positions, emptyMap())
        assertEquals(6.0, t.map["MSFT"]!!.shares, 0.0); assertEquals(400.1, t.map["MSFT"]!!.avgPrice, 1e-4)
        assertEquals(1, Ibkr.targetPositions(listOf(FlexPosition("A", "NYSE", "", -1.0, -5.0, "USD")), emptyMap()).skipped.size)
    }

    @Test fun newestDayPositions() {
        fun st(acc: String, day: String, qty: Int) = "<FlexStatement accountId='$acc' fromDate='$day' toDate='$day'><OpenPositions>" +
            (if (qty != 0) "<OpenPosition assetCategory='STK' symbol='MSFT' listingExchange='NASDAQ' position='$qty' costBasisMoney='100' currency='USD' levelOfDetail='SUMMARY'/>" else "") + "</OpenPositions></FlexStatement>"
        val r = Ibkr.parseReport("<FlexQueryResponse><FlexStatements>" + st("U1", "20261202", 15) + st("U1", "20261201", 15) + st("U2", "20261201", 3) + "</FlexStatements></FlexQueryResponse>")
        assertEquals(2, r.positions.size)
        assertEquals(18.0, Ibkr.targetPositions(r.positions, emptyMap()).map["MSFT"]!!.shares, 0.0)
        assertEquals(0, Ibkr.parseReport("<FlexQueryResponse><FlexStatements>" + st("U1", "20261201", 15) + st("U1", "20261202", 0) + "</FlexStatements></FlexQueryResponse>").positions.size)
    }

    @Test fun fxConversionsSkipped() {
        val r = Ibkr.parseReport("<FlexQueryResponse><FlexStatements><FlexStatement accountId='U1' fromDate='20261204' toDate='20261204'><Trades>" +
            "<Trade assetCategory='CASH' symbol='EUR.USD' buySell='SELL' quantity='-13.1' tradePrice='1.08' currency='USD' tradeDate='20261204' tradeID='9' levelOfDetail='EXECUTION'/>" +
            "<Trade assetCategory='STK' symbol='EVRL' buySell='BUY' quantity='10' tradePrice='1.4182' currency='USD' ibCommission='-0.14185' ibCommissionCurrency='USD' tradeDate='20261204' tradeID='10' isin='US0000000001' levelOfDetail='EXECUTION'/>" +
            "</Trades></FlexStatement></FlexStatements></FlexQueryResponse>")
        assertEquals(1, r.trades.size)
        assertEquals("EVRL", r.trades[0].ident); assertEquals("US0000000001", r.trades[0].isin); assertEquals("T10", r.trades[0].ids[0])
        assertEquals(1, r.skipped["Devisen (nur Umrechnung)"])
    }
}
