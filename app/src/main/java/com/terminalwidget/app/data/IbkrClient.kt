package com.terminalwidget.app.data

import com.terminalwidget.core.tr
import com.terminalwidget.core.FlexAction
import com.terminalwidget.core.Ibkr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Fetches an Activity Flex report: SendRequest, then GetStatement until it is ready. Read-only. */
object IbkrClient {
    class FlexException(message: String) : Exception(message)

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val con = URL(url).openConnection() as HttpURLConnection
        try {
            con.connectTimeout = 20_000
            con.readTimeout = 60_000
            con.setRequestProperty("User-Agent", "TerminalWidget-Android")
            val code = con.responseCode
            if (code !in 200..299) throw FlexException("HTTP $code")
            con.inputStream.bufferedReader().use { it.readText() }
        } finally {
            con.disconnect()
        }
    }

    /** Returns the report XML. [status] gets short German progress texts. The token never appears in a message. */
    suspend fun fetch(token: String, query: String, status: (String) -> Unit): String {
        try {
            var send = true
            var ref = query
            var attempt = 0
            while (true) {
                val text = get(Ibkr.flexUrl(send, token, ref))
                attempt++
                val step = Ibkr.step(text, send, attempt, if (send) 4 else 12)
                when (step.action) {
                    FlexAction.GET -> {
                        send = false; ref = step.reference; attempt = 0
                        status(tr("IBKR erstellt den Bericht …"))
                        delay(step.waitSec * 1000L)
                    }
                    FlexAction.RETRY -> {
                        status(tr("Noch nicht fertig, neuer Versuch in {0} s … {1}", step.waitSec, step.message))
                        delay(step.waitSec * 1000L)
                    }
                    FlexAction.DONE -> return text
                    FlexAction.FAIL -> throw FlexException(step.message)
                }
            }
        } catch (e: FlexException) {
            throw FlexException(e.message.orEmpty().replace(token, "***"))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            throw FlexException(tr("keine Verbindung zu IBKR (Zeitüberschreitung oder kein Netz)"))
        }
    }
}
