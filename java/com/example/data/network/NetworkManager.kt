package com.example.data.network

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

class NetworkManager(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val controller = NetworkController(appContext)

    private val registeredClients = CopyOnWriteArrayList<OkHttpClient>()
    private val networkChangeListeners = CopyOnWriteArrayList<(Long, NetworkStatusSnapshot) -> Unit>()

    private val _activeMode = MutableStateFlow(NetworkMode.fromId(prefs.getString(KEY_NETWORK_MODE, NetworkMode.AUTO.id)))
    val activeMode: StateFlow<NetworkMode> = _activeMode.asStateFlow()

    private val _status = MutableStateFlow(toStatusSnapshot(controller.currentSnapshot()))
    val status: StateFlow<NetworkStatusSnapshot> = _status.asStateFlow()

    val polzaTransport: PolzaTransport = PolzaTransport(
        routeGenerationProvider = { controller.currentGeneration() },
        onProtocolObserved = { protocol, fallbackActive ->
            _status.update { prev ->
                prev.copy(lastProtocol = protocol, http2FallbackActive = fallbackActive)
            }
        }
    )

    private val _pendingRequests = MutableStateFlow(PendingRequestEntry.decodeList(prefs.getString(KEY_PENDING_REQUESTS, null)))
    val pendingRequests: StateFlow<List<PendingRequestEntry>> = _pendingRequests.asStateFlow()

    init {
        controller.addListener { routeSnap, routingChanged ->
            if (routingChanged) {
                polzaTransport.onRouteChanged(routeSnap.generation)
                evictAndResetStaleConnections()
                _status.update { prev ->
                    prev.copy(
                        isConnected = routeSnap.isConnected,
                        hasValidatedInternet = routeSnap.hasValidatedInternet,
                        transportType = routeSnap.transportType,
                        isVpnActive = routeSnap.isVpnActive,
                        activeMode = _activeMode.value,
                        networkGeneration = routeSnap.generation,
                        linkRoute = routeSnap.linkRoute,
                        dnsWorking = null,
                        polzaReachable = null,
                        http2FallbackActive = false
                    )
                }
                val current = _status.value
                networkChangeListeners.forEach { listener ->
                    runCatching { listener(routeSnap.generation, current) }
                }
            } else {
                _status.update { prev ->
                    prev.copy(
                        isConnected = routeSnap.isConnected,
                        hasValidatedInternet = routeSnap.hasValidatedInternet,
                        transportType = routeSnap.transportType,
                        isVpnActive = routeSnap.isVpnActive,
                        activeMode = _activeMode.value,
                        linkRoute = routeSnap.linkRoute
                    )
                }
            }
        }
    }

    private fun toStatusSnapshot(routeSnap: ControllerRouteSnapshot): NetworkStatusSnapshot =
        NetworkStatusSnapshot(
            isConnected = routeSnap.isConnected,
            hasValidatedInternet = routeSnap.hasValidatedInternet,
            transportType = routeSnap.transportType,
            isVpnActive = routeSnap.isVpnActive,
            activeMode = _activeMode.value,
            networkGeneration = routeSnap.generation,
            linkRoute = routeSnap.linkRoute
        )

    fun unregister() {
        polzaTransport.shutdown()
        controller.unregister()
        registeredClients.clear()
        networkChangeListeners.clear()
    }

    fun registerHttpClient(client: OkHttpClient) {
        if (!registeredClients.contains(client)) {
            registeredClients.add(client)
        }
    }

    fun addNetworkChangeListener(listener: (Long, NetworkStatusSnapshot) -> Unit) {
        networkChangeListeners.add(listener)
    }

    fun setNetworkMode(mode: NetworkMode) {
        prefs.edit().putString(KEY_NETWORK_MODE, mode.id).apply()
        _activeMode.value = mode
        _status.update { it.copy(activeMode = mode) }
    }

    fun currentGeneration(): Long = controller.currentGeneration()

    fun refreshSnapshot(): NetworkStatusSnapshot {
        val snap = controller.refreshSnapshot()
        _status.update { prev ->
            prev.copy(
                isConnected = snap.isConnected,
                hasValidatedInternet = snap.hasValidatedInternet,
                transportType = snap.transportType,
                isVpnActive = snap.isVpnActive,
                activeMode = _activeMode.value,
                networkGeneration = snap.generation,
                linkRoute = snap.linkRoute
            )
        }
        return _status.value
    }

    fun updateRuntimeIndicators(
        dnsWorking: Boolean? = null,
        polzaReachable: Boolean? = null,
        localAiAvailable: Boolean? = null,
        activeProviderName: String? = null,
        lastError: String? = null,
        lastErrorKind: NetworkErrorKind? = null,
        clearError: Boolean = false,
        checkedAt: Long? = null
    ) {
        _status.update { prev ->
            prev.copy(
                dnsWorking = dnsWorking ?: prev.dnsWorking,
                polzaReachable = polzaReachable ?: prev.polzaReachable,
                localAiAvailable = localAiAvailable ?: prev.localAiAvailable,
                activeProviderName = activeProviderName ?: prev.activeProviderName,
                lastError = if (clearError) null else if (lastError != null) ErrorSanitizer.sanitize(lastError) else prev.lastError,
                lastErrorKind = if (clearError) NetworkErrorKind.NONE else lastErrorKind ?: prev.lastErrorKind,
                lastCheckedAt = checkedAt ?: prev.lastCheckedAt
            )
        }
    }

    /**
     * Releases pooled TCP sockets bound to a previous network/VPN interface
     * without interfering with Android's system VPN routing.
     */
    fun evictAndResetStaleConnections() {
        registeredClients.forEach { client ->
            runCatching { client.connectionPool.evictAll() }
            runCatching {
                val staleCalls = client.dispatcher.queuedCalls() + client.dispatcher.runningCalls()
                staleCalls.forEach { call ->
                    val tag = call.request().tag(String::class.java)
                    if (tag == TAG_LLM_REQUEST || tag == TAG_PROBE_REQUEST) {
                        call.cancel()
                    }
                }
            }
        }
    }

    fun cancelInFlightLlmCalls() {
        polzaTransport.cancelAllLlmCalls()
        registeredClients.forEach { client ->
            runCatching {
                val calls = client.dispatcher.queuedCalls() + client.dispatcher.runningCalls()
                calls.forEach { call ->
                    if (call.request().tag(String::class.java) == TAG_LLM_REQUEST) {
                        call.cancel()
                    }
                }
            }
        }
    }

    fun recommendedConnectTimeoutSec(mode: NetworkMode = _activeMode.value): Long = when (mode) {
        NetworkMode.WHITELIST -> 8L
        NetworkMode.AUTO -> 12L
        NetworkMode.VPN -> 15L
    }

    fun recommendedMaxRetries(mode: NetworkMode = _activeMode.value): Int = when (mode) {
        NetworkMode.WHITELIST -> 1
        NetworkMode.AUTO -> 2
        NetworkMode.VPN -> 2
    }

    fun buildHardenedClient(
        connectTimeoutSec: Long = recommendedConnectTimeoutSec(),
        readTimeoutSec: Long = 60L,
        writeTimeoutSec: Long = 25L
    ): OkHttpClient {
        val client = OkHttpClient.Builder()
            .connectTimeout(connectTimeoutSec.coerceIn(5L, 30L), TimeUnit.SECONDS)
            .readTimeout(readTimeoutSec.coerceIn(10L, 180L), TimeUnit.SECONDS)
            .writeTimeout(writeTimeoutSec.coerceIn(10L, 60L), TimeUnit.SECONDS)
            .callTimeout((readTimeoutSec + connectTimeoutSec + 15L).coerceIn(20L, 210L), TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
        registerHttpClient(client)
        return client
    }

    /**
     * Verifies real DNS resolution and TLS handshake over Android's actual active routing
     * (including active system VPN, without overriding or bypassing it).
     */
    suspend fun probeDnsAndTls(rawUrl: String, timeoutMs: Int = 6000): DnsTlsProbeResult =
        withContext(Dispatchers.IO) {
            val started = System.currentTimeMillis()
            val uri = runCatching { URI(rawUrl.trim()) }.getOrNull()
            val host = uri?.host?.takeIf { it.isNotBlank() }
                ?: return@withContext DnsTlsProbeResult(
                    host = rawUrl.take(40),
                    dnsOk = false,
                    tlsOk = false,
                    errorKind = NetworkErrorKind.HTTP_CLIENT,
                    errorMessage = "Некорректный адрес сервера"
                )
            val isHttps = !uri.scheme.equals("http", ignoreCase = true)
            val port = if (uri.port > 0) uri.port else if (isHttps) 443 else 80

            // 1. DNS lookup
            val resolved: InetAddress = try {
                val addrs = InetAddress.getAllByName(host)
                addrs.firstOrNull() ?: throw UnknownHostException("Пустой DNS-ответ для $host")
            } catch (e: Exception) {
                val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                return@withContext DnsTlsProbeResult(
                    host = host,
                    dnsOk = false,
                    tlsOk = false,
                    latencyMs = latency,
                    errorKind = NetworkErrorKind.DNS_FAILURE,
                    errorMessage = ErrorSanitizer.sanitize("Ошибка DNS для $host: ${e.localizedMessage ?: "не найден"}")
                )
            }

            // 2. TCP + TLS handshake
            if (!isHttps) {
                val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                return@withContext DnsTlsProbeResult(
                    host = host,
                    dnsOk = true,
                    tlsOk = true,
                    resolvedAddress = resolved.hostAddress,
                    tlsProtocol = "HTTP (local)",
                    latencyMs = latency
                )
            }

            var socket: SSLSocket? = null
            try {
                val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                socket = factory.createSocket() as SSLSocket
                socket.soTimeout = timeoutMs
                socket.connect(InetSocketAddress(resolved, port), timeoutMs)
                socket.startHandshake()
                val protocol = socket.session?.protocol ?: "TLS"
                val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                DnsTlsProbeResult(
                    host = host,
                    dnsOk = true,
                    tlsOk = true,
                    resolvedAddress = resolved.hostAddress,
                    tlsProtocol = protocol,
                    latencyMs = latency
                )
            } catch (e: SSLHandshakeException) {
                val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                DnsTlsProbeResult(
                    host = host,
                    dnsOk = true,
                    tlsOk = false,
                    resolvedAddress = resolved.hostAddress,
                    latencyMs = latency,
                    errorKind = NetworkErrorKind.TLS_ERROR,
                    errorMessage = ErrorSanitizer.sanitize("Ошибка TLS-рукопожатия с $host: ${e.localizedMessage ?: "сертификат/соединение"}")
                )
            } catch (e: SSLException) {
                val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                DnsTlsProbeResult(
                    host = host,
                    dnsOk = true,
                    tlsOk = false,
                    resolvedAddress = resolved.hostAddress,
                    latencyMs = latency,
                    errorKind = NetworkErrorKind.TLS_ERROR,
                    errorMessage = ErrorSanitizer.sanitize("Ошибка TLS с $host: ${e.localizedMessage ?: "сбой шифрования"}")
                )
            } catch (e: Exception) {
                val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                val kind = classifyError(e, isVpnActive = _status.value.isVpnActive)
                DnsTlsProbeResult(
                    host = host,
                    dnsOk = true,
                    tlsOk = false,
                    resolvedAddress = resolved.hostAddress,
                    latencyMs = latency,
                    errorKind = kind,
                    errorMessage = ErrorSanitizer.sanitize("Нет TCP/TLS связи с $host: ${e.localizedMessage ?: "тайм-аут"}")
                )
            } finally {
                runCatching { socket?.close() }
            }
        }

    suspend fun <T> executeWithRetry(
        maxRetries: Int = recommendedMaxRetries(),
        baseDelayMs: Long = 500L,
        maxDelayMs: Long = 5000L,
        startGeneration: Long = currentGeneration(),
        block: suspend (attempt: Int) -> T
    ): T {
        var lastError: Exception? = null
        val totalAttempts = (maxRetries.coerceIn(0, 3)) + 1
        for (attempt in 0 until totalAttempts) {
            if (currentGeneration() != startGeneration) {
                throw NetworkChangedException()
            }
            try {
                return block(attempt)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthFailedException) {
                // Never retry or hide auth errors
                throw e
            } catch (e: NetworkChangedException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                val kind = classifyError(e, isVpnActive = _status.value.isVpnActive)
                val canRetry = attempt < totalAttempts - 1 && kind.isRetryable
                if (!canRetry) throw e
                val delayMs = computeBackoffMs(attempt, baseDelayMs, maxDelayMs)
                delay(delayMs)
            }
        }
        throw lastError ?: IOException("Неизвестная сетевая ошибка")
    }

    // ============================================
    // PENDING REQUEST QUEUE (Zero SQLite schema change)
    // ============================================
    fun enqueuePendingRequest(entry: PendingRequestEntry) {
        val current = _pendingRequests.value.toMutableList()
        current.removeAll { it.id == entry.id }
        current.add(0, entry)
        val trimmed = current.take(MAX_PENDING_REQUESTS)
        savePendingList(trimmed)
    }

    fun removePendingRequest(requestId: String) {
        val updated = _pendingRequests.value.filterNot { it.id == requestId }
        savePendingList(updated)
    }

    fun markPendingAttemptFailed(requestId: String, error: String) {
        val safeErr = ErrorSanitizer.sanitize(error)
        val updated = _pendingRequests.value.map { entry ->
            if (entry.id == requestId) entry.copy(attempts = entry.attempts + 1, lastError = safeErr)
            else entry
        }
        savePendingList(updated)
    }

    fun clearPendingRequests() {
        savePendingList(emptyList())
    }

    private fun savePendingList(list: List<PendingRequestEntry>) {
        _pendingRequests.value = list
        prefs.edit().putString(KEY_PENDING_REQUESTS, PendingRequestEntry.encodeList(list)).apply()
    }

    companion object {
        private const val PREFS_NAME = "hyg_network_prefs"
        private const val KEY_NETWORK_MODE = "network_mode"
        private const val KEY_PENDING_REQUESTS = "pending_requests_json"
        private const val MAX_PENDING_REQUESTS = 25

        const val TAG_LLM_REQUEST = "if10_llm_request"
        const val TAG_PROBE_REQUEST = "if10_probe_request"

        fun isRetryableHttpCode(code: Int): Boolean =
            code == 408 || code == 429 || code == 500 || code == 502 || code == 503 || code == 504

        fun isAuthHttpCode(code: Int): Boolean =
            code == 401 || code == 403

        fun computeBackoffMs(
            attemptIndex: Int,
            baseDelayMs: Long = 500L,
            maxDelayMs: Long = 5000L,
            jitterFraction: Double = 0.2
        ): Long {
            val exp = (baseDelayMs * 2.0.pow(attemptIndex.coerceIn(0, 6))).toLong()
            val capped = min(exp, maxDelayMs)
            val jitter = if (jitterFraction > 0.0) {
                (capped * jitterFraction * (Random.nextDouble() * 2.0 - 1.0)).toLong()
            } else 0L
            return (capped + jitter).coerceIn(150L, maxDelayMs)
        }

        fun classifyError(error: Throwable, isVpnActive: Boolean = false): NetworkErrorKind = when (error) {
            is CancellationException -> NetworkErrorKind.CANCELLED
            is NetworkChangedException -> NetworkErrorKind.NETWORK_CHANGED
            is AuthFailedException -> NetworkErrorKind.HTTP_AUTH
            is HttpStatusException -> when {
                isAuthHttpCode(error.code) -> NetworkErrorKind.HTTP_AUTH
                error.code == 429 -> NetworkErrorKind.HTTP_RATE_LIMIT
                error.code == 408 -> NetworkErrorKind.TIMEOUT
                error.code >= 500 -> NetworkErrorKind.HTTP_SERVER
                else -> NetworkErrorKind.HTTP_CLIENT
            }
            is UnknownHostException -> NetworkErrorKind.DNS_FAILURE
            is SSLException -> NetworkErrorKind.TLS_ERROR
            is SocketTimeoutException -> NetworkErrorKind.TIMEOUT
            is NoRouteToHostException -> if (isVpnActive) NetworkErrorKind.VPN_ROUTING else NetworkErrorKind.NO_INTERNET
            is ConnectException, is SocketException -> if (isVpnActive) NetworkErrorKind.VPN_ROUTING else NetworkErrorKind.NO_INTERNET
            is IOException -> {
                val msg = error.message.orEmpty().lowercase()
                when {
                    msg.contains("canceled") || msg.contains("cancelled") -> NetworkErrorKind.CANCELLED
                    msg.contains("unable to resolve host") || msg.contains("dns") -> NetworkErrorKind.DNS_FAILURE
                    msg.contains("ssl") || msg.contains("tls") || msg.contains("cert") -> NetworkErrorKind.TLS_ERROR
                    msg.contains("timeout") -> NetworkErrorKind.TIMEOUT
                    else -> NetworkErrorKind.UNKNOWN
                }
            }
            else -> NetworkErrorKind.UNKNOWN
        }
    }
}
