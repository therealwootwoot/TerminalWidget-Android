package com.terminalwidget.core

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.StringReader
import java.net.URLEncoder
import java.time.LocalDate
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.abs
import kotlin.math.max
import org.xml.sax.InputSource

/** One booking row of a Flex report (trade or grouped dividend). */
data class FlexTrade(
    val ids: List<String>,
    val date: String,
    val ident: String,
    val exchange: String,
    val isin: String,
    val type: String,
    val shares: Double,
    val price: Double,
    val fee: Double,
    val currency: String,
    val note: String = "",
    val known: Boolean = false,
)

/** Cash movement of a Flex report. The app has no cash account, so these are only counted. */
data class FlexCash(val ids: List<String>, val date: String, val kind: String, val amount: Double, val currency: String, val text: String, val known: Boolean)

data class FlexPosition(val ident: String, val exchange: String, val isin: String, val shares: Double, val costBasis: Double, val currency: String)

data class FlexReport(
    val ok: Boolean,
    val error: String = "",
    val accounts: List<String> = emptyList(),
    val from: String = "",
    val to: String = "",
    val trades: List<FlexTrade> = emptyList(),
    val cash: List<FlexCash> = emptyList(),
    val positions: List<FlexPosition> = emptyList(),
    val skipped: Map<String, Int> = emptyMap(),
    val warnings: List<String> = emptyList(),
    val hasTrades: Boolean = false,
    val hasCash: Boolean = false,
    val hasPositions: Boolean = false,
    val known: Int = 0,
)

enum class FlexAction { GET, RETRY, DONE, FAIL }
data class FlexStep(val action: FlexAction, val reference: String = "", val waitSec: Int = 0, val message: String = "")

enum class PlanState(val label: String) { NEW(tr("neu")), KNOWN(tr("schon importiert")), DUP(tr("ähnliche Buchung vorhanden")), NOSYM(tr("Symbol fehlt")) }
data class PlanRow(val item: FlexTrade, val symbol: String, val state: PlanState) { val use get() = state == PlanState.NEW }

enum class CashPlanState(val label: String) { NEW(tr("neu")), KNOWN(tr("schon importiert")), DUP(tr("ähnlicher Eintrag vorhanden")), OFF(tr("Cash-Konto nicht gewählt")) }
data class CashPlanRow(val item: FlexCash, val state: CashPlanState) { val use get() = state == CashPlanState.NEW }

data class TargetPositions(val map: Map<String, Position>, val skipped: List<String>)
data class PositionCheck(val ticker: String, val ibkr: Double, val app: Double, val ok: Boolean) { val diff get() = app - ibkr }

/**
 * IBKR Flex Web Service import (desktop v12.2, core/08-Import.ps1). Read-only:
 * the Flex service only creates and returns reports, it cannot trade.
 */
object Ibkr {
    const val BROKER = "IBKR"

    /** Fixed host on purpose: a URL inside a response is ignored, so the token never goes anywhere else. */
    fun flexUrl(send: Boolean, token: String, reference: String): String {
        val name = if (send) "SendRequest" else "GetStatement"
        fun e(s: String) = URLEncoder.encode(s.trim(), "UTF-8")
        return "https://ndcdyn.interactivebrokers.com/AccountManagement/FlexWebService/$name?t=${e(token)}&q=${e(reference)}&v=3"
    }

    fun validToken(t: String) = Regex("^[A-Za-z0-9]{6,}$").matches(t.trim())
    fun validQuery(q: String) = Regex("^\\d{3,}$").matches(q.trim())

    /** XML without DTDs or external references; null when it is not XML. */
    fun document(text: String?): Document? {
        val t = text?.trim()?.trimStart('﻿') ?: return null
        if (t.isEmpty()) return null
        return runCatching {
            val f = DocumentBuilderFactory.newInstance()
            runCatching { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { f.setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { f.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            f.isExpandEntityReferences = false
            f.isNamespaceAware = false
            if (t.contains("<!DOCTYPE", ignoreCase = true)) return null
            f.newDocumentBuilder().parse(InputSource(StringReader(t)))
        }.getOrNull()
    }

    fun errorText(code: String, message: String = ""): String {
        val t = when (code) {
            "1012" -> tr("Der Token ist abgelaufen. Im Client Portal einen neuen erzeugen (Gültigkeit bis 1 Jahr wählbar).")
            "1013" -> tr("IBKR lehnt diese Internet-Adresse ab (IP-Beschränkung des Tokens).")
            "1014" -> tr("Die Query-ID ist ungültig.")
            "1015" -> tr("Der Token ist ungültig.")
            "1018" -> tr("Zu viele Abrufe. Bitte eine Minute warten.")
            else -> tr("IBKR meldet: {0}", message)
        }
        return if (code.isNotEmpty()) tr("{0} (Code {1})", t, code) else t
    }

    private val RETRY_CODES = setOf("1001", "1004", "1005", "1006", "1007", "1008", "1009", "1018", "1019", "1021")

    /** What to do with an answer of the Send or Get phase (Get-FlexStep). */
    fun step(text: String?, send: Boolean, attempt: Int = 1, maxAttempts: Int = 8): FlexStep {
        val fail = FlexStep(FlexAction.FAIL, message = tr("Unerwartete Antwort von IBKR (kein XML)."))
        val doc = document(text) ?: return fail
        val root = doc.documentElement
        if (root.tagName == "FlexQueryResponse") return if (!send) FlexStep(FlexAction.DONE) else fail
        if (root.tagName != "FlexStatementResponse") return FlexStep(FlexAction.FAIL, message = tr("Unerwartete Antwort von IBKR."))
        fun v(n: String) = child(root, n)?.textContent?.trim().orEmpty()
        if (v("Status") == "Success" && send) {
            val ref = v("ReferenceCode")
            return if (Regex("^\\d+$").matches(ref)) FlexStep(FlexAction.GET, ref, 3) else fail
        }
        val code = v("ErrorCode")
        val msg = errorText(code, v("ErrorMessage"))
        if (code in RETRY_CODES && attempt < maxAttempts) return FlexStep(FlexAction.RETRY, waitSec = if (code == "1018") 20 else 5, message = msg)
        return FlexStep(FlexAction.FAIL, message = msg)
    }

    private val MONTHS = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")

    /**
     * Any date format a Flex query can be set to, optionally with a time: yyyyMMdd, yyyy-MM-dd,
     * dd.MM.yyyy, dd-MMM-yy(yy) and the slash formats. A slash date whose order cannot be told
     * (both parts <= 12) needs [dayFirst]; without it the result is "".
     */
    fun date(text: String?, dayFirst: Boolean? = null): String {
        val t = text?.trim().orEmpty()
        fun ok(y: Int, m: Int, d: Int) = runCatching { LocalDate.of(y, m, d).toString() }.getOrDefault("")
        fun year(y: String) = if (y.length == 2) 2000 + y.toInt() else y.toInt()
        Regex("^(\\d{4})-?(\\d{2})-?(\\d{2})($|[;, T])").find(t)?.let { m ->
            return ok(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }
        Regex("^(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4}|\\d{2})($|[;, T])").find(t)?.let { m ->
            return ok(year(m.groupValues[3]), m.groupValues[2].toInt(), m.groupValues[1].toInt())
        }
        Regex("^(\\d{1,2})[- ]([A-Za-z]{3})[- ](\\d{4}|\\d{2})($|[;, T])").find(t)?.let { m ->
            val mo = MONTHS.indexOf(m.groupValues[2].uppercase()) + 1
            return if (mo == 0) "" else ok(year(m.groupValues[3]), mo, m.groupValues[1].toInt())
        }
        Regex("^(\\d{1,2})[/-](\\d{1,2})[/-](\\d{4}|\\d{2})($|[;, T])").find(t)?.let { m ->
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt(); val y = year(m.groupValues[3])
            return when {
                a > 12 -> ok(y, b, a)
                b > 12 -> ok(y, a, b)
                dayFirst == true -> ok(y, b, a)
                dayFirst == false -> ok(y, a, b)
                else -> ""
            }
        }
        return ""
    }

    /** Order of slash dates in a report: true = day first, false = month first, null = no slash dates. */
    fun slashOrder(text: String): Boolean? {
        val all = Regex("\"(\\d{1,2})[/-](\\d{1,2})[/-](\\d{2,4})").findAll(text).toList()
        if (all.isEmpty()) return null
        if (all.any { it.groupValues[1].toInt() > 12 }) return true
        if (all.any { it.groupValues[2].toInt() > 12 }) return false
        return true // only ambiguous dates: the European order, flagged in the report's warnings
    }

    /** Main exchange per currency, for reports without the listing exchange (EUR is ambiguous: none). */
    private val HOME = mapOf(
        "USD" to "NASDAQ", "CHF" to "EBS", "GBP" to "LSE", "CAD" to "TSE", "HKD" to "SEHK", "AUD" to "ASX",
        "JPY" to "TSEJ", "SEK" to "SFB", "DKK" to "CPH", "NOK" to "OSE",
    )

    private val US = setOf("NASDAQ", "NYSE", "ARCA", "AMEX", "BATS", "IEX", "PINK")
    private val SUFFIX = mapOf(
        "IBIS" to ".DE", "IBIS2" to ".DE", "FWB" to ".F", "FWB2" to ".F", "SWB" to ".SG", "SWB2" to ".SG", "GETTEX" to ".MU", "GETTEX2" to ".MU", "VSE" to ".VI", "EBS" to ".SW",
        "LSE" to ".L", "LSEETF" to ".L", "AEB" to ".AS", "SBF" to ".PA", "BVME" to ".MI", "BVME.ETF" to ".MI", "BM" to ".MC", "SFB" to ".ST", "CPH" to ".CO", "OSE" to ".OL", "HEX" to ".HE",
        "ENEXT.BE" to ".BR", "BVL" to ".LS", "TSE" to ".TO", "VENTURE" to ".V", "TSEJ" to ".T", "SEHK" to ".HK", "ASX" to ".AX",
    )

    /** IBKR symbol + listing exchange -> Yahoo symbol; "" when the exchange is unknown. */
    fun symbol(symbol: String, exchange: String, currency: String = ""): String {
        val s = symbol.trim()
        var x = exchange.trim().uppercase()
        if (s.isEmpty()) return ""
        // queries without the "Listing Exchange" field: the trading currency names the home market
        if (x.isEmpty()) x = HOME[currency.trim().uppercase()] ?: return ""
        if (x in US) return s.uppercase().replace(Regex("[ .]"), "-")
        val suf = SUFFIX[x] ?: return ""
        var r = s.trimEnd('.').uppercase().replace(Regex("[ .]"), "-")
        if (x == "SEHK" && Regex("^\\d{1,3}$").matches(r)) r = r.padStart(4, '0')
        return r + suf
    }

    fun key(ident: String, exchange: String) = "$ident@$exchange".uppercase()
    fun key(t: FlexTrade) = key(t.ident, t.exchange)
    fun key(p: FlexPosition) = key(p.ident, p.exchange)

    /** Ids of rows imported earlier, read from the notes ("IBKR #T123,C456"). */
    fun knownIds(transactions: List<Transaction>, cash: List<CashEntry> = emptyList()): Set<String> {
        val out = HashSet<String>()
        val re = Regex("IBKR #([A-Za-z0-9,._:|-]+)")
        (transactions.map { it.note } + cash.map { it.note }).forEach { n -> re.find(n)?.groupValues?.get(1)?.split(',')?.filter { it.isNotEmpty() }?.let(out::addAll) }
        return out
    }

    /** Recheck a preview against persisted IDs and earlier rows of this same import. */
    class ImportIds(transactions: List<Transaction>, cash: List<CashEntry>) {
        private val seen = knownIds(transactions, cash).toMutableSet()

        fun accept(ids: List<String>): Boolean {
            if (ids.isEmpty() || ids.any { it.isBlank() || it in seen }) return false
            seen.addAll(ids)
            return true
        }
    }

    fun note(c: FlexCash): String = "IBKR #" + c.ids.joinToString(",") + if (c.text.isNotBlank()) " - ${c.text.trim()}" else ""

    /** Cash rows of the preview (Get-IbkrImportPlan). Look-alike check only against entries without an IBKR id. */
    fun cashPlan(report: FlexReport, existing: List<CashEntry>, withCash: Boolean): List<CashPlanRow> {
        val manual = existing.filterNot { it.note.contains("IBKR #") }
        return report.cash.map { c ->
            val state = when {
                c.known -> CashPlanState.KNOWN
                !withCash -> CashPlanState.OFF
                manual.any { it.date == c.date && it.kind == c.kind && abs(it.amount - c.amount) < 0.005 } -> CashPlanState.DUP
                else -> CashPlanState.NEW
            }
            CashPlanRow(c, state)
        }
    }

    fun toCashEntry(c: FlexCash, id: String) = CashEntry(id, c.date, c.kind, c.amount, c.currency, note(c))

    fun note(t: FlexTrade): String = "IBKR #" + t.ids.joinToString(",") + if (t.note.isNotBlank()) " - ${t.note}" else ""

    private fun child(el: Element, name: String): Element? {
        var n = el.firstChild
        while (n != null) { if (n is Element && n.tagName == name) return n; n = n.nextSibling }
        return null
    }

    private fun children(el: Element, path: String): List<Element> {
        val parts = path.split('/')
        var cur = listOf(el)
        for (p in parts) cur = cur.flatMap { c ->
            val out = ArrayList<Element>()
            var n = c.firstChild
            while (n != null) { if (n is Element && n.tagName == p) out.add(n); n = n.nextSibling }
            out
        }
        return cur
    }

    private fun Element.a(n: String) = getAttribute(n).orEmpty()
    private fun Element.num(n: String) = a(n).replace(",", "").trim().toDoubleOrNull() ?: 0.0
    private fun Element.first(vararg n: String) = n.map { a(it).trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()

    private data class Raw(val ids: List<String>, val date: String, val ident: String, val exchange: String, val isin: String, val type: String,
                           val shares: Double, val price: Double, val fee: Double, val currency: String, val note: String, val known: Boolean, var cancelled: Boolean = false)
    private data class Div(val id: String, val date: String, val ident: String, var exchange: String, val isin: String, val currency: String, val gross: Double, val tax: Double)

    /** An Activity Flex Query result (XML) -> bookings, cash movements and open positions (ConvertFrom-FlexReport). */
    fun parseReport(text: String?, knownIds: Set<String> = emptySet()): FlexReport {
        val doc = document(text)
        val order = slashOrder(text.orEmpty())
        fun dt(v: String?) = date(v, order)
        if (doc == null || doc.documentElement.tagName != "FlexQueryResponse") return FlexReport(false, tr("Das ist kein IBKR-Flex-Bericht im XML-Format."))
        val nodes = doc.getElementsByTagName("FlexStatement")
        val statements = (0 until nodes.length).map { nodes.item(it) as Element }
        if (statements.isEmpty()) return FlexReport(false, tr("Der Bericht enthält keinen Kontoauszug."))
        val accounts = ArrayList<String>()
        var from = ""; var to = ""
        var hasTrades = false; var hasCash = false; var hasPositions = false
        val skipped = LinkedHashMap<String, Int>()
        fun skip(why: String) { skipped[why] = (skipped[why] ?: 0) + 1 }
        val warnings = ArrayList<String>()
        val seen = HashMap<String, Int>()
        fun makeId(prefix: String, raw: String, content: String): String {
            if (raw.isNotEmpty()) return prefix + raw.replace(Regex("[^A-Za-z0-9._-]"), "")
            val base = prefix + "x" + content.replace(Regex("[^A-Za-z0-9._:|-]"), "")
            val n = (seen[base] ?: 0) + 1
            seen[base] = n
            return if (n > 1) "$base-$n" else base
        }
        fun inv(d: Double): String = if (d == Math.floor(d) && abs(d) < 1e15) d.toLong().toString() else d.toString()
        val trades = ArrayList<Raw>()
        val cancels = ArrayList<Raw>()
        val cash = ArrayList<FlexCash>()
        val positions = ArrayList<FlexPosition>()
        val divRows = ArrayList<Div>()
        val knownDiv = HashSet<String>()
        var badDates = 0
        val newest = HashMap<String, String>()
        for (st in statements) {
            val acc = st.a("accountId"); val t = dt(st.a("toDate"))
            if (newest[acc] == null || t > newest[acc]!!) newest[acc] = t
        }
        for (st in statements) {
            val acc = st.a("accountId")
            if (acc.isNotEmpty() && acc !in accounts) accounts.add(acc)
            val f = dt(st.a("fromDate")); val t = dt(st.a("toDate"))
            if (f.isNotEmpty() && (from.isEmpty() || f < from)) from = f
            if (t.isNotEmpty() && t > to) to = t
            if (child(st, "Trades") != null) hasTrades = true
            if (child(st, "CashTransactions") != null) hasCash = true
            if (child(st, "OpenPositions") != null) hasPositions = true
            val baseCur = child(st, "AccountInformation")?.a("currency")?.uppercase().orEmpty()

            // trades: one level of detail only, otherwise everything counts twice
            val rows = children(st, "Trades/Trade")
            val levels = rows.map { it.a("levelOfDetail").uppercase() }
            val use = if ("EXECUTION" in levels) "EXECUTION" else if ("ORDER" in levels) "ORDER" else ""
            for (el in rows) {
                if (el.a("levelOfDetail").uppercase() != use) continue
                val cat = el.a("assetCategory").uppercase()
                if (cat != "STK" && cat != "FUND") { skip(if (cat == "CASH") tr("Devisen (nur Umrechnung)") else cat.ifEmpty { "?" }); continue }
                val d = dt(el.first("tradeDate", "dateTime"))
                if (d.isEmpty()) { badDates++; continue }
                val side = el.a("buySell").uppercase()
                val qty = abs(el.num("quantity"))
                val price = el.num("tradePrice")
                val sym = el.a("symbol").trim()
                if (sym.isEmpty() || qty <= 0 || price <= 0 || !Regex("^(BUY|SELL)").containsMatchIn(side)) { skip(tr("unvollständig")); continue }
                val cur = el.a("currency").uppercase()
                var com = -el.num("ibCommission")
                val comCur = el.a("ibCommissionCurrency").uppercase()
                var feeNote = ""
                if (com != 0.0 && comCur.isNotEmpty() && comCur != cur) {
                    val rate = el.num("fxRateToBase")
                    if (rate > 0 && baseCur.isNotEmpty() && comCur == baseCur) com /= rate
                    else { feeNote = String.format(java.util.Locale.ROOT, tr("Gebühr %.2f %s nicht umgerechnet - bitte nachtragen"), com, comCur); com = 0.0 }
                }
                val fee = max(0.0, com) + abs(el.num("taxes"))
                val raw = el.first("tradeID", "transactionID", "ibExecID", "ibOrderID")
                val id = makeId("T", raw, "${el.first("dateTime", "tradeDate")}|$sym|$side|${inv(qty)}|${inv(price)}")
                val r = Raw(listOf(id), d, sym, el.first("listingExchange", "exchange"), el.a("isin"), if (side.startsWith("BUY")) Transaction.BUY else Transaction.SELL,
                    qty, price, fee, cur, feeNote, id in knownIds)
                if (side.contains("(CA")) cancels.add(r) else trades.add(r)
            }

            // cash transactions
            val crow = children(st, "CashTransactions/CashTransaction")
            val hasDetail = crow.any { it.a("levelOfDetail").uppercase() == "DETAIL" }
            for (el in crow) {
                if (hasDetail && el.a("levelOfDetail").uppercase() != "DETAIL") continue
                val type = el.a("type").trim()
                val d = dt(el.first("settleDate", "dateTime", "reportDate"))
                if (d.isEmpty()) { badDates++; continue }
                val amount = el.num("amount")
                val cur = el.a("currency").uppercase()
                val sym = el.a("symbol").trim()
                if (amount == 0.0) continue
                val id = makeId("C", el.first("transactionID"), "$d|${type.replace(" ", "")}|$sym|${inv(amount)}|$cur")
                val isDiv = Regex("^(Dividends|Payment In Lieu Of Dividends)$").matches(type)
                val isTax = type == "Withholding Tax"
                if ((isDiv || isTax) && sym.isNotEmpty()) {
                    if (id in knownIds) { knownDiv.add("$sym|$d|$cur"); continue }
                    divRows.add(Div(id, d, sym, el.first("listingExchange", "exchange"), el.a("isin"), cur, if (isDiv) amount else 0.0, if (isTax) -amount else 0.0))
                    continue
                }
                val kind = when {
                    type.contains("Deposit") -> if (amount > 0) "Einzahlung" else "Auszahlung"
                    type.contains("Interest") -> "Zinsen"
                    Regex("Fee|Commission|Withholding Tax").containsMatchIn(type) -> "Gebühr"
                    else -> ""
                }
                if (kind.isEmpty()) { skip(type); continue }
                cash.add(FlexCash(listOf(id), d, kind, amount, cur, el.a("description"), id in knownIds))
            }

            // open positions: a state, so only the newest day of each account counts
            val prow = if (t == newest[acc]) children(st, "OpenPositions/OpenPosition") else emptyList()
            val hasSummary = prow.any { it.a("levelOfDetail").uppercase() == "SUMMARY" }
            for (el in prow) {
                if (hasSummary && el.a("levelOfDetail").uppercase() != "SUMMARY") continue
                val cat = el.a("assetCategory").uppercase()
                if (cat != "STK" && cat != "FUND") continue
                positions.add(FlexPosition(el.a("symbol").trim(), el.first("listingExchange", "exchange"), el.a("isin"), el.num("position"), el.num("costBasisMoney"), el.a("currency").uppercase()))
            }
        }

        // dividend rows can lack the exchange: take it from a trade or position of the same instrument
        for (d in divRows) {
            if (d.exchange.isNotEmpty()) continue
            val hit = trades.firstOrNull { it.exchange.isNotEmpty() && ((d.isin.isNotEmpty() && it.isin == d.isin) || (it.ident == d.ident && it.currency == d.currency)) }?.exchange
                ?: positions.firstOrNull { it.exchange.isNotEmpty() && ((d.isin.isNotEmpty() && it.isin == d.isin) || (it.ident == d.ident && it.currency == d.currency)) }?.exchange
            if (hit != null) d.exchange = hit
        }

        // a cancellation removes the trade it cancels
        for (c in cancels) {
            val hit = trades.firstOrNull { !it.cancelled && it.ident == c.ident && it.type == c.type && abs(it.shares - c.shares) < 1e-9 && abs(it.price - c.price) < 1e-9 }
            if (hit != null) hit.cancelled = true
            else warnings.add(tr("Stornierung ohne passende Order: {0} {1} {2} - bitte in IBKR prüfen.", c.date, c.type, c.ident))
        }
        val out = trades.filter { !it.cancelled }.map { FlexTrade(it.ids, it.date, it.ident, it.exchange, it.isin, it.type, it.shares, it.price, it.fee, it.currency, it.note, it.known) }.toMutableList()

        // one dividend booking per instrument, day and currency: gross amount, withholding tax as fee
        val groups = LinkedHashMap<String, MutableList<Div>>()
        divRows.forEach { groups.getOrPut("${it.ident}|${it.date}|${it.currency}") { ArrayList() }.add(it) }
        fun r6(v: Double) = Math.round(v * 1e6) / 1e6
        for (list in groups.values) {
            val gross = list.sumOf { it.gross }; val tax = list.sumOf { it.tax }
            val a = list[0]
            val ids = list.map { it.id }
            if (gross > 0.0000001) out.add(FlexTrade(ids, a.date, a.ident, a.exchange, a.isin, Transaction.DIVIDEND, 0.0, r6(gross), r6(tax), a.currency))
            else if (abs(gross - tax) > 0.0000001) cash.add(FlexCash(ids, a.date, "Gebühr", r6(gross - tax), a.currency, tr("Steuer-/Dividendenkorrektur {0}", a.ident), false))
        }
        val sortedTrades = out.sortedWith(compareBy({ it.date }, { it.ids[0] }))
        val sortedCash = cash.sortedBy { it.date }
        if (badDates > 0) warnings.add(tr("{0} Zeilen ohne lesbares Datum. In der Flex Query als Datumsformat yyyyMMdd einstellen.", badDates))
        if (!hasTrades) warnings.add(tr("Der Bericht hat keinen Abschnitt 'Trades'."))
        return FlexReport(
            true, "", accounts, from, to, sortedTrades, sortedCash, positions, skipped, warnings, hasTrades, hasCash, hasPositions,
            knownDiv.size + sortedTrades.count { it.known } + sortedCash.count { it.known },
        )
    }

    /** Preview rows. Look-alike check only against bookings without an IBKR id, so equal partial fills stay two bookings. */
    fun plan(report: FlexReport, existing: List<Transaction>, symbols: Map<String, String>): List<PlanRow> {
        val manual = existing.filterNot { it.note.contains("IBKR #") }
        return report.trades.map { t ->
            val sym = symbols[key(t)]?.takeIf { it.isNotBlank() } ?: symbol(t.ident, t.exchange, t.currency)
            val state = when {
                t.known -> PlanState.KNOWN
                sym.isEmpty() -> PlanState.NOSYM
                manual.isNotEmpty() && Bookings.isDuplicate(manual, toTransaction(t, sym, "")) -> PlanState.DUP
                else -> PlanState.NEW
            }
            PlanRow(t, sym, state)
        }
    }

    fun toTransaction(t: FlexTrade, symbol: String, id: String) =
        Transaction(id, t.date, symbol.uppercase(), t.type, t.shares, t.price, t.fee, t.currency, note = note(t), broker = BROKER)

    /** IBKR's open positions as app positions; AvgPrice = cost basis / shares (Get-IbkrTargetPositions). */
    fun targetPositions(positions: List<FlexPosition>, symbols: Map<String, String>): TargetPositions {
        class Acc(val currency: String) { var shares = 0.0; var cost = 0.0; var bad = "" }
        val sum = LinkedHashMap<String, Acc>()
        val skipped = ArrayList<String>()
        for (p in positions) {
            if (abs(p.shares) < 1e-9) continue
            val sym = (symbols[key(p)]?.takeIf { it.isNotBlank() } ?: symbol(p.ident, p.exchange, p.currency)).uppercase()
            if (sym.isEmpty()) { skipped.add(tr("{0}: kein Symbol", p.ident)); continue }
            val e = sum.getOrPut(sym) { Acc(p.currency) }
            if (e.currency != p.currency) e.bad = tr("zwei Währungen")
            if (p.shares < 0) e.bad = tr("Short-Position") else if (p.costBasis <= 0) e.bad = tr("kein Einstandswert im Bericht")
            e.shares += p.shares; e.cost += p.costBasis
        }
        val map = LinkedHashMap<String, Position>()
        for ((s, e) in sum) {
            if (e.bad.isNotEmpty()) { skipped.add("$s: ${e.bad}"); continue }
            map[s] = Position(s, e.shares, e.cost / e.shares, e.currency)
        }
        return TargetPositions(map, skipped)
    }

    /** IBKR's open positions against the shares the bookings add up to (Compare-IbkrPositions). */
    fun compare(positions: List<FlexPosition>, transactions: List<Transaction>, splits: Map<String, List<Pair<String, Double>>> = emptyMap(), symbolOf: (FlexPosition) -> String): List<PositionCheck> {
        val ibkr = LinkedHashMap<String, Double>()
        for (p in positions) {
            val sym = symbolOf(p).uppercase().ifEmpty { p.ident.uppercase() }
            ibkr[sym] = (ibkr[sym] ?: 0.0) + p.shares
        }
        val names = LinkedHashSet(ibkr.keys)
        transactions.filter { it.isTrade }.forEach { names.add(it.ticker.uppercase()) }
        return names.mapNotNull { sym ->
            val mine = Bookings.position(transactions, sym, splits[sym].orEmpty())
            val have = mine?.shares ?: 0.0
            val their = ibkr[sym] ?: 0.0
            val clamped = mine?.clamped == true
            if (abs(their) < 1e-6 && abs(have) < 1e-6 && !clamped) null
            else PositionCheck(sym, their, have, abs(have - their) < 0.0001 && !clamped)
        }
    }
}
