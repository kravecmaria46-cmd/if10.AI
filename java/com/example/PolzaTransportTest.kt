package com.example

import com.example.data.network.AuthFailedException
import com.example.data.network.HttpStatusException
import com.example.data.network.NetworkChangedException
import com.example.data.network.NetworkController
import com.example.data.network.NetworkErrorKind
import com.example.data.network.NetworkTransportType
import com.example.data.network.PartialStreamException
import com.example.data.network.PolzaTransport
import com.example.data.network.ProviderManager
import com.example.data.network.SseDelta
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.BufferedReader
import java.io.EOFException
import java.io.InputStreamReader
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

class PolzaTransportTest {

    private val createdServers = mutableListOf<HttpServer>()
    private val createdTransports = mutableListOf<PolzaTransport>()

    @After
    fun tearDown() {
        createdTransports.forEach { runCatching { it.shutdown() } }
        createdTransports.clear()
        createdServers.forEach { runCatching { it.stop(0) } }
        createdServers.clear()
    }

    private fun testDeltaParser(dataStr: String): SseDelta {
        val regex = Regex("\"content\"\\s*:\\s*\"([^\"]*)\"")
        val content = regex.find(dataStr)?.groupValues?.get(1).orEmpty()
        return SseDelta(text = content, promptTokens = null, completionTokens = null)
    }

    private fun newTransport(
        routeGenerationProvider: () -> Long = { 0L },
        fallbackTtlMs: Long = PolzaTransport.DEFAULT_HTTP2_FALLBACK_TTL_MS
    ): PolzaTransport {
        return PolzaTransport(
            routeGenerationProvider = routeGenerationProvider,
            http2FallbackTtlMs = fallbackTtlMs,
            sseDeltaParser = ::testDeltaParser
        ).also { createdTransports.add(it) }
    }

    private fun startHttpServer(): HttpServer {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newCachedThreadPool()
        server.start()
        createdServers.add(server)
        return server
    }

    @Test
    fun sseStreaming_deliversChunksAndCompletesCleanly() = runBlocking {
        val server = startHttpServer()
        server.createContext("/api/v1/chat/completions") { exchange ->
            exchange.requestBody.use { it.readBytes() }
            val sseBody = buildString {
                append("data: {\"choices\":[{\"delta\":{\"content\":\"Привет, \"}}]}\n\n")
                append("data: {\"choices\":[{\"delta\":{\"content\":\"мир!\"}}]}\n\n")
                append("data: [DONE]\n\n")
            }.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/event-stream; charset=utf-8")
            exchange.sendResponseHeaders(200, sseBody.size.toLong())
            exchange.responseBody.use { it.write(sseBody) }
        }

        val transport = newTransport()
        val observedChunks = mutableListOf<String>()
        val url = "http://127.0.0.1:${server.address.port}/api/v1/chat/completions"

        val result = transport.executeChatPost(
            url = url,
            apiKey = "sk-test-1234",
            providerName = "PolzaLoopback",
            model = "deepseek/deepseek-chat",
            payloadJson = """{"model":"deepseek/deepseek-chat","stream":true}""",
            useStream = true,
            timeoutSec = 15,
            onStreamChunk = { observedChunks.add(it) },
            parseNonStreaming = { Triple(it, null, null) },
            extractStreamError = { null },
            formatHttpError = { code, body -> "HTTP $code: $body" }
        )

        assertEquals("Привет, мир!", result.text)
        assertEquals("http/1.1", result.protocol)
        assertTrue(observedChunks.isNotEmpty())
        assertEquals("Привет, мир!", observedChunks.last())
    }

    @Test
    fun midStreamDisconnect_preservesPartialFragmentAndNeverDuplicatesPost() = runBlocking {
        val postCount = AtomicInteger(0)
        val serverSocket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val executor = Executors.newSingleThreadExecutor()
        executor.submit {
            runCatching {
                val client = serverSocket.accept()
                client.use { sock ->
                    val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                    var contentLength = 0
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.lowercase().startsWith("content-length:")) {
                            contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                        }
                    }
                    if (contentLength > 0) {
                        val buf = CharArray(contentLength)
                        var read = 0
                        while (read < contentLength) {
                            val n = reader.read(buf, read, contentLength - read)
                            if (n <= 0) break
                            read += n
                        }
                    }
                    postCount.incrementAndGet()

                    val chunk = "data: {\"choices\":[{\"delta\":{\"content\":\"Часть ответа\"}}]}\n\n"
                    val chunkBytes = chunk.toByteArray(Charsets.UTF_8)
                    val out = sock.getOutputStream()
                    val headers = (
                        "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: text/event-stream; charset=utf-8\r\n" +
                            "Transfer-Encoding: chunked\r\n" +
                            "Connection: close\r\n\r\n"
                        ).toByteArray(Charsets.ISO_8859_1)
                    out.write(headers)
                    out.write("${chunkBytes.size.toString(16)}\r\n".toByteArray(Charsets.ISO_8859_1))
                    out.write(chunkBytes)
                    out.write("\r\n".toByteArray(Charsets.ISO_8859_1))
                    out.flush()
                    Thread.sleep(60L)
                    // Close socket abruptly WITHOUT final 0\r\n\r\n chunk terminator -> EOF mid-SSE
                }
            }
        }

        try {
            val transport = newTransport()
            val url = "http://127.0.0.1:${serverSocket.localPort}/api/v1/chat/completions"
            try {
                transport.executeChatPost(
                    url = url,
                    apiKey = "sk-test-1234",
                    providerName = "PolzaLoopback",
                    model = "deepseek/deepseek-chat",
                    payloadJson = """{"stream":true}""",
                    useStream = true,
                    timeoutSec = 15,
                    onStreamChunk = { },
                    parseNonStreaming = { Triple(it, null, null) },
                    extractStreamError = { null },
                    formatHttpError = { code, body -> "HTTP $code: $body" }
                )
                fail("Expected PartialStreamException on mid-stream EOF")
            } catch (e: PartialStreamException) {
                assertEquals("Часть ответа", e.partialText)
                assertEquals(1, postCount.get())
            }
        } finally {
            runCatching { serverSocket.close() }
            executor.shutdownNow()
        }
    }

    @Test
    fun httpStatusCodes_429_500_502_503_504_andRetryAfterCap() = runBlocking {
        val server = startHttpServer()
        val codes = listOf(429, 500, 502, 503, 504)
        codes.forEach { statusCode ->
            server.createContext("/err/$statusCode") { exchange ->
                exchange.requestBody.use { it.readBytes() }
                if (statusCode == 429) {
                    exchange.responseHeaders.add("Retry-After", "2")
                }
                val body = """{"error":"status_$statusCode"}""".toByteArray(Charsets.UTF_8)
                exchange.sendResponseHeaders(statusCode, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
        }
        val transport = newTransport()

        for (statusCode in codes) {
            val url = "http://127.0.0.1:${server.address.port}/err/$statusCode"
            try {
                transport.executeChatPost(
                    url = url,
                    apiKey = "sk-test",
                    providerName = "Polza",
                    model = "m",
                    payloadJson = "{}",
                    useStream = false,
                    timeoutSec = 15,
                    onStreamChunk = null,
                    parseNonStreaming = { Triple(it, null, null) },
                    extractStreamError = { null },
                    formatHttpError = { code, _ -> "ERR_$code" }
                )
                fail("Expected HttpStatusException for $statusCode")
            } catch (e: HttpStatusException) {
                assertEquals(statusCode, e.code)
                if (statusCode == 429) {
                    assertEquals(2_000L, e.retryAfterMs)
                }
            }
        }

        assertEquals(2_000L, PolzaTransport.parseRetryAfterMs("2"))
        assertEquals(PolzaTransport.MAX_RETRY_AFTER_MS, PolzaTransport.parseRetryAfterMs("99"))
        assertNull(PolzaTransport.parseRetryAfterMs("invalid-date"))
    }

    @Test
    fun http401_throwsAuthFailedExceptionWithoutRetry() = runBlocking {
        val hits = AtomicInteger(0)
        val server = startHttpServer()
        server.createContext("/auth/401") { exchange ->
            hits.incrementAndGet()
            exchange.requestBody.use { it.readBytes() }
            val body = """{"error":"invalid_key"}""".toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(401, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        val transport = newTransport()
        val url = "http://127.0.0.1:${server.address.port}/auth/401"
        try {
            transport.executeChatPost(
                url = url,
                apiKey = "bad-key",
                providerName = "Polza",
                model = "m",
                payloadJson = "{}",
                useStream = false,
                timeoutSec = 15,
                onStreamChunk = null,
                parseNonStreaming = { Triple(it, null, null) },
                extractStreamError = { null },
                formatHttpError = { code, _ -> "AUTH_$code" }
            )
            fail("Expected AuthFailedException")
        } catch (e: AuthFailedException) {
            assertEquals(401, e.httpCode)
            assertEquals(1, hits.get())
        }
    }

    @Test
    fun coroutineCancellation_abortsSlowRequestPromptly() = runBlocking {
        val server = startHttpServer()
        server.createContext("/slow") { exchange ->
            exchange.requestBody.use { it.readBytes() }
            runCatching { Thread.sleep(4_000L) }
            runCatching {
                val ok = """{"ok":true}""".toByteArray()
                exchange.sendResponseHeaders(200, ok.size.toLong())
                exchange.responseBody.use { it.write(ok) }
            }
        }
        val transport = newTransport()
        val url = "http://127.0.0.1:${server.address.port}/slow"
        val started = System.currentTimeMillis()
        val deferred = async {
            transport.executeChatPost(
                url = url,
                apiKey = "sk-test",
                providerName = "Polza",
                model = "m",
                payloadJson = "{}",
                useStream = true,
                timeoutSec = 30,
                onStreamChunk = { },
                parseNonStreaming = { Triple(it, null, null) },
                extractStreamError = { null },
                formatHttpError = { code, _ -> "HTTP $code" }
            )
        }
        delay(180L)
        deferred.cancel()
        try {
            deferred.await()
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            val elapsed = System.currentTimeMillis() - started
            assertTrue("Expected prompt cancellation (<2000ms), got ${elapsed}ms", elapsed < 2_000L)
            assertEquals(0, transport.getActiveCallCount())
        }
    }

    @Test
    fun http2FallbackStateMachine_respectsTtlAndClearsOnRouteChange() {
        val transport = newTransport(fallbackTtlMs = 5_000L)
        val url = "https://polza.ai/api/v1/chat/completions"

        assertFalse(transport.isHttp11FallbackActive(url, nowMs = 1_000L))
        transport.forceHttp11FallbackForHost(url, nowMs = 1_000L)
        assertTrue(transport.isHttp11FallbackActive(url, nowMs = 3_000L))
        // After TTL expires, HTTP/2 is eligible again
        assertFalse(transport.isHttp11FallbackActive(url, nowMs = 7_000L))

        // Real route change clears active HTTP/1.1 fallback immediately
        transport.forceHttp11FallbackForHost(url, nowMs = 10_000L)
        assertTrue(transport.isHttp11FallbackActive(url, nowMs = 11_000L))
        transport.onRouteChanged(newGeneration = 2L)
        assertFalse(transport.isHttp11FallbackActive(url, nowMs = 11_000L))
    }

    @Test
    fun retryAndFailoverPolicies_neverDuplicateUnsafePosts() {
        val pm = ProviderManager()
        val partial = PartialStreamException(
            partialText = "hello",
            errorKind = NetworkErrorKind.TIMEOUT,
            message = "EOF"
        )
        assertFalse(PolzaTransport.isSafeToRetryPostBeforeResponse(partial))
        assertFalse(pm.shouldSwitchProviderOnError(partial))
        assertFalse(PolzaTransport.isSafeToRetryPostBeforeResponse(AuthFailedException(401, "Polza", "bad")))
        assertFalse(PolzaTransport.isSafeToRetryPostBeforeResponse(CancellationException("stop")))
        assertFalse(PolzaTransport.isSafeToRetryPostBeforeResponse(NetworkChangedException()))
        assertFalse(PolzaTransport.isSafeToRetryPostBeforeResponse(SocketTimeoutException("Read timed out")))
        assertFalse(PolzaTransport.isSafeToRetryPostBeforeResponse(SSLException("Broken pipe")))

        // Pre-response failures are safe to retry
        assertTrue(PolzaTransport.isSafeToRetryPostBeforeResponse(UnknownHostException("polza.ai")))
        assertTrue(PolzaTransport.isSafeToRetryPostBeforeResponse(ConnectException("refused")))
        assertTrue(PolzaTransport.isSafeToRetryPostBeforeResponse(SSLHandshakeException("handshake failed")))
        assertTrue(PolzaTransport.isSafeToRetryPostBeforeResponse(SocketTimeoutException("connect timed out")))
        assertTrue(PolzaTransport.isSafeToRetryPostBeforeResponse(HttpStatusException(429, "limit")))
        assertTrue(PolzaTransport.isSafeToRetryPostBeforeResponse(HttpStatusException(502, "bad gw")))
        assertTrue(PolzaTransport.isSafeToRetryPostBeforeResponse(HttpStatusException(503, "unavail")))
        assertTrue(PolzaTransport.isSafeToRetryPostBeforeResponse(HttpStatusException(504, "gw to")))
        assertFalse(PolzaTransport.isSafeToRetryPostBeforeResponse(HttpStatusException(500, "internal")))
    }

    @Test
    fun http2ProtocolFailureDetection_matchesKnownErrors() {
        assertTrue(PolzaTransport.isHttp2ProtocolFailure(EOFException("unexpected end of stream")))
        assertTrue(PolzaTransport.isHttp2ProtocolFailure(java.io.IOException("HTTP/2 PROTOCOL_ERROR")))
        assertTrue(PolzaTransport.isHttp2ProtocolFailure(java.io.IOException("stream was reset: CANCEL")))
        assertTrue(PolzaTransport.isHttp2ProtocolFailure(java.io.IOException("received GOAWAY")))
        assertFalse(PolzaTransport.isHttp2ProtocolFailure(AuthFailedException(401, "Polza", "bad key")))
    }

    @Test
    fun routingSignature_detectsDnsInterfaceProxyAndVpnChanges() {
        val base = NetworkController.buildRoutingSignature(
            networkHandle = 100L,
            isConnected = true,
            isValidated = true,
            transport = NetworkTransportType.CELLULAR,
            isVpn = false,
            interfaceName = "rmnet0",
            dnsServers = listOf("8.8.8.8"),
            proxySummary = ""
        )
        val same = NetworkController.buildRoutingSignature(
            networkHandle = 100L,
            isConnected = true,
            isValidated = true,
            transport = NetworkTransportType.CELLULAR,
            isVpn = false,
            interfaceName = "rmnet0",
            dnsServers = listOf("8.8.8.8"),
            proxySummary = ""
        )
        val dnsChanged = NetworkController.buildRoutingSignature(
            networkHandle = 100L,
            isConnected = true,
            isValidated = true,
            transport = NetworkTransportType.CELLULAR,
            isVpn = false,
            interfaceName = "rmnet0",
            dnsServers = listOf("1.1.1.1"),
            proxySummary = ""
        )
        val vpnEnabled = NetworkController.buildRoutingSignature(
            networkHandle = 200L,
            isConnected = true,
            isValidated = true,
            transport = NetworkTransportType.CELLULAR,
            isVpn = true,
            interfaceName = "tun0",
            dnsServers = listOf("10.0.0.1"),
            proxySummary = ""
        )
        val proxyChanged = NetworkController.buildRoutingSignature(
            networkHandle = 100L,
            isConnected = true,
            isValidated = true,
            transport = NetworkTransportType.CELLULAR,
            isVpn = false,
            interfaceName = "rmnet0",
            dnsServers = listOf("8.8.8.8"),
            proxySummary = "127.0.0.1:8080"
        )

        assertEquals(base, same)
        assertNotEquals(base, dnsChanged)
        assertNotEquals(base, vpnEnabled)
        assertNotEquals(base, proxyChanged)
    }

    @Test
    fun probeAndFetchGetText_reuseSharedTransport() = runBlocking {
        val server = startHttpServer()
        server.createContext("/api/v1/models") { exchange ->
            val payload = """{"data":[{"id":"deepseek/deepseek-chat"}]}""".toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }
        val transport = newTransport()
        val url = "http://127.0.0.1:${server.address.port}/api/v1/models"

        val probe = transport.probeHttpEndpoint(url, apiKey = "sk-test", providerName = "Polza")
        assertTrue(probe.success)
        assertEquals(200, probe.httpCode)
        assertEquals("http/1.1", probe.protocol)

        val fetched = transport.fetchGetText(url, apiKey = "sk-test")
        assertEquals(200, fetched?.first)
        assertTrue(fetched?.second.orEmpty().contains("deepseek/deepseek-chat"))
    }

    @Test
    fun aitunnelUrlNormalization_resolvesChatCompletionsAndModels() {
        val chatUrl = com.example.data.ai.LlmRouter.validateAndNormalizeChatUrl("https://api.aitunnel.ru/v1/")
        assertEquals("https://api.aitunnel.ru/v1/chat/completions", chatUrl)
        val modelsUrl = com.example.data.ai.LlmRouter.deriveModelsUrl(chatUrl!!)
        assertEquals("https://api.aitunnel.ru/v1/models", modelsUrl)
    }

    @Test
    fun aitunnelNonStreamingJsonPost_extractsContentAndSendsBearerAuth() = runBlocking {
        val receivedAuth = java.util.concurrent.atomic.AtomicReference<String>("")
        val server = startHttpServer()
        server.createContext("/v1/chat/completions") { exchange ->
            receivedAuth.set(exchange.requestHeaders.getFirst("Authorization").orEmpty())
            exchange.requestBody.use { it.readBytes() }
            val json = """{"choices":[{"message":{"content":"Ответ AITUNNEL"}}]}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, json.size.toLong())
            exchange.responseBody.use { it.write(json) }
        }
        val transport = newTransport()
        val url = "http://127.0.0.1:${server.address.port}/v1/chat/completions"
        val res = transport.executeChatPost(
            url = url,
            apiKey = "sk-aitunnel-demo",
            providerName = "AITUNNEL",
            model = "glm-5.3-flash",
            payloadJson = """{"model":"glm-5.3-flash","messages":[{"role":"user","content":"ping"}]}""",
            useStream = false,
            timeoutSec = 15,
            onStreamChunk = null,
            parseNonStreaming = { raw ->
                val content = Regex("\"content\"\\s*:\\s*\"([^\"]*)\"").find(raw)?.groupValues?.get(1).orEmpty()
                Triple(content, null, null)
            },
            extractStreamError = { null },
            formatHttpError = { code, body -> "HTTP $code: $body" }
        )
        assertEquals("Bearer sk-aitunnel-demo", receivedAuth.get())
        assertEquals("Ответ AITUNNEL", res.text)
    }

    @Test
    fun sseInlineError_surfacesBeforeChunksAndPreservesPartialAfterChunks() = runBlocking {
        val server = startHttpServer()
        server.createContext("/v1/sse-err-immediate") { exchange ->
            exchange.requestBody.use { it.readBytes() }
            val body = "data: {\"error\":{\"message\":\"insufficient_quota\"}}\n\n".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/event-stream; charset=utf-8")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/v1/sse-err-after-chunk") { exchange ->
            exchange.requestBody.use { it.readBytes() }
            val body = (
                "data: {\"choices\":[{\"delta\":{\"content\":\"Начало ответа\"}}]}\n\n" +
                    "data: {\"error\":{\"message\":\"upstream_overloaded\"}}\n\n"
                ).toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/event-stream; charset=utf-8")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/v1/json-err-with-sse-header") { exchange ->
            exchange.requestBody.use { it.readBytes() }
            val body = """{"error":{"message":"model_unavailable"}}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/event-stream; charset=utf-8")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }

        val transport = newTransport()
        val errorExtractor: (String) -> String? = { raw ->
            Regex("\"message\"\\s*:\\s*\"([^\"]*)\"").find(raw)?.groupValues?.get(1)
        }
        val port = server.address.port

        try {
            transport.executeChatPost(
                url = "http://127.0.0.1:$port/v1/sse-err-immediate",
                apiKey = "sk-test",
                providerName = "AITUNNEL",
                model = "glm-5.3-flash",
                payloadJson = "{}",
                useStream = true,
                timeoutSec = 15,
                onStreamChunk = {},
                parseNonStreaming = { Triple(it, null, null) },
                extractStreamError = errorExtractor,
                formatHttpError = { code, b -> "HTTP $code: $b" }
            )
            fail("Expected IllegalStateException for SSE inline error")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("insufficient_quota"))
        }

        try {
            transport.executeChatPost(
                url = "http://127.0.0.1:$port/v1/sse-err-after-chunk",
                apiKey = "sk-test",
                providerName = "AITUNNEL",
                model = "glm-5.3-flash",
                payloadJson = "{}",
                useStream = true,
                timeoutSec = 15,
                onStreamChunk = {},
                parseNonStreaming = { Triple(it, null, null) },
                extractStreamError = errorExtractor,
                formatHttpError = { code, b -> "HTTP $code: $b" }
            )
            fail("Expected PartialStreamException when SSE error happens after partial chunk")
        } catch (e: PartialStreamException) {
            assertEquals("Начало ответа", e.partialText)
            assertTrue(e.message.orEmpty().contains("upstream_overloaded"))
        }

        try {
            transport.executeChatPost(
                url = "http://127.0.0.1:$port/v1/json-err-with-sse-header",
                apiKey = "sk-test",
                providerName = "AITUNNEL",
                model = "glm-5.3-flash",
                payloadJson = "{}",
                useStream = true,
                timeoutSec = 15,
                onStreamChunk = {},
                parseNonStreaming = { raw ->
                    val err = errorExtractor(raw)
                    if (err != null) throw IllegalStateException("AITUNNEL: $err")
                    Triple(raw, null, null)
                },
                extractStreamError = errorExtractor,
                formatHttpError = { code, b -> "HTTP $code: $b" }
            )
            fail("Expected IllegalStateException for plain JSON error with SSE header")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("model_unavailable"))
        }
    }
}
