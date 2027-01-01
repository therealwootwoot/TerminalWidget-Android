package com.terminalwidget.app.data

import android.content.Context
import android.util.AtomicFile
import com.terminalwidget.core.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*

/** Only public chart responses. Isolated from quote storage, alert checks and backups. */
internal class ChartCache(context: Context) {
    private val directory = File(context.cacheDir, "charts")
    data class Entry(val series: ChartSeries, val saved: Boolean)

    suspend fun load(symbol: String, tf: Timeframe, extended: Boolean, force: Boolean): Entry? = withContext(Dispatchers.IO) {
        val url = Yahoo.chartUrl(symbol, tf, extended)
        val file = File(directory, UUID.nameUUIDFromBytes(url.toByteArray()).toString())
        fun parse(text: String) = Yahoo.parseChart(text)?.takeIf {
            it.symbol == symbol && it.bars.isNotEmpty()
        }
        fun cached(saved: Boolean) = runCatching {
            val raw = synchronized(directory) { AtomicFile(file).readFully() }
            parse(String(raw))?.let { Entry(it, saved) }
        }.getOrNull()
        if (!force && System.currentTimeMillis() - file.lastModified() in 0L until Freshness.chartReloadSeconds(tf) * 1000L) {
            cached(false)?.let { return@withContext it }
        }
        val body = try {
            YahooClient.get(url)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { return@withContext cached(true) }
        val series = runCatching { parse(body) }.getOrNull() ?: return@withContext cached(true)
        ensureActive()
        if (body.length <= 1_000_000) runCatching {
            synchronized(directory) {
                directory.mkdirs()
                val target = AtomicFile(file)
                val out = target.startWrite()
                try {
                    out.write(body.toByteArray())
                    target.finishWrite(out)
                } catch (e: Exception) {
                    target.failWrite(out)
                    throw e
                }
                directory.listFiles()?.sortedByDescending { it.lastModified() }?.drop(16)?.forEach { it.delete() }
            }
        }
        Entry(series, false)
    }
}
