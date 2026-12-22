package com.terminalwidget.app.data

import android.content.Context
import android.content.SharedPreferences
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import android.util.AtomicFile
import com.terminalwidget.core.Pieces
import com.terminalwidget.core.StorageHealth
import kotlinx.serialization.json.*
import java.io.File
import java.util.concurrent.Executors

/**
 * The app data in SQLite, since 1.7. It is used through the SharedPreferences interface, so an edit is still one
 * unit, but only the changed rows are written, in one transaction ([Pieces] makes the rows). Reads come from memory.
 *
 * - The first start takes the preferences of 1.6 over in one transaction. If that fails, the app keeps using them
 *   and tries again at the next start. They are left in place and never read again afterwards.
 * - A copy outside the database is refreshed about once a day. A damaged database is set aside, never deleted, and
 *   rebuilt from memory or, at the start, from that copy.
 */
internal class Database private constructor(private val context: Context) : SharedPreferences {
    private val lock = Any() // memory, dirty
    private val memory = HashMap<String, Any>()
    private val dirty = HashSet<String>()
    private val writing = Any() // helper, disk. Taken before lock, never the other way round
    private val disk = HashMap<String, Any>()
    private var helper = Helper(context)
    @Volatile private var failed = false
    @Volatile private var copyAt = copy(context).baseFile.lastModified()
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "tw-database").apply { isDaemon = true } }

    private class Helper(context: Context) : SQLiteOpenHelper(context, NAME, null, 1, DatabaseErrorHandler {
        // the platform would delete the file here
    }) {
        init { setWriteAheadLoggingEnabled(true) }
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE entry(key TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, value) WITHOUT ROWID")
            db.execSQL("CREATE TABLE part(key TEXT NOT NULL, pos INTEGER NOT NULL, body TEXT NOT NULL, PRIMARY KEY(key, pos)) WITHOUT ROWID")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    // ---- Opening ----

    private fun open(old: SharedPreferences) {
        val moved = old.getBoolean(MOVED, false)
        try {
            memory.putAll(load())
        } catch (_: SQLiteDatabaseCorruptException) {
            setAside()
        }
        if (IMPORTED !in memory) {
            memory.clear()
            val saved = if (moved) readCopy() else null
            memory.putAll(saved ?: old.all.filterKeys { it != MOVED }.mapNotNull { (k, v) -> v?.let { k to it } }.toMap())
            memory[IMPORTED] = true
            // 0 = there was no copy, only the state from the update to 1.7
            if (moved) memory[RECOVERED] = if (saved == null) 0L else copyAt
            dirty += memory.keys
            write()
            // read back before the old storage is given up
            if (load() != memory) throw SQLiteException("import")
        }
        disk.putAll(memory)
        // from here on the old storage is out of date, and only this mark says so
        if (!moved && !old.edit().putBoolean(MOVED, true).commit()) throw SQLiteException("mark")
        writer.execute(::maintain)
    }

    private fun load(): Map<String, Any> {
        val db = helper.writableDatabase
        val parts = HashMap<String, MutableList<String>>()
        db.rawQuery("SELECT key, body FROM part ORDER BY key, pos", null).use { c ->
            while (c.moveToNext()) parts.getOrPut(c.getString(0)) { mutableListOf() } += c.getString(1)
        }
        val out = HashMap<String, Any>()
        db.rawQuery("SELECT key, type, value FROM entry", null).use { c ->
            while (c.moveToNext()) {
                val key = c.getString(0)
                out[key] = when (val type = c.getString(1)) {
                    "b" -> c.getInt(2) != 0
                    "i" -> c.getInt(2)
                    "l" -> c.getLong(2)
                    "f" -> c.getFloat(2)
                    "s" -> {
                        val rows = parts[key].orEmpty()
                        // a list that lost rows must not pass as a shorter list
                        if (rows.size != c.getInt(2)) throw SQLiteDatabaseCorruptException("$key: rows missing")
                        Pieces(Pieces.TEXT, rows).join()
                    }
                    else -> {
                        val rows = parts[key].orEmpty()
                        if (rows.size != c.getInt(2)) throw SQLiteDatabaseCorruptException("$key: rows missing")
                        Pieces(type.single(), rows).join()
                    }
                }
            }
        }
        return out
    }

    /** Keeps a damaged database for a rescue by hand and starts an empty one. */
    private fun setAside() {
        runCatching { helper.close() }
        val file = context.getDatabasePath(NAME)
        for (end in listOf("", "-wal", "-shm")) {
            val from = File(file.path + end)
            val to = File(file.path + ".defekt" + end)
            to.delete()
            if (from.exists() && !from.renameTo(to)) throw SQLiteException("Cannot move the damaged database")
        }
        disk.clear()
        helper = Helper(context)
    }

    // ---- Writing ----

    /** Writes everything that is still open. False = the disk refused; the values stay in memory and are tried again. */
    fun flush(): Boolean = synchronized(writing) {
        try {
            try {
                write()
            } catch (_: SQLiteDatabaseCorruptException) {
                setAside()
                synchronized(lock) { dirty += memory.keys }
                write()
            }
            failed = false
        } catch (_: SQLiteException) {
            failed = true
        }
        !failed
    }

    private fun write() {
        val next = synchronized(lock) { dirty.associateWith { memory[it] }.also { dirty.clear() } }
        if (next.isEmpty()) return
        try {
            val db = helper.writableDatabase
            db.beginTransactionNonExclusive()
            try {
                for ((key, value) in next) put(db, key, disk[key], value)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } catch (e: SQLiteException) {
            synchronized(lock) { dirty += next.keys }
            throw e
        }
        for ((key, value) in next) if (value == null) disk.remove(key) else disk[key] = value
    }

    private fun put(db: SQLiteDatabase, key: String, old: Any?, new: Any?) {
        if (old == new) return
        val was = (old as? String)?.let(Pieces::of)
        val now = (new as? String)?.let(Pieces::of)
        val before = was?.parts.orEmpty()
        val after = now?.parts.orEmpty()
        after.forEachIndexed { i, body ->
            if (i >= before.size || before[i] != body) db.execSQL("INSERT OR REPLACE INTO part(key, pos, body) VALUES(?, ?, ?)", arrayOf<Any>(key, i, body))
        }
        if (after.size < before.size) db.execSQL("DELETE FROM part WHERE key = ? AND pos >= ?", arrayOf<Any>(key, after.size))
        val (type, value) = when (new) {
            null -> { db.execSQL("DELETE FROM entry WHERE key = ?", arrayOf<Any>(key)); return }
            is String -> now!!.form.let { if (it == Pieces.TEXT) "s" else it.toString() } to after.size
            is Boolean -> "b" to if (new) 1 else 0
            is Int -> "i" to new
            is Long -> "l" to new
            is Float -> "f" to new
            else -> throw IllegalArgumentException(key)
        }
        db.execSQL("INSERT OR REPLACE INTO entry(key, type, value) VALUES(?, ?, ?)", arrayOf<Any>(key, type, value))
    }

    // ---- Copy ----

    private fun maintain() {
        if (System.currentTimeMillis() - copyAt in 0 until DAY) return
        synchronized(writing) {
            val sound = try {
                helper.writableDatabase.rawQuery("PRAGMA quick_check(1)", null).use { it.moveToFirst() && it.getString(0) == "ok" }
            } catch (_: SQLiteDatabaseCorruptException) {
                false
            } catch (_: SQLiteException) {
                return
            }
            if (!sound) {
                try { setAside() } catch (_: SQLiteException) { failed = true; return }
                synchronized(lock) { dirty += memory.keys }
            }
            if (!flush()) return
            writeCopy()
        }
    }

    private fun writeCopy() {
        val text = buildJsonObject {
            for ((k, v) in synchronized(lock) { HashMap(memory) }) put(k, buildJsonArray {
                add(when (v) { is String -> "s"; is Boolean -> "b"; is Int -> "i"; is Long -> "l"; else -> "f" })
                add(v.toString())
            })
        }.toString()
        val file = copy(context)
        runCatching {
            val out = file.startWrite()
            try {
                out.write(text.toByteArray())
                file.finishWrite(out)
                copyAt = System.currentTimeMillis()
            } catch (e: Exception) {
                file.failWrite(out)
            }
        }
    }

    private fun readCopy(): Map<String, Any>? = runCatching {
        Json.parseToJsonElement(String(copy(context).readFully())).jsonObject.mapValues { (_, e) ->
            val (type, value) = e.jsonArray.map { it.jsonPrimitive.content }
            when (type) { "s" -> value; "b" -> value.toBooleanStrict(); "i" -> value.toInt(); "l" -> value.toLong(); else -> value.toFloat() }
        }
    }.getOrNull()

    fun health(): StorageHealth = if (failed) StorageHealth.UNSAVED
        else if (System.currentTimeMillis() - getLong(REBUILT, 0) < 7 * DAY) StorageHealth.RECOVERED else StorageHealth.OK

    /** Age of the state that replaced a damaged database at this start, once. 0 = unknown, null = nothing happened. */
    fun takeRecovery(): Long? {
        if (!contains(RECOVERED)) return null
        val at = getLong(RECOVERED, 0)
        edit().remove(RECOVERED).putLong(REBUILT, System.currentTimeMillis()).apply()
        return at
    }

    val copyTime: Long get() = copyAt

    // ---- SharedPreferences ----

    private inline fun <reified T> value(key: String, default: T): T = synchronized(lock) { memory[key] }.let { if (it == null) default else it as T }

    override fun getAll(): MutableMap<String, *> = synchronized(lock) { HashMap(memory) }
    override fun getString(key: String, defValue: String?): String? = value(key, defValue)
    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? = throw UnsupportedOperationException()
    override fun getInt(key: String, defValue: Int): Int = value(key, defValue)
    override fun getLong(key: String, defValue: Long): Long = value(key, defValue)
    override fun getFloat(key: String, defValue: Float): Float = value(key, defValue)
    override fun getBoolean(key: String, defValue: Boolean): Boolean = value(key, defValue)
    override fun contains(key: String): Boolean = synchronized(lock) { key in memory }
    override fun edit(): SharedPreferences.Editor = Edit()
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = throw UnsupportedOperationException()
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = throw UnsupportedOperationException()

    private inner class Edit : SharedPreferences.Editor {
        private val changes = LinkedHashMap<String, Any?>()
        private var clear = false
        private fun set(key: String, value: Any?) = apply { changes[key] = value }
        override fun putString(key: String, value: String?) = set(key, value)
        override fun putStringSet(key: String, values: MutableSet<String>?) = throw UnsupportedOperationException()
        override fun putInt(key: String, value: Int) = set(key, value)
        override fun putLong(key: String, value: Long) = set(key, value)
        override fun putFloat(key: String, value: Float) = set(key, value)
        override fun putBoolean(key: String, value: Boolean) = set(key, value)
        override fun remove(key: String) = set(key, null)
        override fun clear() = apply { clear = true }

        private fun take() = synchronized(lock) {
            if (clear) {
                dirty += memory.keys
                memory.clear()
                memory[IMPORTED] = true
            }
            for ((key, value) in changes) {
                if (memory[key] == value) continue
                if (value == null) memory.remove(key) else memory[key] = value
                dirty += key
            }
            clear = false
            changes.clear()
        }

        override fun apply() {
            take()
            writer.execute { flush(); maintain() }
        }

        override fun commit(): Boolean {
            take()
            return flush()
        }
    }

    companion object {
        const val NAME = "terminalwidget.db"
        const val OLD = "terminalwidget"
        private const val DAY = 24 * 3_600_000L
        private const val MOVED = "db.moved"
        private const val IMPORTED = "db.imported"
        private const val RECOVERED = "db.recovered"
        private const val REBUILT = "db.rebuilt"

        fun copy(context: Context) = AtomicFile(File(context.noBackupFilesDir, "datenbank-kopie.json"))

        /** By file: two instances of one file would not see each other's changes. The app has one file, tests have many. */
        private val open = HashMap<String, SharedPreferences>()

        /** The one instance of the process: the database, or the preferences of 1.6 while the move does not work. */
        @Synchronized
        fun of(context: Context): SharedPreferences {
            val path = context.getDatabasePath(NAME).path
            open[path]?.let { return it }
            val old = context.getSharedPreferences(OLD, Context.MODE_PRIVATE)
            val db = Database(context)
            val prefs = try {
                db.open(old)
                db
            } catch (e: SQLiteException) {
                db.stop()
                // after the move the preferences are out of date: better no start than old bookings
                if (old.getBoolean(MOVED, false)) throw e
                // nothing was given up yet, the next start begins from scratch
                context.deleteDatabase(NAME)
                old
            }
            open[path] = prefs
            return prefs
        }

        /** Tests only: the next access opens the files again, like a new process. */
        @Synchronized
        fun reopen(context: Context) {
            (open.remove(context.getDatabasePath(NAME).path) as? Database)?.run { flush(); stop() }
        }
    }

    private fun stop() {
        writer.shutdown()
        writer.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS)
        runCatching { helper.close() }
    }
}
