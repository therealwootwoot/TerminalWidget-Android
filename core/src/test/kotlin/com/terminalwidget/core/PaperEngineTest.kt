package com.terminalwidget.core

import kotlinx.serialization.json.*
import kotlin.test.*

/** The vectors come from the desktop's own functions, see tools/engine-contract.ps1. */
class PaperEngineTest {
    private val contract = Json.parseToJsonElement(javaClass.getResource("/engine-contract-v1.json")!!.readText()).jsonObject
    private fun cases(name: String) = contract.getValue(name).jsonArray.map { it.jsonObject }.also { assertTrue(it.isNotEmpty()) }
    private fun JsonObject.n(k: String) = getValue(k).jsonPrimitive.double
    private fun JsonObject.b(k: String) = getValue(k).jsonPrimitive.boolean

    @Test fun contractVersion() = assertEquals(PaperEngine.CONTRACT, contract.getValue("version").jsonPrimitive.int)

    @Test fun optionModelMatchesDesktop() = cases("optionModel").forEach { c ->
        val leg = assertNotNull(PaperEngine.modelLeg(c.n("spot"), c.n("strike"), c.n("iv"), c.n("days").toInt(), c.b("put")))
        assertEquals(c.n("price"), leg.price, 1e-9)
        assertEquals(c.n("delta"), leg.delta, 1e-12)
        assertEquals(c.n("gamma"), leg.gamma, 1e-12)
        assertEquals(c.n("vega"), leg.vega, 1e-12)
        assertEquals(c.n("theta"), leg.theta, 1e-12)
    }

    @Test fun executionMatchesDesktop() = cases("execution").forEach { c ->
        val fill = PaperEngine.execution(c.getValue("side").jsonPrimitive.content, c.n("qty"), c.n("reference"), c.n("capacity"),
            c.n("slipPct"), c.n("spreadPct"), c.n("limit"))
        if (!c.b("ok")) assertNull(fill) else {
            assertEquals(c.n("fillQty"), fill!!.qty, 1e-12)
            assertEquals(c.n("fillPrice"), fill.price, 1e-12)
        }
    }

    @Test fun feeMatchesDesktop() = cases("fee").forEach { c ->
        assertEquals(c.n("fee"), PaperEngine.fee(c.n("value"), c.n("feeMin"), c.n("feePct"), c.n("fixedFee"), c.n("transactionPct"), c.n("multiplier")), 1e-9)
    }

    @Test fun balanceMatchesDesktop() = cases("balance").forEach { c ->
        val b = c.getValue("book").jsonObject
        val book = PaperEngine.Book(b.n("Start"), b.n("Cash"), b.getValue("Positions").jsonArray.map { it.jsonObject }
            .map { PaperEngine.Position(it.getValue("Symbol").jsonPrimitive.content, it.n("Shares"), it.n("Avg")) })
        val r = PaperEngine.balance(book, c.getValue("prices").jsonObject.mapValues { it.value.jsonPrimitive.double })
        for ((key, value) in mapOf("equity" to r.equity, "gross" to r.gross, "net" to r.net, "collateral" to r.collateral,
            "available" to r.available, "realized" to r.realized, "unrealized" to r.unrealized, "netPnl" to r.netPnl)) assertEquals(c.n(key), value, 1e-9, key)
        assertEquals(c.b("marginViolation"), r.marginViolation)
        assertEquals(c.getValue("missing").jsonArray.map { it.jsonPrimitive.content }, r.missing)
    }

    @Test fun quoteErrorsMatchDesktop() = cases("quoteError").forEach { c ->
        assertEquals(c.getValue("error").jsonPrimitive.content,
            PaperEngine.quoteError(c.n("price"), c.n("asOf").toLong(), c.n("now").toLong(), c.n("maxAge").toLong(), c.b("tradable")).orEmpty())
    }

    @Test fun impliedVolatilityInvertsTheModel() {
        for (c in cases("optionModel").filter { it.n("vega") > 1e-3 }) {
            val iv = PaperEngine.impliedVolatility(c.n("price"), c.n("spot"), c.n("strike"), c.n("days").toInt(), c.b("put"))
            assertEquals(c.n("iv"), assertNotNull(iv), 1e-5)
        }
        assertNull(PaperEngine.impliedVolatility(5.0, 100.0, 90.0, 30, false)) // below intrinsic value
        assertNull(PaperEngine.impliedVolatility(5.0, 100.0, 100.0, 0, false)) // expires today
        assertNull(PaperEngine.impliedVolatility(Double.NaN, 100.0, 100.0, 30, false))
    }
}
