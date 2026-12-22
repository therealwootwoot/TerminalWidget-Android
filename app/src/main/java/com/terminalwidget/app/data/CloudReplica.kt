package com.terminalwidget.app.data

import com.terminalwidget.core.tr
import android.content.Context
import android.util.AtomicFile
import com.terminalwidget.core.*
import kotlinx.serialization.json.*
import java.io.File
import java.util.UUID

/**
 * Financial data, queue acknowledgements and the common ancestor share one database transaction.
 * [depot] "" is the main ledger with everything that exists once per account; another depot has its own
 * checkpoint and only holds [DEPOT_DATASETS].
 */
internal class CloudReplica(private val context: Context, private val account: String, private val depot: String = Store.HOME) : LocalReplica {
    val scope: Collection<Dataset> = if (depot == Store.HOME) Dataset.entries else DEPOT_DATASETS
    private val mark = if (depot == Store.HOME) "cloud." else "cloud.depot.$depot."
    private fun own(key: String) = Store.depotKey(key, depot)
    var changed = false
        private set
    private val store = Store(context, depot)
    private val prefs = store.prefs

    fun checkpoint(): Checkpoint? {
        check(prefs.getString("cloud.account", null) == account)
        val rev = prefs.getLong("${mark}revision", 0)
        if (rev == 0L) return null
        return Checkpoint(Revision(rev, prefs.getString("${mark}checksum", null)!!),
            scope.associateWith { prefs.getString("${mark}hash.$it", null)!! },
            prefs.getString("${mark}base.alerts", null)?.let { Json.parseToJsonElement(it).jsonArray })
    }

    override fun snapshot(): JsonObject = synchronized(Store.dataLock) {
        check(prefs.getString("cloud.account", null) == account)
        val lists = store.watchlists
        val primary = lists.firstOrNull { it.id == Store.MAIN } ?: lists.first()
        fun symbols(id: String) = Json.parseToJsonElement(prefs.getString(store.key(id), null)
            ?: StateCodec.encodeWatchlist(store.watchlistOf(id)))
        val groups = lists.filterNot { it == primary }
        val raw = buildJsonObject {
            put("Watchlist", symbols(primary.id))
            put("WatchGroups", buildJsonArray {
                groups.forEach { ref -> add(buildJsonObject {
                    put("Name", ref.name)
                    put("Symbols", symbols(ref.id))
                }) }
            })
            for (k in listOf("positions","transactions","cash","plans","drawings","notes","targets","rebalance")) {
                val default = when (k) {
                    "transactions", "plans" -> "[]"
                    "cash" -> StateCodec.encodeCash(store.cash)
                    else -> "{}"
                }
                put(k, Json.parseToJsonElement(prefs.getString(if (k in ownKeys) own(k) else k, default)!!))
            }
            val alerts = store.alerts
            require(alerts.size == Json.parseToJsonElement(prefs.getString("alerts", "[]")!!).jsonArray.size)
            put("alerts", Json.parseToJsonElement(StateCodec.encodeAlerts(alerts.filter(WidgetDocument::shared))))
        }
        scope.only(WidgetDocument.normalize(raw))
    }

    private val ownKeys = DEPOT_DATASETS.flatMap { it.keys.toList() }.toSet()

    /** Takes a depot of the PC over that this phone does not know yet. Adds only, nothing local is replaced. */
    fun adopt(ref: DepotRef, data: JsonObject, revision: Revision) {
        synchronized(Store.dataLock) {
            check(prefs.getString("cloud.account", null) == account && store.depots.none { it.id == ref.id || it.cloudId == ref.cloudId })
            val edit = prefs.edit().putString("depots", store.encodeDepots(store.depots + ref))
            for (key in ownKeys) edit.putString(own(key), data.getValue(key).toString())
            for (d in DEPOT_DATASETS) edit.putString("${mark}hash.$d", d.hash(data))
            edit.putLong("${mark}revision", revision.number).putString("${mark}checksum", revision.checksum)
            if (!edit.commit()) throw SyncFailure(tr("Lokales Speichern fehlgeschlagen."))
            changed = true
        }
    }

    private fun verify(expected: JsonObject) {
        if (snapshot() != expected) throw SyncFailure(tr("Lokale Änderungen. Erneut prüfen."))
    }

    override fun prepare(expected: JsonObject) {
        val backup = synchronized(Store.dataLock) {
            verify(expected)
            Backup.encode(store)
        }
        val file = AtomicFile(File(context.noBackupFilesDir, "before-cloud.json"))
        val stream = file.startWrite()
        try {
            stream.write(backup.toByteArray())
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
        if (!file.readFully().contentEquals(backup.toByteArray())) throw SyncFailure(tr("Sicherheitskopie fehlgeschlagen."))
    }

    override fun install(expected: JsonObject, next: JsonObject, checkpoint: Checkpoint) {
        synchronized(Store.dataLock) {
            verify(expected)
            val edit = prefs.edit()
            for ((key, value) in next) {
                if (expected[key] == value || key.startsWith("Watch")) continue
                if (key == "alerts") {
                    val retained = store.alerts.filterNot(WidgetDocument::shared)
                    val incoming = requireNotNull(StateCodec.decodeAlerts(value.toString()))
                    require(incoming.none { a -> retained.any { it.id == a.id } })
                    edit.putString(key, StateCodec.encodeAlerts(incoming + retained))
                } else edit.putString(if (key in ownKeys) own(key) else key, value.toString())
                if (key == "plans") edit.remove(own("plans_checked")).remove(own("plans_waiting"))
            }
            if (Dataset.WATCH in scope && Dataset.WATCH.slice(expected) != Dataset.WATCH.slice(next)) {
                val old = store.watchlists
                val main = old.firstOrNull { it.id == Store.MAIN } ?: old.first()
                val refs = mutableListOf(main)
                edit.putString(store.key(main.id), next.getValue("Watchlist").toString())
                for (group in next.getValue("WatchGroups").jsonArray) {
                    val name = group.jsonObject.getValue("Name").jsonPrimitive.content
                    val ref = old.find { it != main && it.name == name } ?: WatchlistRef(UUID.randomUUID().toString(), name)
                    refs.add(ref)
                    edit.putString(store.key(ref.id), group.jsonObject.getValue("Symbols").toString())
                }
                (old - refs.toSet()).forEach { edit.remove(store.key(it.id)) }
                edit.putString("wl_lists", refs.joinToString("\n") { "${it.id}|${it.name}" })
            }
            for ((dataset, hash) in checkpoint.hashes) edit.putString("${mark}hash.$dataset", hash).remove("${mark}pending.$dataset")
            edit.putString("${mark}base.alerts", checkpoint.alerts?.toString()) // null removes the key
            edit.putLong("${mark}revision", checkpoint.revision.number)
                .putString("${mark}checksum", checkpoint.revision.checksum)
                .putLong("cloud.last", System.currentTimeMillis())
            if (!edit.commit()) throw SyncFailure(tr("Lokales Speichern fehlgeschlagen."))
            changed = expected != next
        }
    }
}
