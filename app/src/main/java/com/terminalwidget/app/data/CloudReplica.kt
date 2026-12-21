package com.terminalwidget.app.data

import android.content.Context
import android.util.AtomicFile
import com.terminalwidget.core.*
import kotlinx.serialization.json.*
import java.io.File
import java.util.UUID

/** Financial data, queue acknowledgements and the common ancestor share one preference commit. */
internal class CloudReplica(private val context: Context, private val account: String) : LocalReplica {
    var changed = false
        private set
    private val store = Store(context)
    private val prefs = store.prefs

    fun checkpoint(): Checkpoint? {
        check(prefs.getString("cloud.account", null) == account)
        val rev = prefs.getLong("cloud.revision", 0)
        if (rev == 0L) return null
        return Checkpoint(Revision(rev, prefs.getString("cloud.checksum", null)!!),
            Dataset.entries.associateWith { prefs.getString("cloud.hash.$it", null)!! },
            prefs.getString("cloud.base.alerts", null)?.let { Json.parseToJsonElement(it).jsonArray })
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
                put(k, Json.parseToJsonElement(prefs.getString(k, default)!!))
            }
            val alerts = store.alerts
            require(alerts.size == Json.parseToJsonElement(prefs.getString("alerts", "[]")!!).jsonArray.size)
            put("alerts", Json.parseToJsonElement(StateCodec.encodeAlerts(alerts.filter(WidgetDocument::shared))))
        }
        WidgetDocument.normalize(raw)
    }

    private fun verify(expected: JsonObject) {
        if (snapshot() != expected) throw SyncFailure("Lokale Änderungen. Erneut prüfen.")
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
        if (!file.readFully().contentEquals(backup.toByteArray())) throw SyncFailure("Sicherheitskopie fehlgeschlagen.")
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
                } else edit.putString(key, value.toString())
                if (key == "plans") edit.remove("plans_checked").remove("plans_waiting")
            }
            if (Dataset.WATCH.slice(expected) != Dataset.WATCH.slice(next)) {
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
            for ((dataset, hash) in checkpoint.hashes) edit.putString("cloud.hash.$dataset", hash).remove("cloud.pending.$dataset")
            edit.putString("cloud.base.alerts", checkpoint.alerts?.toString()) // null removes the key
            edit.putLong("cloud.revision", checkpoint.revision.number)
                .putString("cloud.checksum", checkpoint.revision.checksum)
                .putLong("cloud.last", System.currentTimeMillis())
            if (!edit.commit()) throw SyncFailure("Lokales Speichern fehlgeschlagen.")
            changed = expected != next
        }
    }
}
