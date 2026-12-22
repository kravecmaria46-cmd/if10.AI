package com.example.data.network

import org.json.JSONArray
import org.json.JSONObject

enum class NetworkMode(val id: String) {
    AUTO("auto"),
    WHITELIST("whitelist"),
    VPN("vpn");

    companion object {
        fun fromId(raw: String?): NetworkMode =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: AUTO
    }
}

enum class NetworkTransportType(val id: String) {
    NONE("none"),
    WIFI("wifi"),
    CELLULAR("cellular"),
    ETHERNET("ethernet"),
    OTHER("other")
}

enum class NetworkErrorKind(val id: String, val isRetryable: Boolean) {
    NONE("none", false),
    NO_INTERNET("no_internet", false),
    DNS_FAILURE("dns_failure", true),
    TLS_ERROR("tls_error", false),
    TIMEOUT("timeout", true),
    VPN_ROUTING("vpn_routing", true),
    HTTP_AUTH("http_auth", false),
    HTTP_RATE_LIMIT("http_rate_limit", true),
    HTTP_SERVER("http_server", true),
    HTTP_CLIENT("http_client", false),
    NETWORK_CHANGED("network_changed", true),
    CANCELLED("cancelled", false),
    UNKNOWN("unknown", true)
}

enum class ProviderProbeState {
    UNKNOWN,
    CHECKING,
    AVAILABLE,
    AUTH_ERROR,
    UNAVAILABLE
}

data class LinkRouteInfo(
    val networkHandle: Long? = null,
    val interfaceName: String = "",
    val dnsServers: List<String> = emptyList(),
    val hasSystemProxy: Boolean = false,
    val proxySummary: String = "",
    val routeCount: Int = 0
)

data class NetworkStatusSnapshot(
    val isConnected: Boolean = false,
    val hasValidatedInternet: Boolean = false,
    val transportType: NetworkTransportType = NetworkTransportType.NONE,
    val isVpnActive: Boolean = false,
    val dnsWorking: Boolean? = null,
    val polzaReachable: Boolean? = null,
    val localAiAvailable: Boolean = false,
    val activeMode: NetworkMode = NetworkMode.AUTO,
    val activeProviderName: String = "",
    val networkGeneration: Long = 0L,
    val lastError: String? = null,
    val lastErrorKind: NetworkErrorKind = NetworkErrorKind.NONE,
    val lastCheckedAt: Long? = null,
    val linkRoute: LinkRouteInfo = LinkRouteInfo(),
    val lastProtocol: String? = null,
    val http2FallbackActive: Boolean = false
)

data class DnsTlsProbeResult(
    val host: String,
    val dnsOk: Boolean,
    val tlsOk: Boolean,
    val resolvedAddress: String? = null,
    val tlsProtocol: String? = null,
    val latencyMs: Long = 0L,
    val errorKind: NetworkErrorKind = NetworkErrorKind.NONE,
    val errorMessage: String? = null
)

data class ProviderHealthInfo(
    val providerKey: String,
    val providerId: Long?,
    val providerName: String,
    val apiUrl: String,
    val state: ProviderProbeState = ProviderProbeState.UNKNOWN,
    val lastSuccessAt: Long? = null,
    val lastCheckedAt: Long? = null,
    val lastLatencyMs: Long? = null,
    val lastError: String? = null,
    val lastErrorKind: NetworkErrorKind = NetworkErrorKind.NONE,
    val lastHttpCode: Int? = null,
    val consecutiveFailures: Int = 0,
    val cooldownUntilMs: Long = 0L
) {
    fun isInCooldown(nowMs: Long = System.currentTimeMillis()): Boolean =
        cooldownUntilMs > nowMs && state == ProviderProbeState.UNAVAILABLE
}

data class ProviderDiagnosticEntry(
    val providerName: String,
    val isPrimary: Boolean,
    val state: ProviderProbeState,
    val latencyMs: Long?,
    val httpCode: Int?,
    val detail: String
)

data class NetworkDiagnosticReport(
    val timestamp: Long = System.currentTimeMillis(),
    val mode: NetworkMode = NetworkMode.AUTO,
    val isConnected: Boolean = false,
    val hasValidatedInternet: Boolean = false,
    val transportType: NetworkTransportType = NetworkTransportType.NONE,
    val isVpnActive: Boolean = false,
    val dnsResult: DnsTlsProbeResult? = null,
    val polzaResult: ProviderDiagnosticEntry? = null,
    val backupResults: List<ProviderDiagnosticEntry> = emptyList(),
    val localAiAvailable: Boolean = false,
    val localModelName: String? = null,
    val lastError: String? = null
)

data class PendingRequestEntry(
    val id: String,
    val userId: Long,
    val characterId: Long,
    val characterName: String,
    val branchId: Long,
    val personaId: Long?,
    val messageText: String,
    val mode: String,
    val temperature: Float,
    val maxTokens: Int,
    val roomId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val attempts: Int = 0,
    val lastError: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("userId", userId)
        put("characterId", characterId)
        put("characterName", characterName)
        put("branchId", branchId)
        if (personaId != null) put("personaId", personaId)
        put("messageText", messageText)
        put("mode", mode)
        put("temperature", temperature.toDouble())
        put("maxTokens", maxTokens)
        if (roomId != null) put("roomId", roomId)
        put("createdAt", createdAt)
        put("attempts", attempts)
        if (!lastError.isNullOrBlank()) put("lastError", ErrorSanitizer.sanitize(lastError))
    }

    companion object {
        fun fromJson(json: JSONObject): PendingRequestEntry? {
            val id = json.optString("id").takeIf { it.isNotBlank() } ?: return null
            val messageText = json.optString("messageText").takeIf { it.isNotBlank() } ?: return null
            return PendingRequestEntry(
                id = id,
                userId = json.optLong("userId", 0L),
                characterId = json.optLong("characterId", 0L),
                characterName = json.optString("characterName", ""),
                branchId = json.optLong("branchId", 0L),
                personaId = if (json.has("personaId") && !json.isNull("personaId")) json.optLong("personaId") else null,
                messageText = messageText,
                mode = json.optString("mode", "all"),
                temperature = json.optDouble("temperature", 0.75).toFloat(),
                maxTokens = json.optInt("maxTokens", 1500),
                roomId = if (json.has("roomId") && !json.isNull("roomId")) json.optLong("roomId") else null,
                createdAt = json.optLong("createdAt", System.currentTimeMillis()),
                attempts = json.optInt("attempts", 0),
                lastError = json.optString("lastError").takeIf { it.isNotBlank() }
            )
        }

        fun encodeList(list: List<PendingRequestEntry>): String {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun decodeList(raw: String?): List<PendingRequestEntry> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        fromJson(obj)?.let { add(it) }
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}

class AuthFailedException(
    val httpCode: Int,
    val providerName: String,
    message: String
) : IllegalStateException(message)

class HttpStatusException(
    val code: Int,
    message: String,
    val retryAfterMs: Long? = null
) : IllegalStateException(message)

class NetworkChangedException(
    message: String = "Сетевое подключение изменилось — запрос отменён"
) : java.io.IOException(message)

/**
 * Thrown when an SSE stream drops mid-generation (EOFException, IOException,
 * SSLException, SocketTimeoutException, or network switch) after partial text
 * was already received. Preserves partialText so dialogs are never lost and
 * duplicate POST retries are avoided.
 */
class PartialStreamException(
    val partialText: String,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val errorKind: NetworkErrorKind,
    message: String,
    cause: Throwable? = null
) : java.io.IOException(message, cause)

object ErrorSanitizer {
    private val bearerRegex = Regex("(?i)bearer\\s+[A-Za-z0-9\\-_.]{6,}")
    private val apiKeyPrefixRegex = Regex("\\b(sk-[A-Za-z0-9\\-_]{6,}|pk-[A-Za-z0-9\\-_]{6,}|AIza[A-Za-z0-9\\-_]{10,}|gsk_[A-Za-z0-9\\-_]{6,}|xai-[A-Za-z0-9\\-_]{6,})")
    private val keyQueryRegex = Regex("(?i)(api[_-]?key|token|authorization)=([^&\\s]+)")

    fun sanitize(raw: String?, secretToMask: String? = null): String {
        if (raw.isNullOrBlank()) return ""
        var out = raw
        if (!secretToMask.isNullOrBlank() && secretToMask.length >= 4) {
            out = out.replace(secretToMask, "[СКРЫТО]")
        }
        out = out.replace(bearerRegex, "Bearer [СКРЫТО]")
        out = out.replace(apiKeyPrefixRegex, "[КЛЮЧ СКРЫТ]")
        out = out.replace(keyQueryRegex) { m -> "${m.groupValues[1]}=[СКРЫТО]" }
        return out.trim().take(280)
    }
}
