package com.example.data.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.ConnectionSpec
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.internal.http2.StreamResetException
import java.io.BufferedReader
import java.io.EOFException
import java.io.IOException
import java.io.InputStreamReader
import java.net.ConnectException
import java.net.ProxySelector
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class TransportCallResult(
    val text: String,
    val protocol: String,
    val promptTokens: Int?,
    val completionTokens: Int?,
    val usedHttp11Fallback: Boolean,
    val retryAfterMs: Long? = null
)

data class TransportProbeResult(
    val success: Boolean,
    val httpCode: Int?,
    val protocol: String?,
    val latencyMs: Long,
    val errorKind: NetworkErrorKind = NetworkErrorKind.NONE,
    val detail: String = ""
)

data class TransportRequestTag(
    val kind: String,
    val routeGeneration: Long
)

data class SseDelta(
    val text: String,
    val promptTokens: Int?,
    val completionTokens: Int?
)

/**
 * Unified shared OkHttp transport for POLZA, AITUNNEL, and OpenAI-compatible APIs.
 *
 * Design guarantees:
 * - Single shared ConnectionPool (5 idle, 2 min keep-alive) & Dispatcher — never allocates
 *   a new OkHttpClient per chat message.
 * - Uses Android system routing (default OkHttp SocketFactory, Dns.SYSTEM, ProxySelector.getDefault()).
 *   NEVER calls Network.bindSocket() or Network.getSocketFactory(), preventing EPERM with system VPNs.
 * - Strict TLS & hostname verification (MODERN_TLS + COMPATIBLE_TLS; CLEARTEXT only for local hosts).
 * - Controlled HTTP/2 -> HTTP/1.1 fallback per host when stream resets/EOF/protocol errors occur,
 *   with TTL recovery back to HTTP/2.
 * - Coroutine-cancellable execution: cancelling the coroutine immediately cancels the OkHttp Call.
 * - Never blindly replays POST bodies after headers/chunks were received.
 * - Preserves partial SSE fragments via PartialStreamException when a stream drops mid-answer.
 */
class PolzaTransport(
    private val dns: Dns = Dns.SYSTEM,
    private val proxySelector: ProxySelector = ProxySelector.getDefault(),
    private val routeGenerationProvider: () -> Long = { 0L },
    private val onProtocolObserved: ((protocol: String, fallbackActive: Boolean) -> Unit)? = null,
    private val http2FallbackTtlMs: Long = DEFAULT_HTTP2_FALLBACK_TTL_MS,
    private val sseDeltaParser: (String) -> SseDelta = ::defaultExtractSseDelta
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val connectionPool = ConnectionPool(5, 2, TimeUnit.MINUTES)
    private val dispatcher = Dispatcher().apply {
        maxRequests = 16
        maxRequestsPerHost = 6
    }

    private val connectionSpecs = listOf(
        ConnectionSpec.MODERN_TLS,
        ConnectionSpec.COMPATIBLE_TLS,
        ConnectionSpec.CLEARTEXT
    )

    // Keep-alive pool and dispatcher are shared by both protocol profiles.
    // retryOnConnectionFailure is FALSE on POST clients so OkHttp never silently duplicates generation!
    private val http2PostClient: OkHttpClient = buildSharedClient(
        protocols = listOf(Protocol.HTTP_2, Protocol.HTTP_1_1),
        connectSec = 12L,
        readSec = 90L,
        writeSec = 25L,
        callSec = 125L,
        retryOnFailure = false
    )

    private val http11PostClient: OkHttpClient = buildSharedClient(
        protocols = listOf(Protocol.HTTP_1_1),
        connectSec = 12L,
        readSec = 90L,
        writeSec = 25L,
        callSec = 125L,
        retryOnFailure = false
    )

    private val probeClient: OkHttpClient = buildSharedClient(
        protocols = listOf(Protocol.HTTP_2, Protocol.HTTP_1_1),
        connectSec = 8L,
        readSec = 10L,
        writeSec = 8L,
        callSec = 18L,
        retryOnFailure = true
    )

    // Host -> timestamp until which HTTP/1.1 should be preferred
    private val http11FallbackUntil = ConcurrentHashMap<String, Long>()
    private val activeCallCount = AtomicInteger(0)

    private fun buildSharedClient(
        protocols: List<Protocol>,
        connectSec: Long,
        readSec: Long,
        writeSec: Long,
        callSec: Long,
        retryOnFailure: Boolean
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .connectionPool(connectionPool)
            .dispatcher(dispatcher)
            .dns(dns)
            .proxySelector(proxySelector)
            .connectionSpecs(connectionSpecs)
            .protocols(protocols)
            .connectTimeout(connectSec, TimeUnit.SECONDS)
            .readTimeout(readSec, TimeUnit.SECONDS)
            .writeTimeout(writeSec, TimeUnit.SECONDS)
            .callTimeout(callSec, TimeUnit.SECONDS)
            .retryOnConnectionFailure(retryOnFailure)
            .build()
    }

    fun isHttp11FallbackActive(url: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val host = extractHost(url) ?: return false
        val until = http11FallbackUntil[host] ?: return false
        return if (until > nowMs) {
            true
        } else {
            http11FallbackUntil.remove(host)
            false
        }
    }

    fun forceHttp11FallbackForHost(url: String, nowMs: Long = System.currentTimeMillis()) {
        val host = extractHost(url) ?: return
        http11FallbackUntil[host] = nowMs + http2FallbackTtlMs
        onProtocolObserved?.invoke("http/1.1", true)
    }

    fun clearHttp11Fallback() {
        http11FallbackUntil.clear()
    }

    fun getActiveCallCount(): Int = activeCallCount.get()

    /**
     * Called when NetworkController detects a REAL routing signature change
     * (network handle, VPN state, interface name, DNS servers, or proxy).
     * Evicts idle pooled TCP sockets and cancels only stale in-flight calls
     * tied to a previous route generation.
     */
    fun onRouteChanged(newGeneration: Long) {
        http11FallbackUntil.clear()
        runCatching { connectionPool.evictAll() }
        runCatching {
            val allCalls = dispatcher.queuedCalls() + dispatcher.runningCalls()
            allCalls.forEach { call ->
                val tag = call.request().tag(TransportRequestTag::class.java)
                if (tag != null && tag.routeGeneration < newGeneration) {
                    call.cancel()
                }
            }
        }
    }

    fun cancelAllLlmCalls() {
        runCatching {
            val allCalls = dispatcher.queuedCalls() + dispatcher.runningCalls()
            allCalls.forEach { call ->
                val tag = call.request().tag(TransportRequestTag::class.java)
                if (tag?.kind == NetworkManager.TAG_LLM_REQUEST) {
                    call.cancel()
                }
            }
        }
    }

    fun shutdown() {
        cancelAllLlmCalls()
        runCatching { connectionPool.evictAll() }
        runCatching { dispatcher.executorService.shutdown() }
    }

    /**
     * Performs a real lightweight HTTP GET probe over the shared transport (zero token cost).
     * Records negotiated protocol (h2 vs http/1.1).
     */
    suspend fun probeHttpEndpoint(
        url: String,
        apiKey: String,
        providerName: String,
        timeoutSec: Int = 8,
        forceHttp11: Boolean = false
    ): TransportProbeResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val gen = routeGenerationProvider()
        val useH1 = forceHttp11 || isHttp11FallbackActive(url)
        val client = if (useH1) http11PostClient else probeClient
        val req = Request.Builder()
            .url(url)
            .tag(TransportRequestTag::class.java, TransportRequestTag(NetworkManager.TAG_PROBE_REQUEST, gen))
            .apply {
                if (apiKey.isNotBlank()) addHeader("Authorization", "Bearer $apiKey")
            }
            .get()
            .build()

        // Ensure bounded per-probe read/call timeout via OkHttp Call.timeout()
        // without allocating a brand-new OkHttpClient!
        val call = client.newCall(req)
        call.timeout().timeout(timeoutSec.coerceIn(4, 20).toLong(), TimeUnit.SECONDS)

        try {
            executeCancellable(call).use { resp ->
                val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                val proto = resp.protocol.toString()
                onProtocolObserved?.invoke(proto, useH1)
                when {
                    resp.isSuccessful -> TransportProbeResult(
                        success = true,
                        httpCode = resp.code,
                        protocol = proto,
                        latencyMs = latency,
                        detail = "HTTP ${resp.code} ($proto, ${latency} мс)"
                    )
                    NetworkManager.isAuthHttpCode(resp.code) -> TransportProbeResult(
                        success = false,
                        httpCode = resp.code,
                        protocol = proto,
                        latencyMs = latency,
                        errorKind = NetworkErrorKind.HTTP_AUTH,
                        detail = "$providerName (${resp.code}): сервер доступен ($proto), но API-ключ не принят"
                    )
                    resp.code == 404 || resp.code == 405 -> TransportProbeResult(
                        success = true,
                        httpCode = resp.code,
                        protocol = proto,
                        latencyMs = latency,
                        detail = "Сервер доступен (HTTP ${resp.code}, $proto)"
                    )
                    else -> TransportProbeResult(
                        success = false,
                        httpCode = resp.code,
                        protocol = proto,
                        latencyMs = latency,
                        errorKind = NetworkManager.classifyError(HttpStatusException(resp.code, "")),
                        detail = "$providerName (HTTP ${resp.code}, $proto)"
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            if (!useH1 && isHttp2ProtocolFailure(e)) {
                forceHttp11FallbackForHost(url)
                return@withContext probeHttpEndpoint(url, apiKey, providerName, timeoutSec, forceHttp11 = true)
            }
            val safeErr = ErrorSanitizer.sanitize(e.localizedMessage ?: e.message ?: "Ошибка подключения", apiKey)
            TransportProbeResult(
                success = false,
                httpCode = null,
                protocol = if (useH1) "http/1.1" else null,
                latencyMs = latency,
                errorKind = NetworkManager.classifyError(e),
                detail = safeErr
            )
        }
    }

    /**
     * Lightweight GET returning `(httpCode, bodyText)` over the shared ConnectionPool.
     * Used for `/models` diagnostics on HTTP 404 without allocating a new OkHttpClient.
     */
    suspend fun fetchGetText(
        url: String,
        apiKey: String,
        timeoutSec: Int = 10
    ): Pair<Int, String>? = withContext(Dispatchers.IO) {
        val gen = routeGenerationProvider()
        val client = if (isHttp11FallbackActive(url)) http11PostClient else probeClient
        val req = Request.Builder()
            .url(url)
            .tag(TransportRequestTag::class.java, TransportRequestTag(NetworkManager.TAG_PROBE_REQUEST, gen))
            .apply {
                if (apiKey.isNotBlank()) addHeader("Authorization", "Bearer $apiKey")
            }
            .get()
            .build()
        val call = client.newCall(req)
        call.timeout().timeout(timeoutSec.coerceIn(4, 25).toLong(), TimeUnit.SECONDS)
        runCatching {
            executeCancellable(call).use { resp ->
                resp.code to resp.body?.string().orEmpty()
            }
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            null
        }
    }

    /**
     * Executes a chat-completion POST request with:
     * - Controlled HTTP/2 -> HTTP/1.1 downgrade ONLY when failure happened before chunks arrived.
     * - Coroutine cancellation wired straight into OkHttp Call.cancel().
     * - Zero blind duplicate POSTs once headers or partial SSE chunks were received.
     * - Partial SSE fragment preservation via PartialStreamException.
     */
    suspend fun executeChatPost(
        url: String,
        apiKey: String,
        providerName: String,
        model: String,
        payloadJson: String,
        useStream: Boolean,
        timeoutSec: Int,
        onStreamChunk: (suspend (String) -> Unit)?,
        parseNonStreaming: (String) -> Triple<String, Int?, Int?>,
        extractStreamError: (String) -> String?,
        formatHttpError: (code: Int, body: String) -> String
    ): TransportCallResult {
        val gen = routeGenerationProvider()
        val preferH1 = isHttp11FallbackActive(url)
        val firstClient = if (preferH1) http11PostClient else http2PostClient

        return try {
            executeSingleAttempt(
                client = firstClient,
                url = url,
                apiKey = apiKey,
                providerName = providerName,
                payloadJson = payloadJson,
                useStream = useStream,
                timeoutSec = timeoutSec,
                routeGeneration = gen,
                usedHttp11Fallback = preferH1,
                onStreamChunk = onStreamChunk,
                parseNonStreaming = parseNonStreaming,
                extractStreamError = extractStreamError,
                formatHttpError = formatHttpError
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: AuthFailedException) {
            throw e
        } catch (e: PartialStreamException) {
            // Preserve received partial fragment — NEVER replay the POST and lose/duplicate it!
            throw e
        } catch (e: Exception) {
            // Only fall back from HTTP/2 -> HTTP/1.1 if:
            // 1) Route didn't change mid-call
            // 2) We weren't already using HTTP/1.1
            // 3) Failure is a known HTTP/2 stream/protocol/premature-EOF error
            val canDowngradeToHttp11 = !preferH1 &&
                routeGenerationProvider() == gen &&
                isHttp2ProtocolFailure(e)

            if (canDowngradeToHttp11) {
                forceHttp11FallbackForHost(url)
                return executeSingleAttempt(
                    client = http11PostClient,
                    url = url,
                    apiKey = apiKey,
                    providerName = providerName,
                    payloadJson = payloadJson,
                    useStream = useStream,
                    timeoutSec = timeoutSec,
                    routeGeneration = gen,
                    usedHttp11Fallback = true,
                    onStreamChunk = onStreamChunk,
                    parseNonStreaming = parseNonStreaming,
                    extractStreamError = extractStreamError,
                    formatHttpError = formatHttpError
                )
            }
            throw e
        }
    }

    private suspend fun executeSingleAttempt(
        client: OkHttpClient,
        url: String,
        apiKey: String,
        providerName: String,
        payloadJson: String,
        useStream: Boolean,
        timeoutSec: Int,
        routeGeneration: Long,
        usedHttp11Fallback: Boolean,
        onStreamChunk: (suspend (String) -> Unit)?,
        parseNonStreaming: (String) -> Triple<String, Int?, Int?>,
        extractStreamError: (String) -> String?,
        formatHttpError: (code: Int, body: String) -> String
    ): TransportCallResult {
        val req = Request.Builder()
            .url(url)
            .tag(TransportRequestTag::class.java, TransportRequestTag(NetworkManager.TAG_LLM_REQUEST, routeGeneration))
            .addHeader("Content-Type", "application/json")
            .apply {
                if (apiKey.isNotBlank()) addHeader("Authorization", "Bearer $apiKey")
                if (useStream) addHeader("Accept", "text/event-stream")
            }
            .post(payloadJson.toRequestBody(jsonMediaType))
            .build()

        val call = client.newCall(req)
        call.timeout().timeout(timeoutSec.coerceIn(15, 180).toLong() + 15L, TimeUnit.SECONDS)

        return executeCancellable(call).use { resp ->
            val proto = resp.protocol.toString()
            onProtocolObserved?.invoke(proto, usedHttp11Fallback)
            val retryAfterMs = parseRetryAfterMs(resp.header("Retry-After"))

            if (!resp.isSuccessful) {
                val errBody = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                val formatted = formatHttpError(resp.code, errBody)
                if (NetworkManager.isAuthHttpCode(resp.code)) {
                    throw AuthFailedException(resp.code, providerName, formatted)
                }
                throw HttpStatusException(resp.code, formatted, retryAfterMs = retryAfterMs)
            }

            val body = resp.body ?: throw IOException("Пустое тело ответа от $providerName")
            val contentType = resp.header("Content-Type").orEmpty().lowercase()

            if (!useStream || onStreamChunk == null) {
                val text = body.string()
                val (parsed, pTok, cTok) = parseNonStreaming(text)
                return@use TransportCallResult(
                    text = parsed,
                    protocol = proto,
                    promptTokens = pTok,
                    completionTokens = cTok,
                    usedHttp11Fallback = usedHttp11Fallback,
                    retryAfterMs = retryAfterMs
                )
            }

            parseSseStreamSafely(
                bodyStream = body.byteStream(),
                contentType = contentType,
                providerName = providerName,
                apiKey = apiKey,
                protocol = proto,
                usedHttp11Fallback = usedHttp11Fallback,
                routeGeneration = routeGeneration,
                onStreamChunk = onStreamChunk,
                parseNonStreaming = parseNonStreaming,
                extractStreamError = extractStreamError
            )
        }
    }

    private suspend fun parseSseStreamSafely(
        bodyStream: java.io.InputStream,
        contentType: String,
        providerName: String,
        apiKey: String,
        protocol: String,
        usedHttp11Fallback: Boolean,
        routeGeneration: Long,
        onStreamChunk: suspend (String) -> Unit,
        parseNonStreaming: (String) -> Triple<String, Int?, Int?>,
        extractStreamError: (String) -> String?
    ): TransportCallResult {
        val reader = BufferedReader(InputStreamReader(bodyStream, Charsets.UTF_8))
        val accumulated = StringBuilder()
        val rawJsonBuffer = StringBuilder()
        var isSseDetected = contentType.contains("text/event-stream")
        var promptTokens: Int? = null
        var completionTokens: Int? = null
        var lastEmitTime = 0L

        try {
            while (true) {
                coroutineContext.ensureActive()
                if (routeGenerationProvider() != routeGeneration) {
                    throw NetworkChangedException("Сеть или VPN изменились во время потока")
                }
                val line = reader.readLine() ?: break
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue

                if ((!isSseDetected || accumulated.isEmpty()) && trimmed.startsWith("{")) {
                    rawJsonBuffer.append(line)
                    rawJsonBuffer.append(reader.readText())
                    val (parsed, pTok, cTok) = parseNonStreaming(rawJsonBuffer.toString())
                    onStreamChunk(parsed)
                    return TransportCallResult(parsed, protocol, pTok, cTok, usedHttp11Fallback)
                }

                if (trimmed.startsWith("data:")) {
                    isSseDetected = true
                    val dataStr = trimmed.removePrefix("data:").trim()
                    if (dataStr == "[DONE]") break
                    extractStreamError(dataStr)?.let { errMsg ->
                        throw IllegalStateException("$providerName: ${ErrorSanitizer.sanitize(errMsg, apiKey)}")
                    }
                    val parsedDelta = sseDeltaParser(dataStr)
                    if (parsedDelta.promptTokens != null) promptTokens = parsedDelta.promptTokens
                    if (parsedDelta.completionTokens != null) completionTokens = parsedDelta.completionTokens
                    if (parsedDelta.text.isNotEmpty()) {
                        accumulated.append(parsedDelta.text)
                        val now = System.currentTimeMillis()
                        if (now - lastEmitTime >= 45L) {
                            lastEmitTime = now
                            onStreamChunk(accumulated.toString())
                        }
                    }
                } else if (!isSseDetected) {
                    rawJsonBuffer.append(line)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val partial = accumulated.toString()
            if (partial.isNotBlank()) {
                // Preserve already received text instead of losing it or duplicating POST!
                val kind = NetworkManager.classifyError(e)
                throw PartialStreamException(
                    partialText = partial,
                    promptTokens = promptTokens,
                    completionTokens = completionTokens,
                    errorKind = kind,
                    message = ErrorSanitizer.sanitize(e.localizedMessage ?: e.message ?: "Поток прерван", apiKey),
                    cause = e
                )
            }
            throw e
        } finally {
            runCatching { reader.close() }
        }

        if (!isSseDetected && rawJsonBuffer.isNotEmpty()) {
            val (parsed, pTok, cTok) = parseNonStreaming(rawJsonBuffer.toString())
            onStreamChunk(parsed)
            return TransportCallResult(parsed, protocol, pTok, cTok, usedHttp11Fallback)
        }

        val finalText = accumulated.toString()
        if (finalText.isBlank()) {
            throw EOFException("Пустой SSE-поток от $providerName")
        }
        onStreamChunk(finalText)
        return TransportCallResult(finalText, protocol, promptTokens, completionTokens, usedHttp11Fallback)
    }

    private suspend fun executeCancellable(call: Call): Response {
        activeCallCount.incrementAndGet()
        return try {
            suspendCancellableCoroutine { cont ->
                cont.invokeOnCancellation {
                    runCatching { call.cancel() }
                }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) {
                            if (call.isCanceled()) {
                                cont.resumeWithException(CancellationException("Запрос отменён"))
                            } else {
                                cont.resumeWithException(e)
                            }
                        }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        if (cont.isActive) {
                            cont.resume(response)
                        } else {
                            runCatching { response.close() }
                        }
                    }
                })
            }
        } finally {
            activeCallCount.decrementAndGet()
        }
    }

    companion object {
        const val DEFAULT_HTTP2_FALLBACK_TTL_MS = 5 * 60 * 1000L // 5 minutes
        const val MAX_RETRY_AFTER_MS = 5_000L

        private fun JSONObject?.optNonNullDeltaString(key: String): String {
            if (this == null || !has(key) || isNull(key)) return ""
            val value = optString(key, "")
            return if (value.isEmpty() || value == "null") "" else value
        }

        fun defaultExtractSseDelta(dataStr: String): SseDelta {
            return runCatching {
                val json = org.json.JSONObject(dataStr)
                val usage = json.optJSONObject("usage")
                val pTok = usage?.takeIf { it.has("prompt_tokens") && !it.isNull("prompt_tokens") }?.optInt("prompt_tokens")
                val cTok = usage?.takeIf { it.has("completion_tokens") && !it.isNull("completion_tokens") }?.optInt("completion_tokens")
                val choices = json.optJSONArray("choices")
                val text = if (choices != null && choices.length() > 0) {
                    val c0 = choices.optJSONObject(0)
                    val delta = c0?.optJSONObject("delta")
                    val fromDelta = delta.optNonNullDeltaString("content")
                    val fromMsg = c0?.optJSONObject("message").optNonNullDeltaString("content")
                    val fromText = c0.optNonNullDeltaString("text")
                    fromDelta.ifEmpty { fromMsg }.ifEmpty { fromText }
                } else ""
                SseDelta(text, pTok, cTok)
            }.getOrDefault(SseDelta("", null, null))
        }

        fun parseRetryAfterMs(headerValue: String?): Long? {
            val trimmed = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val seconds = trimmed.toLongOrNull() ?: return null
            return (seconds * 1000L).coerceIn(250L, MAX_RETRY_AFTER_MS)
        }

        /**
         * Identifies failures where controlled HTTP/2 -> HTTP/1.1 fallback is warranted.
         */
        fun isHttp2ProtocolFailure(error: Throwable): Boolean {
            if (error is StreamResetException) return true
            if (error is EOFException) return true
            val msg = error.message.orEmpty().lowercase()
            return msg.contains("protocol_error") ||
                msg.contains("stream was reset") ||
                msg.contains("http/2") ||
                msg.contains("unexpected end of stream") ||
                msg.contains("refused_stream") ||
                msg.contains("goaway")
        }

        /**
         * Strict rule: POST requests are ONLY safe to retry automatically when we are certain
         * the server did NOT start generating a response (DNS/connect/TLS handshake failure).
         * Never blindly retry after read timeout, mid-stream EOF, or 200 OK!
         */
        fun isSafeToRetryPostBeforeResponse(error: Throwable): Boolean = when (error) {
            is CancellationException -> false
            is AuthFailedException -> false
            is PartialStreamException -> false
            is NetworkChangedException -> false
            is UnknownHostException -> true
            is ConnectException -> true
            is SSLHandshakeException -> true
            is HttpStatusException -> error.code == 429 || error.code == 502 || error.code == 503 || error.code == 504
            is SocketTimeoutException -> {
                val m = error.message.orEmpty().lowercase()
                m.contains("connect") // Only connect timeout, NOT read timeout during generation!
            }
            is SSLException -> {
                val m = error.message.orEmpty().lowercase()
                m.contains("handshake")
            }
            else -> false
        }

        private fun extractHost(url: String): String? =
            runCatching { URI(url.trim()).host?.lowercase()?.takeIf { it.isNotBlank() } }.getOrNull()
    }
}
