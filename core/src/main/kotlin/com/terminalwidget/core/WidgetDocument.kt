package com.terminalwidget.core

import kotlinx.serialization.json.*

/** Schema 43, CloudStore.ps1 at 8892d36. Keep opaque desktop files as their original strings. */
class WidgetDocument private constructor(private val root: JsonObject, private val depot: String, private val escaped: Boolean) {
    private val settings = root.getValue("settings").jsonObject
    private val files = root.getValue("files").jsonObject
    private val prefix = if (depot == "main") "" else "depots/$depot/"
    private val paths = mapOf("positions" to "${prefix}portfolio.json", "transactions" to "${prefix}transactions.json",
        "plans" to "${prefix}savingsplans.json", "cash" to "${prefix}cash.json", "alerts" to "alerts.json",
        "drawings" to "drawings.json", "notes" to "notes.json")
    private val weights = (settings["TargetWeights"]?.takeUnless { it is JsonNull } ?: emptyObject).jsonObject

    private val raw = buildJsonObject {
        for ((key, path) in paths) {
            val value = files.getValue(path)
            put(key, if (value is JsonNull) when (key) {
                "cash" -> parse(StateCodec.encodeCash(CashAccount()))
                "plans", "transactions", "alerts" -> JsonArray(emptyList())
                else -> emptyObject
            } else parse(value.jsonPrimitive.content))
        }
        put("targets", settings["OwnTargets"]?.takeUnless { it is JsonNull } ?: emptyObject)
        put("rebalance", weights[depot] ?: emptyObject)
        for (k in Dataset.WATCH.keys) put(k, settings.getValue(k))
    }
    val data = normalize(raw)

    fun patch(next: JsonObject): String {
        require(normalize(next) == next)
        val f = files.toMutableMap()
        val s = settings.toMutableMap()
        for ((k, v) in next) {
            if (v == data[k]) continue
            val merged = preserve(raw.getValue(k), data.getValue(k), v)
            when (k) {
                "targets" -> s["OwnTargets"] = merged
                "rebalance" -> s["TargetWeights"] = JsonObject(weights + (depot to merged))
                "Watchlist", "WatchGroups" -> s[k] = merged
                else -> f[paths.getValue(k)] = JsonPrimitive(merged.toString())
            }
        }
        val document = write(JsonObject(root + mapOf("settings" to JsonObject(s), "files" to JsonObject(f))), escaped)
        checkContent(document)
        require(WidgetDocument(parse(document).jsonObject, depot, escaped).data == next)
        return document
    }

    // Retain e.g. desktop MarketPrice and Push, but remove cleared optional Android fields.
    private fun preserve(raw: JsonElement, previous: JsonElement, next: JsonElement): JsonElement {
        if (previous == next) return raw
        if (next is JsonObject && previous is JsonObject && raw is JsonObject) {
            val out = (raw - previous.keys).toMutableMap()
            next.forEach { (k, v) ->
                out[k] = if (k in raw && k in previous) preserve(raw.getValue(k), previous.getValue(k), v) else v
            }
            if ("Condition2" in previous && "Condition2" !in next) out.remove("Currency2")
            return JsonObject(out)
        }
        if (next is JsonArray && previous is JsonArray && raw is JsonArray) {
            fun id(e: JsonElement) = (e as? JsonObject)?.let { it["Id"] ?: it["Name"] } ?: e
            val indices = previous.indices.associateBy { id(previous[it]) }
            return JsonArray(next.map { item -> indices[id(item)]?.let { preserve(raw[it], previous[it], item) } ?: item })
        }
        return next
    }

    companion object {
        private val emptyObject = JsonObject(emptyMap())
        private val RESERVED = Regex("main|con|nul|prn|aux|com[0-9]|lpt[0-9]")
        internal val fields = "BtFeePct BtSlipPct BtRange BtHistory BtPfSymbols BtPfIndex BtPfTrain BtPfTest RiskRange RiskBench SizeRiskPct SizeFeePct SizeMaxPct RebBand OptRange OptMaxW OptMinW CandSym CandRange TtSyms TtRange TtMonthly TtLump TtFee CrisisRange CrisisFrom CrisisTo HzSym HzMode HzRange BhRange RebMinTrade RebFeePct RebFeeMin RebWhole RebBuyOnly TradeRules RuleDrafts RuleLog PaperBook RuleLast RuleCapital RuleRiskPct RuleStopPct RuleMaxValue RuleSnapshots RuleMaxOpen RuleMaxPerDay RulePauseDd RuleLossStreak PlanSource PlanSymbol PlanRet PlanVol PlanMonthly PlanYears PlanGoal PlanWithdrawFrom PlanWithdraw PlanInflation PlanDiscount GoalAmount GoalDate GoalStartDate GoalStartValue GoalMonthly GoalReturn GoalSnapshots BotEnabled BotPaused BotKill BotSymbols BotCapital BotMaxPosValue BotMaxDayLoss BotMaxOpen BotMaxPerDay BotFeePct BotFeeMin BotSlipPct BotLimitBuffer BotPartialAbove BotLast BotMaxPosPct BotMaxDayLossPct BotMinTrade BotAiMaxPerDay BotExt BotSlipExtPct BotFeeExtMult BotFullLast IdEnabled IdPaused IdKill IdLastTs IdInterval IdTradePre IdTradePost IdSelect IdFrom IdFlatten IdPosPct IdMaxTrades IdMaxDayLossPct IdCapital IdFeePct IdFeeMin IdFeeExtMult IdRequireReportedVolume IdSlipReg IdSlipExt IdMinPrice IdMinBarDollar IdMinSwitchMin IdMaxSwitches IdSwitchMargin IdMaxScan IdScanTopMin IdScanFullMin IdOnline IdUseWatch IdExtraSymbols ScreenerWatch ScreenerWatchLast Depots MainDepotName DepotGoals GoalAllValue GoalAllDividend Watchlist WatchGroups SignalWatch SignalWatchLast PeerGroups RiskFreePct TargetWeights OwnTargets AlertTemplates SavingsCalc ConcentrationWarnPct SmaFastPeriod SmaSlowPeriod RsiPeriod RsiOverbought RsiOversold MaType".split(' ').toSet()
        internal val arrays = "Depots Watchlist TradeRules RuleDrafts RuleSnapshots SignalWatch WatchGroups BtHistory ScreenerWatch".split(' ')
        internal fun paths(ids: List<String>) = buildSet {
            for (folder in listOf("") + ids.map { "depots/$it/" })
                for (file in listOf("portfolio","transactions","cash","savingsplans","snapshots")) add("$folder$file.json")
            addAll("intraday.json intraday-journal.json intraday-replay.json drawings.json notes.json alerts.json alert-log.json bot/state.json bot/ereignisse.jsonl intraday/state.json intraday/ereignisse.jsonl".split(' '))
        }
        private fun parse(s: String) = Json.parseToJsonElement(s.removePrefix("\uFEFF"))
        private val sensitive = Regex("""(?i)"[^"]*(password|secret|token|apikey|keyenc|authorization|ibkrTrade|gatewayurl|service_role)"\s*:|sb_secret_|-----BEGIN .*PRIVATE KEY""")
        private fun checkContent(text: String) {
            require(text.toByteArray().size <= 16 * 1024 * 1024 && !sensitive.containsMatchIn(text.replace("\\", "")))
        }

        /** Verified settings and files of a snapshot, without interpreting any depot. */
        internal fun envelope(text: String, revision: Revision): Pair<JsonObject, JsonObject> =
            verified(text, revision).let { it.getValue("settings").jsonObject to it.getValue("files").jsonObject }

        fun read(text: String, revision: Revision, depot: String = "main"): WidgetDocument {
            val root = verified(text, revision)
            require(depot == "main" || root.getValue("settings").jsonObject.getValue("Depots").jsonArray
                .any { it.jsonObject.getValue("Id").jsonPrimitive.content == depot })
            return WidgetDocument(root, depot, escaped(text))
        }

        /**
         * Windows PowerShell 5.1 writes ' < > & as \u0027 \u003c \u003e \u0026, PowerShell 7 writes them plainly. The PC
         * compares the checksum with its own output after taking over a revision, so the phone writes the same style.
         */
        private fun escaped(text: String) = text.none { it in "'<>&" }
        private fun write(root: JsonObject, escaped: Boolean): String = root.toString().let { json ->
            // outside of strings JSON has none of these characters
            if (!escaped) json else json.replace("'", "\\u0027").replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026")
        }

        /** Id and name of every depot, the main one first. */
        fun depots(text: String, revision: Revision): List<Pair<String, String>> {
            val settings = verified(text, revision).getValue("settings").jsonObject
            fun name(e: JsonElement?) = (e as? JsonPrimitive)?.contentOrNull.orEmpty()
            return listOf("main" to name(settings["MainDepotName"]).ifBlank { tr("Hauptdepot") }) + settings.getValue("Depots").jsonArray.map {
                val id = it.jsonObject.getValue("Id").jsonPrimitive.content
                id to name(it.jsonObject["Name"]).ifBlank { id }
            }
        }

        /** The document with one more, still empty depot. Files keep the order of the desktop's Get-CloudPaths. */
        fun withDepot(text: String, revision: Revision, id: String, name: String): String {
            val root = verified(text, revision)
            val settings = root.getValue("settings").jsonObject
            require(name.isNotBlank() && name.length <= 40 && name.none { it.isISOControl() })
            val depots = JsonArray(settings.getValue("Depots").jsonArray + buildJsonObject { put("Id", id); put("Name", name) })
            val files = root.getValue("files").jsonObject
            val order = paths(depots.map { it.jsonObject.getValue("Id").jsonPrimitive.content })
            val out = write(JsonObject(root + mapOf(
                "settings" to JsonObject(settings + ("Depots" to depots)),
                "files" to JsonObject(order.associateWith { files[it] ?: JsonNull }),
            )), escaped(text))
            read(out, Revision(revision.number + 1, cloudHash(out)), id)
            return out
        }

        /** Folder-safe id for a new depot (ConvertTo-DepotId), unlike every id in [taken]. */
        fun depotId(name: String, taken: Collection<String>): String {
            val s = name.trim().lowercase(java.util.Locale.ROOT).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
                .replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "depot" }.take(40).trim('-')
            val base = if (s.matches(RESERVED)) "depot-$s" else s
            return (sequenceOf(base) + generateSequence(2) { it + 1 }.map { "$base-$it" }).first { it !in taken }
        }

        private fun verified(text: String, revision: Revision): JsonObject {
            require(cloudHash(text) == revision.checksum)
            checkContent(text)
            val root = parse(text).jsonObject
            require(root["schema"] == JsonPrimitive(43))
            val settings = root.getValue("settings").jsonObject
            require(settings.keys == fields && arrays.all { settings[it] is JsonArray })
            val ids = settings.getValue("Depots").jsonArray.map { it.jsonObject.getValue("Id").jsonPrimitive.content }
            require(ids.distinct().size == ids.size && ids.all { it.matches(Regex("[a-z0-9][a-z0-9_-]{0,63}")) &&
                !it.matches(RESERVED) })
            val files = root.getValue("files").jsonObject
            require(files.keys == paths(ids) && files.values.all { it is JsonNull || (it is JsonPrimitive && it.isString) })
            return root
        }

        fun shared(a: Alert): Boolean = listOfNotNull(a.condition, a.condition2).none {
            AlertKind.of(it) in setOf(AlertKind.TARGET, AlertKind.WEIGHT)
        }

        /** Desktop import parsers are tolerant. A revision must never silently lose rows. */
        fun normalize(raw: JsonObject): JsonObject = buildJsonObject {
            fun rows(k: String) = raw.getValue(k).jsonArray
            fun text(k: String) = raw.getValue(k).toString()
            fun sameKeys(k: String, encoded: String) {
                val value = parse(encoded).jsonObject
                require(value.keys == raw.getValue(k).jsonObject.keys && "" !in value)
                put(k, value)
            }
            fun validate(rows: JsonArray, vararg numbers: String) {
                val ids = mutableSetOf<String>()
                rows.forEach {
                    val obj = it.jsonObject
                    val id = obj.getValue("Id").jsonPrimitive
                    require(id.isString && id.content.isNotBlank() && ids.add(id.content))
                    numbers.forEach { n -> require(obj.getValue(n).jsonPrimitive.double.isFinite()) }
                }
            }
            fun moneyRecord(e: JsonElement, vararg fields: String) {
                val row = e.jsonObject
                require(row.getValue("Currency").jsonPrimitive.content.matches(Regex("[A-Za-z]{3}")))
                fields.forEach { field -> row[field]?.let { require(it.jsonPrimitive.double.isFinite()) } }
            }
            fun symbols(v: JsonElement): JsonElement {
                require(parse(StateCodec.encodeWatchlist(requireNotNull(StateCodec.decodeWatchlist(v.toString())))) == v)
                return v
            }
            put("Watchlist", symbols(raw.getValue("Watchlist")))
            val names = mutableSetOf<String>()
            put("WatchGroups", JsonArray(rows("WatchGroups").map { item ->
                val group = item.jsonObject
                val name = group.getValue("Name").jsonPrimitive
                require(name.isString && name.content.isNotBlank() && '\n' !in name.content && '\r' !in name.content && names.add(name.content.lowercase()))
                buildJsonObject { put("Name", name); put("Symbols", symbols(group.getValue("Symbols"))) }
            }))
            val positions = requireNotNull(StateCodec.decodePositions(text("positions")))
            raw.getValue("positions").jsonObject.values.forEach {
                moneyRecord(it, "Shares", "AvgPrice")
                require("AvgPrice" in it.jsonObject)
            }
            sameKeys("positions", StateCodec.encodePositions(positions))
            validate(rows("transactions"), "Shares", "Price")
            rows("transactions").forEach { moneyRecord(it, "Fee", "Realized") }
            val transactions = requireNotNull(StateCodec.decodeTransactions(text("transactions")))
            require(transactions.size == rows("transactions").size)
            transactions.forEach { java.time.LocalDate.parse(it.date) }
            put("transactions", parse(StateCodec.encodeTransactions(transactions)))
            val cash = requireNotNull(StateCodec.decodeCash(text("cash")))
            val entries = raw.getValue("cash").jsonObject.getValue("Entries").jsonArray
            moneyRecord(raw.getValue("cash"))
            val account = raw.getValue("cash").jsonObject
            for (key in listOf("Enabled", "FromTrades")) account[key]?.let { require(it.jsonPrimitive.booleanOrNull != null) }
            account["BaselineIds"]?.let { require(it.jsonArray.size == cash.baselineIds.size) }
            entries.forEach { moneyRecord(it) }
            validate(entries, "Amount")
            require(entries.size == cash.entries.size)
            put("cash", parse(StateCodec.encodeCash(cash)))
            validate(rows("plans"), "Amount")
            val plans = requireNotNull(SavingsPlans.decode(text("plans")))
            require(plans.size == rows("plans").size)
            rows("plans").forEach { entry ->
                moneyRecord(entry, "Fee", "Increase")
                val plan = entry.jsonObject
                java.time.LocalDate.parse(plan.getValue("Start").jsonPrimitive.content.take(10))
                plan["LastBooked"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }?.let { java.time.LocalDate.parse(it.take(10)) }
                require(plan.getValue("Day").jsonPrimitive.int in 1..28)
                require(plan.getValue("Amount").jsonPrimitive.double > 0)
                plan["Active"]?.let { require(it.jsonPrimitive.booleanOrNull != null) }
            }
            put("plans", parse(SavingsPlans.encode(plans)))
            validate(rows("alerts"), "TargetPrice")
            rows("alerts").forEach { entry ->
                val row = entry.jsonObject
                moneyRecord(entry, "Peak", "Target2")
                row["Currency2"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }?.let {
                    require(it == row.getValue("Currency").jsonPrimitive.content)
                }
                for (field in listOf("TriggeredAt", "SnoozeUntil")) {
                    row[field]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }?.let { require(StateCodec.parseTime(it) > 0L) }
                }
            }
            val alerts = requireNotNull(StateCodec.decodeAlerts(text("alerts")))
            require(alerts.size == rows("alerts").size && alerts.all(::shared))
            put("alerts", parse(StateCodec.encodeAlerts(alerts)))
            val drawings = requireNotNull(Drawings.decode(text("drawings")))
            raw.getValue("drawings").jsonObject.forEach { (symbol, list) ->
                validate(list.jsonArray, "P1")
                require(list.jsonArray.size == drawings.getValue(symbol).size)
            }
            sameKeys("drawings", Drawings.encode(drawings))
            sameKeys("notes", TickerMeta.encodeNotes(requireNotNull(TickerMeta.decodeNotes(text("notes")))))
            raw.getValue("targets").jsonObject.values.forEach { moneyRecord(it, "Price") }
            sameKeys("targets", TickerMeta.encodeTargets(requireNotNull(TickerMeta.decodeTargets(text("targets")))))
            sameKeys("rebalance", Planner.encodeTargets(Planner.decodeTargets(text("rebalance"))))
        }
    }
}
