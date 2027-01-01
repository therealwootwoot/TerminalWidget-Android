package com.terminalwidget.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sun.net.httpserver.HttpServer
import com.terminalwidget.app.data.AiClient
import com.terminalwidget.core.*
import java.net.InetSocketAddress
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
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val cfg = AiConfig(AiProvider.OLLAMA, "test-model", "http://127.0.0.1:${server.address.port}")
        val data = AiAnalysis.bots(listOf(TerminalInsights.Simulation("never-send", 3.2, 0.1)), 1_800_000_000_000)!!
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val body = exchange.requestBody.bufferedReader().use { it.readText() }
            val key = exchange.requestHeaders.getFirst("x-goog-api-key")
            calls.add("${exchange.requestMethod} $path $key $body")
            if (body.contains("cancel-test")) {
                started.complete(Unit)
                release.await(5, TimeUnit.SECONDS)
                exchange.close()
                return@createContext
            }
            val redirect = body.contains("redirect-test")
            if (redirect) exchange.responseHeaders.add("Location", "/unexpected")
            val response = when (path) {
                "/api/tags" -> """{"models":[{"name":"test-model"}]}"""
                else -> """{"done":true,"message":{"role":"assistant","content":"test-response"}}"""
            }.toByteArray()
            exchange.sendResponseHeaders(if (redirect) 307 else 200, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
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
            assertTrue(calls.elementAt(1).contains("netReturnSinceStartPct"))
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
            server.stop(0)
            AiClient.save(app, AiConfig(), "")
        }
    }
}
