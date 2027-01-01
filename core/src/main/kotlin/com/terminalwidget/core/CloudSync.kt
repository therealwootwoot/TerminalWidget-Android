package com.terminalwidget.core

import kotlinx.serialization.json.*
import java.security.MessageDigest
import java.util.Base64

fun cloudHash(text: String): String = MessageDigest.getInstance("SHA-256")
    .digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

fun publicEndpoint(url: String, key: String): Boolean {
    if (!Regex("https://[a-z0-9]{20}\\.supabase\\.co").matches(url)) return false
    if (Regex("sb_publishable_[A-Za-z0-9_-]+").matches(key)) return true
    if (!Regex("[\\w-]+\\.[\\w-]+\\.[\\w-]+").matches(key)) return false
    return runCatching {
        val claims = String(Base64.getUrlDecoder().decode(key.split('.')[1]), Charsets.UTF_8)
        Json.parseToJsonElement(claims).jsonObject["role"] == JsonPrimitive("anon")
    }.getOrDefault(false)
}

data class Revision(val number: Long, val checksum: String) {
    init { require(number > 0 && checksum.matches(Regex("[a-f0-9]{64}"))) }
}

/** All calls scoped to one authenticated project/user. Only an existing desktop may seed. */
interface RevisionStore {
    fun head(): Revision?
    fun read(revision: Revision): String
    fun append(expected: Long, document: String): Long
}

enum class Dataset(val label: String, vararg val keys: String) {
    ACCOUNT(tr("Depot, Buchungen, Cash, Sparpläne"), "positions", "transactions", "cash", "plans"),
    WATCH(tr("Watchlist und Gruppen"), "Watchlist", "WatchGroups"),
    ALERTS(tr("Alarme"), "alerts"),
    DRAWINGS(tr("Zeichnungen"), "drawings"),
    NOTES(tr("Notizen"), "notes"),
    TARGETS(tr("Kursziele"), "targets"),
    WEIGHTS(tr("Zielgewichte"), "rebalance");

    fun slice(data: JsonObject) = JsonObject(keys.associateWith { data.getValue(it) })
    fun hash(data: JsonObject) = cloudHash(slice(data).toString())

    // Identify removals even when the number of records stays constant.
    fun identities(data: JsonObject): Set<String> = buildSet {
        fun records(prefix: String, rows: JsonArray) {
            rows.forEach { add("$prefix/" + it.jsonObject.getValue("Id").jsonPrimitive.content) }
        }
        for (k in keys) {
            val value = data.getValue(k)
            when (k) {
                "Watchlist" -> value.jsonArray.forEach { add("$k/$it") }
                "WatchGroups" -> value.jsonArray.forEach { group ->
                    val name = group.jsonObject.getValue("Name")
                    add("$k/$name")
                    group.jsonObject.getValue("Symbols").jsonArray.forEach { add("$k/$name/$it") }
                }
                "cash" -> {
                    records(k, value.jsonObject.getValue("Entries").jsonArray)
                    value.jsonObject.getValue("BaselineIds").jsonArray.forEach { add("baseline/$it") }
                }
                "drawings" -> value.jsonObject.forEach { (symbol, rows) -> records(symbol, rows.jsonArray) }
                else -> if (value is JsonArray) records(k, value) else value.jsonObject.keys.forEach { add("$k/$it") }
            }
        }
    }
}

/** MERGE: both sides changed, but every alert has one clear result (see [AlertMerge]). */
enum class Direction { UPLOAD, DOWNLOAD, REVIEW, MERGE }
/** Entries that one side deleted since the last sync while the other side still has them. [what]: "2 Buchungen". */
data class Removal(val onPhone: Boolean, val what: String)
data class Difference(val dataset: Dataset, val direction: Direction, val local: Int, val cloud: Int,
                      val onlyLocal: Int, val onlyCloud: Int, val changed: String, val removal: Removal? = null)
/** [depot]: phone id of the depot this plan is about ("" = main ledger). [notes]: depots that a confirmed sync creates or takes over. */
data class SyncPlan(val revision: Revision, val fingerprint: String, val changes: List<Difference>, val first: Boolean,
                    val mergedAlerts: JsonArray? = null, val depot: String = "", val notes: List<String> = emptyList()) {
    fun keepCloud() = changes.associate { it.dataset to Direction.DOWNLOAD }
    val requiresReview get() = first || changes.any { it.direction == Direction.REVIEW }
}

/** Only disjoint datasets reconcile automatically. Never split the financial ledger. */
object Reconcile {
    fun plan(base: Revision?, hashes: Map<Dataset, String>, head: Revision, local: JsonObject, remote: JsonObject, baseAlerts: JsonArray? = null,
             scope: Collection<Dataset> = Dataset.entries): SyncPlan {
        require(base == null || head.number > base.number || head == base)
        var merged: JsonArray? = null
        val changes = scope.mapNotNull { d ->
            val left = d.slice(local)
            val right = d.slice(remote)
            if (left == right) return@mapNotNull null
            val l = d.identities(local)
            val r = d.identities(remote)
            val direction = when {
                base == null -> Direction.REVIEW
                hashes[d] == d.hash(remote) && l.containsAll(r) -> Direction.UPLOAD
                hashes[d] == d.hash(local) && r.containsAll(l) -> Direction.DOWNLOAD
                d == Dataset.ALERTS && baseAlerts != null -> {
                    merged = AlertMerge.merge(baseAlerts, local.getValue("alerts").jsonArray, remote.getValue("alerts").jsonArray)
                    if (merged == null) Direction.REVIEW else Direction.MERGE
                }
                else -> Direction.REVIEW
            }
            Difference(d, direction, l.size, r.size, (l-r).size, (r-l).size,
                d.keys.filter { left[it] != right[it] }.joinToString { key ->
                    val label = when (key) {
                        "positions" -> tr("Positionen")
                        "transactions" -> tr("Buchungen")
                        "plans" -> tr("Sparpläne")
                        "cash" -> "Cash"
                        "WatchGroups" -> tr("Gruppen")
                        else -> d.label.substringBefore(tr(" und "))
                    }
                    val a = left[key]
                    val b = right[key]
                    val symbols = if (a is JsonObject && b is JsonObject && key != "cash")
                        (a.keys + b.keys).filter { a[it] != b[it] }.take(5) else emptyList()
                    if (symbols.isEmpty()) label else "$label (${symbols.joinToString()})"
                }, when {
                    direction != Direction.REVIEW || base == null -> null
                    // one side still has the last common state, so what is missing on the other was deleted there
                    hashes[d] == d.hash(remote) -> Removal(true, removed(r - l))
                    hashes[d] == d.hash(local) -> Removal(false, removed(l - r))
                    else -> null
                }?.takeIf { it.what.isNotEmpty() })
        }
        // Only what is compared here counts: a new revision with other changes leaves a preview valid.
        // The write itself still names the revision it is based on.
        return SyncPlan(head, cloudHash("$base/$local/${JsonObject(scope.only(remote).toSortedMap())}"), changes, base == null, merged)
    }

    /** "2 Buchungen, 1 Position" from [Dataset.identities]. */
    private fun removed(ids: Set<String>): String {
        fun count(n: Int, one: String, many: String) = if (n == 0) null else if (n == 1) "1 $one" else "$n $many"
        val kinds = ids.groupingBy { it.substringBefore('/') }.eachCount()
        val known = listOfNotNull(
            count(kinds["transactions"] ?: 0, tr("Buchung"), tr("Buchungen")),
            count(kinds["positions"] ?: 0, tr("Position"), tr("Positionen")),
            count(kinds["plans"] ?: 0, tr("Sparplan"), tr("Sparpläne")),
            count(kinds["cash"] ?: 0, tr("Cash-Buchung"), tr("Cash-Buchungen")),
            count(kinds["Watchlist"] ?: 0, tr("Wert der Watchlist"), tr("Werte der Watchlist")),
            count(kinds["WatchGroups"] ?: 0, tr("Eintrag in Gruppen"), tr("Einträge in Gruppen")),
            count(kinds["alerts"] ?: 0, tr("Alarm"), tr("Alarme")),
            count(kinds["notes"] ?: 0, tr("Notiz"), tr("Notizen")),
            count(kinds["targets"] ?: 0, tr("Kursziel"), tr("Kursziele")),
            count(kinds["rebalance"] ?: 0, tr("Zielgewicht"), tr("Zielgewichte")),
        )
        // drawings are grouped by symbol
        val fixed = setOf("transactions", "positions", "plans", "cash", "baseline", "Watchlist", "WatchGroups", "alerts", "notes", "targets", "rebalance")
        return (known + listOfNotNull(count(kinds.filterKeys { it !in fixed }.values.sum(), tr("Zeichnung"), tr("Zeichnungen")))).joinToString()
    }

    fun resolve(plan: SyncPlan, choices: Map<Dataset, Direction>, local: JsonObject, remote: JsonObject): JsonObject {
        val out = remote.toMutableMap()
        for (change in plan.changes) {
            val direction = choices[change.dataset] ?: change.direction
            require(direction != Direction.REVIEW)
            if (direction == Direction.UPLOAD) out.putAll(change.dataset.slice(local))
            if (direction == Direction.MERGE) {
                require(change.dataset == Dataset.ALERTS)
                out["alerts"] = requireNotNull(plan.mergedAlerts)
            }
        }
        // Desktop group membership is a filter of the master watchlist.
        if (plan.changes.any { it.dataset == Dataset.WATCH } && Dataset.WATCH.slice(remote) != Dataset.WATCH.slice(JsonObject(out))) {
            val main = out.getValue("Watchlist").jsonArray
            val members = out.getValue("WatchGroups").jsonArray.flatMap { it.jsonObject.getValue("Symbols").jsonArray }
            out["Watchlist"] = JsonArray((main + members).distinct())
        }
        return JsonObject(out)
    }
}

/** [alerts] is the last common alert list, null for checkpoints written before 1.5. */
data class Checkpoint(val revision: Revision, val hashes: Map<Dataset, String>, val alerts: JsonArray? = null)
data class Approval(val fingerprint: String, val choices: Map<Dataset, Direction>, val depot: String = "")

/** What belongs to one depot. Everything else exists once per account. */
val DEPOT_DATASETS = setOf(Dataset.ACCOUNT, Dataset.WEIGHTS)
fun Collection<Dataset>.only(data: JsonObject): JsonObject = flatMap { it.keys.toList() }.let { keys -> JsonObject(data.filterKeys { it in keys }) }

interface LocalReplica {
    fun snapshot(): JsonObject
    /** Create and verify recovery data and reject stale edits before any write. */
    fun prepare(expected: JsonObject)
    /** Compare local state once more and commit data and checkpoint together. */
    fun install(expected: JsonObject, next: JsonObject, checkpoint: Checkpoint)
}

class SyncFailure(val reason: String) : Exception(reason)

/** Keeps the last document, so that several depots of one sync download it once. */
class CachedRevisions(private val server: RevisionStore) : RevisionStore {
    private var last: Pair<Revision, String>? = null

    /** A caller can reuse an already fetched document without a second network read. */
    fun snapshot(): Pair<Revision, String>? = last

    override fun head() = server.head()
    override fun read(revision: Revision) = last?.takeIf { it.first == revision }?.second
        ?: server.read(revision).also { last = revision to it }
    override fun append(expected: Long, document: String): Long {
        val number = server.append(expected, document)
        last = Revision(number, cloudHash(document)) to document
        return number
    }
}

/**
 * Stateless cycle. A lost append response is reconciled against the next head before retry.
 * With a smaller [scope] the replica only holds those datasets, the rest of the document stays as it is.
 */
class CloudCycle(private val server: RevisionStore, private val local: LocalReplica, private val depot: String,
                 private val scope: Collection<Dataset> = Dataset.entries,
                 /** called after a finished cycle with what went up, what came down and the revision both sides have now */
                 private val report: (List<Dataset>, List<Dataset>, Long) -> Unit = { _, _, _ -> }) {
    fun run(base: Checkpoint?, preview: Boolean = false, approval: Approval? = null): SyncPlan? {
        val head = server.head() ?: throw SyncFailure(tr("Kein Cloud-Stand. Erstimport am PC erforderlich."))
        if (base != null && head.number <= base.revision.number && head != base.revision)
            throw SyncFailure(tr("Revision rückläufig oder Prüfsumme geändert."))
        val current = local.snapshot()
        val unchanged = base != null && base.revision == head && scope.all { base.hashes[it] == it.hash(current) }
        val document = if (unchanged) null else WidgetDocument.read(server.read(head), head, depot)
        val remote = document?.data?.let(scope::only) ?: current
        val plan = Reconcile.plan(base?.revision, base?.hashes.orEmpty(), head, current, remote, base?.alerts, scope)
        if (approval != null && approval.fingerprint != plan.fingerprint) throw SyncFailure(tr("Vorschau veraltet. Erneut prüfen."))
        if (preview || (plan.requiresReview && approval == null)) return plan
        val next = Reconcile.resolve(plan, approval?.choices.orEmpty(), current, remote)
        val upload = if (next != remote) requireNotNull(document).let { it.patch(JsonObject(it.data + next)) } else null
        if (upload != null || next != current) local.prepare(current)
        val revision = if (upload != null) {
            val number = server.append(head.number, upload)
            require(number == head.number + 1)
            Revision(number, cloudHash(upload))
        } else {
            if (next != current && server.head() != head) throw SyncFailure(tr("Cloud geändert. Erneut prüfen."))
            head
        }
        local.install(current, next, Checkpoint(revision, scope.associateWith { it.hash(next) }, next["alerts"]?.jsonArray))
        report(scope.filter { it.slice(next) != it.slice(remote) }, scope.filter { it.slice(next) != it.slice(current) }, revision.number)
        return null
    }
}
