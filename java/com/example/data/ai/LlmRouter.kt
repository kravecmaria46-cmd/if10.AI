package com.example.data.ai

import java.net.URI
import com.example.data.local.AppDatabase
import com.example.data.local.LlmProviderEntity
import com.example.data.local.LlmTaskType
import com.example.data.local.LlmUsageLogEntity
import com.example.data.local.ModelPricingCatalog
import com.example.data.network.AuthFailedException
import com.example.data.network.ErrorSanitizer
import com.example.data.network.HttpStatusException
import com.example.data.network.NetworkChangedException
import com.example.data.network.NetworkErrorKind
import com.example.data.network.NetworkManager
import com.example.data.network.NetworkMode
import com.example.data.network.PartialStreamException
import com.example.data.network.PolzaTransport
import com.example.data.network.ProviderManager
import com.example.data.security.SecureKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

data class ResolvedEndpoint(
    val providerId: Long?,
    val providerName: String,
    val apiUrl: String,
    val apiKey: String,
    val model: String,
    val topP: Float,
    val timeoutSec: Int,
    val streaming: Boolean,
    val inputPricePer1M: Double,
    val outputPricePer1M: Double
)

data class ProviderTestResult(
    val success: Boolean,
    val latencyMs: Long,
    val preview: String,
    val error: String? = null
)

data class LlmCallResponse(
    val text: String,
    val providerName: String,
    val modelName: String,
    val usedFallback: Boolean,
    val promptTokens: Int,
    val completionTokens: Int,
    val estimatedCostUsd: Double,
    val durationMs: Long
)

class LlmRouter(
    private val db: AppDatabase,
    private val secureKeyStore: SecureKeyStore,
    private val networkManager: NetworkManager? = null,
    private val providerManager: ProviderManager = ProviderManager()
) {
    private val ownsTransport: Boolean = networkManager == null
    private val transport: PolzaTransport = networkManager?.polzaTransport ?: PolzaTransport()

    fun shutdown() {
        if (ownsTransport) {
            transport.shutdown()
        }
    }

    companion object {
        const val DEFAULT_POLZA_URL = "https://polza.ai/api/v1/chat/completions"
        const val DEFAULT_MODEL = "deepseek/deepseek-chat"

        private fun isLocalHost(host: String): Boolean {
            val h = host.lowercase().trim()
            if (h == "localhost" || h == "127.0.0.1" || h == "10.0.2.2" || h == "0.0.0.0" || h.endsWith(".local")) {
                return true
            }
            if (h.startsWith("192.168.") || h.startsWith("10.")) return true
            val parts = h.split('.')
            if (parts.size == 4) {
                val p0 = parts[0].toIntOrNull()
                val p1 = parts[1].toIntOrNull()
                if (p0 == 172 && p1 != null && p1 in 16..31) return true
            }
            return false
        }

        private fun parseFlexibleUri(rawUrl: String): URI? {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
            val withScheme = if (trimmed.contains("://")) {
                trimmed
            } else {
                val hostCandidate = trimmed.substringBefore('/').substringBefore(':')
                val defaultScheme = if (isLocalHost(hostCandidate)) "http" else "https"
                "$defaultScheme://$trimmed"
            }
            val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
            val authority = uri.rawAuthority?.takeIf { it.isNotBlank() } ?: host
            return URI(scheme, authority, uri.path, null, null)
        }

        fun isLocalKeylessUrl(rawUrl: String): Boolean {
            val uri = parseFlexibleUri(rawUrl) ?: return false
            val host = uri.host ?: return false
            return isLocalHost(host)
        }

        fun validateAndNormalizeChatUrl(rawUrl: String): String? {
            val uri = parseFlexibleUri(rawUrl) ?: return null
            val scheme = uri.scheme?.lowercase() ?: return null
            val authority = uri.rawAuthority?.takeIf { it.isNotBlank() } ?: return null
            val host = uri.host?.lowercase().orEmpty()
            val base = "$scheme://$authority"

            var path = (uri.path ?: "").trimEnd('/')
            // Strip accidental documentation endpoints if pasted instead of chat completions
            if (path.endsWith("/models", ignoreCase = true)) {
                path = path.dropLast("/models".length).trimEnd('/')
            } else if (path.endsWith("/responses", ignoreCase = true)) {
                path = path.dropLast("/responses".length).trimEnd('/')
            }

            if (path.endsWith("/chat/completions", ignoreCase = true)) {
                return "$base$path"
            }

            val lowerPath = path.lowercase()
            val normalizedPath = when {
                host == "polza.ai" || host.endsWith(".polza.ai") ||
                    host == "openrouter.ai" || host.endsWith(".openrouter.ai") -> {
                    when {
                        lowerPath.isEmpty() || lowerPath == "/api" -> "/api/v1/chat/completions"
                        lowerPath == "/v1" -> "/api/v1/chat/completions"
                        lowerPath == "/api/v1" -> "/api/v1/chat/completions"
                        else -> "$path/chat/completions"
                    }
                }
                host == "generativelanguage.googleapis.com" -> {
                    when {
                        lowerPath.isEmpty() -> "/v1beta/openai/chat/completions"
                        lowerPath == "/v1beta" || lowerPath == "/v1" -> "$path/openai/chat/completions"
                        lowerPath == "/v1beta/openai" || lowerPath == "/v1/openai" -> "$path/chat/completions"
                        else -> "$path/chat/completions"
                    }
                }
                host == "api.groq.com" -> {
                    when {
                        lowerPath.isEmpty() || lowerPath == "/openai" -> "/openai/v1/chat/completions"
                        lowerPath == "/v1" -> "/openai/v1/chat/completions"
                        lowerPath == "/openai/v1" -> "/openai/v1/chat/completions"
                        else -> "$path/chat/completions"
                    }
                }
                lowerPath.isEmpty() -> "/v1/chat/completions"
                lowerPath.endsWith("/v1") ||
                    lowerPath.endsWith("/api/v1") ||
                    lowerPath.endsWith("/openai/v1") ||
                    lowerPath.endsWith("/openai") ||
                    lowerPath.endsWith("/v1beta/openai") ||
                    lowerPath.endsWith("/v2") ||
                    lowerPath.endsWith("/v4") -> "$path/chat/completions"
                else -> "$path/chat/completions"
            }
            return "$base$normalizedPath"
        }

        fun deriveModelsUrl(normalizedChatUrl: String): String? {
            val uri = parseFlexibleUri(normalizedChatUrl) ?: return null
            val base = "${uri.scheme.lowercase()}://${uri.rawAuthority}"
            val path = (uri.path ?: "").trimEnd('/')
            return when {
                path.endsWith("/chat/completions", ignoreCase = true) ->
                    "$base${path.dropLast("/chat/completions".length)}/models"
                path.isEmpty() -> "$base/v1/models"
                else -> "$base$path/models"
            }
        }
    }

    suspend fun hasConfiguredEndpoint(userId: Long, taskType: LlmTaskType = LlmTaskType.CHAT): Boolean {
        val (primary, _) = resolveEndpoints(userId, taskType)
        return primary != null && (primary.apiKey.isNotBlank() || isLocalKeylessUrl(primary.apiUrl))
    }

    suspend fun resolveEndpoints(
        userId: Long,
        taskType: LlmTaskType
    ): Pair<ResolvedEndpoint?, ResolvedEndpoint?> {
        val (primary, fallback, _) = resolveAllEndpoints(userId, taskType)
        return primary to fallback
    }

    suspend fun resolveAllEndpoints(
        userId: Long,
        taskType: LlmTaskType
    ): Triple<ResolvedEndpoint?, ResolvedEndpoint?, List<ResolvedEndpoint>> = withContext(Dispatchers.IO) {
        val providers = db.llmProviderDao().getAll(userId)
        val route = db.llmTaskRouteDao().getForTask(userId, taskType.id)

        fun buildEndpointForProvider(
            provider: LlmProviderEntity,
            overrideModel: String? = null,
            overrideTopP: Float? = null,
            overrideTimeout: Int? = null,
            overrideStreaming: Boolean? = null
        ): ResolvedEndpoint? {
            val normalizedUrl = validateAndNormalizeChatUrl(provider.apiUrl) ?: return null
            val storedKey = com.example.data.security.LegacyApiKeyMigrator.resolveProviderKeyStrictly(
                userId = userId,
                providerId = provider.id,
                secureKeyStore = secureKeyStore
            )
            if (storedKey.isBlank() && !isLocalKeylessUrl(normalizedUrl)) return null
            val modelName = overrideModel?.takeIf { it.isNotBlank() }
                ?: provider.defaultModel.ifBlank { DEFAULT_MODEL }
            return ResolvedEndpoint(
                providerId = provider.id,
                providerName = provider.name,
                apiUrl = normalizedUrl,
                apiKey = storedKey,
                model = modelName,
                topP = (overrideTopP ?: provider.topP).coerceIn(0.05f, 1.0f),
                timeoutSec = (overrideTimeout ?: provider.timeoutSec).coerceIn(10, 180),
                streaming = overrideStreaming ?: provider.streamingEnabled,
                inputPricePer1M = provider.inputPricePer1M,
                outputPricePer1M = provider.outputPricePer1M
            )
        }

        val defaultProvider = providers.firstOrNull { it.isDefault } ?: providers.firstOrNull()
        val routedProvider = route?.providerId?.let { pid -> providers.find { it.id == pid } }

        val primary: ResolvedEndpoint? =
            routedProvider?.let {
                buildEndpointForProvider(
                    provider = it,
                    overrideModel = route?.modelName,
                    overrideTopP = route?.topP,
                    overrideTimeout = route?.timeoutSec,
                    overrideStreaming = route?.streamingEnabled
                )
            }
                ?: defaultProvider?.let {
                    buildEndpointForProvider(
                        provider = it,
                        overrideModel = if (routedProvider == null) route?.modelName else null,
                        overrideTopP = route?.topP,
                        overrideTimeout = route?.timeoutSec,
                        overrideStreaming = route?.streamingEnabled
                    )
                }
                ?: providers.firstNotNullOfOrNull { buildEndpointForProvider(it) }

        val chosenProviderEntity = primary?.providerId?.let { pid -> providers.find { it.id == pid } }
        val fallbackProvider: LlmProviderEntity? = route?.fallbackProviderId?.let { fpid ->
            providers.find { it.id == fpid }
        } ?: if (!route?.fallbackModel.isNullOrBlank()) chosenProviderEntity else null

        val fallback: ResolvedEndpoint? = if (fallbackProvider != null && route != null) {
            val fbModel = route.fallbackModel.ifBlank { fallbackProvider.defaultModel }
            val candidate = buildEndpointForProvider(
                provider = fallbackProvider,
                overrideModel = fbModel,
                overrideTopP = route.topP,
                overrideTimeout = route.timeoutSec,
                overrideStreaming = route.streamingEnabled
            )
            val sameAsPrimary = primary != null &&
                primary.providerId == fallbackProvider.id &&
                primary.model == fbModel
            if (candidate != null && fbModel.isNotBlank() && !sameAsPrimary) candidate else null
        } else null

        val additional: List<ResolvedEndpoint> = providers
            .mapNotNull { buildEndpointForProvider(it) }
            .filter { ep ->
                val isPrimary = primary != null && ep.providerId == primary.providerId && ep.model == primary.model
                val isFallback = fallback != null && ep.providerId == fallback.providerId && ep.model == fallback.model
                !isPrimary && !isFallback
            }

        Triple(primary, fallback, additional)
    }

    /**
     * Checks actual HTTP reachability of an endpoint (never infers API status from Wi-Fi/Cellular alone).
     * Uses lightweight GET /models first so no tokens are burned.
     * Note: HTTP 401/403 proves the server IS reachable, while marking an explicit auth error.
     */
    suspend fun probeEndpointReachability(
        endpoint: ResolvedEndpoint,
        timeoutSec: Int = 8
    ): ProviderTestResult = withContext(Dispatchers.IO) {
        val mode = networkManager?.activeMode?.value ?: NetworkMode.AUTO
        val modelsUrl = deriveModelsUrl(endpoint.apiUrl) ?: endpoint.apiUrl
        val isPolza = endpoint.apiUrl.contains("polza.ai", ignoreCase = true)
        val isVpn = networkManager?.status?.value?.isVpnActive == true
        providerManager.markChecking(endpoint.providerId, endpoint.providerName, endpoint.apiUrl)

        val res = transport.probeHttpEndpoint(
            url = modelsUrl,
            apiKey = endpoint.apiKey,
            providerName = endpoint.providerName,
            timeoutSec = timeoutSec.coerceIn(4, 15)
        )
        val safeDetail = ErrorSanitizer.sanitize(res.detail, endpoint.apiKey)
        when {
            res.success -> {
                providerManager.recordSuccess(endpoint, res.latencyMs, res.httpCode ?: 200)
                if (isPolza) {
                    networkManager?.updateRuntimeIndicators(
                        polzaReachable = true,
                        clearError = true,
                        checkedAt = System.currentTimeMillis()
                    )
                }
                ProviderTestResult(true, res.latencyMs, safeDetail.ifBlank { "HTTP ${res.httpCode ?: 200} OK" })
            }
            res.errorKind == NetworkErrorKind.HTTP_AUTH -> {
                val err = AuthFailedException(
                    httpCode = res.httpCode ?: 401,
                    providerName = endpoint.providerName,
                    message = safeDetail.ifBlank { "${endpoint.providerName}: ошибка авторизации API-ключа" }
                )
                providerManager.recordFailure(endpoint, err, mode, res.latencyMs, isVpn)
                if (isPolza) {
                    networkManager?.updateRuntimeIndicators(
                        polzaReachable = true,
                        lastError = err.message,
                        lastErrorKind = NetworkErrorKind.HTTP_AUTH,
                        checkedAt = System.currentTimeMillis()
                    )
                }
                ProviderTestResult(false, res.latencyMs, "", err.message)
            }
            else -> {
                val err = if (res.httpCode != null) {
                    HttpStatusException(res.httpCode, safeDetail)
                } else {
                    java.io.IOException(safeDetail.ifBlank { "Ошибка подключения" })
                }
                providerManager.recordFailure(endpoint, err, mode, res.latencyMs, isVpn)
                if (isPolza) {
                    networkManager?.updateRuntimeIndicators(
                        polzaReachable = false,
                        lastError = safeDetail,
                        lastErrorKind = res.errorKind,
                        checkedAt = System.currentTimeMillis()
                    )
                }
                ProviderTestResult(false, res.latencyMs, "", safeDetail)
            }
        }
    }

    suspend fun testConnection(
        apiUrl: String,
        apiKey: String,
        model: String,
        timeoutSec: Int = 25
    ): ProviderTestResult = withContext(Dispatchers.IO) {
        val normalizedUrl = validateAndNormalizeChatUrl(apiUrl)
            ?: return@withContext ProviderTestResult(
                success = false,
                latencyMs = 0L,
                preview = "",
                error = "Некорректный URL (например, https://polza.ai/api/v1/chat/completions)"
            )
        val cleanKey = SecureKeyStore.sanitizeApiKey(apiKey)
        if (cleanKey.isBlank() && !isLocalKeylessUrl(normalizedUrl)) {
            return@withContext ProviderTestResult(
                success = false,
                latencyMs = 0L,
                preview = "",
                error = "Введите API ключ"
            )
        }
        val cleanModel = model.trim().ifBlank { DEFAULT_MODEL }
        val started = System.currentTimeMillis()
        try {
            val messages = JSONArray()
                .put(JSONObject().put("role", "user").put("content", "Ответь одним словом: OK"))
            val (text, _, _) = executeSingleHttpCall(
                endpoint = ResolvedEndpoint(
                    providerId = null,
                    providerName = "Test",
                    apiUrl = normalizedUrl,
                    apiKey = cleanKey,
                    model = cleanModel,
                    topP = 0.9f,
                    timeoutSec = timeoutSec.coerceIn(10, 90),
                    streaming = false,
                    inputPricePer1M = 0.0,
                    outputPricePer1M = 0.0
                ),
                messages = messages,
                temperature = 0.1f,
                maxTokens = 24,
                onStreamChunk = null
            )
            val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            ProviderTestResult(
                success = true,
                latencyMs = latency,
                preview = text.trim().take(120)
            )
        } catch (e: AuthFailedException) {
            val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            ProviderTestResult(
                success = false,
                latencyMs = latency,
                preview = "",
                error = ErrorSanitizer.sanitize(e.message, cleanKey)
            )
        } catch (e: HttpStatusException) {
            val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            val diagnostic = if (e.code == 404) {
                probeModelsEndpointFor404Hint(normalizedUrl, cleanKey, cleanModel, timeoutSec)
                    ?: e.localizedMessage
            } else {
                e.localizedMessage
            }
            ProviderTestResult(
                success = false,
                latencyMs = latency,
                preview = "",
                error = ErrorSanitizer.sanitize(diagnostic ?: "Ошибка HTTP ${e.code}", cleanKey)
            )
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            ProviderTestResult(
                success = false,
                latencyMs = latency,
                preview = "",
                error = ErrorSanitizer.sanitize(e.localizedMessage ?: "Ошибка подключения", cleanKey)
            )
        }
    }

    private suspend fun probeModelsEndpointFor404Hint(
        normalizedChatUrl: String,
        apiKey: String,
        model: String,
        timeoutSec: Int
    ): String? {
        val modelsUrl = deriveModelsUrl(normalizedChatUrl) ?: return null
        val (code, bodyStr) = transport.fetchGetText(
            url = modelsUrl,
            apiKey = apiKey,
            timeoutSec = timeoutSec.coerceIn(10, 30)
        ) ?: return null
        return when {
            code == 401 || code == 403 ->
                "Ошибка $code: сервер отклонил ключ авторизации (проверьте API ключ), а URL $normalizedChatUrl вернул 404."
            code in 200..299 -> {
                val suggested = extractModelSuggestions(bodyStr, model)
                val hintSuffix = if (suggested.isNotEmpty()) {
                    " Попробуйте модель: ${suggested.joinToString(", ")}."
                } else ""
                "Ошибка 404: API ключ принят сервером, но неверный URL ($normalizedChatUrl) или модель «$model» не найдена.$hintSuffix"
            }
            else -> null
        }
    }

    private fun extractModelSuggestions(modelsBody: String, desiredModel: String): List<String> {
        val data = runCatching { JSONObject(modelsBody).optJSONArray("data") }.getOrNull() ?: return emptyList()
        val ids = buildList {
            for (i in 0 until data.length()) {
                val id = data.optJSONObject(i)?.optNonNullString("id")?.trim().orEmpty()
                if (id.isNotBlank()) add(id)
            }
        }
        if (ids.isEmpty()) return emptyList()
        val needle = desiredModel.substringAfter('/').lowercase()
        val matching = ids.filter { id ->
            (needle.length >= 3 && id.lowercase().contains(needle)) ||
                id.contains("deepseek", ignoreCase = true) ||
                id.contains("gpt-4o-mini", ignoreCase = true) ||
                id.contains("gemini", ignoreCase = true)
        }
        return (matching + ids).distinct().take(3)
    }

    suspend fun executeCompletion(
        userId: Long,
        taskType: LlmTaskType,
        messages: JSONArray,
        temperature: Float,
        maxTokens: Int,
        onStreamChunk: (suspend (String) -> Unit)? = null
    ): LlmCallResponse? = withContext(Dispatchers.IO) {
        val (primary, explicitFallback, additional) = resolveAllEndpoints(userId, taskType)
        if (primary == null) return@withContext null

        val mode = networkManager?.activeMode?.value ?: NetworkMode.AUTO
        val candidates = providerManager.buildCandidateChain(
            primary = primary,
            explicitFallback = explicitFallback,
            additionalProviders = additional,
            mode = mode
        )
        if (candidates.isEmpty()) return@withContext null

        val promptChars = messages.toString().length
        val startGen = networkManager?.currentGeneration() ?: 0L
        val maxRetries = networkManager?.recommendedMaxRetries(mode) ?: 1
        var lastError: Exception? = null

        for ((index, endpoint) in candidates.withIndex()) {
            if (index > 0) {
                onStreamChunk?.invoke("")
            }
            val started = System.currentTimeMillis()
            val isPolza = endpoint.apiUrl.contains("polza.ai", ignoreCase = true)
            try {
                val (text, pTokRaw, cTokRaw) = executeWithBoundedRetry(
                    maxRetries = maxRetries,
                    startGeneration = startGen
                ) {
                    executeSingleHttpCall(
                        endpoint = endpoint,
                        messages = messages,
                        temperature = temperature,
                        maxTokens = maxTokens,
                        onStreamChunk = onStreamChunk
                    )
                }
                val duration = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                val pTokens = pTokRaw ?: (promptChars / 3.5).roundToInt().coerceAtLeast(1)
                val cTokens = cTokRaw ?: (text.length / 3.5).roundToInt().coerceAtLeast(1)
                val cost = ModelPricingCatalog.estimateCostUsd(
                    modelName = endpoint.model,
                    promptTokens = pTokens,
                    completionTokens = cTokens,
                    customInputRate = endpoint.inputPricePer1M,
                    customOutputRate = endpoint.outputPricePer1M
                )
                providerManager.recordSuccess(endpoint, duration, 200)
                networkManager?.updateRuntimeIndicators(
                    dnsWorking = true,
                    polzaReachable = if (isPolza) true else null,
                    activeProviderName = endpoint.providerName,
                    clearError = true,
                    checkedAt = System.currentTimeMillis()
                )
                db.llmUsageDao().insert(
                    LlmUsageLogEntity(
                        userId = userId,
                        providerId = endpoint.providerId,
                        providerName = endpoint.providerName,
                        modelName = endpoint.model,
                        taskType = taskType.id,
                        promptTokens = pTokens,
                        completionTokens = cTokens,
                        totalTokens = pTokens + cTokens,
                        estimatedCostUsd = cost,
                        durationMs = duration,
                        isSuccess = true,
                        usedFallback = index > 0
                    )
                )
                return@withContext LlmCallResponse(
                    text = text,
                    providerName = endpoint.providerName,
                    modelName = endpoint.model,
                    usedFallback = index > 0,
                    promptTokens = pTokens,
                    completionTokens = cTokens,
                    estimatedCostUsd = cost,
                    durationMs = duration
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: PartialStreamException) {
                val failDuration = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                val safeMsg = ErrorSanitizer.sanitize(e.localizedMessage ?: e.message, endpoint.apiKey)
                val pTokens = e.promptTokens ?: (promptChars / 3.5).roundToInt().coerceAtLeast(1)
                val cTokens = e.completionTokens ?: (e.partialText.length / 3.5).roundToInt().coerceAtLeast(1)
                networkManager?.updateRuntimeIndicators(
                    dnsWorking = if (e.errorKind == NetworkErrorKind.DNS_FAILURE) false else null,
                    polzaReachable = if (isPolza) false else null,
                    lastError = safeMsg,
                    lastErrorKind = e.errorKind,
                    checkedAt = System.currentTimeMillis()
                )
                runCatching {
                    db.llmUsageDao().insert(
                        LlmUsageLogEntity(
                            userId = userId,
                            providerId = endpoint.providerId,
                            providerName = endpoint.providerName,
                            modelName = endpoint.model,
                            taskType = taskType.id,
                            promptTokens = pTokens,
                            completionTokens = cTokens,
                            totalTokens = pTokens + cTokens,
                            estimatedCostUsd = ModelPricingCatalog.estimateCostUsd(
                                modelName = endpoint.model,
                                promptTokens = pTokens,
                                completionTokens = cTokens,
                                customInputRate = endpoint.inputPricePer1M,
                                customOutputRate = endpoint.outputPricePer1M
                            ),
                            durationMs = failDuration,
                            isSuccess = false,
                            usedFallback = index > 0
                        )
                    )
                }
                // Preserve received fragment — NEVER retry POST or fail over to another provider!
                throw e
            } catch (e: Exception) {
                val failDuration = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                val isVpn = networkManager?.status?.value?.isVpnActive == true
                val kind = NetworkManager.classifyError(e, isVpnActive = isVpn)
                val safeMsg = ErrorSanitizer.sanitize(e.localizedMessage ?: e.message, endpoint.apiKey)
                providerManager.recordFailure(endpoint, e, mode, failDuration, isVpn)
                networkManager?.updateRuntimeIndicators(
                    dnsWorking = if (kind == NetworkErrorKind.DNS_FAILURE) false else null,
                    polzaReachable = if (isPolza && kind != NetworkErrorKind.HTTP_AUTH) false else if (isPolza) true else null,
                    lastError = safeMsg,
                    lastErrorKind = kind,
                    checkedAt = System.currentTimeMillis()
                )
                runCatching {
                    db.llmUsageDao().insert(
                        LlmUsageLogEntity(
                            userId = userId,
                            providerId = endpoint.providerId,
                            providerName = endpoint.providerName,
                            modelName = endpoint.model,
                            taskType = taskType.id,
                            promptTokens = (promptChars / 3.5).roundToInt().coerceAtLeast(1),
                            completionTokens = 0,
                            totalTokens = (promptChars / 3.5).roundToInt().coerceAtLeast(1),
                            estimatedCostUsd = 0.0,
                            durationMs = failDuration,
                            isSuccess = false,
                            usedFallback = index > 0
                        )
                    )
                }
                lastError = e
                // CRITICAL: NEVER silently switch providers on 401/403 auth error or network switch
                if (!providerManager.shouldSwitchProviderOnError(e)) {
                    throw e
                }
            }
        }
        throw lastError ?: IllegalStateException("Все облачные ИИ-провайдеры недоступны")
    }

    /**
     * Bounded retry strictly ONLY for pre-response failures where the server has NOT
     * begun generating (DNS, TCP connect, TLS handshake, HTTP 429/502/503/504).
     * Never blindly replays POST after read timeout or partial SSE chunks!
     */
    private suspend fun <T> executeWithBoundedRetry(
        maxRetries: Int,
        startGeneration: Long,
        block: suspend (Int) -> T
    ): T {
        var lastErr: Exception? = null
        val total = maxRetries.coerceIn(0, 2) + 1
        for (i in 0 until total) {
            if (networkManager != null && networkManager.currentGeneration() != startGeneration) {
                throw NetworkChangedException()
            }
            try {
                return block(i)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthFailedException) {
                throw e
            } catch (e: PartialStreamException) {
                throw e
            } catch (e: NetworkChangedException) {
                throw e
            } catch (e: Exception) {
                lastErr = e
                val safeToRetry = PolzaTransport.isSafeToRetryPostBeforeResponse(e)
                if (i == total - 1 || !safeToRetry) throw e
                val retryAfter = (e as? HttpStatusException)?.retryAfterMs
                delay(retryAfter ?: NetworkManager.computeBackoffMs(i))
            }
        }
        throw lastErr ?: IllegalStateException("Ошибка запроса")
    }

    private suspend fun executeSingleHttpCall(
        endpoint: ResolvedEndpoint,
        messages: JSONArray,
        temperature: Float,
        maxTokens: Int,
        onStreamChunk: (suspend (String) -> Unit)?
    ): Triple<String, Int?, Int?> {
        val useStream = endpoint.streaming && onStreamChunk != null
        val payload = JSONObject()
            .put("model", endpoint.model)
            .put("messages", messages)
            .put("temperature", temperature.toDouble().coerceIn(0.0, 2.0))
            .put("top_p", endpoint.topP.toDouble().coerceIn(0.05, 1.0))
            .put("max_tokens", maxTokens.coerceAtLeast(16))
        if (useStream) {
            payload.put("stream", true)
        }

        val sanitizedChunkCallback: (suspend (String) -> Unit)? = if (onStreamChunk != null) {
            { rawText -> onStreamChunk(sanitizeLlmOutputText(rawText)) }
        } else null

        return try {
            val result = transport.executeChatPost(
                url = endpoint.apiUrl,
                apiKey = endpoint.apiKey,
                providerName = endpoint.providerName,
                model = endpoint.model,
                payloadJson = payload.toString(),
                useStream = useStream,
                timeoutSec = endpoint.timeoutSec,
                onStreamChunk = sanitizedChunkCallback,
                parseNonStreaming = { rawBody -> parseNonStreamingResponse(rawBody, endpoint.apiKey) },
                extractStreamError = { dataStr ->
                    runCatching { extractApiErrorMessage(JSONObject(dataStr)) }.getOrNull()
                        ?.let { ErrorSanitizer.sanitize(it, endpoint.apiKey) }
                },
                formatHttpError = { code, rawBody ->
                    formatHttpError(
                        providerName = endpoint.providerName,
                        code = code,
                        url = endpoint.apiUrl,
                        model = endpoint.model,
                        rawBody = rawBody,
                        apiKeyToMask = endpoint.apiKey
                    )
                }
            )
            Triple(sanitizeLlmOutputText(result.text), result.promptTokens, result.completionTokens)
        } catch (e: PartialStreamException) {
            throw PartialStreamException(
                partialText = sanitizeLlmOutputText(e.partialText),
                promptTokens = e.promptTokens,
                completionTokens = e.completionTokens,
                errorKind = e.errorKind,
                message = ErrorSanitizer.sanitize(e.message, endpoint.apiKey),
                cause = e.cause
            )
        }
    }

    private fun formatHttpError(
        providerName: String,
        code: Int,
        url: String,
        model: String,
        rawBody: String,
        apiKeyToMask: String = ""
    ): String {
        val parsedJsonMsg = runCatching { extractApiErrorMessage(JSONObject(rawBody)) }.getOrNull()
        val rawDetail = (parsedJsonMsg ?: rawBody
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim())
            .take(180)
        val detail = ErrorSanitizer.sanitize(rawDetail, apiKeyToMask)
        val suffix = if (detail.isNotBlank()) " — $detail" else ""
        return when (code) {
            401, 403 -> "$providerName ($code): ошибка авторизации — проверьте API-ключ или права доступа$suffix"
            404 -> "$providerName (404): не найден URL ($url) или модель «$model»$suffix"
            408 -> "$providerName (408): сервер не успел ответить (тайм-аут запроса)$suffix"
            429 -> "$providerName (429): превышен лимит запросов или квота$suffix"
            500 -> "$providerName (500): внутренняя ошибка сервера$suffix"
            502 -> "$providerName (502): сбой шлюза провайдера (Bad Gateway)$suffix"
            503 -> "$providerName (503): сервис временно перегружен или недоступен$suffix"
            504 -> "$providerName (504): тайм-аут шлюза провайдера (Gateway Timeout)$suffix"
            else -> "$providerName ($code): ${detail.ifBlank { "ошибка сервера" }}"
        }
    }

    private fun extractApiErrorMessage(json: JSONObject): String? {
        val errObj = json.optJSONObject("error")
        if (errObj != null) {
            return errObj.optNonNullString("message").ifBlank { errObj.toString().take(200) }
        }
        val errStr = json.optNonNullString("error")
        if (errStr.isNotBlank()) return errStr.take(200)
        val msgStr = json.optNonNullString("message")
        if (msgStr.isNotBlank()) return msgStr.take(200)
        val detailStr = json.optNonNullString("detail")
        if (detailStr.isNotBlank()) return detailStr.take(200)
        return null
    }

    private fun parseNonStreamingResponse(bodyStr: String, apiKeyToMask: String = ""): Triple<String, Int?, Int?> {
        val json = JSONObject(bodyStr)
        extractApiErrorMessage(json)?.let { errMsg ->
            throw IllegalStateException("Ошибка провайдера: ${ErrorSanitizer.sanitize(errMsg, apiKeyToMask)}")
        }
        val usage = json.optJSONObject("usage")
        val promptTokens = usage?.takeIf { it.has("prompt_tokens") }?.optInt("prompt_tokens")
        val completionTokens = usage?.takeIf { it.has("completion_tokens") }?.optInt("completion_tokens")
        val choices = json.optJSONArray("choices")
        if (choices != null && choices.length() > 0) {
            val c0 = choices.getJSONObject(0)
            val content = sanitizeLlmOutputText(
                c0.optJSONObject("message")?.optNonNullString("content").orEmpty()
                    .ifEmpty { c0.optNonNullString("text") }
            )
            if (content.isNotBlank()) {
                return Triple(content, promptTokens, completionTokens)
            }
        }
        throw IllegalStateException("Пустой ответ от AI")
    }
}
