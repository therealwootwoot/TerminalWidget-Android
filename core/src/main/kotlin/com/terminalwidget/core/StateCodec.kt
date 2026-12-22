package com.terminalwidget.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * Stores the app state as JSON strings. Positions use the same shape as the
 * desktop portfolio.json, so a file from %LOCALAPPDATA%\TerminalWidget can be
 * imported as is: { "NVDA": { "Shares": 10, "AvgPrice": 95.5, "Currency": "USD", ... } }
 */
object StateCodec {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun parse(text: String) = runCatching { json.parseToJsonElement(text.removePrefix("﻿").trim()) }.getOrNull()

    fun encodeWatchlist(list: List<String>): String = buildJsonArray { list.forEach { add(it) } }.toString()

    fun decodeWatchlist(text: String?): List<String>? {
        val arr = text?.let { parse(it) } as? JsonArray ?: return null
        return arr.mapNotNull { (it as? JsonPrimitive)?.content?.let(Yahoo::cleanSymbol)?.takeIf(String::isNotEmpty) }.distinct()
    }

    fun encodePositions(list: List<Position>): String = buildJsonObject {
        list.forEach { p ->
            put(p.ticker, buildJsonObject {
                put("Shares", p.shares)
                put("AvgPrice", p.avgPrice)
                put("Currency", p.currency)
            })
        }
    }.toString()

    /** Reads the desktop portfolio.json shape. Entries without shares are skipped. */
    fun decodePositions(text: String?): List<Position>? {
        val obj = text?.let { parse(it) } as? JsonObject ?: return null
        return obj.entries.mapNotNull { (ticker, v) ->
            val o = v as? JsonObject ?: return@mapNotNull null
            val shares = o.d("Shares") ?: return@mapNotNull null
            if (shares == 0.0) return@mapNotNull null
            val cur = (o["Currency"] as? JsonPrimitive)?.content?.trim()?.uppercase()
                ?.takeIf { it.length == 3 && it.all(Char::isLetter) } ?: "EUR"
            Position(Yahoo.cleanSymbol(ticker), shares, o.d("AvgPrice") ?: 0.0, cur)
        }
    }

    /** The watchlist from a desktop config.json ("Watchlist": [...]), or null. */
    fun watchlistFromDesktopConfig(text: String): List<String>? {
        val obj = parse(text) as? JsonObject ?: return null
        val wl = obj["Watchlist"] ?: return null
        return decodeWatchlist(wl.toString())
    }

    fun encodeQuotes(quotes: Collection<Quote>): String = buildJsonArray {
        quotes.forEach { q ->
            add(buildJsonObject {
                put("s", q.symbol); put("n", q.name); put("c", q.currency)
                put("p", q.price); q.prevClose?.let { put("pc", it) }
                put("src", q.source); put("ref", q.reference)
                put("x", q.exchange); put("t", q.time)
                q.high52?.let { put("h52", it) }; q.low52?.let { put("l52", it) }
                q.rsi?.let { put("rsi", it) }; q.sma?.let { put("sma", it) }
                q.extPrice?.let { put("ep", it); put("es", q.extSession) }
                q.open?.let { put("o", it) }
                q.relVol?.let { put("rv", it) }
                q.tp?.let { tp ->
                    put("tp", buildJsonObject {
                        put("rs", tp.regStart); put("re", tp.regEnd); put("ps", tp.preStart); put("pe", tp.postEnd)
                        put("go", tp.gmtOffset); put("a", tp.is247); put("tz", tp.tzName)
                    })
                }
                putJsonArray("sp") { q.spark.forEach { add(it) } }
            })
        }
    }.toString()

    fun decodeQuotes(text: String?): List<Quote> {
        val arr = text?.let { parse(it) } as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val s = o.s("s") ?: return@mapNotNull null
            Quote(
                symbol = s, name = o.s("n") ?: s, currency = o.s("c") ?: "USD",
                price = o.d("p") ?: return@mapNotNull null, prevClose = o.d("pc"),
                source = o.s("src") ?: "Yahoo Finance", reference = (o["ref"] as? JsonPrimitive)?.content == "true",
                exchange = o.s("x") ?: "", time = (o["t"] as? JsonPrimitive)?.longOrNull ?: 0,
                spark = (o["sp"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull } ?: emptyList(),
                high52 = o.d("h52"), low52 = o.d("l52"),
                rsi = o.d("rsi"), sma = o.d("sma"), extPrice = o.d("ep"), extSession = o.s("es") ?: "", open = o.d("o"), relVol = o.d("rv"),
                tp = (o["tp"] as? JsonObject)?.let { t ->
                    val rs = (t["rs"] as? JsonPrimitive)?.longOrNull
                    val re = (t["re"] as? JsonPrimitive)?.longOrNull
                    if (rs == null || re == null) null else TradingPeriod(
                        rs, re, (t["ps"] as? JsonPrimitive)?.longOrNull ?: rs, (t["pe"] as? JsonPrimitive)?.longOrNull ?: re,
                        t.d("go")?.toInt() ?: 0, (t["a"] as? JsonPrimitive)?.content == "true", t.s("tz") ?: "",
                    )
                },
            )
        }
    }

    fun encodeFx(fx: FxRates): String = buildJsonObject { fx.asMap().forEach { (k, v) -> put(k, v) } }.toString()

    fun decodeFx(text: String?): FxRates {
        val obj = text?.let { parse(it) } as? JsonObject ?: return FxRates()
        return FxRates(obj.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.doubleOrNull?.let { k to it } }.toMap())
    }

    // ---- alerts: same shape as the desktop alerts.json ----
    fun encodeAlerts(list: List<Alert>): String = buildJsonArray {
        list.forEach { a ->
            add(buildJsonObject {
                put("Id", a.id); put("Ticker", a.ticker); put("Condition", a.condition)
                put("TargetPrice", a.target); put("Currency", a.currency); put("Note", a.note)
                put("Triggered", a.triggered); put("TriggeredAt", isoOrEmpty(a.triggeredAt))
                put("RearmMin", a.rearmMin); put("ExpiresAt", a.expiresAt); put("Peak", a.peak)
                put("SnoozeUntil", isoOrEmpty(a.snoozeUntil))
                a.condition2?.let { put("Condition2", it); put("Target2", a.target2) }
                if (a.kind == AlertKind.TREND || a.t1 != 0L || a.t2 != 0L) { put("T1", a.t1); put("P1", a.p1); put("T2", a.t2); put("P2", a.p2) }
            })
        }
    }.toString()

    fun decodeAlerts(text: String?): List<Alert>? {
        val arr = text?.let { parse(it) } as? JsonArray ?: return null
        return arr.mapIndexedNotNull { i, el ->
            val o = el as? JsonObject ?: return@mapIndexedNotNull null
            val ticker = o.s("Ticker")?.let(Yahoo::cleanSymbol)?.takeIf { it.isNotEmpty() } ?: return@mapIndexedNotNull null
            val cond = o.s("Condition")?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
            Alert(
                id = o.s("Id")?.takeIf { it.isNotBlank() } ?: "imp-$i-$ticker",
                ticker = ticker,
                condition = cond,
                target = o.d("TargetPrice") ?: 0.0,
                currency = o.s("Currency")?.takeIf { it.isNotBlank() } ?: "EUR",
                note = o.s("Note") ?: "",
                triggered = (o["Triggered"] as? JsonPrimitive)?.content == "true",
                triggeredAt = parseTime(o.s("TriggeredAt")),
                rearmMin = o.d("RearmMin")?.toInt() ?: 0,
                expiresAt = o.s("ExpiresAt")?.take(10) ?: "",
                snoozeUntil = parseTime(o.s("SnoozeUntil")),
                peak = o.d("Peak") ?: 0.0,
                condition2 = o.s("Condition2")?.takeIf { it.isNotBlank() },
                target2 = o.d("Target2") ?: 0.0,
                t1 = o.d("T1")?.toLong() ?: 0L, p1 = o.d("P1") ?: 0.0,
                t2 = o.d("T2")?.toLong() ?: 0L, p2 = o.d("P2") ?: 0.0,
            )
        }
    }

    // ---- bookings: same shape as the desktop transactions.json ----
    fun encodeTransactions(list: List<Transaction>): String = buildJsonArray {
        list.forEach { t ->
            add(buildJsonObject {
                put("Id", t.id); put("Date", t.date); put("Ticker", t.ticker); put("Type", t.type)
                put("Shares", t.shares); put("Price", t.price); put("Fee", t.fee); put("Currency", t.currency)
                put("Realized", t.realized); put("Note", t.note); put("Broker", t.broker)
            })
        }
    }.toString()

    fun decodeTransactions(text: String?): List<Transaction>? {
        val arr = text?.let { parse(it) } as? JsonArray ?: return null
        return arr.mapIndexedNotNull { i, el ->
            val o = el as? JsonObject ?: return@mapIndexedNotNull null
            val type = o.s("Type") ?: return@mapIndexedNotNull null
            if (type !in Transaction.TYPES) return@mapIndexedNotNull null
            val ticker = o.s("Ticker")?.let(Yahoo::cleanSymbol)?.takeIf { it.isNotEmpty() } ?: return@mapIndexedNotNull null
            val date = o.s("Date")?.let { d -> if (Regex("^\\d{4}-\\d{2}-\\d{2}").containsMatchIn(d)) d.take(10) else Bookings.isoDate(d) } ?: ""
            if (date.isEmpty()) return@mapIndexedNotNull null
            Transaction(
                id = o.s("Id")?.takeIf { it.isNotBlank() } ?: "imp-$i-$ticker-$date",
                date = date, ticker = ticker, type = type,
                shares = o.d("Shares") ?: 0.0, price = o.d("Price") ?: 0.0, fee = o.d("Fee") ?: 0.0,
                currency = o.s("Currency")?.uppercase()?.takeIf { it.length == 3 } ?: "EUR",
                realized = o.d("Realized") ?: 0.0, note = o.s("Note") ?: "", broker = o.s("Broker") ?: "",
            )
        }
    }

    /** Desktop cash.json: { Enabled, Currency, BaselineIds, Entries, FromTrades }. */
    fun encodeCash(c: CashAccount): String = buildJsonObject {
        put("Enabled", c.enabled); put("Currency", c.currency)
        putJsonArray("BaselineIds") { c.baselineIds.forEach { add(it) } }
        putJsonArray("Entries") {
            c.entries.forEach { e ->
                add(buildJsonObject { put("Id", e.id); put("Date", e.date); put("Kind", e.kind); put("Amount", e.amount); put("Currency", e.currency); put("Note", e.note) })
            }
        }
        put("FromTrades", c.fromTrades)
    }.toString()

    /** null when the text is not a cash.json (needs "Entries" or "BaselineIds"). */
    fun decodeCash(text: String?, defaultCurrency: String = "EUR"): CashAccount? {
        val o = text?.let { parse(it) } as? JsonObject ?: return null
        if ("Entries" !in o && "BaselineIds" !in o) return null
        fun b(k: String) = (o[k] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
        val entries = (o["Entries"] as? JsonArray).orEmpty().mapNotNull { el ->
            val e = el as? JsonObject ?: return@mapNotNull null
            val amount = e.d("Amount") ?: return@mapNotNull null
            CashEntry(e.s("Id")?.takeIf { it.isNotBlank() } ?: java.util.UUID.randomUUID().toString().replace("-", ""),
                e.s("Date")?.take(10) ?: "", e.s("Kind") ?: "", amount, (e.s("Currency") ?: defaultCurrency).uppercase(), e.s("Note") ?: "")
        }
        return CashAccount(
            enabled = b("Enabled"),
            currency = o.s("Currency")?.uppercase()?.takeIf { it.length == 3 } ?: defaultCurrency,
            baselineIds = (o["BaselineIds"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content?.takeIf(String::isNotBlank) },
            entries = entries,
            fromTrades = b("FromTrades"),
        )
    }

    data class LogEntry(val at: Long, val ticker: String, val text: String)

    fun encodeLog(list: List<LogEntry>): String = buildJsonArray {
        list.forEach { e -> add(buildJsonObject { put("At", e.at); put("Ticker", e.ticker); put("Text", e.text) }) }
    }.toString()

    fun decodeLog(text: String?): List<LogEntry> {
        val arr = text?.let { parse(it) } as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            LogEntry((o["At"] as? JsonPrimitive)?.longOrNull ?: parseTime(o.s("At")), o.s("Ticker") ?: "", o.s("Text") ?: "")
        }
    }

    private fun isoOrEmpty(ms: Long) = if (ms > 0) java.time.Instant.ofEpochMilli(ms).toString() else ""

    /** ISO-8601 with or without offset (the desktop writes local "o" format) -> epoch ms, 0 when empty/invalid. */
    fun parseTime(s: String?): Long {
        if (s.isNullOrBlank()) return 0
        return runCatching { java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli() }
            .recoverCatching { java.time.Instant.parse(s).toEpochMilli() }
            .recoverCatching {
                java.time.LocalDateTime.parse(s).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            }.getOrDefault(0)
    }

    private fun JsonObject.d(key: String): Double? = (this[key] as? JsonPrimitive)?.let {
        it.doubleOrNull ?: Fmt.parseDecimal(it.jsonPrimitive.content)
    }
    private fun JsonObject.s(key: String): String? = (this[key] as? JsonPrimitive)?.content
}
