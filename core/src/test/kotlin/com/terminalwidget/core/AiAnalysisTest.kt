package com.terminalwidget.core

import kotlinx.serialization.json.*
import kotlin.test.*

class AiAnalysisTest {
    private val gemini = AiConfig(AiProvider.GEMINI, "gemini-test")
    private val ollama = AiConfig(AiProvider.OLLAMA, "demo:small", "http://127.0.0.1:11434")
    private val now = 1_800_000_000L

    @Test fun noRemoteByDefaultAndNoOriginOverrideForGemini() {
        assertFalse(AiConfig().remote)
        assertFails { AiConfig().url(false) }
        assertFails { AiConfig(AiProvider.NANO).url(false) }
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent",
            gemini.copy(origin = "https://example.com").url(false))
        assertFails { gemini.copy(model = "gemini-x?key=value").url(false) }
        assertEquals("http://127.0.0.1:11434/api/chat", ollama.url(false))
        assertEquals("https://host.example:11434/api/tags", ollama.copy(origin = "https://host.example:11434/").url(true))
        for (unsafe in listOf("http://192.168.1.3:11434", "http://127.0.0.1.example.org:80", "https://user@host",
            "https://host/redirect", "https://host?key=value", "https://host#fragment", "file:///local")) {
            assertFails { ollama.copy(origin = unsafe).url(false) }
        }
    }

    @Test fun parseOnlyCompleteModelText() {
        fun candidate(reason: String) = """{"candidates":[{"finishReason":"$reason","content":{"parts":[{"thought":true,"text":"hidden"},{"text":"visible"}]}}]}"""
        assertEquals("visible", gemini.answer(candidate("STOP")))
        assertNull(gemini.answer(candidate("SAFETY")))
        assertNull(gemini.answer(candidate("MAX_TOKENS")))
        assertNull(gemini.answer("""{"error":{"message":"secret"}}"""))
        val msg = """{"done":true,"message":{"role":"assistant","content":"visible"}}"""
        assertEquals("visible", ollama.answer(msg))
        assertNull(ollama.answer(msg.replace("true", "false")))
        assertNull(ollama.answer(msg.replace("visible", "<think>hidden</think>")))
        assertNull(ollama.answer(msg.replace("visible", "")))
        assertNull(ollama.answer(msg.replace("true", "true,\"done_reason\":\"length\"")))
    }

    @Test fun providerSpecificModelDiscoveryAndBodyEscaping() {
        val models = """{"models":[{"name":"models/gemini-a","supportedGenerationMethods":["generateContent"]},{"name":"models/gemini-b","supportedGenerationMethods":["embedContent"]}]}"""
        assertEquals(listOf("gemini-a"), gemini.models(models))
        assertEquals(listOf("demo:small"), ollama.models("""{"models":[{"name":"demo:small"},{"name":"invalid ?"}]}"""))
        val input = "data \"quoted\"\n{}"
        val body = Json.parseToJsonElement(ollama.body(input)).jsonObject
        assertEquals(input, body.getValue("messages").jsonArray.single().jsonObject.getValue("content").jsonPrimitive.content)
        assertEquals(JsonPrimitive(false), body["stream"])
        val part = Json.parseToJsonElement(gemini.body(input)).jsonObject.getValue("contents").jsonArray.single()
        assertEquals(input, part.jsonObject.getValue("parts").jsonArray.single().jsonObject.getValue("text").jsonPrimitive.content)
    }

    @Test fun chartAndStrategyOnlySeeHistoricalBars() {
        val bars = List(25) { Bar(now - 23 + it, 1.0 + it) }
        val model = Charts.build(ChartSeries("ABC", "Test", "EUR", "", 25.0, null, now, 0, bars), Timeframe.M1, ChartOptions())
        fun request(strategy: Boolean, time: Long) = AiAnalysis.stock("ABC", Timeframe.M1, "EUR", model, strategy, time)
        assertNull(request(false, now - 5))
        val stock = request(false, now)!!
        assertEquals(JsonPrimitive(24.0), stock.facts["close"])
        assertEquals(stock.facts, request(true, now)!!.facts)
        assertEquals(AiAnalysis.Task.STRATEGY, request(true, now)!!.task)
        assertTrue(stock.prompt(false).contains("German"))
        assertTrue(stock.prompt(true).contains("English"))
        assertNull(stock.checkedAnswer("Gain of 8735.63 percent"))
        assertEquals("Momentum is positive", stock.checkedAnswer("Momentum is positive"))
    }

    @Test fun portfolioAndBotProjectionsExcludeIdentifiersAmountsAndMissingData() {
        val q = Quote("PRIVATE", "Confidential", "EUR", 123.45, 122.0, time = now)
        val summary = Portfolio.summarize(listOf(Position(q.symbol, 272.0, 100.0)), mapOf(q.symbol to q), FxRates(), "EUR")
        val facts = AiAnalysis.portfolio(summary, now)!!.facts
        assertEquals(setOf("oldestQuoteUTC", "holdingCount", "largestWeightsPct", "dayReturnPct", "effectiveHoldings"), facts.keys)
        assertFalse(facts.toString().contains("PRIVATE"))
        assertFalse(facts.toString().contains("123.45"))
        assertNull(AiAnalysis.portfolio(summary, now + 90_000))
        assertNull(AiAnalysis.bots(emptyList(), now * 1000))
        val bots = AiAnalysis.bots(listOf(TerminalInsights.Simulation("PRIVATE", 4.0, 0.1)), now * 1000)!!
        assertFalse(bots.prompt(true).contains("PRIVATE"))
        assertFalse(bots.facts.toString().contains("4.0"))
        assertNull(bots.checkedAnswer("Fees were 20%"))
        assertEquals("• Check the period\n• Compare fees", bots.checkedAnswer("1. Check the period\n2) Compare fees"))
        assertNull(bots.checkedAnswer("1. Fees were 20%"))
        assertNull(bots.checkedAnswer("2.7% net return"))
        val comparison = AiAnalysis.bots(listOf(
            TerminalInsights.Simulation("First", 4.0, 0.1),
            TerminalInsights.Simulation("Other", -1.0, 0.1)
        ), now * 1000)!!.facts
        assertEquals("""["A"]""", comparison["highestNetReturnSinceStart"].toString())
        assertEquals("""["A","B"]""", comparison["lowestFeeRatioToStart"].toString())
        assertEquals("""["B"]""", comparison["negativeNetReturn"].toString())
    }

    @Test fun newsIsDeduplicatedAndDoesNotIncludeLinksOrFutureClaims() {
        val item = Headline("Topic", "Source", "https://example.org/private", now, "Excerpt")
        assertNull(AiAnalysis.news("ABC", listOf(item), now - 1))
        val news = AiAnalysis.news("ABC", listOf(item, item, item.copy(time = now + 1, title = "Future")), now)!!
        assertEquals(1, news.facts.getValue("reports").jsonArray.size)
        assertFalse(news.prompt(true).contains("private"))
        assertFalse(news.prompt(true).contains("Future"))
        assertTrue(news.prompt(true).contains("Excerpt"))
        assertNull(news.checkedAnswer("""{"highlights":["Unsupported claim"]}"""))
        val picked = news.checkedAnswer("""{"highlights":[1,1,7,0,"Unsupported claim"]}""")!!
        assertTrue(picked.contains("Source"))
        assertEquals("Source · 2027-01-15\nTopic\nExcerpt", picked)
        assertNull(news.checkedAnswer("""{"highlights":[2]}"""))
        assertFalse(picked.contains("Unsupported"))
        val schema = Json.parseToJsonElement(ollama.body(news.prompt(true), true)).jsonObject.getValue("format")
        assertEquals(JsonPrimitive("object"), schema.jsonObject["type"])
        assertTrue(gemini.body(news.prompt(true), true).contains("application/json"))
    }
}
