package com.example.data.network

import com.example.data.ai.ResolvedEndpoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class ProviderManager {

    private val _healthMap = MutableStateFlow<Map<String, ProviderHealthInfo>>(emptyMap())
    val healthMap: StateFlow<Map<String, ProviderHealthInfo>> = _healthMap.asStateFlow()

    fun keyFor(endpoint: ResolvedEndpoint): String =
        endpoint.providerId?.let { "id:$it" } ?: "url:${endpoint.apiUrl.lowercase()}"

    fun keyForProvider(providerId: Long?, apiUrl: String): String =
        providerId?.let { "id:$it" } ?: "url:${apiUrl.lowercase()}"

    fun markChecking(providerId: Long?, providerName: String, apiUrl: String) {
        val key = keyForProvider(providerId, apiUrl)
        _healthMap.update { current ->
            val prev = current[key]
            current + (key to (prev ?: ProviderHealthInfo(key, providerId, providerName, apiUrl)).copy(
                providerName = providerName,
                apiUrl = apiUrl,
                state = ProviderProbeState.CHECKING,
                lastCheckedAt = System.currentTimeMillis()
            ))
        }
    }

    fun recordSuccess(
        endpoint: ResolvedEndpoint,
        latencyMs: Long,
        httpCode: Int = 200,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val key = keyFor(endpoint)
        _healthMap.update { current ->
            val prev = current[key]
            current + (key to (prev ?: ProviderHealthInfo(key, endpoint.providerId, endpoint.providerName, endpoint.apiUrl)).copy(
                providerName = endpoint.providerName,
                apiUrl = endpoint.apiUrl,
                state = ProviderProbeState.AVAILABLE,
                lastSuccessAt = nowMs,
                lastCheckedAt = nowMs,
                lastLatencyMs = latencyMs.coerceAtLeast(1L),
                lastError = null,
                lastErrorKind = NetworkErrorKind.NONE,
                lastHttpCode = httpCode,
                consecutiveFailures = 0,
                cooldownUntilMs = 0L
            ))
        }
    }

    fun recordFailure(
        endpoint: ResolvedEndpoint,
        error: Throwable,
        mode: NetworkMode,
        latencyMs: Long? = null,
        isVpnActive: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val key = keyFor(endpoint)
        val kind = NetworkManager.classifyError(error, isVpnActive = isVpnActive)
        val httpCode = when (error) {
            is AuthFailedException -> error.httpCode
            is HttpStatusException -> error.code
            else -> null
        }
        val safeMsg = ErrorSanitizer.sanitize(error.localizedMessage ?: error.message, endpoint.apiKey)
        val state = if (kind == NetworkErrorKind.HTTP_AUTH) {
            ProviderProbeState.AUTH_ERROR
        } else {
            ProviderProbeState.UNAVAILABLE
        }
        _healthMap.update { current ->
            val prev = current[key]
            val failures = (prev?.consecutiveFailures ?: 0) + 1
            val cooldownMs = when {
                kind == NetworkErrorKind.HTTP_AUTH -> 0L
                mode == NetworkMode.WHITELIST -> 45_000L
                failures >= 3 -> 30_000L
                else -> 12_000L
            }
            current + (key to (prev ?: ProviderHealthInfo(key, endpoint.providerId, endpoint.providerName, endpoint.apiUrl)).copy(
                providerName = endpoint.providerName,
                apiUrl = endpoint.apiUrl,
                state = state,
                lastCheckedAt = nowMs,
                lastLatencyMs = latencyMs ?: prev?.lastLatencyMs,
                lastError = safeMsg,
                lastErrorKind = kind,
                lastHttpCode = httpCode,
                consecutiveFailures = failures,
                cooldownUntilMs = if (cooldownMs > 0L) nowMs + cooldownMs else 0L
            ))
        }
    }

    fun resetCooldowns() {
        _healthMap.update { map ->
            map.mapValues { (_, info) -> info.copy(cooldownUntilMs = 0L) }
        }
    }

    fun getHealth(providerId: Long?, apiUrl: String): ProviderHealthInfo? =
        _healthMap.value[keyForProvider(providerId, apiUrl)]

    /**
     * Builds an ordered, cycle-free candidate list honoring the active NetworkMode.
     * - Prevents duplicate/cyclic visits via unique (providerKey + model) set.
     * - Automatically promotes primary back ahead of backups once cooldown expires.
     * - In WHITELIST mode, puts previously verified reachable providers ahead and caps chain length.
     */
    fun buildCandidateChain(
        primary: ResolvedEndpoint?,
        explicitFallback: ResolvedEndpoint?,
        additionalProviders: List<ResolvedEndpoint>,
        mode: NetworkMode,
        nowMs: Long = System.currentTimeMillis()
    ): List<ResolvedEndpoint> {
        val ordered = mutableListOf<ResolvedEndpoint>()
        val visited = mutableSetOf<String>()

        fun tryAdd(ep: ResolvedEndpoint?) {
            if (ep == null) return
            val cycleId = "${keyFor(ep)}::${ep.model.lowercase()}"
            if (visited.add(cycleId)) {
                ordered.add(ep)
            }
        }

        tryAdd(primary)
        tryAdd(explicitFallback)
        additionalProviders.forEach { tryAdd(it) }

        if (ordered.size <= 1) return ordered

        val health = _healthMap.value
        val healthy = mutableListOf<ResolvedEndpoint>()
        val cooledDown = mutableListOf<ResolvedEndpoint>()

        ordered.forEach { ep ->
            val info = health[keyFor(ep)]
            if (info != null && info.isInCooldown(nowMs)) {
                cooledDown.add(ep)
            } else {
                healthy.add(ep)
            }
        }

        return when (mode) {
            NetworkMode.AUTO, NetworkMode.VPN -> {
                // Keep primary first when healthy/expired cooldown; cooled-down backups go to end
                healthy + cooledDown
            }
            NetworkMode.WHITELIST -> {
                // Prefer endpoints confirmed AVAILABLE; skip known-unavailable endpoints in cooldown
                val confirmedAvailable = healthy.filter { health[keyFor(it)]?.state == ProviderProbeState.AVAILABLE }
                val unknown = healthy.filter { health[keyFor(it)]?.state != ProviderProbeState.AVAILABLE }
                val candidates = confirmedAvailable + unknown
                if (candidates.isNotEmpty()) candidates.take(3) else listOf(ordered.first())
            }
        }
    }

    /**
     * Critical policy:
     * - NEVER silently switch providers on HTTP 401/403 (auth/key errors) — user must be notified.
     * - NEVER switch on coroutine cancellation or network-changed abort.
     * - Switch on DNS, TLS, timeout, VPN routing, HTTP 408/429/500/502/503/504, and connection failures.
     */
    fun shouldSwitchProviderOnError(error: Throwable): Boolean {
        if (error is AuthFailedException) return false
        if (error is PartialStreamException) return false
        val kind = NetworkManager.classifyError(error)
        return when (kind) {
            NetworkErrorKind.HTTP_AUTH,
            NetworkErrorKind.CANCELLED,
            NetworkErrorKind.NETWORK_CHANGED -> false
            NetworkErrorKind.NO_INTERNET,
            NetworkErrorKind.DNS_FAILURE,
            NetworkErrorKind.TLS_ERROR,
            NetworkErrorKind.TIMEOUT,
            NetworkErrorKind.VPN_ROUTING,
            NetworkErrorKind.HTTP_RATE_LIMIT,
            NetworkErrorKind.HTTP_SERVER,
            NetworkErrorKind.UNKNOWN -> true
            NetworkErrorKind.HTTP_CLIENT -> {
                // E.g. 404 wrong model on one provider can fail over to backup provider
                true
            }
            NetworkErrorKind.NONE -> false
        }
    }
}
