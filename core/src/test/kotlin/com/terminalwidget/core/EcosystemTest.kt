package com.terminalwidget.core

import kotlinx.serialization.json.*
import kotlin.test.*

class EcosystemTest {
    private val fixture = javaClass.getResource("/widget43.json")!!.readText()
    private fun with(vararg files: Pair<String, String>, settings: Map<String, JsonElement> = emptyMap()): DesktopView {
        val root = Json.parseToJsonElement(fixture).jsonObject
        val f = JsonObject(root.getValue("files").jsonObject + files.associate { it.first to JsonPrimitive(it.second) })
        val s = JsonObject(root.getValue("settings").jsonObject + settings)
        val text = JsonObject(root + mapOf("files" to f, "settings" to s)).toString()
        return DesktopView.read(text, Revision(9, cloudHash(text)))
    }

    @Test fun showsEveryDepotAndSimulator() {
        val state = """{"Variants":[{"Id":"A","Name":"Trend","Enabled":true,"Pending":[null],"Book":{"Start":1000,"Cash":400,
            "Positions":{"Symbol":"XYZ","Shares":6,"Avg":100},"Fills":[{"Time":"2026-12-01","Symbol":"XYZ","Side":"BUY","Qty":6,"Price":100,"Fee":1.5,"Pnl":0}]}}]}"""
        val v = with("bot/state.json" to state, settings = mapOf("BotEnabled" to JsonPrimitive(true), "BotPaused" to JsonPrimitive(false), "BotKill" to JsonPrimitive(false)))
        assertEquals(listOf("main" to "Hauptdepot", "demo" to "Beispiel"), v.depots.map { it.id to it.name })
        assertEquals(listOf(Position("DEMO", 3.0, 2.0, "USD")), v.depots[1].positions)
        val bot = v.simulators[0]
        assertEquals("Läuft", bot.status)
        val a = bot.variants!!.single()
        assertEquals(0, a.pending)
        assertEquals(1.5, a.book.fees)
        assertEquals(1060.0, PaperEngine.balance(a.book, mapOf("XYZ" to 110.0)).equity, 1e-9)
        assertEquals(emptyList(), v.simulators[1].variants)
        assertEquals(setOf("XYZ", "DEMO"), v.symbols)
    }

    @Test fun unreadableAccountIsNotShownAsEmpty() {
        assertNull(with("bot/state.json" to """{"Variants":[{"Id":"A","Book":{"Start":1000}}]}""").simulators[0].variants)
        assertNull(with("depots/demo/portfolio.json" to "[").depots[1].positions)
        assertFails { DesktopView.read(fixture, Revision(9, "a".repeat(64))) }
    }

    private fun alerts(vararg a: Alert) = Json.parseToJsonElement(StateCodec.encodeAlerts(a.toList())).jsonArray
    private fun merged(base: Alert, mine: Alert, theirs: Alert) =
        AlertMerge.merge(alerts(base), alerts(mine), alerts(theirs))?.let { StateCodec.decodeAlerts(it.toString())!!.single() }
    private val stop = Alert("s", "XYZ", "Trailing %", 8.0, peak = 100.0)
    private val hit = stop.copy(triggered = true, triggeredAt = 1_780_000_000_000)

    @Test fun alertStateMergesWithoutReview() {
        assertEquals(104.0, merged(stop, stop.copy(peak = 104.0), stop.copy(peak = 103.0))!!.peak)
        assertEquals(1_780_000_060_000, merged(stop, hit, hit.copy(triggeredAt = 1_780_000_060_000))!!.triggeredAt)
        assertTrue(merged(stop, hit, stop.copy(peak = 104.0))!!.triggered)
        // re-armed on the PC, while the phone only noted something else
        assertFalse(merged(hit, hit.copy(peak = 104.0), stop.copy(peak = 0.0))!!.triggered)
        // rule edited on one side wins over a new high on the other
        assertEquals(12.0, merged(stop, stop.copy(peak = 104.0), stop.copy(target = 12.0))!!.target)
        // started over on one side: the old high must not come back
        assertEquals(50.0, merged(stop, stop.copy(peak = 50.0), stop.copy(peak = 104.0))!!.peak)
    }

    @Test fun conflictingRulesAndRemovalsNeedReview() {
        assertNull(merged(stop, stop.copy(target = 5.0), stop.copy(target = 12.0)))
        assertNull(AlertMerge.merge(alerts(stop), alerts(), alerts(stop.copy(peak = 104.0))))
        val mine = stop.copy(id = "m")
        val theirs = stop.copy(id = "t")
        assertEquals(alerts(stop, theirs, mine), AlertMerge.merge(alerts(stop), alerts(stop, mine), alerts(stop, theirs)))
    }

    private val healthy = HealthInput(60_000, 0, 5, true, emptyList(), true, 2, true, true, true, false, 60_000, 0, 0,
        true, 3_600_000, false, true, true, true, 0, false, false)

    @Test fun diagnosisNamesProblems() {
        assertTrue(Diagnostics.check(healthy).all { it.health == Health.OK })
        fun problems(i: HealthInput) = Diagnostics.check(i).filter { it.health == Health.PROBLEM }.map { it.area }
        assertEquals(listOf("Alarme"), problems(healthy.copy(notifications = false)))
        assertEquals(listOf("Sicherung"), problems(healthy.copy(backupKeyReadable = false)))
        assertEquals(listOf("Cloud-Sync"), problems(healthy.copy(cloudReview = true)))
        assertEquals(listOf("Kurse"), problems(healthy.copy(quoteAge = null)))
        assertEquals(listOf("Datenbank"), problems(healthy.copy(storage = StorageHealth.UNSAVED)))
        assertEquals(listOf("Datenbank"), problems(healthy.copy(storage = StorageHealth.OLD)))
        assertEquals(emptyList(), problems(healthy.copy(online = false, quoteAge = 90_000_000)))
        assertTrue(Diagnostics.report("1.5.0", 35, Diagnostics.check(healthy)).startsWith("TerminalWidget 1.5.0 · Android API 35\n[In Ordnung] Verbindung"))
    }
}
