package com.terminalwidget.core

import kotlinx.serialization.json.*
import kotlin.test.*
import java.io.IOException

class CloudSyncTest {
    // Produced and accepted by New-CloudSnapshot / Read-CloudSnapshot at desktop 8892d36.
    private val fixture = javaClass.getResource("/widget43.json")!!.readText()
    private val revision = Revision(7, "20688e5b53a6c853a60f9d8abeadc647d6ff1877ca57c7338a42b3b1d3b372a2")
    private val doc = WidgetDocument.read(fixture, revision)
    private fun JsonObject.with(key: String, raw: String) = JsonObject(this + (key to Json.parseToJsonElement(raw)))
    private val extra = doc.data.with("Watchlist", """["DEMO","XYZ","ABC"]""")
    private val erased = doc.data.with("notes", "{}")
    private val newNotes = doc.data.with("notes", """{"XYZ":{"Text":"neu","Updated":"2026-02-01"}}""")
    private val base = Checkpoint(revision, Dataset.entries.associateWith { it.hash(doc.data) })

    private inner class Server : RevisionStore {
        var payload = fixture
        var number = revision.number
        var failAfter = false
        var conflict = false
        override fun head() = if (number == 0L) null else Revision(number, cloudHash(payload))
        override fun read(revision: Revision) = payload
        override fun append(expected: Long, document: String): Long {
            if (expected != number || conflict) throw SyncFailure("409")
            payload = document
            number++
            if (failAfter) throw IOException()
            return number
        }
    }
    private class Local(var data: JsonObject) : LocalReplica {
        var saved: Checkpoint? = null
        var backup = false
        var fail = false
        override fun snapshot() = data
        override fun prepare(expected: JsonObject) {
            check(!fail && expected == data)
            backup = true
        }
        override fun install(expected: JsonObject, next: JsonObject, checkpoint: Checkpoint) {
            check(expected == data && (next == data || backup))
            data = next
            saved = checkpoint
        }
    }
    private val server = Server()
    private val local = Local(extra)
    private val cycle = CloudCycle(server, local, "main")

    @Test fun cachedDesktopTracksOnlyConfirmedRevisions() {
        val remote = Server()
        val cached = CachedRevisions(remote)
        assertNull(cached.snapshot())
        cached.read(revision)
        assertEquals(revision to fixture, cached.snapshot())
        val patched = doc.patch(extra)
        remote.conflict = true
        assertFailsWith<SyncFailure> { cached.append(revision.number, patched) }
        assertEquals(revision to fixture, cached.snapshot())
        remote.conflict = false
        cached.append(revision.number, patched)
        assertEquals(remote.head()!! to patched, cached.snapshot())
        val (head, text) = cached.snapshot()!!
        assertEquals(head, DesktopView.read(text, head).revision)
    }

    @Test fun desktopRoundTripPreservesUnmappedFields() {
        val edited = extra.with("transactions", doc.data["transactions"].toString().replace("20.0", "24.0"))
            .with("alerts", doc.data["alerts"].toString().replace("40.0", "41.0"))
        val text = doc.patch(edited)
        val out = Json.parseToJsonElement(text).jsonObject.getValue("files").jsonObject
        assertTrue("MarketPrice" in out.getValue("transactions.json").jsonPrimitive.content)
        assertTrue("\"Push\":false" in out.getValue("alerts.json").jsonPrimitive.content)
        val old = Json.parseToJsonElement(fixture).jsonObject.getValue("files").jsonObject
        for (k in old.keys - setOf("transactions.json", "alerts.json")) assertEquals(old[k], out[k])
        assertEquals(edited, WidgetDocument.read(text, Revision(8, cloudHash(text))).data)
        assertEquals("Öl", edited.getValue("WatchGroups").jsonArray.single().jsonObject["Name"]!!.jsonPrimitive.content)
        assertEquals(1, edited.getValue("drawings").jsonObject.size)
    }

    @Test fun secondaryDepotDoesNotTouchMain() {
        val other = WidgetDocument.read(fixture, revision, "demo")
        assertTrue("DEMO" in other.data.getValue("positions").jsonObject)
        val text = other.patch(other.data.with("positions", "{}").with("rebalance","{}"))
        assertEquals(doc.data, WidgetDocument.read(text, Revision(8, cloudHash(text))).data)
        assertFails { WidgetDocument.read(fixture, revision, "missing") }
    }

    @Test fun firstLinkRequiresExplicitChoiceAndCurrentPreview() {
        val plan = cycle.run(null)!!
        assertTrue(plan.requiresReview)
        assertNull(local.saved)
        assertFails { cycle.run(null, approval = Approval(plan.fingerprint, emptyMap())) }
        val download = Approval(plan.fingerprint, mapOf(Dataset.WATCH to Direction.DOWNLOAD))
        local.data = erased
        assertFails { cycle.run(null, approval = download) }
        local.data = extra
        assertNull(cycle.run(null, approval = download))
        assertEquals(doc.data, local.data)
        assertTrue(local.backup)
        assertEquals(7, server.number)
    }

    @Test fun identicalPreviewOnlyConfirmsCheckpoint() {
        local.data = doc.data
        val preview = cycle.run(null, preview = true)!!
        assertTrue(preview.changes.isEmpty())
        assertNull(cycle.run(null, approval = Approval(preview.fingerprint, emptyMap())))
        assertEquals(revision, local.saved!!.revision)
        assertEquals(7, server.number)
        assertFalse(local.backup)
    }

    @Test fun keepCloudOverridesEvenSuggestedUploads() {
        local.data = extra.with("notes", "{}")
        val plan = cycle.run(base, preview = true)!!
        assertTrue(plan.changes.any { it.direction == Direction.UPLOAD })
        assertTrue(plan.changes.any { it.direction == Direction.REVIEW })
        cycle.run(base, approval = Approval(plan.fingerprint, plan.keepCloud()))
        assertEquals(doc.data, local.data)
        assertTrue(local.backup)
        assertEquals(fixture, server.payload)
        assertEquals(7, server.number)
    }

    @Test fun authDiagnosticsAreAllowlisted() {
        val path = "/auth/v1/token?grant_type=password"
        val body = """{"error_code":"invalid_credentials","msg":"secret"}"""
        assertContains(cloudError(400, path, body), "Passwort")
        assertContains(cloudError(400, "/auth/v1/verify", ""), "Code")
        assertContains(cloudError(400, "/rest/v1/rpc/widget_append", ""), "Revision")
        for (error in listOf(body, "secret", """{"code":"secret"}""")) {
            assertFalse(cloudError(400, path, error).contains("secret"))
        }
        val project = "abcdefghijklmnopqrst"
        assertTrue(publicEndpoint(projectOrigin(project), "sb_publishable_test"))
        assertFalse(publicEndpoint(projectOrigin("$project.example.org"), "sb_publishable_test"))
    }

    @Test fun lostResponseDoesNotDuplicate() {
        server.failAfter = true
        assertFailsWith<IOException> { cycle.run(base) }
        assertNull(local.saved)
        assertNull(cycle.run(base))
        assertEquals(8, server.number)
        assertEquals(8, local.saved!!.revision.number)
        assertNull(cycle.run(local.saved))
        assertEquals(8, server.number)
    }

    @Test fun disjointChangesMergeInOneRevision() {
        server.payload = doc.patch(newNotes)
        server.number++
        assertNull(cycle.run(base))
        assertEquals(extra["Watchlist"], local.data["Watchlist"])
        assertEquals(newNotes["notes"], local.data["notes"])
        assertEquals(9, server.number)
    }

    @Test fun deletionRequiresReviewBothWays() {
        local.data = erased
        assertTrue(cycle.run(base)!!.requiresReview)
        local.data = doc.data
        server.payload = doc.patch(erased)
        server.number++
        val plan = cycle.run(base)!!
        assertEquals(1, plan.changes.single().onlyLocal)
        cycle.run(base, approval = Approval(plan.fingerprint, mapOf(Dataset.NOTES to Direction.DOWNLOAD)))
        assertEquals(erased, local.data)
    }

    @Test fun conflictNeverSplitsFinancialRecords() {
        local.data = doc.data.with("positions", doc.data["positions"].toString().replace("20.0", "21.0"))
        server.payload = doc.patch(doc.data.with("cash", doc.data["cash"].toString().replace("20.0", "23.0")))
        server.number++
        val plan = cycle.run(base)!!
        assertEquals(Dataset.ACCOUNT, plan.changes.single().dataset)
        assertTrue(plan.requiresReview)
        assertNull(local.saved)
        assertEquals(8, server.number)
    }

    @Test fun missingRollbackAndStaleHeadCannotWrite() {
        local.fail = true
        assertFails { cycle.run(base) }
        local.fail = false
        server.conflict = true
        assertFails { cycle.run(base) }
        assertEquals(fixture, server.payload)
        for (n in listOf(0L, 6L)) {
            server.number = n
            assertFails { cycle.run(base) }
        }
        assertNull(local.saved)
    }

    @Test fun rejectsCorruptOrLossyDocuments() {
        assertFails { WidgetDocument.read(fixture + " ", revision) }
        val tx = doc.data.getValue("transactions").jsonArray.single()
        for (bad in listOf("[{}]", "[$tx,$tx]", "[$tx,null]")) {
            assertFails { WidgetDocument.normalize(doc.data.with("transactions", bad)) }
        }
        assertFails { doc.patch(doc.data.with("cash", "{}")) }
        assertFails { doc.patch(doc.data.with("Watchlist", """["XYZ","XYZ"]""")) }
        for (bad in listOf(fixture.replace("Öl", "sb_secret_fake"), fixture.replace("snapshots.json", "other.json"))) {
            assertFails { WidgetDocument.read(bad, Revision(7, cloudHash(bad))) }
        }
    }

    @Test fun restrictsCredentialsAndUnsupportedRules() {
        val url = "https://abcdefghijklmnopqrst.supabase.co"
        assertTrue(publicEndpoint(url, "sb_publishable_fake"))
        assertTrue(publicEndpoint(url, "x.eyJyb2xlIjoiYW5vbiJ9.x"))
        assertFalse(publicEndpoint("$url.evil.test", "sb_publishable_fake"))
        assertFalse(publicEndpoint(url, "sb_secret_fake"))
        assertFalse(publicEndpoint(url, "x.eyJyb2xlIjoic2VydmljZV9yb2xlIn0.x"))
        assertFalse(WidgetDocument.shared(Alert("1","XYZ","Eigenes Ziel <=",0.0)))
        assertFalse(WidgetDocument.shared(Alert("1","XYZ",">=",0.0, condition2="Gewicht >=")))
    }

    @Test fun uploadingIndependentListAlsoUpdatesDesktopMaster() {
        local.data = doc.data.with("WatchGroups", """[{"Name":"Öl","Symbols":["XYZ","NEW"]}]""")
        assertNull(cycle.run(base))
        assertTrue(JsonPrimitive("NEW") in local.data.getValue("Watchlist").jsonArray)
        assertEquals(local.data, WidgetDocument.read(server.payload, server.head()!!).data)
    }

    @Test fun changedRemoteInvalidatesApproval() {
        val plan = cycle.run(null)!!
        server.payload = doc.patch(doc.data.with("Watchlist", """["DEMO","XYZ","OTHER"]"""))
        server.number++
        val changed = server.payload
        assertFailsWith<SyncFailure> {
            cycle.run(null, approval = Approval(plan.fingerprint, mapOf(Dataset.WATCH to Direction.UPLOAD)))
        }
        assertNull(local.saved)
        assertEquals(changed, server.payload)
    }

    /** The PC uploads all the time (bots, simulators). A preview only depends on what it shows. */
    @Test fun previewSurvivesUploadsOfOtherData() {
        local.data = erased
        val plan = cycle.run(base, preview = true)!!
        val root = Json.parseToJsonElement(fixture).jsonObject
        val settings = root.getValue("settings").jsonObject
        server.payload = JsonObject(root + ("settings" to JsonObject(settings + ("BotLast" to JsonPrimitive("2026-12-22 17:00"))))).toString()
        server.number++
        assertNotEquals(fixture, server.payload)
        assertNull(cycle.run(base, approval = Approval(plan.fingerprint, mapOf(Dataset.NOTES to Direction.UPLOAD))))
        // the newer upload of the PC is kept and only the approved area changes
        assertTrue("2026-12-22 17:00" in server.payload)
        assertEquals(revision.number + 2, server.number)
        assertEquals(erased, WidgetDocument.read(server.payload, server.head()!!).data)
    }

    @Test fun previewNamesWhatWasDeletedAndWhere() {
        val ids = doc.data.getValue("transactions").jsonArray.size
        assertTrue(ids > 0)
        local.data = doc.data.with("transactions", "[]")
        val phone = cycle.run(base, preview = true)!!.changes.single { it.dataset == Dataset.ACCOUNT }
        assertEquals(Direction.REVIEW, phone.direction)
        assertTrue(phone.removal!!.onPhone)
        assertTrue(phone.removal!!.what.startsWith("$ids Buchung"), phone.removal!!.what)

        local.data = doc.data
        server.payload = doc.patch(erased)
        server.number++
        val cloud = cycle.run(base, preview = true)!!.changes.single()
        assertEquals(Removal(false, "1 Notiz"), cloud.removal)

        // both sides changed, or never compared before: nobody can say who deleted
        local.data = doc.data.with("notes", """{"XYZ":{"Text":"neu","Updated":"2026-02-01"}}""")
        assertNull(cycle.run(null, preview = true)!!.changes.first().removal)
    }

    @Test fun noSilentCurrencyOrPriceFallback() {
        for (invalid in listOf("""{"XYZ":{"Shares":1,"AvgPrice":20}}""",
                """{"XYZ":{"Shares":1,"AvgPrice":"oops","Currency":"EUR"}}""")) {
            assertFails { WidgetDocument.normalize(doc.data.with("positions", invalid)) }
        }
    }

    @Test fun alertStateOfBothDevicesSyncsWithoutReview() {
        val alerts = StateCodec.decodeAlerts(doc.data["alerts"].toString())!!
        fun hit(ms: Long) = doc.data.with("alerts", StateCodec.encodeAlerts(alerts.map { it.copy(triggered = true, triggeredAt = ms) }))
        local.data = hit(1_780_000_000_000)
        server.payload = doc.patch(hit(1_780_000_060_000))
        server.number++
        assertTrue(cycle.run(base)!!.requiresReview) // a checkpoint from before 1.5 has no common list yet
        assertNull(cycle.run(base.copy(alerts = doc.data.getValue("alerts").jsonArray)))
        assertEquals(hit(1_780_000_060_000), local.data)
        assertEquals(local.data, WidgetDocument.read(server.payload, server.head()!!).data)
        assertEquals(local.data["alerts"], local.saved!!.alerts)
    }
}
