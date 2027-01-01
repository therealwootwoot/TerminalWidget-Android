package com.terminalwidget.app.data

import com.terminalwidget.core.tr
import android.content.Context
import com.terminalwidget.core.*
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

/**
 * One sync over the main ledger and every further depot. Each depot is compared on its own, so a conflict in
 * one of them never decides about another. The first one that needs a decision ends the run; the rest follows
 * after the approval.
 */
internal class DepotSync(private val context: Context, server: RevisionStore, private val account: String, private val linked: String) {
    private val server = CachedRevisions(server)
    fun desktopSnapshot() = server.snapshot()
    private val store = Store(context)
    private val prefs = store.prefs
    val problems = mutableListOf<String>()
    var changed = false
        private set
    /** names of the datasets that went up and came down, for the history */
    val up = mutableSetOf<String>()
    val down = mutableSetOf<String>()

    private fun cycle(depot: String, cloudId: String, preview: Boolean, approval: Approval?): SyncPlan? {
        val local = CloudReplica(context, account, depot)
        try {
            return CloudCycle(server, local, cloudId, local.scope) { sent, received, _ -> sent.mapTo(up) { it.name }; received.mapTo(down) { it.name } }.run(local.checkpoint(), preview, approval)?.copy(depot = depot)
        } finally {
            changed = changed || local.changed
        }
    }

    private fun linkedHome() = prefs.getLong("cloud.revision", 0) > 0

    fun run(preview: Boolean, approval: Approval?, auto: Boolean): SyncPlan? {
        val target = approval?.depot
        if (target != null) {
            val cloudId = if (target == Store.HOME) linked else store.depots.firstOrNull { it.id == target }?.cloudId
                ?: throw SyncFailure(tr("Vorschau veraltet. Erneut prüfen."))
            cycle(target, cloudId, false, approval)?.let { return it }
        }
        // after a manual approval without automatic sync the other depots are shown before anything is replaced
        val show = preview || (approval != null && !auto)
        // before the first link the main ledger decides alone
        val notes = if (linkedHome()) directory(apply = !preview) else emptyList()
        val home = if (target == Store.HOME) null else cycle(Store.HOME, linked, show, null)?.also {
            if (it.changes.isNotEmpty() || it.first) return it.copy(notes = notes)
        }
        if (linkedHome()) for (ref in store.depots) {
            val cloudId = ref.cloudId ?: continue
            // still to be created: a preview only announces it, and a failed attempt is already reported by [directory]
            if (ref.id == target || (!store.depotSynced(ref.id) && ids().none { it == cloudId })) continue
            val plan = guarded(ref) {
                val plan = cycle(ref.id, cloudId, show, null)
                // same content on both sides: nothing to decide
                if (plan != null && plan.changes.isEmpty() && plan.first && !preview) cycle(ref.id, cloudId, false, Approval(plan.fingerprint, emptyMap(), ref.id))
                else plan
            }
            if (plan != null && plan.changes.isNotEmpty()) return plan.copy(notes = notes)
        }
        return if (preview) home?.copy(notes = notes) else null
    }

    private fun remember() = prefs.edit().putString("cloud.depots.seen", list().first.let { "${it.number}/${it.checksum}" }).apply()

    private var listed: Pair<Revision, List<Pair<String, String>>>? = null
    private fun list(): Pair<Revision, List<Pair<String, String>>> {
        val head = server.head() ?: throw SyncFailure(tr("Kein Cloud-Stand. Erstimport am PC erforderlich."))
        return listed?.takeIf { it.first == head } ?: (head to WidgetDocument.depots(server.read(head), head)).also { listed = it }
    }
    private fun ids() = list().second.map { it.first }

    /**
     * Brings the list of depots in line: names from the PC, new depots in both directions. A depot removed on the
     * PC stays on the phone as a local one. Without [apply] it only says what would happen.
     */
    private fun directory(apply: Boolean): List<String> {
        val head = server.head() ?: throw SyncFailure(tr("Kein Cloud-Stand. Erstimport am PC erforderlich."))
        val seen = "${head.number}/${head.checksum}"
        // the list can only change with a revision or on the phone
        if (prefs.getString("cloud.depots.seen", null) == seen && store.depots.none { it.cloudId != null && !store.depotSynced(it.id) }) return emptyList()
        val notes = mutableListOf<String>()
        var complete = true
        val names = list().second.toMap()
        if (apply) names[linked]?.let { if (store.homeName != it) { store.homeName = it; changed = true } }
        for (ref in store.depots) {
            val cloudId = ref.cloudId ?: continue
            val name = names[cloudId]
            when {
                name != null -> if (apply && name != ref.name) update(ref.id) { it.copy(name = name) }
                store.depotSynced(ref.id) -> {
                    notes += tr("„{0}“ gibt es am PC nicht mehr. Es bleibt auf dem Handy, ohne Abgleich.", ref.name)
                    if (apply) {
                        problems += notes.last()
                        detach(ref.id)
                    }
                }
                !apply -> notes += tr("„{0}“ wird am PC neu angelegt.", ref.name)
                else -> guarded(ref) { create(ref, cloudId) }
            }
        }
        val known = store.depots.mapNotNull { it.cloudId }.toSet() + linked
        for ((id, name) in names) {
            if (id in known) continue
            if (!apply) { notes += tr("„{0}“ wird vom PC übernommen.", name); continue }
            val ref = DepotRef("d" + UUID.randomUUID().toString().replace("-", "").take(12), name, id)
            guarded(ref) {
                val (revision, _) = list()
                val replica = CloudReplica(context, account, ref.id)
                replica.adopt(ref, WidgetDocument.read(server.read(revision), revision, id).data, revision)
                changed = true
                down += Dataset.ACCOUNT.name
            } ?: run { complete = false }
        }
        if (apply && complete) remember()
        return notes
    }

    private fun create(ref: DepotRef, cloudId: String) {
        val (head, _) = list()
        val text = WidgetDocument.withDepot(server.read(head), head, cloudId, ref.name)
        // one revision: the depot together with what is in it
        val document = WidgetDocument.read(text, Revision(head.number + 1, cloudHash(text)), cloudId)
        val replica = CloudReplica(context, account, ref.id)
        val data = replica.snapshot()
        val full = document.patch(kotlinx.serialization.json.JsonObject(document.data + data))
        val number = server.append(head.number, full)
        replica.install(data, data, Checkpoint(Revision(number, cloudHash(full)), DEPOT_DATASETS.associateWith { it.hash(data) }))
        up += Dataset.ACCOUNT.name
    }

    private fun update(id: String, change: (DepotRef) -> DepotRef) {
        synchronized(Store.dataLock) { store.depots = store.depots.map { if (it.id == id) change(it) else it } }
        changed = true
    }

    private fun detach(id: String) = synchronized(Store.dataLock) {
        val edit = prefs.edit().putString("depots", store.encodeDepots(store.depots.map { if (it.id == id) it.copy(cloudId = null) else it }))
        store.forgetDepotSync(edit, id)
        edit.apply()
        changed = true
    }

    /** A depot that cannot be read must not stop the others. Network errors still end the run and are retried. */
    private fun <T> guarded(ref: DepotRef, block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        throw e
    } catch (e: SyncFailure) {
        problems += "„${ref.name}“: ${e.reason}"
        null
    } catch (_: Exception) {
        problems += tr("„{0}“ ist nicht lesbar und wurde übersprungen.", ref.name)
        null
    }
}
