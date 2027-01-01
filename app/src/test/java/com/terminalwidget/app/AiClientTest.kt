package com.terminalwidget.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.terminalwidget.app.data.AiClient
import com.terminalwidget.core.*
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AiClientTest {
    @Test fun explicitRequestOnlyAndNoRedirectOrKeyLeak() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val calls = ConcurrentLinkedQueue<String>()
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val cfg = AiConfig(AiProvider.OLLAMA, "test-model", "http://127.0.0.1:${server.localPort}")
        val data = AiAnalysis.bots(listOf(TerminalInsights.Simulation("never-send", 3.2, 0.1)), 1_800_000_000_000)!!
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val responder = thread(isDaemon = true) {
            while (!server.isClosed) {
                val next = try { server.accept() } catch (_: java.net.SocketException) { break }
                next.use { socket ->
                    socket.soTimeout = 5_000
                    val input = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                    val request = input.readLine() ?: return@use
                    val headers = generateSequence { input.readLine()?.takeIf { it.isNotEmpty() } }
                        .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
                    val body = CharArray(headers["content-length"]?.toInt() ?: 0)
                    var offset = 0
                    while (offset < body.size) {
                        val count = input.read(body, offset, body.size - offset)
                        if (count < 0) return@use
                        offset += count
                    }
                    val content = String(body)
                    calls.add(request.substringBefore(" HTTP") + " " + headers["x-goog-api-key"] + " " + content)
                    if ("cancel-test" in content) {
                        started.complete(Unit)
                        release.await(5, TimeUnit.SECONDS)
                        return@use
                    }
                    val status = if ("redirect-test" in content) "307 Temporary Redirect\r\nLocation: /unexpected" else "200 OK"
                    val response = if (request.startsWith("GET /api/tags ")) """{"models":[{"name":"test-model"}]}"""
                        else """{"done":true,"message":{"role":"assistant","content":"test-response"}}"""
                    val message = "HTTP/1.1 $status\r\nConnection: close\r\nContent-Length: " + response.length + "\r\n\r\n$response"
                    socket.getOutputStream().write(message.toByteArray())
                }
            }
        }
        try {
            AiClient.save(app, AiConfig(), "")
            assertTrue(runCatching { AiClient.analyze(app, cfg, data) }.isFailure)
            AiClient.save(app, cfg, "ignored-key")
            assertEquals(cfg, AiClient.config(app))
            assertTrue(calls.isEmpty())
            assertEquals(listOf("test-model"), AiClient.models(app, cfg, "ignored-key"))
            assertEquals("test-response", AiClient.analyze(app, cfg, data))
            val redirect = cfg.copy(model = "redirect-test")
            AiClient.save(app, redirect, "")
            assertTrue(runCatching { AiClient.analyze(app, redirect, data) }.isFailure)
            assertEquals(3, calls.size)
            assertTrue(calls.first().startsWith("GET /api/tags null"))
            assertTrue(calls.elementAt(1).startsWith("POST /api/chat null"))
            assertTrue(calls.elementAt(1).contains("highestNetReturnSinceStart"))
            assertFalse(calls.any { "never-send" in it || "ignored-key" in it })

            val slow = cfg.copy(model = "cancel-test")
            AiClient.save(app, slow, "")
            val request = async { AiClient.analyze(app, slow, data) }
            withTimeout(10_000) { started.await() }
            request.cancel()
            release.countDown()
            request.join()
            assertTrue(request.isCancelled)
            assertEquals(4, calls.size)
        } finally {
            release.countDown()
            server.close()
            responder.join(1_000)
            AiClient.save(app, AiConfig(), "")
        }
    }
}
