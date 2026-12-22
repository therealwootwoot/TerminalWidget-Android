package com.terminalwidget.core

/** Broker CSV import, ported from core\08-Import.ps1. */
object CsvImport {
    data class Table(val delimiter: Char, val headers: List<String>, val rows: List<List<String>>)

    /** One parsed CSV row, ready to become a booking when [ok]. Price = per share, or the gross total for dividends. */
    data class Row(
        val date: String, val type: String, val ident: String, val name: String,
        val shares: Double, val price: Double, val fee: Double, val currency: String,
        val ok: Boolean, val note: String, val broker: String = "",
        /** deposit / withdrawal / interest row for the cash account; [amount] is signed */
        val cash: Boolean = false, val amount: Double = 0.0,
    )

    /** Cash wording -> Einzahlung / Auszahlung / Zinsen, else "" (v5.5 part of ConvertFrom-CsvType). */
    fun cashKind(raw: String): String {
        val t = raw.trim().lowercase()
        return when {
            Regex("^(deposit|einzahlung|einlage)").containsMatchIn(t) -> CashAccount.DEPOSIT
            Regex("^(withdrawal|auszahlung|entnahme)").containsMatchIn(t) -> CashAccount.WITHDRAWAL
            Regex("interest on cash|lending interest|cash interest|zinsgutschrift|habenzins").containsMatchIn(t) -> CashAccount.INTEREST
            else -> ""
        }
    }

    fun splitLine(line: String, d: Char): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var inQ = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (inQ) {
                if (ch == '"') {
                    if (i + 1 < line.length && line[i + 1] == '"') { sb.append('"'); i++ } else inQ = false
                } else sb.append(ch)
            } else if (ch == '"') inQ = true
            else if (ch == d) { out.add(sb.toString().trim()); sb.clear() }
            else sb.append(ch)
            i++
        }
        out.add(sb.toString().trim())
        return out
    }

    /** ; , TAB or | - whichever splits the first lines most consistently. */
    fun delimiter(lines: List<String>): Char {
        val sample = lines.filter { it.isNotBlank() }.take(10)
        var best = ';'
        var bestScore = -1
        for (d in listOf(';', ',', '\t', '|')) {
            val counts = sample.map { splitLine(it, d).size }
            if (counts.isEmpty()) continue
            val max = counts.max()
            if (max < 2) continue
            val score = counts.count { it == max } * 100 + max
            if (score > bestScore) { bestScore = score; best = d }
        }
        return best
    }

    /** The header is the first line with (almost) as many fields as the widest line - skips broker preambles. */
    fun parse(text: String): Table {
        val lines = text.removePrefix("﻿").split(Regex("\r?\n")).filter { it.isNotBlank() }
        if (lines.isEmpty()) return Table(';', emptyList(), emptyList())
        val d = delimiter(lines)
        val split = lines.map { splitLine(it, d) }
        val max = split.maxOf { it.size }
        var h = 0
        while (h < split.size && split[h].size < maxOf(2, max - 1)) h++
        if (h >= split.size) return Table(d, emptyList(), emptyList())
        return Table(d, split[h].map { it.trim().trim('﻿') }, split.drop(h + 1).filter { r -> r.any { it.isNotEmpty() } })
    }

    private val PATTERNS = linkedMapOf(
        "Date" to "^(datum|date|buchungstag|buchungsdatum|handelstag|ausführungsdatum|ausfuehrungsdatum|valuta|trade ?date|transaction ?date|zeit|time)",
        "Type" to "^(typ|type|art|transaktion|transaktionsart|geschäftsart|geschaeftsart|buchungsart|transaction ?type|action|vorgang|aktion)",
        "Ident" to "^(isin|symbol|ticker|wertpapier ?kennnummer|wkn|instrument)",
        "Shares" to "^(stück|stueck|stk|anzahl|menge|quantity|shares|nominale|units|anteile|no\\.? ?of ?shares)",
        "Price" to "^(kurs($|[\\s(/])|preis|price|ausführungskurs|ausfuehrungskurs|execution ?price|t\\. ?price|price ?per ?share)",
        "Amount" to "^(betrag|amount|gesamt|total|kurswert|wert$|value|net ?amount|proceeds|summe)",
        "Fee" to "^(gebühr|gebuehr|gebühren|gebuehren|provision|fee|fees|commission|comm|kosten|spesen)",
        "Tax" to "^(steuer|steuern|tax|taxes|quellensteuer|kapitalertragsteuer|withholding ?tax)",
        "Currency" to "^(währung|waehrung|currency|whg|ccy)",
        "Name" to "^(name|bezeichnung|wertpapier|titel|description|beschreibung)",
        "Broker" to "^(broker|depotbank)$",
    ).mapValues { Regex(it.value) }

    /** Header names -> field -> column index (-1 = none) (Get-CsvColumnGuess). */
    fun guessColumns(headers: List<String>): Map<String, Int> {
        val map = PATTERNS.keys.associateWith { -1 }.toMutableMap()
        val used = HashSet<Int>()
        for ((f, re) in PATTERNS) {
            for (i in headers.indices) {
                if (i in used) continue
                if (re.containsMatchIn(headers[i].trim().lowercase()) && re.find(headers[i].trim().lowercase())?.range?.first == 0) {
                    map[f] = i; used.add(i); break
                }
            }
        }
        return map
    }

    /** Broker wording -> Kauf / Verkauf / Dividende / "" (skip; cash rows are skipped too). */
    fun type(raw: String): String {
        val t = raw.trim().lowercase()
        if (t.isEmpty()) return ""
        if (Regex("^(deposit|einzahlung|einlage|withdrawal|auszahlung|entnahme)").containsMatchIn(t)) return ""
        if (Regex("interest on cash|lending interest|cash interest|zinsgutschrift|habenzins").containsMatchIn(t)) return ""
        if (Regex("dividend|ausschüttung|ausschuettung|ertrag|distribution|coupon|zins").containsMatchIn(t)) return Transaction.DIVIDEND
        if (Regex("verkauf|sell|^s$|^sld$|^sale").containsMatchIn(t)) return Transaction.SELL
        if (Regex("kauf|buy|^b$|^bot$|sparplan|savings ?plan|purchase|einbuchung").containsMatchIn(t)) return Transaction.BUY
        return ""
    }

    /** "1.234,56" / "1,234.56" / "-12,5" / "12 EUR" -> number; NaN when none (ConvertFrom-CsvNumber). */
    fun number(raw: String): Double {
        var t = raw.trim().replace(Regex("[^\\d,.\\-+]"), "")
        if (t.isEmpty() || t == "-" || t == "+") return Double.NaN
        val lc = t.lastIndexOf(',')
        val ld = t.lastIndexOf('.')
        t = when {
            lc >= 0 && ld >= 0 -> if (lc > ld) t.replace(".", "").replace(',', '.') else t.replace(",", "")
            lc >= 0 -> if (t.split(',').size > 2) t.replace(",", "") else t.replace(',', '.')
            ld >= 0 -> if (t.split('.').size > 2) t.replace(".", "") else t
            else -> t
        }
        return t.toDoubleOrNull() ?: Double.NaN
    }

    fun isIsin(text: String): Boolean = Regex("^[A-Z]{2}[A-Z0-9]{9}\\d$").matches(text.trim().uppercase())

    /** Rows + column map -> rows ready for review (ConvertFrom-BrokerRows, without cash rows). */
    fun rows(table: Table, map: Map<String, Int>, defaultCurrency: String = "EUR"): List<Row> = table.rows.mapNotNull { r ->
        fun get(f: String): String { val i = map[f] ?: -1; return if (i in r.indices) r[i] else "" }
        val typeCol = map["Type"] ?: -1
        val sh = number(get("Shares"))
        var typ = if (typeCol >= 0) type(get("Type")) else ""
        val ck = if (typeCol >= 0) cashKind(get("Type")) else ""
        if (ck.isNotEmpty()) {
            val d = Bookings.isoDate(get("Date").trim().replace(Regex("[T ,;].*$"), ""))
            val amCur = get("AmountCurrency").trim().uppercase().takeIf { it.length == 3 && it.all(Char::isLetter) }
            val c = amCur ?: get("Currency").trim().uppercase().takeIf { it.length == 3 && it.all(Char::isLetter) } ?: defaultCurrency
            val a = number(get("Amount")); val p = number(get("Price"))
            val v = if (!a.isNaN()) kotlin.math.abs(a) else if (!p.isNaN()) kotlin.math.abs(p) else 0.0
            val why = listOfNotNull(tr("Datum fehlt").takeIf { d.isEmpty() }, tr("Betrag fehlt").takeIf { v <= 0 })
            return@mapNotNull Row(d, ck, "", get("Name").trim(), 0.0, 0.0, 0.0, c, why.isEmpty(), why.joinToString(", "), get("Broker").trim(),
                cash = true, amount = if (ck == CashAccount.WITHDRAWAL) -v else v)
        }
        if (typeCol >= 0 && typ.isEmpty() && Regex("deposit|einzahlung|withdrawal|auszahlung|interest").containsMatchIn(get("Type").lowercase())) return@mapNotNull null
        if (typ.isEmpty() && typeCol < 0 && !sh.isNaN() && sh != 0.0) typ = if (sh < 0) Transaction.SELL else Transaction.BUY
        val date = Bookings.isoDate(get("Date").trim().replace(Regex("[T ,;].*$"), ""))
        val ident = get("Ident").trim().uppercase()
        val cur = get("Currency").trim().uppercase().takeIf { it.length == 3 && it.all(Char::isLetter) } ?: defaultCurrency
        val px = number(get("Price"))
        val am = number(get("Amount"))
        val fe = number(get("Fee"))
        val tax = number(get("Tax"))
        var fee = if (fe.isNaN()) 0.0 else kotlin.math.abs(fe)
        if (!tax.isNaN() && typ != Transaction.DIVIDEND) fee += kotlin.math.abs(tax)
        val shares = if (sh.isNaN()) 0.0 else kotlin.math.abs(sh)
        var price = 0.0
        if (typ == Transaction.DIVIDEND) {
            price = when {
                !am.isNaN() && am != 0.0 -> kotlin.math.abs(am)
                !px.isNaN() && shares > 0 -> kotlin.math.abs(px) * shares
                else -> 0.0
            }
            if (!tax.isNaN()) fee += kotlin.math.abs(tax)
        } else if (!px.isNaN() && px != 0.0) {
            price = kotlin.math.abs(px)
        } else if (!am.isNaN() && shares > 0) {
            // the amount usually includes the fee: buys pay amount + fee, sells receive amount - fee
            val net = kotlin.math.abs(am)
            var gross = if (typ == Transaction.BUY) net - fee else net + fee
            if (gross <= 0) gross = net
            price = gross / shares
        }
        val why = buildList {
            if (typ.isEmpty()) add(tr("Art unbekannt"))
            if (date.isEmpty()) add(tr("Datum fehlt"))
            if (ident.isEmpty()) add(tr("Ticker/ISIN fehlt"))
            if (typ != Transaction.DIVIDEND && shares <= 0) add(tr("Stück fehlen"))
            if (price <= 0) add(tr("Kurs/Betrag fehlt"))
        }
        Row(date, typ, ident, get("Name").trim(), shares, price, fee, cur, why.isEmpty(), why.joinToString(", "), get("Broker").trim())
    }
}
