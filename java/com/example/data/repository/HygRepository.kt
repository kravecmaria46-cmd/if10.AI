package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.data.ai.AiRepository
import com.example.data.ai.AiTextResult
import com.example.data.ai.AnalyzedArtContext
import com.example.data.ai.ArtContextAnalyzer
import com.example.data.ai.ArtEngine
import com.example.data.ai.AutonomousGoalEngine
import com.example.data.ai.CharacterConsistencyValidator
import com.example.data.ai.CharacterCoreBuilder
import com.example.data.ai.CharacterDraft
import com.example.data.ai.ConsistencyAction
import com.example.data.ai.DevelopmentEventInput
import com.example.data.ai.EventSourceType
import com.example.data.ai.ConsistencySnapshotKinds
import com.example.data.ai.ConsistencyStateGuard
import com.example.data.ai.ConsistencyValidationReport
import com.example.data.ai.RoomConsistencySnapshotStore
import com.example.data.ai.StateTransitionValidationRequest
import com.example.data.ai.TurnStateSnapshot
import com.example.data.ai.GoalMemoryBridge
import com.example.data.ai.GoalPromptFormatter
import com.example.data.ai.GoalStatus
import com.example.data.ai.GoalTurnSignal
import com.example.data.ai.GroupGoalCoordinator
import com.example.data.ai.ConsolidationDecision
import com.example.data.ai.ContextAnalyzer
import com.example.data.ai.ContextCache
import com.example.data.ai.ContextCacheDomain
import com.example.data.ai.ContextInspectionReport
import com.example.data.ai.ContextTag
import com.example.data.ai.ExtractedMemoryCandidate
import com.example.data.ai.If10AssistantGuide
import com.example.data.ai.LlmExecutor
import com.example.data.ai.LlmRouter
import com.example.data.ai.MemoryConsolidator
import com.example.data.ai.ModelBudgetProfile
import com.example.data.ai.MemoryDecayManager
import com.example.data.ai.MemoryExtractor
import com.example.data.ai.MemoryPerspective
import com.example.data.ai.MemoryReliability
import com.example.data.ai.MemoryRetriever
import com.example.data.ai.MemoryScorer
import com.example.data.ai.MemoryType2
import com.example.data.ai.MemoryUpdater
import com.example.data.ai.NarrativeSettings
import com.example.data.ai.ProviderTestResult
import com.example.data.ai.RelationshipCodec
import com.example.data.ai.RelationshipEngine
import com.example.data.ai.RelationshipEventCandidate
import com.example.data.ai.RelationshipEventType
import com.example.data.ai.RelationshipExtractor
import com.example.data.ai.RelationshipPromptFormatter
import com.example.data.ai.RelationshipUpdater
import com.example.data.ai.RelationshipWitnessResolver
import com.example.data.ai.RepetitionGuard
import com.example.data.ai.ResponseVersioningLogic
import com.example.data.ai.ScenePresenceCodec
import com.example.data.ai.ScenePresenceState
import com.example.data.ai.ScenePresenceTracker
import com.example.data.ai.TextSimilarity
import com.example.data.ai.VoiceEngine
import com.example.data.ai.WorldDraft
import com.example.data.ai.WorldPromptContext
import com.example.data.ai.optNonNullString
import com.example.data.ai.sanitizeLlmOutputText
import com.example.data.local.*
import com.example.data.network.AuthFailedException
import com.example.data.network.ErrorSanitizer
import com.example.data.network.NetworkDiagnosticReport
import com.example.data.network.NetworkErrorKind
import com.example.data.network.NetworkManager
import com.example.data.network.NetworkMode
import com.example.data.network.NetworkStatusSnapshot
import com.example.data.network.PartialStreamException
import com.example.data.network.PendingRequestEntry
import com.example.data.network.ProviderDiagnosticEntry
import com.example.data.network.ProviderHealthInfo
import com.example.data.network.ProviderManager
import com.example.data.network.ProviderProbeState
import com.example.data.backup.BackupRestoreMode
import com.example.data.backup.BackupSettingsSnapshot
import com.example.data.backup.UserBackupSummary
import com.example.data.backup.UserDataBackupManager
import com.example.data.security.Base64MigrationResult
import com.example.data.security.LegacyApiKeyMigrator
import com.example.data.security.LegacyMigrationResult
import com.example.data.security.SecureKeyStorageException
import com.example.data.security.SecureKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

sealed interface AuthResult {
    data class Success(val user: UserEntity) : AuthResult
    data class Error(val message: String) : AuthResult
}

data class ArchivedMessage(
    val isBot: Boolean,
    val content: String
)

data class ChatTurnOutcome(
    val aiResult: AiTextResult,
    val recalledMemories: List<MemoryEntity>,
    val contextInspection: ContextInspectionReport? = aiResult.contextInspection,
    val consistencyReport: ConsistencyValidationReport? = aiResult.consistencyReport
)

data class VersionSwitchResult(
    val activeContent: String,
    val versionNumber: Int,
    val totalVersions: Int,
    val hasSubsequentMessages: Boolean
)

sealed interface CaiRepositoryImportOutcome {
    data class Imported(val characterId: Long, val name: String, val enrichedByAi: Boolean = false) : CaiRepositoryImportOutcome
    data class NeedsBrowser(val url: String, val reason: String) : CaiRepositoryImportOutcome
    data class Error(val message: String) : CaiRepositoryImportOutcome
}

class HygRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val aiRepository: AiRepository
) {
    private val prefs = context.getSharedPreferences("hyg_session_prefs", Context.MODE_PRIVATE)
    private val scenePresencePrefs = context.getSharedPreferences("hyg_scene_presence_prefs", Context.MODE_PRIVATE)
    private val scenePresenceCache = ConcurrentHashMap<Pair<Long, Long>, ScenePresenceState>()
    private val scenePresenceLock = Any()
    private val secureKeyStore = SecureKeyStore(context)
    val networkManager = NetworkManager(context)
    val providerManager = ProviderManager()
    private val llmRouter = LlmRouter(db, secureKeyStore, networkManager, providerManager)
    private val localModelManager = LocalModelManager(context, db)
    private val artEngine = ArtEngine(context, db, secureKeyStore, localModelManager)
    val voiceEngine = VoiceEngine(context, db, secureKeyStore)

    val networkStatus: StateFlow<NetworkStatusSnapshot> = networkManager.status
    val networkMode: StateFlow<NetworkMode> = networkManager.activeMode
    val providerHealthMap: StateFlow<Map<String, ProviderHealthInfo>> = providerManager.healthMap
    val pendingRequests: StateFlow<List<PendingRequestEntry>> = networkManager.pendingRequests

    private val _lastDiagnosticReport = MutableStateFlow<NetworkDiagnosticReport?>(null)
    val lastDiagnosticReport: StateFlow<NetworkDiagnosticReport?> = _lastDiagnosticReport.asStateFlow()

    private val _lastContextInspection = MutableStateFlow<ContextInspectionReport?>(null)
    val lastContextInspection: StateFlow<ContextInspectionReport?> = _lastContextInspection.asStateFlow()

    private val _keyVersion = MutableStateFlow(0L)
    val keyVersion: StateFlow<Long> = _keyVersion.asStateFlow()

    val characterDevelopmentRepository = CharacterDevelopmentRepository(db)

    init {
        ConsistencyStateGuard.attachStore(RoomConsistencySnapshotStore(db.consistencySnapshotDao()))
        networkManager.addNetworkChangeListener { _, snapshot ->
            // Clear cooldowns when connectivity or VPN route changes so recovery happens quickly
            if (snapshot.isConnected) {
                providerManager.resetCooldowns()
            }
        }
    }

    fun cleanup() {
        networkManager.unregister()
    }

    fun setNetworkMode(mode: NetworkMode) {
        networkManager.setNetworkMode(mode)
        providerManager.resetCooldowns()
    }

    fun dismissPendingRequest(requestId: String) {
        networkManager.removePendingRequest(requestId)
    }

    fun clearPendingRequests() {
        networkManager.clearPendingRequests()
    }

    private val _lastKeyMigrationWarning = MutableStateFlow<String?>(null)

    fun consumeLastKeyMigrationWarning(): String? {
        val msg = _lastKeyMigrationWarning.value
        _lastKeyMigrationWarning.value = null
        return msg
    }

    private fun notifyKeyChanged() {
        _keyVersion.value = _keyVersion.value + 1L
    }

    suspend fun hasConfiguredAi(userId: Long): Boolean {
        return llmRouter.hasConfiguredEndpoint(userId, LlmTaskType.CHAT) ||
            localModelManager.getActiveTextModel() != null
    }

    suspend fun refreshLocalAiIndicator() {
        val activeLocal = localModelManager.getActiveTextModel()
        networkManager.updateRuntimeIndicators(localAiAvailable = activeLocal != null)
    }

    suspend fun runNetworkDiagnostics(userId: Long): NetworkDiagnosticReport = withContext(Dispatchers.IO) {
        val snap = networkManager.refreshSnapshot()
        val mode = networkManager.activeMode.value
        val activeLocal = localModelManager.getActiveTextModel()
        val localOk = activeLocal != null
        val (primary, explicitFallback, additional) = llmRouter.resolveAllEndpoints(userId, LlmTaskType.CHAT)
        val allConfigured = buildList {
            primary?.let { add(it) }
            explicitFallback?.let { add(it) }
            addAll(additional)
        }.distinctBy { providerManager.keyFor(it) }

        val dnsTargetUrl = primary?.apiUrl
            ?: allConfigured.firstOrNull { it.apiUrl.contains("polza.ai", ignoreCase = true) }?.apiUrl
            ?: LlmRouter.DEFAULT_POLZA_URL

        val dnsProbe = if (snap.isConnected) {
            networkManager.probeDnsAndTls(dnsTargetUrl, timeoutMs = 6000)
        } else {
            null
        }

        val probeTimeout = if (mode == NetworkMode.WHITELIST) 6 else 8
        var polzaEntry: ProviderDiagnosticEntry? = null
        val backupEntries = mutableListOf<ProviderDiagnosticEntry>()
        var polzaReachableFlag: Boolean? = null

        if (snap.isConnected) {
            for (ep in allConfigured) {
                val res = llmRouter.probeEndpointReachability(ep, timeoutSec = probeTimeout)
                val info = providerManager.getHealth(ep.providerId, ep.apiUrl)
                val state = info?.state ?: if (res.success) ProviderProbeState.AVAILABLE else ProviderProbeState.UNAVAILABLE
                val detail = when (state) {
                    ProviderProbeState.AVAILABLE -> "${res.preview.ifBlank { "OK" }} (${res.latencyMs} мс)"
                    ProviderProbeState.AUTH_ERROR -> ErrorSanitizer.sanitize(res.error ?: "Ошибка авторизации API-ключа", ep.apiKey)
                    else -> ErrorSanitizer.sanitize(res.error ?: "Недоступен", ep.apiKey)
                }
                val entry = ProviderDiagnosticEntry(
                    providerName = ep.providerName,
                    isPrimary = ep.providerId == primary?.providerId && ep.apiUrl == primary?.apiUrl,
                    state = state,
                    latencyMs = res.latencyMs,
                    httpCode = info?.lastHttpCode,
                    detail = detail
                )
                if (ep.apiUrl.contains("polza.ai", ignoreCase = true)) {
                    polzaEntry = entry
                    polzaReachableFlag = state == ProviderProbeState.AVAILABLE || state == ProviderProbeState.AUTH_ERROR
                } else {
                    backupEntries.add(entry)
                }
            }
            if (polzaEntry == null && dnsProbe != null) {
                polzaReachableFlag = if (dnsProbe.dnsOk && dnsProbe.tlsOk) null else false
            }
        } else {
            polzaReachableFlag = false
        }

        val lastErr = when {
            !snap.isConnected -> "Интернет-соединение отсутствует — доступна локальная работа"
            dnsProbe != null && !dnsProbe.dnsOk -> dnsProbe.errorMessage
            dnsProbe != null && !dnsProbe.tlsOk -> dnsProbe.errorMessage
            polzaEntry != null && polzaEntry.state == ProviderProbeState.AUTH_ERROR -> polzaEntry.detail
            polzaEntry != null && polzaEntry.state == ProviderProbeState.UNAVAILABLE -> polzaEntry.detail
            else -> backupEntries.firstOrNull { it.state != ProviderProbeState.AVAILABLE }?.detail
        }

        val report = NetworkDiagnosticReport(
            timestamp = System.currentTimeMillis(),
            mode = mode,
            isConnected = snap.isConnected,
            hasValidatedInternet = snap.hasValidatedInternet,
            transportType = snap.transportType,
            isVpnActive = snap.isVpnActive,
            dnsResult = dnsProbe,
            polzaResult = polzaEntry,
            backupResults = backupEntries,
            localAiAvailable = localOk,
            localModelName = activeLocal?.name,
            lastError = ErrorSanitizer.sanitize(lastErr)
        )
        _lastDiagnosticReport.value = report
        networkManager.updateRuntimeIndicators(
            dnsWorking = dnsProbe?.let { it.dnsOk && it.tlsOk } ?: false,
            polzaReachable = polzaReachableFlag,
            localAiAvailable = localOk,
            activeProviderName = primary?.providerName ?: "",
            lastError = report.lastError,
            clearError = report.lastError.isNullOrBlank(),
            checkedAt = report.timestamp
        )
        report
    }

    suspend fun checkSingleProvider(userId: Long, provider: LlmProviderEntity): ProviderTestResult {
        val normalizedUrl = LlmRouter.validateAndNormalizeChatUrl(provider.apiUrl)
            ?: return ProviderTestResult(false, 0L, "", "Некорректный URL провайдера")
        val key = SecureKeyStore.sanitizeApiKey(secureKeyStore.getProviderApiKey(userId, provider.id))
        val ep = com.example.data.ai.ResolvedEndpoint(
            providerId = provider.id,
            providerName = provider.name,
            apiUrl = normalizedUrl,
            apiKey = key,
            model = provider.defaultModel.ifBlank { LlmRouter.DEFAULT_MODEL },
            topP = provider.topP,
            timeoutSec = provider.timeoutSec,
            streaming = provider.streamingEnabled,
            inputPricePer1M = provider.inputPricePer1M,
            outputPricePer1M = provider.outputPricePer1M
        )
        val res = llmRouter.probeEndpointReachability(ep, timeoutSec = 8)
        val statusLabel = if (res.success) "OK (${res.latencyMs} мс)" else "Ошибка: ${ErrorSanitizer.sanitize(res.error, key).take(64)}"
        db.llmProviderDao().getById(provider.id, userId)?.let { p ->
            db.llmProviderDao().update(
                p.copy(
                    lastTestStatus = statusLabel,
                    lastTestedAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        return res
    }

    private fun executorFor(userId: Long): LlmExecutor = { taskType, messages, temperature, maxTokens, onStreamChunk ->
        val activeLocal = localModelManager.getActiveTextModel()
        networkManager.updateRuntimeIndicators(localAiAvailable = activeLocal != null)
        val preferLocal = isPreferLocalLlm()
        val snap = networkManager.refreshSnapshot()
        val mode = networkManager.activeMode.value

        suspend fun runLocal() = localModelManager.executeLocalTextCompletion(
            model = activeLocal!!,
            messages = messages,
            temperature = temperature,
            maxTokens = maxTokens,
            onStreamChunk = onStreamChunk
        )

        // When completely offline, never stall on cloud timeouts
        if (!snap.isConnected) {
            if (activeLocal != null) {
                runLocal()
            } else {
                throw java.io.IOException("Нет интернет-соединения. Сообщение сохранено локально; установите локальную модель для офлайн-ответов.")
            }
        } else if (preferLocal && activeLocal != null) {
            runCatching { runLocal() }.getOrElse { localErr ->
                val cloudFallback = llmRouter.executeCompletion(
                    userId = userId,
                    taskType = taskType,
                    messages = messages,
                    temperature = temperature,
                    maxTokens = maxTokens,
                    onStreamChunk = onStreamChunk
                )
                cloudFallback ?: throw localErr
            }
        } else {
            try {
                val cloud = llmRouter.executeCompletion(
                    userId = userId,
                    taskType = taskType,
                    messages = messages,
                    temperature = temperature,
                    maxTokens = maxTokens,
                    onStreamChunk = onStreamChunk
                )
                if (cloud != null) {
                    cloud
                } else if (activeLocal != null) {
                    runLocal()
                } else {
                    val missingKeyProvider = db.llmProviderDao().getAll(userId).firstOrNull { provider ->
                        !LlmRouter.isLocalKeylessUrl(provider.apiUrl) && !secureKeyStore.hasProviderApiKey(userId, provider.id)
                    }
                    if (missingKeyProvider != null) {
                        throw IllegalStateException(
                            "Для провайдера «${missingKeyProvider.name}» не указан API-ключ. Откройте «ИИ-Роутер» и введите ключ."
                        )
                    }
                    null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthFailedException) {
                // CRITICAL: Do NOT hide HTTP 401/403 behind silent fallback
                throw e
            } catch (e: PartialStreamException) {
                // Preserve received partial cloud fragment — NEVER overwrite with local fallback
                throw e
            } catch (cloudErr: Exception) {
                if (activeLocal != null && (mode == NetworkMode.WHITELIST || mode == NetworkMode.AUTO || mode == NetworkMode.VPN)) {
                    networkManager.updateRuntimeIndicators(
                        lastError = ErrorSanitizer.sanitize("Облако недоступно — переход на локальную модель: ${cloudErr.localizedMessage}"),
                        lastErrorKind = NetworkManager.classifyError(cloudErr, snap.isVpnActive)
                    )
                    runLocal()
                } else {
                    throw cloudErr
                }
            }
        }
    }

    fun getSavedUserId(): Long? {
        val id = prefs.getLong("active_user_id", -1L)
        return if (id > 0L) id else null
    }

    private fun saveUserId(userId: Long?) {
        prefs.edit().apply {
            if (userId != null) putLong("active_user_id", userId) else remove("active_user_id")
        }.apply()
    }

    fun getChatPersonaId(userId: Long, characterId: Long): Long? {
        val id = prefs.getLong("chat_persona_${userId}_$characterId", -1L)
        return if (id > 0L) id else null
    }

    fun setChatPersonaId(userId: Long, characterId: Long, personaId: Long?) {
        prefs.edit().apply {
            if (personaId != null) putLong("chat_persona_${userId}_$characterId", personaId)
            else remove("chat_persona_${userId}_$characterId")
        }.apply()
    }

    fun isNsfwEnabled(userId: Long): Boolean = prefs.getBoolean("nsfw_enabled_$userId", false)

    fun setNsfwEnabled(userId: Long, enabled: Boolean) {
        prefs.edit().putBoolean("nsfw_enabled_$userId", enabled).apply()
    }

    fun isAutoMemoryEnabled(userId: Long): Boolean = prefs.getBoolean("auto_memory_$userId", true)

    fun setAutoMemoryEnabled(userId: Long, enabled: Boolean) {
        prefs.edit().putBoolean("auto_memory_$userId", enabled).apply()
    }

    fun getMemoryContextLimit(userId: Long): Int = prefs.getInt("memory_limit_$userId", 8).coerceIn(4, 16)

    fun setMemoryContextLimit(userId: Long, limit: Int) {
        prefs.edit().putInt("memory_limit_$userId", limit.coerceIn(4, 16)).apply()
    }

    fun isEmotionEngineEnabled(userId: Long): Boolean = prefs.getBoolean("emotion_enabled_$userId", true)

    fun setEmotionEngineEnabled(userId: Long, enabled: Boolean) {
        prefs.edit().putBoolean("emotion_enabled_$userId", enabled).apply()
    }

    fun isPreferLocalLlm(): Boolean = prefs.getBoolean("prefer_local_llm", false)

    fun setPreferLocalLlm(enabled: Boolean) {
        prefs.edit().putBoolean("prefer_local_llm", enabled).apply()
    }

    fun getAppLanguage(): String =
        prefs.getString("app_language", "ru")?.takeIf { it == "en" || it == "ru" } ?: "ru"

    fun setAppLanguage(lang: String) {
        val clean = if (lang == "en") "en" else "ru"
        prefs.edit().putString("app_language", clean).apply()
    }

    fun hasSeenOnboarding(userId: Long): Boolean = prefs.getBoolean("onboarding_seen_$userId", false)

    fun setOnboardingSeen(userId: Long, seen: Boolean) {
        prefs.edit().putBoolean("onboarding_seen_$userId", seen).apply()
    }

    // ============================================
    // NARRATIVE ENGINE SETTINGS (global + per-chat override)
    // Priority: 1. per-chat override  2. global user setting  3. defaults
    // ============================================
    fun getGlobalNarrativeSettings(userId: Long): NarrativeSettings =
        NarrativeSettings.decode(prefs.getString("narrative_global_$userId", null))

    fun setGlobalNarrativeSettings(userId: Long, settings: NarrativeSettings) {
        prefs.edit().putString("narrative_global_$userId", settings.normalized().encode()).apply()
    }

    fun resetGlobalNarrativeSettings(userId: Long): NarrativeSettings {
        val defaults = NarrativeSettings.DEFAULT
        setGlobalNarrativeSettings(userId, defaults)
        return defaults
    }

    fun getChatNarrativeOverride(userId: Long, characterId: Long): NarrativeSettings? {
        val raw = prefs.getString("narrative_chat_${userId}_$characterId", null)
        return if (raw.isNullOrBlank()) null else NarrativeSettings.decode(raw)
    }

    fun setChatNarrativeOverride(userId: Long, characterId: Long, settings: NarrativeSettings?) {
        prefs.edit().apply {
            val key = "narrative_chat_${userId}_$characterId"
            if (settings != null) putString(key, settings.normalized().encode()) else remove(key)
        }.apply()
    }

    fun resolveNarrativeSettings(userId: Long, characterId: Long?): NarrativeSettings {
        if (characterId != null) {
            getChatNarrativeOverride(userId, characterId)?.let { return it }
        }
        return getGlobalNarrativeSettings(userId)
    }

    private suspend fun shouldUseCompactNarrativeForLocal(): Boolean {
        val activeLocal = localModelManager.getActiveTextModel() ?: return false
        val snap = networkManager.status.value
        return !snap.isConnected || isPreferLocalLlm() && activeLocal.id.isNotBlank()
    }

    private suspend fun resolveActiveBudgetProfile(
        userId: Long,
        taskType: LlmTaskType,
        replyMaxTokens: Int
    ): ModelBudgetProfile {
        val activeLocal = localModelManager.getActiveTextModel()
        val snap = networkManager.status.value
        val useLocal = activeLocal != null && (!snap.isConnected || isPreferLocalLlm() || !llmRouter.hasConfiguredEndpoint(userId, taskType))
        if (useLocal && activeLocal != null) {
            val info = localModelManager.inspectDevice()
            val ctxLen = if (info.totalRamGb >= 5.5f) 4096 else 2048
            return ModelBudgetProfile.resolve(
                isLocal = true,
                localContextTokens = ctxLen,
                providerName = "Local llama.cpp",
                modelName = activeLocal.name,
                requestedReplyMaxTokens = replyMaxTokens
            )
        }
        val (primary, _) = llmRouter.resolveEndpoints(userId, taskType)
        return ModelBudgetProfile.resolve(
            isLocal = false,
            providerName = primary?.providerName ?: "Cloud AI",
            modelName = primary?.model.orEmpty(),
            requestedReplyMaxTokens = replyMaxTokens
        )
    }

    // ============================================
    // AUTH & USER PROFILE
    // ============================================
    suspend fun login(usernameRaw: String): AuthResult = withContext(Dispatchers.IO) {
        val username = usernameRaw.trim()
        if (username.isEmpty()) {
            return@withContext AuthResult.Error("Введите имя пользователя")
        }
        var user = db.userDao().getByUsername(username)
        if (user == null) {
            val salt = generateSalt()
            val dummyHash = hashPassword("", salt)
            val userId = db.userDao().insert(
                UserEntity(
                    username = username,
                    passwordHash = dummyHash,
                    passwordSalt = salt,
                    displayName = username
                )
            )
            val personaId = db.personaDao().insert(
                PersonaEntity(
                    userId = userId,
                    name = username,
                    isActive = true
                )
            )
            user = db.userDao().getById(userId)!!.copy(activePersonaId = personaId)
            db.userDao().update(user)
        }
        saveUserId(user.id)
        val migration = migrateLegacyPolzaKeyIfNeeded(user.id)
        when (migration) {
            is LegacyMigrationResult.Failed -> _lastKeyMigrationWarning.value = migration.safeMessage
            is LegacyMigrationResult.Conflict -> _lastKeyMigrationWarning.value = migration.safeMessage
            is LegacyMigrationResult.Migrated,
            is LegacyMigrationResult.AlreadyMigrated -> _lastKeyMigrationWarning.value = null
            LegacyMigrationResult.NoOp -> {}
        }
        ensureIf10AssistantExists(user.id, getAppLanguage())
        val freshUser = db.userDao().getById(user.id) ?: user
        AuthResult.Success(freshUser)
    }

    suspend fun getUserById(userId: Long): UserEntity? = db.userDao().getById(userId)

    fun observeUser(userId: Long): Flow<UserEntity?> = db.userDao().observeById(userId)

    fun logout() {
        val currentUserId = getSavedUserId()
        saveUserId(null)
        currentUserId?.let { ContextCache.invalidateForUser(it) }
    }

    suspend fun updateProfile(userId: Long, displayName: String, bio: String, avatar: String?) {
        val user = db.userDao().getById(userId) ?: return
        db.userDao().update(
            user.copy(
                displayName = displayName.ifBlank { user.username },
                bio = bio,
                avatar = avatar?.takeIf { it.isNotBlank() },
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun migrateLegacyPolzaKeyIfNeeded(userId: Long): LegacyMigrationResult = withContext(Dispatchers.IO) {
        val b64Migrations = secureKeyStore.migrateAllLegacyBase64KeysForUser(userId)
        val b64Failure = b64Migrations.filterIsInstance<Base64MigrationResult.Failed>().firstOrNull()
        if (b64Migrations.any { it is Base64MigrationResult.Migrated }) {
            notifyKeyChanged()
        }
        val user = db.userDao().getById(userId)
            ?: return@withContext b64Failure?.let { LegacyMigrationResult.Failed(it.safeMessage) }
                ?: LegacyMigrationResult.NoOp
        val legacyRaw = user.polzaApiKey
        if (SecureKeyStore.sanitizeApiKey(legacyRaw).isBlank()) {
            return@withContext b64Failure?.let { LegacyMigrationResult.Failed(it.safeMessage) }
                ?: LegacyMigrationResult.NoOp
        }
        val existingProviders = db.llmProviderDao().getAll(userId)
        val polzaProvider = existingProviders.firstOrNull { it.apiUrl.contains("polza.ai", ignoreCase = true) }
        val cleanModel = user.polzaModel.trim().ifBlank { "deepseek/deepseek-chat" }
        LegacyApiKeyMigrator.migratePolzaKeyIfNeeded(
            userId = userId,
            legacyPolzaKeyRaw = legacyRaw,
            existingPolzaProviderId = polzaProvider?.id,
            secureKeyStore = secureKeyStore,
            createPolzaProvider = {
                db.llmProviderDao().insert(
                    LlmProviderEntity(
                        userId = userId,
                        name = "Polza.ai",
                        apiUrl = LlmRouter.DEFAULT_POLZA_URL,
                        defaultModel = cleanModel,
                        isDefault = existingProviders.isEmpty()
                    )
                )
            },
            deleteProviderById = { pid -> db.llmProviderDao().deleteById(pid, userId) },
            markProviderUpdated = { pid ->
                db.llmProviderDao().getById(pid, userId)?.let { existing ->
                    db.llmProviderDao().update(existing.copy(updatedAt = System.currentTimeMillis()))
                }
            },
            clearLegacyRoomField = {
                db.userDao().getById(userId)?.let { latest ->
                    db.userDao().update(
                        latest.copy(
                            polzaApiKey = "",
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            },
            onMigrationSuccess = { notifyKeyChanged() }
        )
    }

    suspend fun updateApiKeys(userId: Long, polzaKey: String, polzaModel: String) {
        val user = db.userDao().getById(userId) ?: return
        val cleanKey = SecureKeyStore.sanitizeApiKey(polzaKey)
        val cleanModel = polzaModel.trim().ifBlank { "deepseek/deepseek-chat" }
        val existingProviders = db.llmProviderDao().getAll(userId)
        val polzaProvider = existingProviders.firstOrNull { it.apiUrl.contains("polza.ai", ignoreCase = true) }
        if (cleanKey.isNotBlank()) {
            if (polzaProvider == null) {
                val id = db.llmProviderDao().insert(
                    LlmProviderEntity(
                        userId = userId,
                        name = "Polza.ai",
                        apiUrl = LlmRouter.DEFAULT_POLZA_URL,
                        defaultModel = cleanModel,
                        isDefault = existingProviders.isEmpty()
                    )
                )
                try {
                    secureKeyStore.saveProviderApiKey(userId, id, cleanKey)
                    if (SecureKeyStore.sanitizeApiKey(secureKeyStore.getProviderApiKey(userId, id)) != cleanKey) {
                        throw SecureKeyStorageException(
                            "Проверка чтения зашифрованного API-ключа не совпала; запись отменена"
                        )
                    }
                } catch (e: Throwable) {
                    runCatching { secureKeyStore.deleteProviderApiKey(userId, id) }
                    runCatching { db.llmProviderDao().deleteById(id, userId) }
                    throw e
                }
                db.llmProviderDao().getById(id, userId)?.let { inserted ->
                    db.llmProviderDao().update(inserted.copy(updatedAt = System.currentTimeMillis()))
                }
            } else {
                secureKeyStore.saveProviderApiKey(userId, polzaProvider.id, cleanKey)
                if (SecureKeyStore.sanitizeApiKey(secureKeyStore.getProviderApiKey(userId, polzaProvider.id)) != cleanKey) {
                    throw SecureKeyStorageException(
                        "Проверка чтения зашифрованного API-ключа не совпала; существующий ключ сохранён"
                    )
                }
                db.llmProviderDao().update(
                    polzaProvider.copy(defaultModel = cleanModel, updatedAt = System.currentTimeMillis())
                )
            }
            db.userDao().update(
                user.copy(
                    polzaApiKey = "",
                    polzaModel = cleanModel,
                    updatedAt = System.currentTimeMillis()
                )
            )
            notifyKeyChanged()
        } else {
            if (polzaProvider != null) {
                secureKeyStore.deleteProviderApiKey(userId, polzaProvider.id)
                notifyKeyChanged()
            }
            db.userDao().update(
                user.copy(
                    polzaApiKey = "",
                    polzaModel = cleanModel,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun deleteAccount(userId: Long) = withContext(Dispatchers.IO) {
        val userArts = db.artGenerationDao().observeAll(userId).first()
        artEngine.deleteAllUserArts(userId, userArts)
        db.imageProviderConfigDao().deleteForUser(userId)
        db.voiceProviderConfigDao().deleteForUser(userId)
        db.responseVersionDao().deleteAllForUser(userId)
        db.repetitionHistoryDao().deleteAllForUser(userId)
        db.chatDao().deleteAllForUser(userId)
        db.chatDao().deleteAllArchivesForUser(userId)
        db.chatBranchDao().deleteAllForUser(userId)
        db.chatTriggerDao().deleteAllForUser(userId)
        db.roomChatDao().deleteAllForUser(userId)
        db.memoryDao().deleteAllForUser(userId)
        db.emotionDao().deleteAllForUser(userId)
        db.llmUsageDao().deleteAllForUser(userId)
        db.llmTaskRouteDao().deleteAllForUser(userId)
        db.llmProviderDao().deleteAllForUser(userId)
        db.loreLinkDao().deleteAllForUser(userId)
        db.loreDao().deleteAllForUser(userId)
        db.relationshipDao().deleteAllCharRelsForUser(userId)
        db.goalDao().deleteAllForUser(userId)
        db.characterDao().deleteAllForUser(userId)
        db.roomDao().deleteAllForUser(userId)
        db.worldDao().deleteAllForUser(userId)
        db.personaDao().deleteAllForUser(userId)
        db.chatThemeDao().deleteAllForUser(userId)
        db.homeCustomizationDao().deleteForUser(userId)
        db.userDao().deleteById(userId)
        secureKeyStore.deleteAllForUser(userId)
        val editor = prefs.edit()
            .remove("nsfw_enabled_$userId")
            .remove("auto_memory_$userId")
            .remove("memory_limit_$userId")
            .remove("emotion_enabled_$userId")
            .remove("onboarding_seen_$userId")
            .remove("narrative_global_$userId")
        val chatPersonaPrefix = "chat_persona_${userId}_"
        val chatNarrativePrefix = "narrative_chat_${userId}_"
        prefs.all.keys.filter { it.startsWith(chatPersonaPrefix) || it.startsWith(chatNarrativePrefix) }
            .forEach { editor.remove(it) }
        editor.apply()
        synchronized(scenePresenceLock) {
            scenePresenceCache.keys.filter { it.first == userId }.forEach { scenePresenceCache.remove(it) }
            val sceneEditor = scenePresencePrefs.edit()
            val scenePrefix = "scene_presence_${userId}_"
            scenePresencePrefs.all.keys.filter { it.startsWith(scenePrefix) }.forEach { sceneEditor.remove(it) }
            sceneEditor.apply()
        }
        saveUserId(null)
    }

    // ============================================
    // IMAGE STORAGE (LOCAL PERSISTENCE FOR PHOTO PICKER)
    // ============================================
    suspend fun copyImageToLocalStorage(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "uploads").apply { mkdirs() }
            val file = File(dir, "img_${UUID.randomUUID()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            } ?: return@withContext null
            file.absolutePath
        }.getOrNull()
    }

    // ============================================
    // CHARACTERS & RELATIONSHIPS
    // ============================================
    fun observeCharacters(userId: Long): Flow<List<CharacterEntity>> = db.characterDao().observeAll(userId)

    suspend fun getCharacter(id: Long, userId: Long): CharacterEntity? = db.characterDao().getById(id, userId)

    suspend fun saveCharacter(character: CharacterEntity): Long {
        return if (character.id == 0L) {
            db.characterDao().insert(character.copy(updatedAt = System.currentTimeMillis()))
        } else {
            db.characterDao().update(character.copy(updatedAt = System.currentTimeMillis()))
            ContextCache.invalidateForCharacter(character.userId, character.id, ContextCacheDomain.CHARACTER)
            character.id
        }
    }

    suspend fun ensureIf10AssistantExists(userId: Long, language: String = getAppLanguage()): Long {
        val existing = db.characterDao().getAllForUser(userId)
            .firstOrNull { If10AssistantGuide.isSystemIf10Guide(it) }
        if (existing != null) {
            ensureGreetingInserted(userId, existing.id)
            return existing.id
        }
        val created = If10AssistantGuide.buildDefaultCharacter(userId, language)
        val id = db.characterDao().insert(created)
        ensureGreetingInserted(userId, id)
        return id
    }

    suspend fun syncIf10GuideLanguage(userId: Long, language: String) {
        val guideId = ensureIf10AssistantExists(userId, language)
        val existing = db.characterDao().getById(guideId, userId) ?: return
        val localized = If10AssistantGuide.buildDefaultCharacter(userId, language)
        db.characterDao().update(
            existing.copy(
                name = localized.name,
                role = localized.role,
                description = localized.description,
                personality = localized.personality,
                greeting = localized.greeting,
                updatedAt = System.currentTimeMillis()
            )
        )
        val history = db.chatDao().getHistory(userId, guideId, 0L)
        if (history.size == 1 && history.first().userMessage.isBlank()) {
            val ruGreeting = If10AssistantGuide.buildDefaultCharacter(userId, "ru").greeting.orEmpty()
            val enGreeting = If10AssistantGuide.buildDefaultCharacter(userId, "en").greeting.orEmpty()
            val first = history.first()
            if (first.botResponse == ruGreeting || first.botResponse == enGreeting) {
                db.chatDao().update(first.copy(botResponse = localized.greeting.orEmpty()))
            }
        }
    }

    suspend fun downloadRemoteImageToLocalStorage(imageUrl: String): String? = withContext(Dispatchers.IO) {
        if (!imageUrl.startsWith("http://") && !imageUrl.startsWith("https://")) return@withContext null
        runCatching {
            val client = okhttp3.OkHttpClient.Builder()
                .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            val req = okhttp3.Request.Builder()
                .url(imageUrl)
                .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                if (!contentType.contains("image")) return@withContext null
                val bytes = resp.body?.bytes() ?: return@withContext null
                if (bytes.size < 256 || bytes.size > 10 * 1024 * 1024) return@withContext null
                val dir = File(context.filesDir, "uploads").apply { mkdirs() }
                val ext = when {
                    contentType.contains("png") -> "png"
                    contentType.contains("webp") -> "webp"
                    else -> "jpg"
                }
                val file = File(dir, "cai_${UUID.randomUUID()}.$ext")
                file.writeBytes(bytes)
                file.absolutePath
            }
        }.getOrNull()
    }

    suspend fun saveImportedCard(
        userId: Long,
        rawCard: ImportedCharacterCard,
        enrichIfSparse: Boolean = false
    ): Pair<Long, Boolean> {
        var card = rawCard
        var enriched = false

        val localAvatar = card.avatarUrl.takeIf { it.isNotBlank() }?.let { url ->
            downloadRemoteImageToLocalStorage(url)
        } ?: card.avatarUrl

        val isSparse = card.personality.isBlank() ||
            card.personality.contains("Character.AI", ignoreCase = true) ||
            card.faceHairEyes.isBlank() ||
            card.description.length < 45

        if (enrichIfSparse && isSparse && hasConfiguredAi(userId)) {
            val enrichPrompt = buildString {
                append("Имя персонажа: ${card.name}.")
                if (card.role.isNotBlank() && !card.role.contains("Импортирован", true)) {
                    append(" Роль/описание: ${card.role}.")
                }
                if (card.description.isNotBlank()) {
                    append(" Детали: ${card.description.take(400)}.")
                }
                if (card.greeting.isNotBlank()) {
                    append(" Приветствие: ${card.greeting.take(300)}.")
                }
                append(" Если это известный персонаж из аниме, игр, книг, фильмов или реальности — опиши канонический характер, внешность и визуальный профиль; если оригинальный — раскрой образ согласованно с описанием и приветствием.")
            }
            val draft = runCatching {
                generateCharacterDraft(userId = userId, prompt = enrichPrompt, fastMode = true)
            }.getOrNull()
            if (draft != null && !draft.isSample) {
                card = card.copy(
                    role = card.role.takeUnless {
                        it.isBlank() || it.contains("Импортирован", true) || it == "Персонаж Character.AI"
                    } ?: draft.role,
                    description = if (card.description.length >= 60 && !card.description.contains("импортирован", true)) {
                        card.description
                    } else {
                        draft.description.ifBlank { card.description }
                    },
                    personality = if (card.personality.length >= 50 && !card.personality.contains("Character.AI", true)) {
                        card.personality
                    } else {
                        draft.personality.ifBlank { card.personality }
                    },
                    backstory = if (card.backstory.length >= 40 && !card.backstory.startsWith("Источник:")) {
                        card.backstory
                    } else {
                        listOf(draft.backstory, card.backstory).filter { it.isNotBlank() }.joinToString("\n\n")
                    },
                    appearance = card.appearance.ifBlank { draft.appearance },
                    keyTraits = if (card.keyTraits.isNotBlank() && card.keyTraits != "импорт CAI") {
                        card.keyTraits
                    } else {
                        draft.keyTraits.ifBlank { card.keyTraits }
                    },
                    faceHairEyes = card.faceHairEyes.ifBlank { draft.faceHairEyes },
                    bodyBuild = card.bodyBuild.ifBlank { draft.bodyBuild },
                    distinguishingFeatures = card.distinguishingFeatures.ifBlank { draft.distinguishingFeatures },
                    baseOutfit = card.baseOutfit.ifBlank { draft.baseOutfit }
                )
                enriched = true
            }
        }

        val id = saveCharacter(
            CharacterEntity(
                userId = userId,
                name = card.name,
                role = card.role.ifBlank { null },
                description = card.description.ifBlank { null },
                personality = card.personality.ifBlank { null },
                backstory = card.backstory.ifBlank { null },
                appearance = card.appearance.ifBlank { null },
                greeting = card.greeting.ifBlank { null },
                keyTraits = card.keyTraits.ifBlank { null },
                avatar = localAvatar.ifBlank { null },
                faceHairEyes = card.faceHairEyes.ifBlank { null },
                bodyBuild = card.bodyBuild.ifBlank { null },
                distinguishingFeatures = card.distinguishingFeatures.ifBlank { null },
                baseOutfit = card.baseOutfit.ifBlank { null }
            )
        )
        ensureGreetingInserted(userId, id)
        return id to enriched
    }

    suspend fun importCaiFromLink(userId: Long, rawInput: String): CaiRepositoryImportOutcome {
        return when (val fetched = CaiImporter.fetchFromUrl(rawInput)) {
            is CaiLinkFetchOutcome.Success -> {
                val (id, enriched) = saveImportedCard(userId, fetched.card, enrichIfSparse = true)
                CaiRepositoryImportOutcome.Imported(id, fetched.card.name, enriched)
            }
            is CaiLinkFetchOutcome.NeedsBrowser -> {
                CaiRepositoryImportOutcome.NeedsBrowser(fetched.url, fetched.reason)
            }
            is CaiLinkFetchOutcome.Error -> {
                CaiRepositoryImportOutcome.Error(fetched.message)
            }
        }
    }

    suspend fun importCaiWebViewResult(
        userId: Long,
        pageUrl: String,
        jsonPayload: String
    ): CaiRepositoryImportOutcome {
        val card = CaiImporter.parseWebViewExtractionJson(jsonPayload, pageUrl)
            ?: return CaiRepositoryImportOutcome.Error(
                "Не удалось извлечь данные персонажа со страницы. Убедитесь, что открыт чат или профиль персонажа, и нажмите «Забрать персонажа»."
            )
        val (id, enriched) = saveImportedCard(userId, card, enrichIfSparse = true)
        return CaiRepositoryImportOutcome.Imported(id, card.name, enriched)
    }

    suspend fun deleteCharacter(id: Long, userId: Long) {
        val target = db.characterDao().getById(id, userId)
        if (If10AssistantGuide.isSystemIf10Guide(target)) return
        db.relationshipDao().deleteAllForCharacter(id, userId)
        db.goalDao().deleteForCharacter(id, userId)
        db.emotionDao().deleteForCharacter(id, userId)
        db.responseVersionDao().deleteForCharacter(userId, id)
        db.repetitionHistoryDao().deleteForCharacter(userId, id)
        db.chatDao().clearForCharacter(id, userId)
        db.chatDao().deleteAllArchivesForCharacter(id, userId)
        db.chatBranchDao().deleteForCharacter(id, userId)
        db.memoryDao().deleteForCharacter(id, userId)
        db.chatThemeDao().deleteTheme(userId, "character", id)
        ConsistencyStateGuard.deleteCharacterDurable(userId, id)
        db.characterDao().deleteById(id, userId)
        ContextCache.invalidateForCharacter(userId, id, ContextCacheDomain.ALL)
    }

    fun observeAllEmotions(userId: Long): Flow<List<CharacterEmotionEntity>> =
        db.emotionDao().observeAllForUser(userId)

    fun observeCharacterEmotion(userId: Long, characterId: Long): Flow<CharacterEmotionEntity?> =
        db.emotionDao().observeForCharacter(userId, characterId)

    suspend fun getOrCreateEmotion(userId: Long, characterId: Long): CharacterEmotionEntity {
        val existing = db.emotionDao().getForCharacter(userId, characterId)
        if (existing != null) return existing
        val created = CharacterEmotionEntity(userId = userId, characterId = characterId)
        val id = db.emotionDao().upsert(created)
        return created.copy(id = id)
    }

    suspend fun saveEmotion(emotion: CharacterEmotionEntity) {
        db.emotionDao().upsert(emotion.copy(updatedAt = System.currentTimeMillis()))
        ContextCache.invalidateForCharacter(emotion.userId, emotion.characterId, ContextCacheDomain.EMOTION)
    }

    suspend fun resetEmotion(userId: Long, characterId: Long) {
        val existing = db.emotionDao().getForCharacter(userId, characterId)
        db.emotionDao().upsert(
            CharacterEmotionEntity(
                id = existing?.id ?: 0L,
                userId = userId,
                characterId = characterId
            )
        )
        ContextCache.invalidateForCharacter(userId, characterId, ContextCacheDomain.EMOTION)
    }

    suspend fun updateCharacterGoal(userId: Long, characterId: Long, newGoals: String) {
        val ch = db.characterDao().getById(characterId, userId) ?: return
        db.characterDao().update(
            ch.copy(
                goals = newGoals.trim().ifBlank { null },
                updatedAt = System.currentTimeMillis()
            )
        )
        ContextCache.invalidateForCharacter(userId, characterId, ContextCacheDomain.GOAL)
    }

    fun observeCharacterRelationships(userId: Long, characterId: Long): Flow<List<CharacterRelationshipEntity>> =
        db.relationshipDao().observeForCharacter(userId, characterId)

    fun observeAllCharacterRelationships(userId: Long): Flow<List<CharacterRelationshipEntity>> =
        db.relationshipDao().observeAllForUser(userId)

    suspend fun addCharacterRelationship(rel: CharacterRelationshipEntity): Long {
        val normalized = if (rel.initialStateJson.isBlank()) {
            RelationshipEngine.createBaseline(
                userId = rel.userId,
                characterId = rel.characterId,
                targetType = rel.targetType,
                relatedCharacterId = rel.relatedCharacterId,
                targetPersonaId = rel.targetPersonaId,
                relationshipType = rel.relationshipType,
                description = rel.description,
                strength = rel.strength,
                isManualOverride = true,
                nowMs = rel.createdAt
            )
        } else {
            rel.copy(isManualOverride = true, updatedAt = System.currentTimeMillis())
        }
        val existing = if (normalized.targetType == RelationshipEngine.TARGET_PERSONA && normalized.targetPersonaId != null) {
            db.relationshipDao().getDirectedToPersona(normalized.userId, normalized.characterId, normalized.targetPersonaId)
        } else if (normalized.targetType == RelationshipEngine.TARGET_CHARACTER && normalized.relatedCharacterId > 0L) {
            db.relationshipDao().getDirectedToCharacter(normalized.userId, normalized.characterId, normalized.relatedCharacterId)
        } else null

        return if (existing != null && normalized.id == 0L) {
            val updated = normalized.copy(
                id = existing.id,
                createdAt = existing.createdAt,
                historyJson = existing.historyJson,
                appliedEventKeysCsv = existing.appliedEventKeysCsv,
                lastEventAt = existing.lastEventAt,
                updatedAt = System.currentTimeMillis()
            )
            db.relationshipDao().updateCharacterRel(updated)
            ContextCache.invalidateForCharacter(updated.userId, updated.characterId, ContextCacheDomain.RELATIONSHIP)
            existing.id
        } else {
            val newRelId = db.relationshipDao().insertCharacterRel(normalized)
            ContextCache.invalidateForCharacter(normalized.userId, normalized.characterId, ContextCacheDomain.RELATIONSHIP)
            newRelId
        }
    }

    suspend fun updateCharacterRelationshipManual(rel: CharacterRelationshipEntity) {
        val now = System.currentTimeMillis()
        val updated = rel.copy(
            isManualOverride = true,
            initialStateJson = rel.initialStateJson.ifBlank { RelationshipCodec.encodeInitialState(rel) },
            updatedAt = now
        )
        db.relationshipDao().updateCharacterRel(updated)
        ContextCache.invalidateForCharacter(updated.userId, updated.characterId, ContextCacheDomain.RELATIONSHIP)
    }

    suspend fun deleteCharacterRelationship(id: Long, userId: Long) {
        db.relationshipDao().deleteCharacterRel(id, userId)
        ContextCache.invalidateForUser(userId)
    }

    // ============================================
    // AUTONOMOUS CHARACTER GOALS
    // ============================================
    fun observeCharacterGoals(userId: Long, characterId: Long): Flow<List<CharacterGoalEntity>> =
        db.goalDao().observeForCharacter(userId, characterId)

    suspend fun getCharacterGoals(userId: Long, characterId: Long): List<CharacterGoalEntity> =
        db.goalDao().getForCharacter(userId, characterId)

    suspend fun ensureCharacterGoalsSeeded(userId: Long, characterId: Long): List<CharacterGoalEntity> {
        val existing = db.goalDao().getForCharacter(userId, characterId)
        if (existing.isNotEmpty()) return existing
        val character = db.characterDao().getById(characterId, userId) ?: return emptyList()
        if (If10AssistantGuide.isSystemIf10Guide(character)) return emptyList()
        val user = db.userDao().getById(userId)
        val persona = user?.activePersonaId?.let { db.personaDao().getById(it, userId) }
            ?: db.personaDao().getActive(userId)
        val memories = db.memoryDao().getForCharacter(userId, characterId)
        val rels = db.relationshipDao().getDirectedForCharacter(userId, characterId)
        val world = character.worldId?.let { db.worldDao().getById(it, userId) }
        val generated = AutonomousGoalEngine.generateInitialGoals(
            userId = userId,
            character = character,
            existingGoals = emptyList(),
            memories = memories,
            relationships = rels,
            world = world,
            persona = persona
        )
        if (generated.isEmpty()) return emptyList()
        generated.forEach { goal ->
            db.goalDao().insert(goal)
        }
        return db.goalDao().getForCharacter(userId, characterId)
    }

    suspend fun toggleGoalPause(goalId: Long, userId: Long) {
        val goal = db.goalDao().getById(goalId, userId) ?: return
        val status = GoalStatus.fromId(goal.status)
        if (status.isTerminal) return
        val target = if (status == GoalStatus.PAUSED) GoalStatus.ACTIVE else GoalStatus.PAUSED
        val reason = if (target == GoalStatus.PAUSED) {
            "Поставлена на паузу пользователем"
        } else {
            "Возобновлена пользователем"
        }
        db.goalDao().update(
            AutonomousGoalEngine.applyManualAction(
                goal = goal,
                newStatus = target,
                manualOverride = true,
                reason = reason
            )
        )
        ContextCache.invalidateForCharacter(userId, goal.characterId, ContextCacheDomain.GOAL)
    }

    suspend fun adjustGoalPriority(goalId: Long, userId: Long, importanceDelta: Int) {
        val goal = db.goalDao().getById(goalId, userId) ?: return
        val nextImp = (goal.importance + importanceDelta).coerceIn(1, 10)
        if (nextImp == goal.importance) return
        db.goalDao().update(
            AutonomousGoalEngine.applyManualAction(
                goal = goal,
                newImportance = nextImp,
                manualOverride = true,
                reason = "Приоритет изменён пользователем: ${goal.importance} -> $nextImp"
            )
        )
        ContextCache.invalidateForCharacter(userId, goal.characterId, ContextCacheDomain.GOAL)
    }

    suspend fun abandonGoal(goalId: Long, userId: Long) {
        val goal = db.goalDao().getById(goalId, userId) ?: return
        db.goalDao().update(
            AutonomousGoalEngine.applyManualAction(
                goal = goal,
                newStatus = GoalStatus.ABANDONED,
                manualOverride = true,
                reason = "Отменена пользователем (сохранено в истории)"
            )
        )
        ContextCache.invalidateForCharacter(userId, goal.characterId, ContextCacheDomain.GOAL)
    }

    suspend fun deleteGoal(goalId: Long, userId: Long) {
        db.goalDao().deleteById(goalId, userId)
        ContextCache.invalidateForUser(userId)
    }

    private suspend fun buildChatGoalPromptContext(
        userId: Long,
        character: CharacterEntity,
        emotion: CharacterEmotionEntity?,
        relationship: CharacterRelationshipEntity?
    ): String {
        val goals = ensureCharacterGoalsSeeded(userId, character.id)
        if (goals.isEmpty()) return ""
        val rels = listOfNotNull(relationship)
        val eval = AutonomousGoalEngine.GoalPriorityPlanner.evaluatePriorities(
            goals = goals,
            character = character,
            emotion = emotion,
            relationships = rels
        )
        return GoalPromptFormatter.buildPromptBlock(
            character = character,
            goals = goals,
            evaluation = eval,
            compactForLocal = shouldUseCompactNarrativeForLocal()
        )
    }

    private suspend fun applyChatGoalLifecycle(
        userId: Long,
        character: CharacterEntity,
        persona: PersonaEntity?,
        userDisplayName: String,
        entryId: Long,
        userMessage: String,
        botResponse: String,
        emotion: CharacterEmotionEntity?,
        relationship: CharacterRelationshipEntity?,
        confirmedHistoryHints: List<String> = emptyList(),
        versionIsConfirmed: Boolean = true,
        isCancelledOrRejected: Boolean = false
    ) {
        if (!versionIsConfirmed || isCancelledOrRejected) return
        val now = System.currentTimeMillis()
        var currentGoals = getCharacterGoals(userId, character.id)
        val rels = listOfNotNull(relationship)
        val speakerName = persona?.name?.takeIf { it.isNotBlank() } ?: userDisplayName
        val allMemSignals = mutableListOf<com.example.data.ai.GoalMemorySignal>()

        suspend fun commitValidatedGoals(
            beforeGoals: List<CharacterGoalEntity>,
            changedGoals: List<CharacterGoalEntity>,
            hasVerifiedEvidence: Boolean
        ): Boolean {
            if (changedGoals.isEmpty()) return true
            val check = CharacterConsistencyValidator.validateStateTransition(
                StateTransitionValidationRequest(
                    character = character,
                    versionIsConfirmed = versionIsConfirmed,
                    isCancelledOrRejected = isCancelledOrRejected,
                    userMessage = userMessage,
                    botResponse = botResponse,
                    confirmedHistoryHints = confirmedHistoryHints,
                    currentEmotion = emotion,
                    currentRelationship = relationship,
                    currentGoals = beforeGoals,
                    proposedGoals = changedGoals,
                    hasVerifiedActionEvidence = hasVerifiedEvidence
                )
            )
            if (!check.allowGoalCommit) return false
            changedGoals.forEach { db.goalDao().update(it) }
            return true
        }

        if (userMessage.isNotBlank()) {
            val uSignal = GoalTurnSignal(
                eventKey = "chat:${entryId}:u",
                speakerName = speakerName,
                actorIsUser = true,
                messageText = userMessage,
                timestampMs = now
            )
            val uEval = AutonomousGoalEngine.evaluateTurnLifecycle(
                character = character,
                goals = currentGoals,
                signal = uSignal,
                emotion = emotion,
                relationships = rels
            )
            val changedU = uEval.updatedGoals.filter { it.id in uEval.changedGoalIds }
            val uCommitted = commitValidatedGoals(
                beforeGoals = currentGoals,
                changedGoals = changedU,
                hasVerifiedEvidence = changedU.isNotEmpty() && uEval.memorySignals.isNotEmpty()
            )
            if (uCommitted) {
                currentGoals = uEval.updatedGoals
                allMemSignals += uEval.memorySignals
            }

            AutonomousGoalEngine.formGoalFromExperience(
                userId = userId,
                character = character,
                existingGoals = currentGoals,
                signal = uSignal,
                emotion = emotion
            )?.let { formed ->
                val newCheck = CharacterConsistencyValidator.validateStateTransition(
                    StateTransitionValidationRequest(
                        character = character,
                        versionIsConfirmed = versionIsConfirmed,
                        isCancelledOrRejected = isCancelledOrRejected,
                        userMessage = userMessage,
                        botResponse = botResponse,
                        confirmedHistoryHints = confirmedHistoryHints,
                        currentGoals = currentGoals,
                        proposedGoals = listOf(formed),
                        hasVerifiedActionEvidence = true
                    )
                )
                if (newCheck.allowGoalCommit) {
                    val newId = db.goalDao().insert(formed)
                    currentGoals = currentGoals + formed.copy(id = newId)
                }
            }
        }

        if (botResponse.isNotBlank()) {
            val bSignal = GoalTurnSignal(
                eventKey = "chat:${entryId}:b",
                speakerName = character.name,
                actorIsUser = false,
                messageText = botResponse,
                timestampMs = now + 1L
            )
            val bEval = AutonomousGoalEngine.evaluateTurnLifecycle(
                character = character,
                goals = currentGoals,
                signal = bSignal,
                emotion = emotion,
                relationships = rels
            )
            val changedB = bEval.updatedGoals.filter { it.id in bEval.changedGoalIds }
            val bCommitted = commitValidatedGoals(
                beforeGoals = currentGoals,
                changedGoals = changedB,
                hasVerifiedEvidence = changedB.isNotEmpty() && bEval.memorySignals.isNotEmpty()
            )
            if (bCommitted) {
                currentGoals = bEval.updatedGoals
                allMemSignals += bEval.memorySignals
            }

            AutonomousGoalEngine.formGoalFromExperience(
                userId = userId,
                character = character,
                existingGoals = currentGoals,
                signal = bSignal,
                emotion = emotion
            )?.let { formed ->
                val newCheck = CharacterConsistencyValidator.validateStateTransition(
                    StateTransitionValidationRequest(
                        character = character,
                        versionIsConfirmed = versionIsConfirmed,
                        isCancelledOrRejected = isCancelledOrRejected,
                        userMessage = userMessage,
                        botResponse = botResponse,
                        confirmedHistoryHints = confirmedHistoryHints,
                        currentGoals = currentGoals,
                        proposedGoals = listOf(formed),
                        hasVerifiedActionEvidence = true
                    )
                )
                if (newCheck.allowGoalCommit) {
                    db.goalDao().insert(formed)
                }
            }
        }

        if (allMemSignals.isNotEmpty() && isAutoMemoryEnabled(userId)) {
            val existingMemories = db.memoryDao().getForCharacter(userId, character.id)
            val candidates = allMemSignals.map { sig ->
                GoalMemoryBridge.toMemoryCandidate(
                    signal = sig,
                    character = character,
                    personaName = speakerName,
                    timestampMs = now
                ).copy(sourceEntryId = entryId)
            }
            val memCheck = CharacterConsistencyValidator.validateStateTransition(
                StateTransitionValidationRequest(
                    character = character,
                    versionIsConfirmed = versionIsConfirmed,
                    isCancelledOrRejected = isCancelledOrRejected,
                    userMessage = userMessage,
                    botResponse = botResponse,
                    confirmedHistoryHints = confirmedHistoryHints,
                    existingMemories = existingMemories,
                    proposedMemories = candidates,
                    hasVerifiedActionEvidence = true
                )
            )
            if (memCheck.allowMemoryCommit) {
                candidates.forEachIndexed { idx, cand ->
                    if (idx !in memCheck.blockedMemoryIndices) {
                        applyMemoryCandidate(userId, character.id, persona?.id, cand, now)
                    }
                }
            }
        }
    }

    private suspend fun buildRoomGoalContextForSpeaker(
        userId: Long,
        speaker: CharacterEntity,
        otherChars: List<CharacterEntity>,
        emotion: CharacterEmotionEntity?,
        allRoomRels: List<CharacterRelationshipEntity>
    ): String {
        val ownGoals = ensureCharacterGoalsSeeded(userId, speaker.id)
        val otherGoalsMap = buildMap<CharacterEntity, List<CharacterGoalEntity>> {
            otherChars.forEach { other ->
                val list = ensureCharacterGoalsSeeded(userId, other.id)
                if (list.isNotEmpty()) put(other, list)
            }
        }
        val visibleOthers = otherChars.flatMap { other ->
            GroupGoalCoordinator.filterVisibleForObserver(
                goalsOfTarget = otherGoalsMap[other].orEmpty(),
                targetName = other.name,
                observerName = speaker.name,
                isOwner = false
            )
        }
        val dynamics = GroupGoalCoordinator.analyzeGroupDynamics(
            speaker = speaker,
            speakerGoals = ownGoals,
            otherParticipantsGoals = otherGoalsMap
        )
        val speakerRels = allRoomRels.filter { it.characterId == speaker.id }
        val eval = AutonomousGoalEngine.GoalPriorityPlanner.evaluatePriorities(
            goals = ownGoals,
            character = speaker,
            emotion = emotion,
            relationships = speakerRels
        )
        return GoalPromptFormatter.buildPromptBlock(
            character = speaker,
            goals = ownGoals,
            evaluation = eval,
            groupVisibleOtherGoals = visibleOthers,
            groupDynamics = dynamics,
            compactForLocal = shouldUseCompactNarrativeForLocal()
        )
    }

    private suspend fun applyRoomGoalTurnLifecycle(
        userId: Long,
        persona: PersonaEntity?,
        userDisplayName: String,
        messageId: Long,
        actorName: String,
        actorIsUser: Boolean,
        allRoomChars: List<CharacterEntity>,
        messageText: String,
        eventTimestampMs: Long,
        sceneState: ScenePresenceState
    ) {
        if (messageText.isBlank()) return
        val presentNames: Set<String> = ScenePresenceTracker.activeParticipants(sceneState, eventTimestampMs)
        val sceneStartedAtMs = sceneState.currentScene.startedAtMs
        val signal = GoalTurnSignal(
            eventKey = "room:${messageId}:${if (actorIsUser) "u" else actorName.lowercase()}",
            speakerName = actorName,
            actorIsUser = actorIsUser,
            messageText = messageText,
            timestampMs = eventTimestampMs,
            confirmedPresentNames = presentNames,
            sceneStartedAtMs = sceneStartedAtMs
        )
        val autoMem = isAutoMemoryEnabled(userId)
        val personaLabel = persona?.name?.takeIf { it.isNotBlank() } ?: userDisplayName
        for (char in allRoomChars) {
            val isPresent = presentNames.any { it.equals(char.name, ignoreCase = true) } ||
                (!actorIsUser && char.name.equals(actorName, ignoreCase = true))
            if (!isPresent || eventTimestampMs < sceneStartedAtMs) continue

            val existingGoals = getCharacterGoals(userId, char.id)
            val emo = db.emotionDao().getForCharacter(userId, char.id)
            val rels = db.relationshipDao().getDirectedForCharacter(userId, char.id)
            if (existingGoals.isNotEmpty()) {
                val eval = AutonomousGoalEngine.evaluateTurnLifecycle(
                    character = char,
                    goals = existingGoals,
                    signal = signal,
                    emotion = emo,
                    relationships = rels
                )
                eval.updatedGoals.filter { it.id in eval.changedGoalIds }.forEach { db.goalDao().update(it) }
                if (autoMem && eval.memorySignals.isNotEmpty()) {
                    eval.memorySignals.forEach { sig ->
                        val cand = GoalMemoryBridge.toMemoryCandidate(
                            signal = sig,
                            character = char,
                            personaName = personaLabel,
                            timestampMs = eventTimestampMs
                        )
                        applyMemoryCandidate(userId, char.id, persona?.id, cand, eventTimestampMs)
                    }
                }
            }
            AutonomousGoalEngine.formGoalFromExperience(
                userId = userId,
                character = char,
                existingGoals = existingGoals,
                signal = signal,
                emotion = emo
            )?.let { formed ->
                db.goalDao().insert(formed)
            }
        }
    }

    private suspend fun findDirectedPersonaRelationship(
        userId: Long,
        characterId: Long,
        personaId: Long?
    ): CharacterRelationshipEntity? {
        return if (personaId != null) {
            db.relationshipDao().getDirectedToPersona(userId, characterId, personaId)
        } else {
            db.relationshipDao().getDirectedForCharacter(userId, characterId)
                .firstOrNull { it.targetType == RelationshipEngine.TARGET_PERSONA && it.targetPersonaId == null }
        }
    }

    private suspend fun applyChatTurnRelationshipEvolution(
        userId: Long,
        character: CharacterEntity,
        persona: PersonaEntity?,
        userDisplayName: String,
        entryId: Long,
        userMessage: String,
        botResponse: String,
        recentContext: List<String>,
        emotionState: CharacterEmotionEntity?
    ) {
        val events = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = entryId,
            userMessage = userMessage,
            botResponse = botResponse,
            character = character,
            persona = persona,
            recentContext = recentContext
        ).confirmedEvents
        if (events.isEmpty()) return

        val now = System.currentTimeMillis()
        val existing = findDirectedPersonaRelationship(userId, character.id, persona?.id)
        val baseline = existing ?: RelationshipEngine.createOrganicNeutralBaseline(
            userId = userId,
            character = character,
            targetType = RelationshipEngine.TARGET_PERSONA,
            relatedCharacterId = 0L,
            targetPersonaId = persona?.id,
            nowMs = now
        )
        val core = CharacterCoreBuilder.build(character)
        val targetName = persona?.name?.takeIf { it.isNotBlank() } ?: userDisplayName
        val outcome = RelationshipUpdater.applyEvents(
            current = baseline,
            subject = character,
            core = core,
            emotion = emotionState,
            events = events,
            targetName = targetName,
            nowMs = now
        )
        if (!outcome.wasModified) return

        val stateCheck = CharacterConsistencyValidator.validateStateTransition(
            StateTransitionValidationRequest(
                character = character,
                versionIsConfirmed = true,
                userMessage = userMessage,
                botResponse = botResponse,
                confirmedHistoryHints = recentContext,
                currentEmotion = emotionState,
                currentRelationship = existing,
                proposedRelationship = outcome.updated,
                hasVerifiedActionEvidence = outcome.appliedEvents.isNotEmpty()
            )
        )
        if (!stateCheck.allowRelationshipCommit) return

        if (existing == null) {
            db.relationshipDao().insertCharacterRel(outcome.updated)
        } else {
            db.relationshipDao().updateCharacterRel(outcome.updated)
        }

        val note = outcome.notableMemoryNote
        if (note != null && isAutoMemoryEnabled(userId)) {
            val isSevere = outcome.appliedEvents.any {
                it.eventType in setOf(
                    RelationshipEventType.BETRAYAL,
                    RelationshipEventType.PROMISE_BROKEN,
                    RelationshipEventType.PROTECTION,
                    RelationshipEventType.THREAT_OR_HARM
                )
            }
            val candidate = ExtractedMemoryCandidate(
                content = note.take(240),
                memoryType = MemoryType2.RELATIONAL,
                category = "relationship",
                contextTags = setOf(ContextTag.PROMISE).takeIf {
                    outcome.appliedEvents.any { ev ->
                        ev.eventType == RelationshipEventType.PROMISE_KEPT || ev.eventType == RelationshipEventType.PROMISE_BROKEN
                    }
                } ?: emptySet(),
                emotionalTags = emptySet(),
                reliability = MemoryReliability.EXPLICIT,
                perspective = MemoryPerspective("shared", "character_experience"),
                participants = setOf(character.name, targetName),
                importance = if (isSevere) 0.92f else 0.72f,
                isPermanent = isSevere,
                sourceEntryId = entryId,
                eventDate = now
            )
            applyMemoryCandidate(userId, character.id, persona?.id, candidate, now)
        }
    }

    // ============================================
    // WORLDS
    // ============================================
    fun observeWorlds(userId: Long): Flow<List<WorldEntity>> = db.worldDao().observeAll(userId)

    suspend fun getWorld(id: Long, userId: Long): WorldEntity? = db.worldDao().getById(id, userId)

    suspend fun saveWorld(world: WorldEntity): Long {
        return if (world.id == 0L) {
            db.worldDao().insert(world.copy(updatedAt = System.currentTimeMillis()))
        } else {
            db.worldDao().update(world.copy(updatedAt = System.currentTimeMillis()))
            ContextCache.invalidateForWorld(world.userId, world.id)
            world.id
        }
    }

    suspend fun deleteWorld(id: Long, userId: Long) {
        db.characterDao().clearWorldAssignments(id, userId)
        db.roomDao().clearWorldAssignments(id, userId)
        db.worldDao().deleteById(id, userId)
        ContextCache.invalidateForWorld(userId, id)
    }

    suspend fun assignCharacterToWorld(userId: Long, characterId: Long, worldId: Long?) {
        db.characterDao().setWorld(characterId, userId, worldId)
        ContextCache.invalidateForCharacter(userId, characterId, ContextCacheDomain.WORLD)
    }

    suspend fun toggleWorldMilestone(userId: Long, worldId: Long, index: Int) {
        val world = db.worldDao().getById(worldId, userId) ?: return
        val list = WorldMilestoneCodec.decode(world.milestonesJson).toMutableList()
        if (index !in list.indices) return
        list[index] = list[index].copy(isCompleted = !list[index].isCompleted)
        db.worldDao().update(
            world.copy(
                milestonesJson = WorldMilestoneCodec.encode(list),
                updatedAt = System.currentTimeMillis()
            )
        )
        ContextCache.invalidateForWorld(userId, worldId)
    }

    suspend fun addWorldMilestone(userId: Long, worldId: Long, milestone: WorldMilestone) {
        val world = db.worldDao().getById(worldId, userId) ?: return
        if (milestone.title.isBlank()) return
        val list = WorldMilestoneCodec.decode(world.milestonesJson) + milestone.copy(title = milestone.title.trim())
        db.worldDao().update(
            world.copy(
                milestonesJson = WorldMilestoneCodec.encode(list),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun recordWorldConsequence(
        userId: Long,
        worldId: Long,
        consequenceText: String,
        confirmedVersion: Boolean = true,
        hasVerifiedActionEvidence: Boolean = true
    ) {
        if (!confirmedVersion) return
        val world = db.worldDao().getById(worldId, userId) ?: return
        val clean = consequenceText.trim()
        if (clean.isBlank()) return
        val anchorChar = db.characterDao().getAllForUser(userId).firstOrNull { it.worldId == worldId }
            ?: CharacterEntity(userId = userId, name = world.name)
        val check = CharacterConsistencyValidator.validateStateTransition(
            StateTransitionValidationRequest(
                character = anchorChar,
                versionIsConfirmed = confirmedVersion,
                proposedWorldConsequence = clean,
                hasVerifiedActionEvidence = hasVerifiedActionEvidence
            )
        )
        if (!check.allowWorldCommit) return
        val existing = world.playerConsequences.orEmpty().trim()
        val updated = if (existing.isBlank()) "• $clean" else "$existing\n• $clean"
        db.worldDao().update(
            world.copy(
                playerConsequences = updated,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private suspend fun buildWorldPromptContext(
        userId: Long,
        worldId: Long?,
        speakerCharacterId: Long? = null,
        includeWorldRelations: Boolean = true
    ): WorldPromptContext? {
        val wid = worldId ?: return null
        val world = db.worldDao().getById(wid, userId) ?: return null
        val allChars = db.characterDao().getAllForUser(userId)
        val cast = allChars.filter { it.worldId == wid }
        val charMap = allChars.associateBy { it.id }
        val relSummary = if (includeWorldRelations && (WorldMode.fromId(world.worldMode) == WorldMode.SCENARIO || cast.size > 1)) {
            // Strict epistemic isolation: a character only sees their OWN outgoing directed relationships
            // within the world, never private A -> B or B -> speaker attitudes.
            val allRels = if (speakerCharacterId != null) {
                db.relationshipDao().getDirectedForCharacter(userId, speakerCharacterId)
            } else {
                emptyList()
            }
            allRels
                .filter { it.targetType == RelationshipEngine.TARGET_CHARACTER }
                .mapNotNull { rel ->
                    val b = charMap[rel.relatedCharacterId]?.name ?: return@mapNotNull null
                    RelationshipPromptFormatter.formatDirectedEdgeForPrompt(rel, b, compactForLocal = true)
                }
        } else {
            emptyList()
        }
        return WorldPromptContext(
            world = world,
            castCharacters = cast,
            characterRelationsSummary = relSummary
        )
    }

    // ============================================
    // PERSONAS
    // ============================================
    fun observePersonas(userId: Long): Flow<List<PersonaEntity>> = db.personaDao().observeAll(userId)

    suspend fun getPersona(id: Long, userId: Long): PersonaEntity? = db.personaDao().getById(id, userId)

    suspend fun savePersona(persona: PersonaEntity): Long {
        return if (persona.id == 0L) {
            val id = db.personaDao().insert(persona.copy(updatedAt = System.currentTimeMillis()))
            if (db.personaDao().getActive(persona.userId) == null) {
                activatePersona(persona.userId, id)
            }
            id
        } else {
            db.personaDao().update(persona.copy(updatedAt = System.currentTimeMillis()))
            persona.id
        }
    }

    suspend fun activatePersona(userId: Long, personaId: Long) {
        db.personaDao().activate(userId, personaId)
        val u = db.userDao().getById(userId)
        if (u != null) {
            db.userDao().update(u.copy(activePersonaId = personaId))
        }
    }

    suspend fun deletePersona(id: Long, userId: Long) = withContext(Dispatchers.IO) {
        val user = db.userDao().getById(userId)
        db.relationshipDao().deleteAllForPersona(id, userId)
        db.personaDao().deleteById(id, userId)

        // Remove per-chat overrides pointing to the deleted persona
        val chatPersonaPrefix = "chat_persona_${userId}_"
        val editor = prefs.edit()
        prefs.all.forEach { (k, v) ->
            if (k.startsWith(chatPersonaPrefix) && (v as? Long) == id) {
                editor.remove(k)
            }
        }
        editor.apply()

        if (user?.activePersonaId == id) {
            val remaining = db.personaDao().observeAll(userId).first()
            val next = remaining.firstOrNull()
            if (next != null) {
                activatePersona(userId, next.id)
            } else {
                db.userDao().update(user.copy(activePersonaId = null, updatedAt = System.currentTimeMillis()))
            }
        }
    }

    // ============================================
    // MEMORIES & ON-DEVICE VECTOR SEMANTIC SEARCH
    // ============================================
    fun observeMemories(userId: Long): Flow<List<MemoryEntity>> = db.memoryDao().observeAll(userId)

    suspend fun saveMemory(memory: MemoryEntity): Long {
        val now = System.currentTimeMillis()
        val vecStr = TextSimilarity.encodeVector(TextSimilarity.embed(memory.content))
        val normImp = MemoryScorer.normalizeLegacyImportance(memory.importance)
        return if (memory.id == 0L) {
            val stamped = memory.copy(
                importance = normImp,
                embeddingJson = vecStr,
                sourceType = if (memory.isAuto) memory.sourceType else "manual",
                reliability = if (memory.isAuto) memory.reliability else "CONFIRMED",
                eventDate = if (memory.eventDate > 0L) memory.eventDate else now,
                isPermanent = memory.isPermanent || memory.isPinned || normImp >= 0.72f,
                decayScore = 1.0f,
                updatedAt = now
            )
            db.memoryDao().insert(stamped)
        } else {
            val existing = db.memoryDao().getById(memory.id, memory.userId)
            val updated = if (existing != null) {
                val edited = MemoryUpdater.withUserEdit(existing, memory.content, now)
                edited.copy(
                    characterId = memory.characterId,
                    memoryType = memory.memoryType,
                    category = memory.category,
                    importance = normImp,
                    isPinned = memory.isPinned,
                    isEnabled = memory.isEnabled,
                    isPermanent = memory.isPermanent || memory.isPinned || normImp >= 0.72f,
                    embeddingJson = vecStr,
                    updatedAt = now
                )
            } else {
                memory.copy(
                    importance = normImp,
                    embeddingJson = vecStr,
                    eventDate = if (memory.eventDate > 0L) memory.eventDate else now,
                    updatedAt = now
                )
            }
            db.memoryDao().update(updated)
            updated.characterId?.let { ContextCache.invalidateForCharacter(memory.userId, it, ContextCacheDomain.MEMORY) }
            updated.id
        }
    }

    suspend fun toggleMemoryPinned(userId: Long, memoryId: Long) {
        val mem = db.memoryDao().getById(memoryId, userId) ?: return
        val newPinned = !mem.isPinned
        db.memoryDao().update(
            mem.copy(
                isPinned = newPinned,
                isPermanent = mem.isPermanent || newPinned,
                decayScore = if (newPinned) 1.0f else MemoryDecayManager.computeDecay(mem.copy(isPinned = false)),
                updatedAt = System.currentTimeMillis()
            )
        )
        mem.characterId?.let { ContextCache.invalidateForCharacter(userId, it, ContextCacheDomain.MEMORY) }
    }

    suspend fun toggleMemoryEnabled(userId: Long, memoryId: Long) {
        val mem = db.memoryDao().getById(memoryId, userId) ?: return
        db.memoryDao().update(mem.copy(isEnabled = !mem.isEnabled, updatedAt = System.currentTimeMillis()))
        mem.characterId?.let { ContextCache.invalidateForCharacter(userId, it, ContextCacheDomain.MEMORY) }
    }

    suspend fun deleteMemory(id: Long, userId: Long) {
        db.memoryDao().deleteById(id, userId)
        ContextCache.invalidateForUser(userId)
    }

    suspend fun consolidateDuplicateMemories(userId: Long, characterId: Long?): Int {
        return if (characterId != null) {
            deduplicateMemoryList(userId, db.memoryDao().getExactForCharacter(userId, characterId))
        } else {
            val all = db.memoryDao().getAllForUser(userId)
            all.groupBy { it.characterId }.values.sumOf { group ->
                deduplicateMemoryList(userId, group)
            }
        }
    }

    private suspend fun deduplicateMemoryList(userId: Long, raw: List<MemoryEntity>): Int {
        if (raw.size < 2) return 0
        val sorted = raw.sortedWith(
            compareByDescending<MemoryEntity> { it.isPinned }
                .thenByDescending { MemoryScorer.normalizeLegacyImportance(it.importance) }
                .thenByDescending { it.createdAt }
        )
        val kept = mutableListOf<MemoryEntity>()
        var removedCount = 0
        val now = System.currentTimeMillis()
        for (mem in sorted) {
            // Do not merge contradictory facts into one row
            val isContradictingKept = kept.any { k ->
                MemoryConsolidator.hasContradiction(k.content.lowercase(), mem.content.lowercase())
            }
            if (isContradictingKept) {
                kept.add(mem)
                continue
            }
            val dup = kept.firstOrNull { k ->
                TextSimilarity.similarity(mem.content, k.content) >= 0.80f
            }
            if (dup != null && !mem.isPinned) {
                val mergedTags = MemoryConsolidator.mergeCsv(dup.contextTagsCsv, mem.contextTagsCsv.split(','))
                val mergedEmos = MemoryConsolidator.mergeCsv(dup.emotionalTagsCsv, mem.emotionalTagsCsv.split(','))
                db.memoryDao().update(
                    dup.copy(
                        importance = maxOf(
                            MemoryScorer.normalizeLegacyImportance(dup.importance),
                            MemoryScorer.normalizeLegacyImportance(mem.importance)
                        ).coerceIn(0f, 1.0f),
                        contextTagsCsv = mergedTags,
                        emotionalTagsCsv = mergedEmos,
                        isPermanent = dup.isPermanent || mem.isPermanent,
                        accessCount = dup.accessCount + mem.accessCount,
                        updatedAt = now
                    )
                )
                db.memoryDao().deleteById(mem.id, userId)
                removedCount++
            } else {
                kept.add(mem)
            }
        }
        return removedCount
    }

    fun searchMemoriesSemantic(memories: List<MemoryEntity>, query: String): List<Pair<MemoryEntity, Float>> {
        if (query.isBlank()) return memories.map { it to 1f }
        val queryTokens = tokenize(query)
        return memories.map { mem ->
            val simBase = TextSimilarity.similarity(query, mem.content)
            val memTokens = tokenize(mem.content)
            val overlapBoost = if (queryTokens.isNotEmpty() && queryTokens.any { it in memTokens }) 0.12f else 0f
            val exactSub = if (mem.content.contains(query, ignoreCase = true) || mem.contextTagsCsv.contains(query, ignoreCase = true)) 0.25f else 0f
            val sim = (simBase + overlapBoost + exactSub).coerceIn(0f, 1f)
            mem to sim
        }
            .filter { it.second >= 0.08f }
            .sortedByDescending { it.second }
    }

    private suspend fun findRelevantMemories(
        userId: Long,
        characterId: Long,
        query: String,
        limit: Int = getMemoryContextLimit(userId)
    ): List<MemoryEntity> {
        val all = db.memoryDao().getForCharacter(userId, characterId)
        val now = System.currentTimeMillis()
        val selected = MemoryRetriever.retrieve(
            allMemories = all,
            characterId = characterId,
            roomId = null,
            query = query,
            limit = limit,
            nowMs = now
        )
        selected.forEach { mem ->
            val decay = MemoryDecayManager.computeDecay(mem, now)
            db.memoryDao().update(
                mem.copy(
                    accessCount = mem.accessCount + 1,
                    lastAccessed = now,
                    decayScore = decay
                )
            )
        }
        return selected
    }

    private fun formatMemoryHints(memories: List<MemoryEntity>): List<String> =
        memories.map { mem -> MemoryRetriever.formatMemoryBlockLine(mem) }

    private suspend fun applyMemoryCandidate(
        userId: Long,
        characterId: Long,
        personaId: Long?,
        candidate: ExtractedMemoryCandidate,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val existing = db.memoryDao().getForCharacter(userId, characterId)
        // Guard against hearsay promoted to EXPLICIT fact or unverified contradiction of pinned/permanent memories
        val isHearsayAsExplicit = candidate.perspective.sourceType.equals("hearsay", ignoreCase = true) &&
            candidate.reliability == MemoryReliability.EXPLICIT
        if (isHearsayAsExplicit) return false
        val decision = MemoryConsolidator.decide(candidate, existing, characterId)
        return when (decision.action) {
            ConsolidationDecision.Action.SKIP_LOW_VALUE -> false
            ConsolidationDecision.Action.MERGE_EXISTING -> {
                val target = decision.existingToUpdate ?: return false
                val merged = MemoryUpdater.withConsolidationMerge(target, candidate, nowMs)
                db.memoryDao().update(merged)
                false
            }
            ConsolidationDecision.Action.MARK_CONTRADICTION -> {
                val old = decision.existingToUpdate ?: return false
                val note = decision.contradictionNote ?: "Обнаружено противоречие"
                val toInsert = decision.candidateToInsert ?: candidate
                val newId = db.memoryDao().insert(
                    MemoryEntity(
                        userId = userId,
                        characterId = characterId,
                        personaId = personaId,
                        content = toInsert.content.trim().take(240),
                        memoryType = toInsert.memoryType.id,
                        category = toInsert.category,
                        importance = toInsert.importance.coerceIn(0f, 1.0f),
                        isAuto = true,
                        embeddingJson = TextSimilarity.encodeVector(TextSimilarity.embed(toInsert.content)),
                        contextTagsCsv = toInsert.contextTags.joinToString(",") { it.id },
                        emotionalTagsCsv = toInsert.emotionalTags.joinToString(",") { it.id },
                        reliability = toInsert.reliability.id,
                        sourceType = toInsert.perspective.sourceType,
                        perspective = toInsert.perspective.perspective,
                        participantsCsv = toInsert.participants.joinToString(","),
                        eventDate = toInsert.eventDate,
                        isPermanent = toInsert.isPermanent,
                        decayScore = 1.0f,
                        sourceEntryId = toInsert.sourceEntryId,
                        relatedMemoryIdsCsv = old.id.toString(),
                        contradictionNote = note,
                        revisionHistoryJson = "[]",
                        updatedAt = nowMs
                    )
                )
                db.memoryDao().update(MemoryUpdater.withContradiction(old, note, relatedId = newId, nowMs = nowMs))
                true
            }
            ConsolidationDecision.Action.INSERT_NEW -> {
                val toInsert = decision.candidateToInsert ?: candidate
                db.memoryDao().insert(
                    MemoryEntity(
                        userId = userId,
                        characterId = characterId,
                        personaId = personaId,
                        content = toInsert.content.trim().take(240),
                        memoryType = toInsert.memoryType.id,
                        category = toInsert.category,
                        importance = toInsert.importance.coerceIn(0f, 1.0f),
                        isAuto = true,
                        embeddingJson = TextSimilarity.encodeVector(TextSimilarity.embed(toInsert.content)),
                        contextTagsCsv = toInsert.contextTags.joinToString(",") { it.id },
                        emotionalTagsCsv = toInsert.emotionalTags.joinToString(",") { it.id },
                        reliability = toInsert.reliability.id,
                        sourceType = toInsert.perspective.sourceType,
                        perspective = toInsert.perspective.perspective,
                        participantsCsv = toInsert.participants.joinToString(","),
                        eventDate = toInsert.eventDate,
                        isPermanent = toInsert.isPermanent,
                        decayScore = 1.0f,
                        sourceEntryId = toInsert.sourceEntryId,
                        revisionHistoryJson = "[]",
                        updatedAt = nowMs
                    )
                )
                true
            }
        }
    }

    private suspend fun runMemoryPipelineForTurn(
        userId: Long,
        character: CharacterEntity,
        personaId: Long?,
        userDisplayName: String,
        entryId: Long,
        userMessage: String,
        botResponse: String,
        botEmotionShifted: Boolean,
        confirmedHistoryHints: List<String> = emptyList(),
        versionIsConfirmed: Boolean = true,
        isCancelledOrRejected: Boolean = false
    ): Int {
        if (!versionIsConfirmed || isCancelledOrRejected) return 0
        val now = System.currentTimeMillis()
        val ctx = ContextAnalyzer.analyze(
            userMessage = userMessage,
            botResponse = botResponse,
            userName = userDisplayName,
            characterName = character.name,
            timestamp = now
        )
        val candidates = MemoryExtractor.extractFromTurn(
            context = ctx,
            sourceEntryId = entryId,
            botEmotionShifted = botEmotionShifted
        )
        if (candidates.isEmpty()) return 0
        val existingMemories = db.memoryDao().getForCharacter(userId, character.id)
        val validation = CharacterConsistencyValidator.validateStateTransition(
            StateTransitionValidationRequest(
                character = character,
                versionIsConfirmed = versionIsConfirmed,
                isCancelledOrRejected = isCancelledOrRejected,
                userMessage = userMessage,
                botResponse = botResponse,
                confirmedHistoryHints = confirmedHistoryHints,
                existingMemories = existingMemories,
                proposedMemories = candidates
            )
        )
        if (!validation.allowMemoryCommit) return 0
        var added = 0
        candidates.forEachIndexed { idx, cand ->
            if (idx !in validation.blockedMemoryIndices &&
                applyMemoryCandidate(userId, character.id, personaId, cand, now)
            ) {
                added++
            }
        }
        return added
    }

    private suspend fun upsertAutoMemoryDeduplicated(
        userId: Long,
        characterId: Long,
        personaId: Long?,
        content: String,
        memoryType: String,
        category: String,
        importance: Float,
        sourceEntryId: Long? = null
    ): Boolean {
        val clean = content.trim().take(240)
        if (clean.length < 10) return false
        val now = System.currentTimeMillis()
        val ctxTags = com.example.data.ai.ContextTagger.extractContextTags(clean)
        val emoTags = com.example.data.ai.ContextTagger.extractEmotionTags(clean, isCharacterSpeaker = true)
        val normImp = MemoryScorer.normalizeLegacyImportance(importance).coerceAtLeast(MemoryExtractor.MIN_SAVE_SCORE)
        val candidate = ExtractedMemoryCandidate(
            content = clean,
            memoryType = MemoryType2.fromRaw(memoryType),
            category = category,
            contextTags = ctxTags,
            emotionalTags = emoTags,
            reliability = com.example.data.ai.MemoryReliability.EXPLICIT,
            perspective = com.example.data.ai.MemoryPerspective("shared", "summary"),
            participants = emptySet(),
            importance = normImp,
            isPermanent = normImp >= 0.72f || ContextTag.PROMISE in ctxTags || ContextTag.SECRET in ctxTags,
            sourceEntryId = sourceEntryId,
            eventDate = now
        )
        return applyMemoryCandidate(userId, characterId, personaId, candidate, now)
    }

    suspend fun extractMemoriesFromChat(userId: Long, characterId: Long, branchId: Long = 0L): Int {
        val user = db.userDao().getById(userId) ?: return 0
        val character = db.characterDao().getById(characterId, userId) ?: return 0
        val history = db.chatDao().getHistory(userId, characterId, branchId)
        if (history.isEmpty()) return 0
        val personaId = getChatPersonaId(userId, characterId) ?: user.activePersonaId
        val persona = personaId?.let { db.personaDao().getById(it, userId) }

        val drafts = aiRepository.extractMemoriesFromChat(
            character = character,
            persona = persona,
            history = history,
            polzaApiKey = "",
            polzaModel = user.polzaModel,
            executor = executorFor(userId)
        )
        var added = 0
        drafts.forEach { d ->
            if (upsertAutoMemoryDeduplicated(
                    userId = userId,
                    characterId = characterId,
                    personaId = persona?.id,
                    content = d.content,
                    memoryType = d.memoryType,
                    category = d.category,
                    importance = d.importance
                )
            ) {
                added++
            }
        }
        return added
    }

    suspend fun summarizeChatToEpisodicMemory(userId: Long, characterId: Long, branchId: Long = 0L): String? {
        val user = db.userDao().getById(userId) ?: return null
        val character = db.characterDao().getById(characterId, userId) ?: return null
        val history = db.chatDao().getHistory(userId, characterId, branchId)
        if (history.isEmpty()) return null
        val personaId = getChatPersonaId(userId, characterId) ?: user.activePersonaId
        val persona = personaId?.let { db.personaDao().getById(it, userId) }

        val summary = aiRepository.summarizeHistoryToEpisodic(
            character = character,
            persona = persona,
            history = history,
            executor = executorFor(userId)
        ).trim()
        if (summary.isBlank()) return null

        upsertAutoMemoryDeduplicated(
            userId = userId,
            characterId = characterId,
            personaId = persona?.id,
            content = summary,
            memoryType = "episodic",
            category = "event",
            importance = 1.6f
        )
        return summary
    }

    private suspend fun findRelevantLoreEntities(
        userId: Long,
        character: CharacterEntity,
        query: String
    ): List<LoreEntryEntity> {
        val allLore = db.loreDao().getAll(userId)
        if (allLore.isEmpty()) return emptyList()
        val queryTokens = tokenize(query)
        // Strict epistemic isolation: never expose secret lore or lore scoped to another character/world/room.
        return allLore.filter { lore ->
            !lore.isSecret &&
                (lore.characterId == null || lore.characterId == character.id) &&
                (lore.worldId == null || lore.worldId == character.worldId) &&
                (lore.roomId == null || lore.roomId == character.roomId)
        }
            .map { lore ->
                val directMatch = (lore.characterId == character.id || (character.worldId != null && lore.worldId == character.worldId))
                val tokens = tokenize("${lore.title} ${lore.content} ${lore.tagsCsv}")
                val overlap = queryTokens.count { it in tokens }
                val score = (if (directMatch) 3 else 0) + overlap + lore.importance * 0.5
                lore to score
            }
            .filter { it.second > 1.0 }
            .sortedByDescending { it.second }
            .take(6)
            .map { it.first }
    }

    private suspend fun findRelevantLore(userId: Long, character: CharacterEntity, query: String): List<String> =
        findRelevantLoreEntities(userId, character, query)
            .take(4)
            .map { lore -> "${lore.title}: ${lore.content.take(260)}" }

    /**
     * Collects private memories owned strictly by OTHER characters AND room memories where
     * this character was NOT listed as a witness/participant, so the local
     * [CharacterConsistencyChecker] can detect accidental knowledge leaks.
     * IMPORTANT: Never injected into any LLM prompt.
     */
    private suspend fun loadForbiddenPrivateFactsForCharacter(
        userId: Long,
        characterId: Long,
        characterName: String? = null,
        roomId: Long? = null
    ): List<String> {
        return db.memoryDao().getAllForUser(userId)
            .filter { mem ->
                if (!mem.isEnabled || mem.content.length < 16) return@filter false
                val isOtherCharPrivate = mem.characterId != null && mem.characterId != characterId
                val isUnwitnessedRoomEvent = roomId != null && mem.roomId == roomId &&
                    !MemoryRetriever.isWitnessOfMemory(mem, characterId, characterName)
                isOtherCharPrivate || isUnwitnessedRoomEvent
            }
            .take(32)
            .map { it.content }
    }

    private fun tokenize(text: String): Set<String> =
        text.lowercase()
            .split(Regex("[^\\p{L}\\p{Nd}]+"))
            .filter { it.length >= 3 }
            .toSet()

    // ============================================
    // LOREBOOK, NESTING, LINKS & AUTO-GENERATION
    // ============================================
    fun observeLore(userId: Long): Flow<List<LoreEntryEntity>> = db.loreDao().observeAll(userId)

    suspend fun getLoreEntry(id: Long, userId: Long): LoreEntryEntity? = db.loreDao().getById(id, userId)

    suspend fun saveLore(entry: LoreEntryEntity): Long {
        val id = if (entry.id == 0L) {
            db.loreDao().insert(entry.copy(updatedAt = System.currentTimeMillis()))
        } else {
            db.loreDao().update(entry.copy(updatedAt = System.currentTimeMillis()))
            entry.id
        }
        ContextCache.invalidateForUser(entry.userId)
        return id
    }

    suspend fun deleteLore(id: Long, userId: Long) {
        db.loreDao().clearParentRefs(id, userId)
        db.loreLinkDao().deleteForLore(id, userId)
        db.loreDao().deleteById(id, userId)
        ContextCache.invalidateForUser(userId)
    }

    fun observeAllLoreLinks(userId: Long): Flow<List<LoreLinkEntity>> = db.loreLinkDao().observeAll(userId)

    suspend fun addLoreLink(userId: Long, sourceId: Long, targetId: Long, linkType: String, note: String?): Long {
        return db.loreLinkDao().insert(
            LoreLinkEntity(
                userId = userId,
                sourceLoreId = sourceId,
                targetLoreId = targetId,
                linkType = linkType,
                note = note?.trim()?.ifBlank { null }
            )
        )
    }

    suspend fun deleteLoreLink(id: Long, userId: Long) = db.loreLinkDao().deleteById(id, userId)

    suspend fun generateLoreFromChat(userId: Long, characterId: Long, branchId: Long = 0L): Int {
        val user = db.userDao().getById(userId) ?: return 0
        val character = db.characterDao().getById(characterId, userId) ?: return 0
        val history = db.chatDao().getHistory(userId, characterId, branchId)
        if (history.isEmpty()) return 0

        val drafts = aiRepository.generateLoreFromChat(
            character = character,
            history = history,
            polzaApiKey = "",
            polzaModel = user.polzaModel,
            executor = executorFor(userId)
        )
        drafts.forEach { d ->
            db.loreDao().insert(
                LoreEntryEntity(
                    userId = userId,
                    title = d.title,
                    content = d.content,
                    category = d.category,
                    loreType = d.loreType,
                    location = d.location.ifBlank { null },
                    tagsCsv = d.tagsCsv,
                    importance = d.importance,
                    characterId = character.id,
                    worldId = character.worldId
                )
            )
        }
        return drafts.size
    }

    // ============================================
    // ROOMS & GROUP CHAT
    // ============================================
    fun observeRooms(userId: Long): Flow<List<RoomEntity>> = db.roomDao().observeAll(userId)

    fun observeRoomCharacters(userId: Long, roomId: Long): Flow<List<CharacterEntity>> =
        db.characterDao().observeByRoom(userId, roomId)

    fun observeRoomMessages(userId: Long, roomId: Long): Flow<List<RoomChatMessageEntity>> =
        db.roomChatDao().observeMessages(roomId, userId)

    private fun scenePrefsKey(userId: Long, roomId: Long): String = "scene_presence_${userId}_${roomId}"

    fun getRoomScenePresenceState(
        userId: Long,
        roomId: Long,
        defaultStartMs: Long = System.currentTimeMillis()
    ): ScenePresenceState = synchronized(scenePresenceLock) {
        val cacheKey = userId to roomId
        scenePresenceCache[cacheKey]?.let { return it }
        val prefsKey = scenePrefsKey(userId, roomId)
        val decoded = ScenePresenceCodec.decode(scenePresencePrefs.getString(prefsKey, null))
        if (decoded != null) {
            scenePresenceCache[cacheKey] = decoded
            return decoded
        }
        val created = ScenePresenceTracker.startScene(roomId = roomId, nowMs = defaultStartMs)
        scenePresenceCache[cacheKey] = created
        scenePresencePrefs.edit().putString(prefsKey, ScenePresenceCodec.encode(created)).apply()
        created
    }

    private fun saveRoomScenePresenceState(
        userId: Long,
        roomId: Long,
        state: ScenePresenceState
    ): ScenePresenceState = synchronized(scenePresenceLock) {
        scenePresenceCache[userId to roomId] = state
        scenePresencePrefs.edit().putString(scenePrefsKey(userId, roomId), ScenePresenceCodec.encode(state)).apply()
        state
    }

    private fun clearRoomScenePresenceState(userId: Long, roomId: Long) = synchronized(scenePresenceLock) {
        scenePresenceCache.remove(userId to roomId)
        scenePresencePrefs.edit().remove(scenePrefsKey(userId, roomId)).apply()
    }

    fun recordRoomParticipantEnter(
        userId: Long,
        roomId: Long,
        characterId: Long?,
        participantName: String,
        timestampMs: Long = System.currentTimeMillis(),
        basis: String = "explicit_scene_enter"
    ): ScenePresenceState = synchronized(scenePresenceLock) {
        val current = getRoomScenePresenceState(userId, roomId, timestampMs)
        val updated = ScenePresenceTracker.recordEnter(
            state = current,
            participantName = participantName,
            participantCharacterId = characterId,
            timestampMs = timestampMs,
            basis = basis
        )
        saveRoomScenePresenceState(userId, roomId, updated)
    }

    fun recordRoomParticipantExit(
        userId: Long,
        roomId: Long,
        characterId: Long?,
        participantName: String,
        timestampMs: Long = System.currentTimeMillis(),
        basis: String = "explicit_scene_exit"
    ): ScenePresenceState = synchronized(scenePresenceLock) {
        val current = getRoomScenePresenceState(userId, roomId, timestampMs)
        val updated = ScenePresenceTracker.recordExit(
            state = current,
            participantName = participantName,
            participantCharacterId = characterId,
            timestampMs = timestampMs,
            basis = basis
        )
        saveRoomScenePresenceState(userId, roomId, updated)
    }

    fun endRoomScene(
        userId: Long,
        roomId: Long,
        startNextScene: Boolean = true,
        nowMs: Long = System.currentTimeMillis()
    ): ScenePresenceState = synchronized(scenePresenceLock) {
        val current = getRoomScenePresenceState(userId, roomId, nowMs)
        val updated = ScenePresenceTracker.endScene(
            state = current,
            nowMs = nowMs,
            startNextScene = startNextScene
        )
        saveRoomScenePresenceState(userId, roomId, updated)
    }

    fun startNewRoomScene(
        userId: Long,
        roomId: Long,
        nowMs: Long = System.currentTimeMillis()
    ): ScenePresenceState = synchronized(scenePresenceLock) {
        val current = getRoomScenePresenceState(userId, roomId, nowMs)
        val updated = ScenePresenceTracker.startNewScene(state = current, nowMs = nowMs)
        ContextCache.invalidateForRoom(userId, roomId, ContextCacheDomain.SCENE)
        saveRoomScenePresenceState(userId, roomId, updated)
    }

    suspend fun saveRoom(room: RoomEntity): Long {
        return if (room.id == 0L) {
            val now = System.currentTimeMillis()
            val newId = db.roomDao().insert(room.copy(updatedAt = now))
            saveRoomScenePresenceState(
                userId = room.ownerId,
                roomId = newId,
                state = ScenePresenceTracker.startScene(
                    roomId = newId,
                    nowMs = room.createdAt.takeIf { it > 0L } ?: now
                )
            )
            newId
        } else {
            db.roomDao().update(room.copy(updatedAt = System.currentTimeMillis()))
            ContextCache.invalidateForRoom(room.ownerId, room.id, ContextCacheDomain.SCENE)
            room.id
        }
    }

    suspend fun deleteRoom(roomId: Long, userId: Long) {
        db.roomChatDao().clearForRoom(roomId, userId)
        db.memoryDao().deleteForRoom(roomId, userId)
        db.characterDao().clearRoomAssignments(roomId, userId)
        db.chatThemeDao().deleteTheme(userId, "room", roomId)
        db.roomDao().deleteById(roomId, userId)
        clearRoomScenePresenceState(userId, roomId)
        ContextCache.invalidateForRoom(userId, roomId, ContextCacheDomain.ALL)
    }

    suspend fun assignCharacterToRoom(userId: Long, characterId: Long, roomId: Long?) {
        val char = db.characterDao().getById(characterId, userId)
        val prevRoomId = char?.roomId
        db.characterDao().setRoom(characterId, userId, roomId)
        if (char != null) {
            val now = System.currentTimeMillis()
            if (prevRoomId != null && prevRoomId != roomId) {
                recordRoomParticipantExit(userId, prevRoomId, char.id, char.name, now, basis = "removed_from_room")
                ContextCache.invalidateForRoom(userId, prevRoomId, ContextCacheDomain.SCENE)
            }
            if (roomId != null) {
                recordRoomParticipantEnter(userId, roomId, char.id, char.name, now, basis = "added_to_room")
                ContextCache.invalidateForRoom(userId, roomId, ContextCacheDomain.SCENE)
            }
        }
    }

    suspend fun saveRoomMemory(userId: Long, roomId: Long, content: String, memoryType: String = "episodic"): Long {
        val clean = content.trim()
        val vec = LocalVectorEngine.serialize(LocalVectorEngine.embed(clean))
        val memId = db.memoryDao().insert(
            MemoryEntity(
                userId = userId,
                roomId = roomId,
                content = clean,
                memoryType = memoryType,
                category = "event",
                importance = 1.4f,
                embeddingJson = vec
            )
        )
        ContextCache.invalidateForRoom(userId, roomId, ContextCacheDomain.MEMORY)
        return memId
    }

    suspend fun extractRoomMemories(userId: Long, roomId: Long): Int {
        val room = db.roomDao().getById(roomId, userId) ?: return 0
        val messages = db.roomChatDao().getRecentMessages(roomId, userId).reversed()
        if (messages.isEmpty()) return 0
        val drafts = aiRepository.extractRoomMemories(
            roomName = room.name,
            recentMessages = messages,
            executor = executorFor(userId)
        )
        val existing = db.memoryDao().getForRoom(userId, roomId)
        var added = 0
        drafts.forEach { d ->
            val vec = LocalVectorEngine.embed(d.content)
            val dup = existing.any {
                LocalVectorEngine.cosineSimilarity(vec, LocalVectorEngine.deserializeOrCompute(it.embeddingJson, it.content)) >= 0.85f
            }
            if (!dup) {
                db.memoryDao().insert(
                    MemoryEntity(
                        userId = userId,
                        roomId = roomId,
                        content = d.content,
                        memoryType = d.memoryType,
                        category = d.category,
                        importance = d.importance,
                        isAuto = true,
                        embeddingJson = LocalVectorEngine.serialize(vec)
                    )
                )
                added++
            }
        }
        if (added > 0) {
            ContextCache.invalidateForRoom(userId, roomId, ContextCacheDomain.MEMORY)
        }
        return added
    }

    private suspend fun getRoomRelationHintsForSpeaker(
        userId: Long,
        speaker: CharacterEntity,
        otherChars: List<CharacterEntity>,
        persona: PersonaEntity?,
        allRoomRels: List<CharacterRelationshipEntity>,
        visibleRoomMemories: List<MemoryEntity>,
        recentMessages: List<RoomChatMessageEntity>,
        compactForLocal: Boolean,
        sceneState: ScenePresenceState? = null
    ): List<String> = RelationshipPromptFormatter.buildRoomRelationHintsForSpeaker(
        speaker = speaker,
        otherCharacters = otherChars,
        persona = persona,
        allRelationships = allRoomRels,
        visibleRoomMemories = visibleRoomMemories,
        recentMessages = recentMessages,
        compactForLocal = compactForLocal,
        sceneState = sceneState
    )

    private suspend fun applyRoomTurnRelationshipEvolution(
        userId: Long,
        room: RoomEntity,
        messageId: Long,
        actorName: String,
        actorIsPersona: Boolean,
        actorCharacterId: Long?,
        allRoomChars: List<CharacterEntity>,
        persona: PersonaEntity?,
        messageText: String,
        recentMessages: List<RoomChatMessageEntity>,
        lastSpeakerName: String?,
        confirmedActiveResponders: Set<String> = emptySet(),
        eventTimestampMs: Long = System.currentTimeMillis(),
        sceneState: ScenePresenceState? = null
    ) {
        val presenceAssessment = RelationshipWitnessResolver.resolveScenePresence(
            actorName = actorName,
            recentMessages = recentMessages,
            allRoomCharacters = allRoomChars,
            persona = persona,
            confirmedActiveResponders = confirmedActiveResponders,
            eventTimestampMs = eventTimestampMs,
            eventMessageId = messageId,
            sceneState = sceneState
        )
        val extraction = RelationshipExtractor.extractDetailedFromRoomTurn(
            messageId = messageId,
            actorName = actorName,
            actorIsPersona = actorIsPersona,
            actorCharacterId = actorCharacterId,
            allRoomCharacters = allRoomChars,
            persona = persona,
            messageText = messageText,
            recentContext = recentMessages.takeLast(4).map { it.content },
            lastSpeakerName = lastSpeakerName,
            presentParticipantNames = presenceAssessment.confirmedWitnesses,
            nowMs = eventTimestampMs
        )
        val now = eventTimestampMs
        val events = extraction.confirmedEvents
        val charMap = allRoomChars.associateBy { it.id }

        if (events.isNotEmpty()) {
            // Group events by directed edge: recipient character (subject) evaluates actor!
            val groupedBySubject = events.filter { !it.targetIsPersona && it.targetCharacterId != null }
                .groupBy { it.targetCharacterId!! }
            for ((subjectCharId, charEvents) in groupedBySubject) {
                val subjectChar = charMap[subjectCharId] ?: continue
                val core = CharacterCoreBuilder.build(subjectChar)
                val emo = db.emotionDao().getForCharacter(userId, subjectCharId)

                val byActor = charEvents.groupBy { it.actorIsPersona to it.actorCharacterId }
                for ((actorKey, actorEvents) in byActor) {
                    val (fromPersona, fromCharId) = actorKey
                    val existing = if (fromPersona) {
                        findDirectedPersonaRelationship(userId, subjectCharId, persona?.id)
                    } else if (fromCharId != null && fromCharId > 0L) {
                        db.relationshipDao().getDirectedToCharacter(userId, subjectCharId, fromCharId)
                    } else null

                    val baseline = existing ?: RelationshipEngine.createOrganicNeutralBaseline(
                        userId = userId,
                        character = subjectChar,
                        targetType = if (fromPersona) RelationshipEngine.TARGET_PERSONA else RelationshipEngine.TARGET_CHARACTER,
                        relatedCharacterId = if (fromPersona) 0L else (fromCharId ?: 0L),
                        targetPersonaId = if (fromPersona) persona?.id else null,
                        nowMs = now
                    )
                    val actorLabel = actorEvents.first().actorName
                    val outcome = RelationshipUpdater.applyEvents(
                        current = baseline,
                        subject = subjectChar,
                        core = core,
                        emotion = emo,
                        events = actorEvents,
                        targetName = actorLabel,
                        nowMs = now
                    )
                    if (!outcome.wasModified) continue
                    if (existing == null) {
                        db.relationshipDao().insertCharacterRel(outcome.updated)
                    } else {
                        db.relationshipDao().updateCharacterRel(outcome.updated)
                    }

                    val notable = outcome.notableMemoryNote
                    if (notable != null && isAutoMemoryEnabled(userId)) {
                        val eventWitnesses = (outcome.appliedEvents.flatMap { it.witnessNames } + subjectChar.name).distinct()
                        val participantsCsv = eventWitnesses.joinToString(",")
                        val content = "Событие в комнате «${room.name}»: $notable".take(240)
                        val vec = LocalVectorEngine.embed(content)
                        val existingRoomMem = db.memoryDao().getForRoom(userId, room.id)
                        val dup = existingRoomMem.any {
                            LocalVectorEngine.cosineSimilarity(vec, LocalVectorEngine.deserializeOrCompute(it.embeddingJson, it.content)) >= 0.86f
                        }
                        if (!dup) {
                            db.memoryDao().insert(
                                MemoryEntity(
                                    userId = userId,
                                    roomId = room.id,
                                    characterId = subjectCharId,
                                    personaId = persona?.id,
                                    content = content,
                                    memoryType = MemoryType2.RELATIONAL.id,
                                    category = "relationship",
                                    importance = 0.78f,
                                    isAuto = true,
                                    reliability = MemoryReliability.EXPLICIT.id,
                                    sourceType = if (fromPersona) "user_message" else "character_experience",
                                    perspective = "shared",
                                    participantsCsv = participantsCsv,
                                    eventDate = now,
                                    embeddingJson = LocalVectorEngine.serialize(vec),
                                    updatedAt = now
                                )
                            )
                        }
                    }
                }
            }
        }

        // Hearsay isolation: store what a confirmed listener was TOLD as separate uncertain hearsay without hidden private details
        if (extraction.hearsayReports.isNotEmpty() && isAutoMemoryEnabled(userId)) {
            val existingRoomMem = db.memoryDao().getForRoom(userId, room.id)
            for (report in extraction.hearsayReports) {
                val recId = report.recipientCharacterId ?: continue
                val content = "Со слов ${report.informantName} [${report.epistemicStatus.id}/${report.classificationBasis}]: «${report.reportedContent}» (переданное сведение, лично не наблюдалось)".take(240)
                val vec = LocalVectorEngine.embed(content)
                val dup = existingRoomMem.any {
                    it.characterId == recId &&
                        LocalVectorEngine.cosineSimilarity(vec, LocalVectorEngine.deserializeOrCompute(it.embeddingJson, it.content)) >= 0.88f
                }
                if (!dup) {
                    db.memoryDao().insert(
                        MemoryEntity(
                            userId = userId,
                            roomId = room.id,
                            characterId = recId,
                            personaId = persona?.id,
                            content = content,
                            memoryType = MemoryType2.RELATIONAL.id,
                            category = "relationship",
                            importance = 0.52f,
                            isAuto = true,
                            reliability = MemoryReliability.UNCERTAIN.id,
                            sourceType = "hearsay",
                            perspective = "observed",
                            participantsCsv = "${report.informantName},${report.recipientName}",
                            eventDate = now,
                            embeddingJson = LocalVectorEngine.serialize(vec),
                            updatedAt = now
                        )
                    )
                }
            }
        }
    }

    suspend fun sendRoomMessage(
        userId: Long,
        roomId: Long,
        messageText: String,
        onUserMessagePersisted: (suspend () -> Unit)? = null
    ): Boolean {
        val user = db.userDao().getById(userId) ?: return false
        val room = db.roomDao().getById(roomId, userId) ?: return false
        val chars = db.characterDao().getByRoom(userId, roomId)
        val persona = user.activePersonaId?.let { db.personaDao().getById(it, userId) }
            ?: db.personaDao().getActive(userId)

        val recentBefore = db.roomChatDao().getRecentMessages(roomId, userId).reversed()
        val userDisplayName = persona?.name ?: user.displayName
        val userMsgTs = System.currentTimeMillis()
        var sceneState = getRoomScenePresenceState(userId, roomId, room.createdAt.takeIf { it > 0L } ?: userMsgTs)
        if (!sceneState.currentScene.isActive) {
            sceneState = saveRoomScenePresenceState(userId, roomId, ScenePresenceTracker.ensureActiveScene(sceneState, userMsgTs))
        }
        val insertedUserMsgId = db.roomChatDao().insert(
            RoomChatMessageEntity(
                roomId = roomId,
                userId = userId,
                senderType = "user",
                senderName = userDisplayName,
                avatar = persona?.avatar ?: user.avatar,
                content = messageText,
                timestamp = userMsgTs
            )
        )
        withContext(Dispatchers.Main) {
            onUserMessagePersisted?.invoke()
        }

        // Track explicit self-exit/enter strictly inside the active scene boundary
        sceneState = if (RelationshipWitnessResolver.isSelfDepartureMessage(messageText)) {
            recordRoomParticipantExit(userId, roomId, null, userDisplayName, userMsgTs, basis = "self_departure_turn")
        } else {
            recordRoomParticipantEnter(userId, roomId, null, userDisplayName, userMsgTs, basis = "user_turn_in_scene")
        }

        val activeSceneStartMs = sceneState.currentScene.startedAtMs
        val sceneRecentBefore = recentBefore.filter { it.timestamp > 0L && it.timestamp >= activeSceneStartMs }

        // Strict Epistemic Witness Isolation: NEVER infer scene presence from a character's name mentioned in text.
        // Only participants explicitly active inside the current scene boundary are treated as present at this event's timestamp.
        applyRoomTurnRelationshipEvolution(
            userId = userId,
            room = room,
            messageId = insertedUserMsgId,
            actorName = userDisplayName,
            actorIsPersona = true,
            actorCharacterId = null,
            allRoomChars = chars,
            persona = persona,
            messageText = messageText,
            recentMessages = sceneRecentBefore,
            lastSpeakerName = sceneRecentBefore.lastOrNull()?.senderName,
            confirmedActiveResponders = emptySet(),
            eventTimestampMs = userMsgTs,
            sceneState = sceneState
        )
        applyRoomGoalTurnLifecycle(
            userId = userId,
            persona = persona,
            userDisplayName = userDisplayName,
            messageId = insertedUserMsgId,
            actorName = userDisplayName,
            actorIsUser = true,
            allRoomChars = chars,
            messageText = messageText,
            eventTimestampMs = userMsgTs,
            sceneState = sceneState
        )

        if (!hasConfiguredAi(userId)) {
            val missingKeyProvider = db.llmProviderDao().getAll(userId).firstOrNull { provider ->
                !LlmRouter.isLocalKeylessUrl(provider.apiUrl) && !secureKeyStore.hasProviderApiKey(userId, provider.id)
            }
            if (missingKeyProvider != null) {
                throw IllegalStateException(
                    "Для провайдера «${missingKeyProvider.name}» не указан API-ключ. Откройте «ИИ-Роутер» и введите ключ."
                )
            }
            throw IllegalStateException(
                "Модель ИИ не подключена. Добавьте API-ключ провайдера в «ИИ-Роутере» или установите локальную модель в «Библиотеке моделей»."
            )
        }

        val allowNsfw = isNsfwEnabled(userId)
        val emotionsOn = isEmotionEngineEnabled(userId)
        val allRoomMemories = db.memoryDao().getForRoom(userId, roomId).filter { it.isEnabled }
        val roomLoreEntities = db.loreDao().getAll(userId)
            .filter { !it.isSecret && ((room.worldId != null && it.worldId == room.worldId) || it.roomId == roomId) }
            .sortedByDescending { it.importance }
            .take(6)
        val roomLore = roomLoreEntities.take(4).map { "${it.title}: ${it.content.take(220)}" }
        val exec = executorFor(userId)
        val roomNarrative = resolveNarrativeSettings(userId, null)
        val compactLocal = shouldUseCompactNarrativeForLocal()
        val roomBudgetProfile = resolveActiveBudgetProfile(userId, LlmTaskType.ROLEPLAY, 360)

        // Avoid forcing EVERY participant to speak simultaneously when the user addressed specific character(s).
        val responders = selectRoomResponders(chars, messageText)

        var usedSample = false
        val runningRecent = recentBefore.toMutableList()
        for (char in responders) {
            val otherChars = chars.filter { it.id != char.id }
            val otherNames = otherChars.map { it.name }
            val allRoomRels = db.relationshipDao().getAllForUser(userId)
            // Strict witness-level isolation for room memories: never expose events this character did not witness.
            val visibleRoomMemEntities = allRoomMemories
                .filter { MemoryRetriever.isWitnessOfMemory(it, char.id, char.name) }
            val roomSharedMem = visibleRoomMemEntities
                .take(6)
                .map { MemoryRetriever.formatMemoryBlockLine(it) }
            val roomMemoryEntities = findRelevantMemories(userId, char.id, messageText, limit = 6)
            val roomMemories = formatMemoryHints(roomMemoryEntities)
            val sceneRecentRunning = runningRecent.filter { it.timestamp > 0L && it.timestamp >= activeSceneStartMs }
            // Epistemically isolated relationship hints for the CURRENT speaker only
            val charFocusedRels = getRoomRelationHintsForSpeaker(
                userId = userId,
                speaker = char,
                otherChars = otherChars,
                persona = persona,
                allRoomRels = allRoomRels,
                visibleRoomMemories = visibleRoomMemEntities,
                recentMessages = sceneRecentRunning,
                compactForLocal = compactLocal,
                sceneState = sceneState
            )
            val worldCtx = buildWorldPromptContext(
                userId = userId,
                worldId = room.worldId ?: char.worldId,
                speakerCharacterId = char.id,
                includeWorldRelations = false
            )
            val emo = if (emotionsOn) getOrCreateEmotion(userId, char.id) else null
            val ownRecentReplies = runningRecent.asReversed()
                .filter { it.senderType == "character" && (it.characterId == char.id || it.senderName == char.name) }
                .map { sanitizeLlmOutputText(it.content) }
                .filter { it.isNotBlank() }
                .take(12)
            val latestPeerReplies = runningRecent.asReversed()
                .filter { it.senderType == "character" && it.characterId != char.id && it.senderName != char.name }
                .map { sanitizeLlmOutputText(it.content) }
                .filter { it.isNotBlank() }
                .take(4)
            val forbiddenPrivate = loadForbiddenPrivateFactsForCharacter(userId, char.id, char.name, roomId)
            val speakerGoalEntities = ensureCharacterGoalsSeeded(userId, char.id)
            val goalPromptCtx = buildRoomGoalContextForSpeaker(
                userId = userId,
                speaker = char,
                otherChars = otherChars,
                emotion = emo,
                allRoomRels = allRoomRels
            )
            val reply = aiRepository.generateRoomReply(
                character = char,
                persona = persona,
                roomName = room.name,
                roomDescription = room.description,
                recentMessages = runningRecent.toList(),
                memories = roomMemories,
                roomSharedMemories = roomSharedMem,
                otherCharacters = otherChars,
                characterRelationsSummary = charFocusedRels,
                emotionState = emo,
                userMessage = messageText,
                polzaApiKey = "",
                polzaModel = user.polzaModel,
                allowNsfw = allowNsfw,
                loreHints = roomLore,
                worldContext = worldCtx,
                narrativeSettings = roomNarrative,
                compactNarrativeForLocal = compactLocal,
                recentBotResponses = (ownRecentReplies + latestPeerReplies).distinct().take(16),
                repetitionGuardEnabled = true,
                forbiddenPrivateFacts = forbiddenPrivate,
                goalPromptContext = goalPromptCtx,
                executor = exec,
                userId = userId,
                roomId = roomId,
                sceneState = sceneState,
                memoryEntities = roomMemoryEntities,
                roomSharedMemoryEntities = visibleRoomMemEntities,
                loreEntities = roomLoreEntities,
                goalEntities = speakerGoalEntities,
                budgetProfile = roomBudgetProfile,
                developmentState = characterDevelopmentRepository.getOrSeedState(userId, char, 0L)
            )
            _lastContextInspection.value = reply.contextInspection
            if (reply.isSample) usedSample = true
            val cleanReply = sanitizeLlmOutputText(reply.text)
            val holdRoomState = reply.consistencyReport?.recommendedAction == ConsistencyAction.LEAVE_TO_USER
            if (emo != null && !holdRoomState) {
                val recentContextLines = runningRecent.takeLast(4).map { it.content }
                val shifted = EmotionAnalyzer.evaluateTurnShift(
                    current = emo,
                    userMessage = messageText,
                    botResponse = cleanReply,
                    character = char,
                    recentContext = recentContextLines,
                    otherCharacterNames = otherNames,
                    isGroupContext = true
                )
                val emoCheck = CharacterConsistencyValidator.validateStateTransition(
                    StateTransitionValidationRequest(
                        character = char,
                        versionIsConfirmed = true,
                        userMessage = messageText,
                        botResponse = cleanReply,
                        confirmedHistoryHints = recentContextLines,
                        currentEmotion = emo,
                        proposedEmotion = shifted
                    )
                )
                if (emoCheck.allowEmotionCommit) {
                    db.emotionDao().upsert(shifted)
                    ContextCache.invalidateForCharacter(userId, char.id, ContextCacheDomain.EMOTION)
                    val majorShift = kotlin.math.abs(shifted.irritation - emo.irritation) >= 8 ||
                        kotlin.math.abs(shifted.trust - emo.trust) >= 5 ||
                        kotlin.math.abs(shifted.affection - emo.affection) >= 5 ||
                        kotlin.math.abs(shifted.fear - emo.fear) >= 7
                    if (majorShift && isAutoMemoryEnabled(userId)) {
                        upsertAutoMemoryDeduplicated(
                            userId = userId,
                            characterId = char.id,
                            personaId = persona?.id,
                            content = "Изменение отношения/эмоций (${char.name}, комната «${room.name}»): «${shifted.moodLabel}» после «${messageText.take(90)}»",
                            memoryType = "RELATIONAL",
                            category = "relationship",
                            importance = 0.65f
                        )
                    }
                }
            }
            val botMsgTs = System.currentTimeMillis()
            val msgEntity = RoomChatMessageEntity(
                roomId = roomId,
                userId = userId,
                characterId = char.id,
                senderType = "character",
                senderName = char.name,
                avatar = char.avatar,
                content = cleanReply,
                timestamp = botMsgTs
            )
            val insertedBotMsgId = db.roomChatDao().insert(msgEntity)
            runningRecent.add(msgEntity.copy(id = insertedBotMsgId))

            val isCharSelfExit = RelationshipWitnessResolver.isSelfDepartureMessage(cleanReply)
            sceneState = if (isCharSelfExit) {
                recordRoomParticipantExit(userId, roomId, char.id, char.name, botMsgTs, basis = "self_departure_turn")
            } else {
                recordRoomParticipantEnter(userId, roomId, char.id, char.name, botMsgTs, basis = "active_turn_in_scene")
            }
            val sceneRecentNow = runningRecent.filter { it.timestamp > 0L && it.timestamp >= activeSceneStartMs }

            if (!holdRoomState) {
                applyRoomTurnRelationshipEvolution(
                    userId = userId,
                    room = room,
                    messageId = insertedBotMsgId,
                    actorName = char.name,
                    actorIsPersona = false,
                    actorCharacterId = char.id,
                    allRoomChars = chars,
                    persona = persona,
                    messageText = cleanReply,
                    recentMessages = sceneRecentNow,
                    lastSpeakerName = sceneRecentNow.dropLast(1).lastOrNull()?.senderName,
                    confirmedActiveResponders = if (isCharSelfExit) emptySet() else setOf(char.name),
                    eventTimestampMs = botMsgTs,
                    sceneState = sceneState
                )
                applyRoomGoalTurnLifecycle(
                    userId = userId,
                    persona = persona,
                    userDisplayName = userDisplayName,
                    messageId = insertedBotMsgId,
                    actorName = char.name,
                    actorIsUser = false,
                    allRoomChars = chars,
                    messageText = cleanReply,
                    eventTimestampMs = botMsgTs,
                    sceneState = sceneState
                )
            }
        }
        return usedSample
    }

    private fun selectRoomResponders(chars: List<CharacterEntity>, messageText: String): List<CharacterEntity> {
        if (chars.size <= 1) return chars
        val low = messageText.lowercase()
        val addressedAll = Regex("(?:^|[\\s,.!?])(?:все|оба|обе|ребята|друзья|вы\\s+все|всем)(?:$|[\\s,.!?])").containsMatchIn(low)
        if (addressedAll) return chars
        val explicitlyMentioned = chars.filter { ch ->
            val n = ch.name.trim().lowercase()
            n.length >= 2 && low.contains(n)
        }
        return if (explicitlyMentioned.isNotEmpty()) explicitlyMentioned else chars
    }

    suspend fun runRoomAutoTurn(userId: Long, roomId: Long): Boolean {
        val user = db.userDao().getById(userId) ?: return false
        val room = db.roomDao().getById(roomId, userId) ?: return false
        val chars = db.characterDao().getByRoom(userId, roomId)
        if (chars.isEmpty()) return false
        val persona = user.activePersonaId?.let { db.personaDao().getById(it, userId) }
            ?: db.personaDao().getActive(userId)

        val recentDesc = db.roomChatDao().getRecentMessages(roomId, userId)
        val recentBefore = recentDesc.reversed()
        val nowSceneTs = System.currentTimeMillis()
        var sceneState = getRoomScenePresenceState(userId, roomId, room.createdAt.takeIf { it > 0L } ?: nowSceneTs)
        if (!sceneState.currentScene.isActive) {
            sceneState = saveRoomScenePresenceState(userId, roomId, ScenePresenceTracker.ensureActiveScene(sceneState, nowSceneTs))
        }
        val activeSceneStartMs = sceneState.currentScene.startedAtMs
        val sceneRecentBefore = recentBefore.filter { it.timestamp > 0L && it.timestamp >= activeSceneStartMs }
        val lastCharMsg = recentDesc.firstOrNull { it.characterId != null }
        val lastIdx = chars.indexOfFirst { it.id == lastCharMsg?.characterId }
        val nextChar = chars[(lastIdx + 1) % chars.size]

        val contextPrompt = recentBefore.lastOrNull()?.let {
            "Продолжи живой диалог в комнате «${room.name}», отреагируй на реплику ${it.senderName}: «${it.content.take(160)}» (преследуй свою цель, взаимодействуй с другими участниками)."
        } ?: "Начни живой разговор в комнате «${room.name}» с другими участниками согласно своей цели."

        val compactLocal = shouldUseCompactNarrativeForLocal()
        val roomMemoryEntities = findRelevantMemories(userId, nextChar.id, contextPrompt, limit = 6)
        val roomMemories = formatMemoryHints(roomMemoryEntities)
        val visibleRoomMemEntities = db.memoryDao().getForRoom(userId, roomId)
            .filter { it.isEnabled && MemoryRetriever.isWitnessOfMemory(it, nextChar.id, nextChar.name) }
        val roomSharedMem = visibleRoomMemEntities
            .take(6)
            .map { MemoryRetriever.formatMemoryBlockLine(it) }
        val roomLoreEntities = db.loreDao().getAll(userId)
            .filter { !it.isSecret && ((room.worldId != null && it.worldId == room.worldId) || it.roomId == roomId) }
            .sortedByDescending { it.importance }
            .take(6)
        val roomLore = roomLoreEntities.take(4).map { "${it.title}: ${it.content.take(220)}" }
        val otherChars = chars.filter { it.id != nextChar.id }
        val allRoomRels = db.relationshipDao().getAllForUser(userId)
        val roomRels = getRoomRelationHintsForSpeaker(
            userId = userId,
            speaker = nextChar,
            otherChars = otherChars,
            persona = persona,
            allRoomRels = allRoomRels,
            visibleRoomMemories = visibleRoomMemEntities,
            recentMessages = sceneRecentBefore,
            compactForLocal = compactLocal,
            sceneState = sceneState
        )
        val worldCtx = buildWorldPromptContext(
            userId = userId,
            worldId = room.worldId ?: nextChar.worldId,
            speakerCharacterId = nextChar.id,
            includeWorldRelations = false
        )
        val emotionsOn = isEmotionEngineEnabled(userId)
        val emo = if (emotionsOn) getOrCreateEmotion(userId, nextChar.id) else null

        val ownRecentAutoReplies = recentBefore
            .filter { it.characterId == nextChar.id }
            .map { it.content }
            .takeLast(6)
        val latestPeerAutoReplies = recentBefore
            .filter { it.senderType == "character" && it.characterId != nextChar.id }
            .map { it.content }
            .takeLast(4)

        val forbiddenPrivate = loadForbiddenPrivateFactsForCharacter(userId, nextChar.id, nextChar.name, roomId)
        val autoGoalEntities = ensureCharacterGoalsSeeded(userId, nextChar.id)
        val autoGoalPromptCtx = buildRoomGoalContextForSpeaker(
            userId = userId,
            speaker = nextChar,
            otherChars = otherChars,
            emotion = emo,
            allRoomRels = allRoomRels
        )
        val lastActualLine = recentBefore.lastOrNull()?.content.orEmpty()
        val roomBudgetProfile = resolveActiveBudgetProfile(userId, LlmTaskType.ROLEPLAY, 360)
        val reply = aiRepository.generateRoomReply(
            character = nextChar,
            persona = persona,
            roomName = room.name,
            roomDescription = room.description,
            recentMessages = recentBefore,
            memories = roomMemories,
            roomSharedMemories = roomSharedMem,
            otherCharacters = otherChars,
            characterRelationsSummary = roomRels,
            emotionState = emo,
            userMessage = contextPrompt,
            polzaApiKey = "",
            polzaModel = user.polzaModel,
            allowNsfw = isNsfwEnabled(userId),
            loreHints = roomLore,
            worldContext = worldCtx,
            narrativeSettings = resolveNarrativeSettings(userId, null),
            compactNarrativeForLocal = compactLocal,
            recentBotResponses = (ownRecentAutoReplies + latestPeerAutoReplies).distinct().take(10),
            repetitionGuardEnabled = true,
            forbiddenPrivateFacts = forbiddenPrivate,
            goalPromptContext = autoGoalPromptCtx,
            executor = executorFor(userId),
            userId = userId,
            roomId = roomId,
            sceneState = sceneState,
            memoryEntities = roomMemoryEntities,
            roomSharedMemoryEntities = visibleRoomMemEntities,
            loreEntities = roomLoreEntities,
            goalEntities = autoGoalEntities,
            budgetProfile = roomBudgetProfile,
            developmentState = characterDevelopmentRepository.getOrSeedState(userId, nextChar, 0L)
        )
        _lastContextInspection.value = reply.contextInspection
        val cleanAutoReply = sanitizeLlmOutputText(reply.text)
        val holdAutoRoomState = reply.consistencyReport?.recommendedAction == ConsistencyAction.LEAVE_TO_USER
        if (emo != null && !holdAutoRoomState) {
            // Evaluate emotion shift against the actual scene dialogue, never the system directive prompt.
            val recentLines = recentBefore.takeLast(4).map { it.content }
            val shifted = EmotionAnalyzer.evaluateTurnShift(
                current = emo,
                userMessage = lastActualLine,
                botResponse = cleanAutoReply,
                character = nextChar,
                recentContext = recentLines,
                otherCharacterNames = otherChars.map { it.name },
                isGroupContext = true
            )
            val emoCheck = CharacterConsistencyValidator.validateStateTransition(
                StateTransitionValidationRequest(
                    character = nextChar,
                    versionIsConfirmed = true,
                    userMessage = lastActualLine,
                    botResponse = cleanAutoReply,
                    confirmedHistoryHints = recentLines,
                    currentEmotion = emo,
                    proposedEmotion = shifted
                )
            )
            if (emoCheck.allowEmotionCommit) {
                db.emotionDao().upsert(shifted)
                ContextCache.invalidateForCharacter(userId, nextChar.id, ContextCacheDomain.EMOTION)
            }
        }
        val autoMsgTs = System.currentTimeMillis()
        val autoMsgEntity = RoomChatMessageEntity(
            roomId = roomId,
            userId = userId,
            characterId = nextChar.id,
            senderType = "character",
            senderName = nextChar.name,
            avatar = nextChar.avatar,
            content = cleanAutoReply,
            timestamp = autoMsgTs
        )
        val autoMsgId = db.roomChatDao().insert(autoMsgEntity)
        val isAutoSelfExit = RelationshipWitnessResolver.isSelfDepartureMessage(cleanAutoReply)
        sceneState = if (isAutoSelfExit) {
            recordRoomParticipantExit(userId, roomId, nextChar.id, nextChar.name, autoMsgTs, basis = "self_departure_turn")
        } else {
            recordRoomParticipantEnter(userId, roomId, nextChar.id, nextChar.name, autoMsgTs, basis = "active_turn_in_scene")
        }
        val sceneRecentAfter = (sceneRecentBefore + autoMsgEntity.copy(id = autoMsgId))
        if (!holdAutoRoomState) {
            applyRoomTurnRelationshipEvolution(
                userId = userId,
                room = room,
                messageId = autoMsgId,
                actorName = nextChar.name,
                actorIsPersona = false,
                actorCharacterId = nextChar.id,
                allRoomChars = chars,
                persona = persona,
                messageText = cleanAutoReply,
                recentMessages = sceneRecentAfter,
                lastSpeakerName = sceneRecentBefore.lastOrNull()?.senderName,
                confirmedActiveResponders = if (isAutoSelfExit) emptySet() else setOf(nextChar.name),
                eventTimestampMs = autoMsgTs,
                sceneState = sceneState
            )
            applyRoomGoalTurnLifecycle(
                userId = userId,
                persona = persona,
                userDisplayName = persona?.name ?: user.displayName,
                messageId = autoMsgId,
                actorName = nextChar.name,
                actorIsUser = false,
                allRoomChars = chars,
                messageText = cleanAutoReply,
                eventTimestampMs = autoMsgTs,
                sceneState = sceneState
            )
        }
        return true
    }

    // ============================================
    // CHARACTER CHAT, BRANCHING, REWIND, TRIGGERS & ARCHIVES
    // ============================================
    fun observeAllChatsForUser(userId: Long): Flow<List<ChatHistoryEntity>> = db.chatDao().observeAllForUser(userId)

    suspend fun ensureGreetingInserted(userId: Long, characterId: Long) {
        val history = db.chatDao().getHistory(userId, characterId, 0L)
        if (history.isEmpty()) {
            val character = db.characterDao().getById(characterId, userId)
            val greeting = character?.greeting?.let { sanitizeLlmOutputText(it) }?.takeIf { it.isNotBlank() }
            if (greeting != null) {
                db.chatDao().insert(
                    ChatHistoryEntity(
                        userId = userId,
                        characterId = characterId,
                        branchId = 0L,
                        userMessage = "",
                        botResponse = greeting,
                        timestamp = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun observeResponseVersions(userId: Long, characterId: Long, branchId: Long = 0L): Flow<List<ResponseVersionEntity>> =
        db.responseVersionDao().observeForCharacterBranch(userId, characterId, branchId)

    private suspend fun loadRecentBotResponses(
        userId: Long,
        characterId: Long,
        branchId: Long,
        historyBefore: List<ChatHistoryEntity>,
        excludeEntryId: Long? = null
    ): List<String> {
        val tracked = db.repetitionHistoryDao().getRecent(userId, characterId, branchId, limit = 20)
            .filter { excludeEntryId == null || it.entryId != excludeEntryId }
            .map { it.responseText }
            .filter { it.isNotBlank() }
        if (tracked.isNotEmpty()) return tracked
        return historyBefore.reversed()
            .filter { excludeEntryId == null || it.id != excludeEntryId }
            .map { it.botResponse }
            .filter { it.isNotBlank() }
            .take(20)
    }

    private suspend fun recordRepetitionHistory(
        userId: Long,
        characterId: Long,
        branchId: Long,
        entryId: Long,
        text: String
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        db.repetitionHistoryDao().deleteForEntry(entryId, userId)
        val features = RepetitionGuard.extractFeatures(clean)
        db.repetitionHistoryDao().insert(
            RepetitionHistoryEntity(
                userId = userId,
                characterId = characterId,
                branchId = branchId,
                entryId = entryId,
                responseText = clean,
                sentencesJson = RepetitionGuard.encodeStringList(features.sentences),
                actionsJson = RepetitionGuard.encodeStringList(features.actions),
                emotionsJson = RepetitionGuard.encodeStringList(features.emotions),
                openingsJson = RepetitionGuard.encodeStringList(features.openings),
                createdAt = System.currentTimeMillis()
            )
        )
        db.repetitionHistoryDao().pruneOld(userId, characterId, branchId, keepCount = 40)
    }

    private suspend fun saveResponseVersionAndSync(
        userId: Long,
        entry: ChatHistoryEntity,
        content: String,
        repetitionScore: Float,
        modelInfo: String
    ): ResponseVersionEntity {
        val cleanContent = sanitizeLlmOutputText(content)
        val existingVersions = db.responseVersionDao().getForEntry(entry.id, userId)
        if (ResponseVersioningLogic.shouldPreserveLegacyVersion(existingVersions, entry.botResponse)) {
            // Preserve legacy pre-v9 reply as version 1 before saving the regenerated variant
            db.responseVersionDao().insert(
                ResponseVersionEntity(
                    entryId = entry.id,
                    userId = userId,
                    characterId = entry.characterId,
                    branchId = entry.branchId,
                    versionNumber = 1,
                    content = sanitizeLlmOutputText(entry.botResponse),
                    isActive = false,
                    repetitionScore = 0f,
                    modelInfo = "legacy",
                    createdAt = entry.timestamp
                )
            )
        }
        val nextNum = ResponseVersioningLogic.nextVersionNumber(
            db.responseVersionDao().getMaxVersionNumber(entry.id, userId)
        )
        val newId = db.responseVersionDao().insert(
            ResponseVersionEntity(
                entryId = entry.id,
                userId = userId,
                characterId = entry.characterId,
                branchId = entry.branchId,
                versionNumber = nextNum,
                content = cleanContent,
                isActive = true,
                repetitionScore = repetitionScore,
                modelInfo = modelInfo,
                createdAt = System.currentTimeMillis()
            )
        )
        db.responseVersionDao().setActiveVersion(entry.id, userId, newId)
        // Never overwrite entry.timestamp when regenerating/saving versions, so chronological order stays intact
        db.chatDao().update(ResponseVersioningLogic.applyUpdatedResponsePreservingOrder(entry, cleanContent))
        return ResponseVersionEntity(
            id = newId,
            entryId = entry.id,
            userId = userId,
            characterId = entry.characterId,
            branchId = entry.branchId,
            versionNumber = nextNum,
            content = cleanContent,
            isActive = true,
            repetitionScore = repetitionScore,
            modelInfo = modelInfo
        )
    }

    private suspend fun restoreTurnBaselineState(
        userId: Long,
        characterId: Long,
        entryId: Long,
        baseline: TurnStateSnapshot
    ) {
        baseline.preEmotion?.let { db.emotionDao().upsert(it) }
        val preRel = baseline.preRelationship
        if (preRel != null) {
            if (preRel.id > 0L) {
                db.relationshipDao().updateCharacterRel(preRel)
            } else {
                db.relationshipDao().insertCharacterRel(preRel)
            }
        }
        val currentGoals = getCharacterGoals(userId, characterId)
        val baselineIds = baseline.preGoals.map { it.id }.toSet()
        val entryMarker = "chat:$entryId:"
        currentGoals.filter {
            it.id !in baselineIds &&
                !it.isManualOverride &&
                it.epistemicOrigin != "USER_DEFINED" &&
                it.appliedEventKeysCsv.contains(entryMarker)
        }.forEach { created ->
            db.goalDao().deleteById(created.id, userId)
        }
        baseline.preGoals.forEach { db.goalDao().update(it) }
        db.memoryDao().deleteAutoForEntry(entryId, userId)
    }

    private suspend fun restoreVersionSnapshotState(
        userId: Long,
        characterId: Long,
        entryId: Long,
        baseline: TurnStateSnapshot?,
        versionSnap: TurnStateSnapshot
    ) {
        if (baseline != null) {
            restoreTurnBaselineState(userId, characterId, entryId, baseline)
        } else {
            db.memoryDao().deleteAutoForEntry(entryId, userId)
        }
        versionSnap.resultEmotion?.let { db.emotionDao().upsert(it) }
        versionSnap.resultRelationship?.let { rel ->
            if (rel.id > 0L) {
                db.relationshipDao().updateCharacterRel(rel)
            } else {
                db.relationshipDao().insertCharacterRel(rel)
            }
        }
        if (versionSnap.resultGoals.isNotEmpty()) {
            val currentGoals = getCharacterGoals(userId, characterId)
            val currentIds = currentGoals.map { it.id }.toSet()
            val targetIds = versionSnap.resultGoals.map { it.id }.toSet()
            val entryMarker = "chat:$entryId:"
            currentGoals.filter {
                it.id !in targetIds &&
                    !it.isManualOverride &&
                    it.epistemicOrigin != "USER_DEFINED" &&
                    it.appliedEventKeysCsv.contains(entryMarker)
            }.forEach { extra ->
                db.goalDao().deleteById(extra.id, userId)
            }
            versionSnap.resultGoals.forEach { g ->
                if (g.id in currentIds) db.goalDao().update(g) else db.goalDao().insert(g)
            }
        }
        if (versionSnap.resultMemories.isNotEmpty()) {
            versionSnap.resultMemories.forEach { mem ->
                db.memoryDao().insert(mem.copy(id = 0L, userId = userId, sourceEntryId = entryId))
            }
        }
    }

    /**
     * Explicitly confirms a response version held back for user review (LEAVE_TO_USER),
     * re-validating every emotion, relationship, goal, and memory change through
     * [CharacterConsistencyValidator.validateStateTransition] and guaranteeing idempotency.
     */
    suspend fun confirmResponseVersion(
        userId: Long,
        entryId: Long,
        versionId: Long
    ): Boolean {
        val entry = db.chatDao().getById(entryId, userId) ?: return false
        val versions = db.responseVersionDao().getForEntry(entryId, userId)
        val target = versions.firstOrNull { it.id == versionId } ?: return false
        val confirmKey = ConsistencySnapshotKinds.confirmEventKey(entryId, versionId)

        // Idempotency guard: never re-apply state mutations for an already confirmed version
        if (ConsistencyStateGuard.hasEventBeenApplied(userId, confirmKey)) {
            val cleanExisting = sanitizeLlmOutputText(target.content)
            db.responseVersionDao().setActiveVersion(entryId, userId, target.id)
            db.chatDao().update(ResponseVersioningLogic.applyUpdatedResponsePreservingOrder(entry, cleanExisting))
            return true
        }

        val cleanContent = sanitizeLlmOutputText(target.content)
        val character = db.characterDao().getById(entry.characterId, userId) ?: return false
        if (If10AssistantGuide.isSystemIf10Guide(character)) {
            db.responseVersionDao().setActiveVersion(entryId, userId, target.id)
            db.chatDao().update(ResponseVersioningLogic.applyUpdatedResponsePreservingOrder(entry, cleanContent))
            return true
        }
        val user = db.userDao().getById(userId)
        val persona = entry.personaId?.let { db.personaDao().getById(it, userId) }
        val speakerName = persona?.name ?: user?.displayName ?: "Пользователь"
        val historyBefore = db.chatDao().getHistory(userId, entry.characterId, entry.branchId)
            .filter { it.id < entryId }
        val recentContext = historyBefore.takeLast(4)
            .flatMap { listOf(it.userMessage, it.botResponse) }
            .filter { it.isNotBlank() }

        val pending = ConsistencyStateGuard.getPendingDurable(userId, entry.characterId, entryId, versionId)
        val fallbackBaseline = TurnStateSnapshot(
            userId = userId,
            characterId = character.id,
            entryId = entryId,
            versionId = null,
            isConfirmed = false,
            preEmotion = pending?.preEmotion ?: if (isEmotionEngineEnabled(userId)) getOrCreateEmotion(userId, character.id) else null,
            preRelationship = pending?.preRelationship ?: findDirectedPersonaRelationship(userId, character.id, persona?.id),
            preGoals = pending?.preGoals?.ifEmpty { getCharacterGoals(userId, character.id) } ?: getCharacterGoals(userId, character.id)
        )
        val baseline = ConsistencyStateGuard.persistBaselineIfAbsent(fallbackBaseline)

        // Start cleanly from the turn baseline so no mutation from another version leaks into confirmation
        restoreTurnBaselineState(userId, character.id, entryId, baseline)
        db.responseVersionDao().setActiveVersion(entryId, userId, target.id)
        db.chatDao().update(ResponseVersioningLogic.applyUpdatedResponsePreservingOrder(entry, cleanContent))

        applyValidatedTurnState(
            userId = userId,
            character = character,
            persona = persona,
            speakerName = speakerName,
            entryId = entryId,
            versionId = versionId,
            userMessage = entry.userMessage,
            botResponse = cleanContent,
            recentContext = recentContext,
            baseline = baseline,
            emotionOverrideProposed = pending?.pendingEmotion,
            includeRelationshipEvolution = entry.userMessage.isNotBlank(),
            includeEmotionMemoryNote = true
        )
        ConsistencyStateGuard.discardPendingDurable(userId, entry.characterId, entryId, versionId)
        ContextCache.invalidateForCharacter(userId, character.id, ContextCacheDomain.ALL)
        return true
    }

    private suspend fun rollbackCommittedSnapshotIfPresent(
        userId: Long,
        characterId: Long,
        entryId: Long
    ) {
        val baseline = ConsistencyStateGuard.getBaselineDurable(userId, characterId, entryId)
        if (baseline != null) {
            restoreTurnBaselineState(userId, characterId, entryId, baseline)
            return
        }
        val snap = ConsistencyStateGuard.consumeCommittedSnapshot(userId, characterId, entryId) ?: return
        restoreTurnBaselineState(userId, characterId, entryId, snap)
    }

    suspend fun switchResponseVersion(
        userId: Long,
        entryId: Long,
        versionId: Long
    ): VersionSwitchResult? {
        val entry = db.chatDao().getById(entryId, userId) ?: return null
        val versions = db.responseVersionDao().getForEntry(entryId, userId)
        val target = versions.firstOrNull { it.id == versionId } ?: return null
        val cleanContent = sanitizeLlmOutputText(target.content)

        db.responseVersionDao().setActiveVersion(entryId, userId, target.id)
        db.chatDao().update(ResponseVersioningLogic.applyUpdatedResponsePreservingOrder(entry, cleanContent))
        recordRepetitionHistory(userId, entry.characterId, entry.branchId, entryId, cleanContent)

        val character = db.characterDao().getById(entry.characterId, userId)
        if (character != null && !If10AssistantGuide.isSystemIf10Guide(character)) {
            val user = db.userDao().getById(userId)
            val persona = entry.personaId?.let { db.personaDao().getById(it, userId) }
            val speakerName = persona?.name ?: user?.displayName ?: "Пользователь"
            val baseline = ConsistencyStateGuard.getBaselineDurable(userId, entry.characterId, entryId)
            val targetIsPending = ConsistencyStateGuard.hasPendingForVersion(userId, entry.characterId, entryId, target.id)
            val targetState = ConsistencyStateGuard.getVersionStateDurable(userId, entry.characterId, entryId, target.id)

            when {
                // Unconfirmed draft version: keep world state strictly at turn baseline until user confirms!
                targetIsPending -> {
                    if (baseline != null) {
                        restoreTurnBaselineState(userId, entry.characterId, entryId, baseline)
                    } else {
                        db.memoryDao().deleteAutoForEntry(entryId, userId)
                    }
                }
                // Confirmed version with recorded per-version snapshot: restore exact emotion/rel/goals/memories!
                targetState != null -> {
                    restoreVersionSnapshotState(
                        userId = userId,
                        characterId = entry.characterId,
                        entryId = entryId,
                        baseline = baseline,
                        versionSnap = targetState
                    )
                }
                // Legacy version without a saved snapshot: reset to baseline and recompute through validateStateTransition
                else -> {
                    val effectiveBaseline = baseline ?: ConsistencyStateGuard.persistBaselineIfAbsent(
                        TurnStateSnapshot(
                            userId = userId,
                            characterId = character.id,
                            entryId = entryId,
                            versionId = null,
                            isConfirmed = false,
                            preEmotion = if (isEmotionEngineEnabled(userId)) getOrCreateEmotion(userId, character.id) else null,
                            preRelationship = findDirectedPersonaRelationship(userId, character.id, persona?.id),
                            preGoals = getCharacterGoals(userId, character.id)
                        )
                    )
                    restoreTurnBaselineState(userId, character.id, entryId, effectiveBaseline)
                    val historyBefore = db.chatDao().getHistory(userId, entry.characterId, entry.branchId)
                        .filter { it.id < entryId }
                    val recentContext = historyBefore.takeLast(4)
                        .flatMap { listOf(it.userMessage, it.botResponse) }
                        .filter { it.isNotBlank() }
                    applyValidatedTurnState(
                        userId = userId,
                        character = character,
                        persona = persona,
                        speakerName = speakerName,
                        entryId = entryId,
                        versionId = target.id,
                        userMessage = entry.userMessage,
                        botResponse = cleanContent,
                        recentContext = recentContext,
                        baseline = effectiveBaseline,
                        includeRelationshipEvolution = entry.userMessage.isNotBlank(),
                        includeEmotionMemoryNote = true
                    )
                }
            }
        }

        ContextCache.invalidateForCharacter(userId, entry.characterId, ContextCacheDomain.ALL)
        val hasSubsequent = ResponseVersioningLogic.hasSubsequentDialogue(
            db.chatDao().getHistory(userId, entry.characterId, entry.branchId),
            entryId
        )
        return VersionSwitchResult(
            activeContent = cleanContent,
            versionNumber = target.versionNumber,
            totalVersions = versions.size,
            hasSubsequentMessages = hasSubsequent
        )
    }

    suspend fun deleteResponseVersion(
        userId: Long,
        entryId: Long,
        versionId: Long
    ): Boolean {
        val entry = db.chatDao().getById(entryId, userId) ?: return false
        val versions = db.responseVersionDao().getForEntry(entryId, userId)
        if (versions.size <= 1) return false
        val target = versions.firstOrNull { it.id == versionId } ?: return false
        val fallback = ResponseVersioningLogic.selectFallbackAfterDelete(versions, versionId)
        ConsistencyStateGuard.deleteVersionDurable(userId, entry.characterId, entryId, versionId)
        db.responseVersionDao().deleteById(versionId, userId)

        if (target.isActive && fallback != null) {
            switchResponseVersion(userId, entryId, fallback.id)
        }
        return true
    }

    suspend fun deleteChatMessage(userId: Long, messageId: Long, isBot: Boolean) {
        val entry = db.chatDao().getById(messageId, userId) ?: return
        if (isBot) {
            ConsistencyStateGuard.deleteEntryDurable(userId, entry.characterId, messageId)
            db.responseVersionDao().deleteForEntry(messageId, userId)
            db.repetitionHistoryDao().deleteForEntry(messageId, userId)
            db.memoryDao().deleteAutoForEntry(messageId, userId)
            characterDevelopmentRepository.deleteEntryArtifacts(userId, entry.characterId, entry.branchId, messageId)
            if (entry.userMessage.isBlank()) {
                db.chatDao().deleteById(messageId, userId)
            } else {
                db.chatDao().update(entry.copy(botResponse = ""))
            }
        } else {
            if (entry.botResponse.isBlank()) {
                ConsistencyStateGuard.deleteEntryDurable(userId, entry.characterId, messageId)
                db.responseVersionDao().deleteForEntry(messageId, userId)
                db.repetitionHistoryDao().deleteForEntry(messageId, userId)
                db.memoryDao().deleteAutoForEntry(messageId, userId)
                db.chatDao().deleteById(messageId, userId)
            } else {
                db.chatDao().update(entry.copy(userMessage = ""))
            }
        }
    }

    suspend fun deleteRoomMessage(userId: Long, messageId: Long) {
        db.roomChatDao().deleteById(messageId, userId)
    }

    fun observeChatHistory(userId: Long, characterId: Long, branchId: Long = 0L): Flow<List<ChatHistoryEntity>> =
        db.chatDao().observeHistory(userId, characterId, branchId)

    fun observeSavedArchives(userId: Long, characterId: Long): Flow<List<SavedChatArchiveEntity>> =
        db.chatDao().observeArchives(userId, characterId)

    fun observeBranches(userId: Long, characterId: Long): Flow<List<ChatBranchEntity>> =
        db.chatBranchDao().observeForCharacter(userId, characterId)

    suspend fun createBranchFromEntry(
        userId: Long,
        characterId: Long,
        branchName: String,
        fromBranchId: Long,
        forkedFromEntryId: Long?
    ): Long {
        val newBranchId = db.chatBranchDao().insert(
            ChatBranchEntity(
                userId = userId,
                characterId = characterId,
                name = branchName.trim().ifBlank { "Ветка" },
                parentBranchId = fromBranchId,
                forkedFromEntryId = forkedFromEntryId
            )
        )
        val sourceEntries = db.chatDao().getHistory(userId, characterId, fromBranchId)
        val copied = if (forkedFromEntryId != null) {
            sourceEntries.filter { it.id <= forkedFromEntryId }
        } else {
            sourceEntries
        }
        copied.forEach { entry ->
            val newEntryId = db.chatDao().insert(
                entry.copy(id = 0L, branchId = newBranchId)
            )
            if (entry.botResponse.isNotBlank()) {
                db.responseVersionDao().insert(
                    ResponseVersionEntity(
                        entryId = newEntryId,
                        userId = userId,
                        characterId = characterId,
                        branchId = newBranchId,
                        versionNumber = 1,
                        content = entry.botResponse,
                        isActive = true,
                        createdAt = entry.timestamp
                    )
                )
            }
        }
        characterDevelopmentRepository.cloneBranchState(userId, characterId, fromBranchId, newBranchId)
        return newBranchId
    }

    suspend fun deleteBranch(userId: Long, characterId: Long, branchId: Long) {
        if (branchId == 0L) return
        db.chatDao().getHistory(userId, characterId, branchId).forEach { entry ->
            ConsistencyStateGuard.deleteEntryDurable(userId, characterId, entry.id)
        }
        db.responseVersionDao().deleteForBranch(userId, characterId, branchId)
        db.repetitionHistoryDao().deleteForBranch(userId, characterId, branchId)
        characterDevelopmentRepository.deleteBranchState(userId, characterId, branchId)
        db.chatDao().clearBranch(characterId, userId, branchId)
        db.chatBranchDao().deleteById(branchId, userId)
    }

    suspend fun rewindChatToEntry(userId: Long, characterId: Long, branchId: Long, entryId: Long) {
        val toRemove = db.chatDao().getHistory(userId, characterId, branchId).filter { it.id > entryId }
        toRemove.forEach { removed ->
            ConsistencyStateGuard.deleteEntryDurable(userId, characterId, removed.id)
            db.responseVersionDao().deleteForEntry(removed.id, userId)
            db.repetitionHistoryDao().deleteForEntry(removed.id, userId)
            db.memoryDao().deleteAutoForEntry(removed.id, userId)
        }
        characterDevelopmentRepository.rewindAfterEntry(userId, characterId, branchId, entryId)
        db.chatDao().rewindAfter(userId, characterId, branchId, entryId)
    }

    fun observeTriggers(userId: Long): Flow<List<ChatTriggerEntity>> = db.chatTriggerDao().observeAll(userId)

    suspend fun saveTrigger(trigger: ChatTriggerEntity): Long = db.chatTriggerDao().insert(trigger)

    suspend fun deleteTrigger(id: Long, userId: Long) = db.chatTriggerDao().deleteById(id, userId)

    suspend fun sendChatMessage(
        userId: Long,
        characterId: Long,
        branchId: Long = 0L,
        personaId: Long?,
        userMessage: String,
        mode: String,
        temperature: Float,
        maxTokens: Int,
        onStreamChunk: (suspend (String) -> Unit)? = null,
        onUserMessagePersisted: (suspend () -> Unit)? = null
    ): ChatTurnOutcome {
        val user = db.userDao().getById(userId) ?: throw IllegalStateException("Пользователь не найден")
        val character = db.characterDao().getById(characterId, userId)
            ?: throw IllegalStateException("Персонаж не найден")
        val persona = personaId?.let { db.personaDao().getById(it, userId) }
            ?: user.activePersonaId?.let { db.personaDao().getById(it, userId) }

        val triggers = db.chatTriggerDao().getApplicable(userId, characterId)
        var sanitizedUserMsg = userMessage
        val warnedWords = mutableListOf<String>()
        for (t in triggers) {
            val word = t.word.trim()
            if (word.isEmpty()) continue
            if (sanitizedUserMsg.contains(word, ignoreCase = true)) {
                when (t.action) {
                    "block" -> throw IllegalArgumentException("Сообщение содержит запрещённое слово: «$word»")
                    "replace" -> {
                        val rep = t.replacement.ifBlank { "***" }
                        sanitizedUserMsg = sanitizedUserMsg.replace(Regex(Regex.escape(word), RegexOption.IGNORE_CASE), rep)
                    }
                    "warn" -> warnedWords.add(word)
                }
            }
        }

        val historyBefore = db.chatDao().getHistory(userId, characterId, branchId)
        val draftEntry = ChatHistoryEntity(
            userId = userId,
            characterId = characterId,
            personaId = persona?.id,
            userMessage = sanitizedUserMsg,
            botResponse = "",
            branchId = branchId,
            timestamp = System.currentTimeMillis()
        )
        val insertedId = db.chatDao().insert(draftEntry)
        withContext(Dispatchers.Main) {
            onUserMessagePersisted?.invoke()
        }

        val isGuide = If10AssistantGuide.isSystemIf10Guide(character)
        val recalledEntities = if (isGuide) emptyList() else findRelevantMemories(userId, characterId, sanitizedUserMsg)
        val loreEntities = if (isGuide) emptyList() else findRelevantLoreEntities(userId, character, sanitizedUserMsg)
        val loreHints = loreEntities.take(4).map { "${it.title}: ${it.content.take(260)}" }
        val worldContext = if (isGuide) null else buildWorldPromptContext(userId, character.worldId, speakerCharacterId = characterId)
        val emotionsOn = !isGuide && isEmotionEngineEnabled(userId)
        val currentEmotion = if (emotionsOn) getOrCreateEmotion(userId, characterId) else null
        val relationshipState = if (isGuide) null else findDirectedPersonaRelationship(userId, characterId, persona?.id)

        val recentBotResponses = if (isGuide) emptyList() else loadRecentBotResponses(userId, characterId, branchId, historyBefore)

        val result = try {
            if (isGuide) {
                val missingKey = db.llmProviderDao().getAll(userId).any { provider ->
                    !LlmRouter.isLocalKeylessUrl(provider.apiUrl) && !secureKeyStore.hasProviderApiKey(userId, provider.id)
                }
                val safeExec = if (hasConfiguredAi(userId)) executorFor(userId) else null
                If10AssistantGuide.generateGuideReply(
                    history = historyBefore,
                    userMessage = sanitizedUserMsg,
                    language = getAppLanguage(),
                    hasMissingKeyProvider = missingKey,
                    executor = safeExec
                )
            } else {
                val forbiddenPrivate = loadForbiddenPrivateFactsForCharacter(userId, characterId)
                val goalEntities = ensureCharacterGoalsSeeded(userId, characterId)
                val goalPromptContext = buildChatGoalPromptContext(
                    userId = userId,
                    character = character,
                    emotion = currentEmotion,
                    relationship = relationshipState
                )
                val taskKind = if (worldContext != null || mode in setOf("flirt", "romance", "nsfw", "adventure")) LlmTaskType.ROLEPLAY else LlmTaskType.CHAT
                val budgetProfile = resolveActiveBudgetProfile(userId, taskKind, maxTokens)
                aiRepository.generateChatReply(
                    character = character,
                    persona = persona,
                    history = historyBefore,
                    memories = formatMemoryHints(recalledEntities),
                    loreHints = loreHints,
                    userMessage = sanitizedUserMsg,
                    mode = mode,
                    temperature = temperature,
                    maxTokens = maxTokens,
                    polzaApiKey = "",
                    polzaModel = user.polzaModel,
                    allowNsfw = isNsfwEnabled(userId),
                    worldContext = worldContext,
                    emotionState = currentEmotion,
                    narrativeSettings = resolveNarrativeSettings(userId, characterId),
                    compactNarrativeForLocal = shouldUseCompactNarrativeForLocal(),
                    recentBotResponses = recentBotResponses,
                    repetitionGuardEnabled = true,
                    forbiddenPrivateFacts = forbiddenPrivate,
                    relationshipState = relationshipState,
                    goalPromptContext = goalPromptContext,
                    executor = executorFor(userId),
                    onStreamChunk = onStreamChunk,
                    userId = userId,
                    branchId = branchId,
                    memoryEntities = recalledEntities,
                    loreEntities = loreEntities,
                    goalEntities = goalEntities,
                    isRegeneration = false,
                    budgetProfile = budgetProfile,
                    developmentState = if (isGuide) null else characterDevelopmentRepository.getOrSeedState(userId, character, branchId)
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: AuthFailedException) {
            // Do not enqueue invalid-key failures as offline retries; user must see auth notice
            throw e
        } catch (e: PartialStreamException) {
            // Stream dropped mid-answer after chunks arrived: preserve received fragment in SQLite
            val notice = if (getAppLanguage() == "en") {
                "\n\n[Connection interrupted — received fragment saved]"
            } else {
                "\n\n[Соединение прервано — полученный фрагмент сохранён]"
            }
            val savedText = sanitizeLlmOutputText(e.partialText).trimEnd() + notice
            db.chatDao().update(
                draftEntry.copy(
                    id = insertedId,
                    botResponse = savedText,
                    timestamp = draftEntry.timestamp
                )
            )
            networkManager.updateRuntimeIndicators(
                lastError = ErrorSanitizer.sanitize(e.message),
                lastErrorKind = e.errorKind,
                checkedAt = System.currentTimeMillis()
            )
            return ChatTurnOutcome(
                aiResult = AiTextResult(text = savedText, isSample = false, meta = null),
                recalledMemories = recalledEntities
            )
        } catch (e: Exception) {
            val kind = NetworkManager.classifyError(e, networkManager.status.value.isVpnActive)
            if (!isGuide && kind != NetworkErrorKind.HTTP_CLIENT && kind != NetworkErrorKind.CANCELLED) {
                networkManager.enqueuePendingRequest(
                    PendingRequestEntry(
                        id = UUID.randomUUID().toString(),
                        userId = userId,
                        characterId = characterId,
                        characterName = character.name,
                        branchId = branchId,
                        personaId = persona?.id,
                        messageText = sanitizedUserMsg,
                        mode = mode,
                        temperature = temperature,
                        maxTokens = maxTokens,
                        lastError = ErrorSanitizer.sanitize(e.localizedMessage ?: e.message)
                    )
                )
            }
            throw e
        }

        var finalBotText = result.text
        for (t in triggers) {
            val word = t.word.trim()
            if (word.isEmpty()) continue
            if (t.action == "replace" || t.action == "block") {
                val rep = t.replacement.ifBlank { "***" }
                finalBotText = finalBotText.replace(Regex(Regex.escape(word), RegexOption.IGNORE_CASE), rep)
            }
        }
        if (warnedWords.isNotEmpty()) {
            finalBotText = "⚠️ [Сработал триггер: ${warnedWords.joinToString(", ")}]\n$finalBotText"
        }

        val modelTag = result.meta?.let { "${it.providerName}/${it.modelName}" } ?: ""
        val savedVersion = saveResponseVersionAndSync(
            userId = userId,
            entry = draftEntry.copy(id = insertedId),
            content = finalBotText,
            repetitionScore = result.repetitionScore,
            modelInfo = modelTag
        )
        if (!isGuide) {
            recordRepetitionHistory(userId, characterId, branchId, insertedId, finalBotText)
        }

        val holdStateForUser = !isGuide && result.consistencyReport?.recommendedAction == ConsistencyAction.LEAVE_TO_USER
        val preGoalsSnapshot = if (!isGuide) getCharacterGoals(userId, characterId) else emptyList()
        val baseline = if (!isGuide) {
            ConsistencyStateGuard.persistBaselineIfAbsent(
                TurnStateSnapshot(
                    userId = userId,
                    characterId = characterId,
                    entryId = insertedId,
                    versionId = null,
                    isConfirmed = false,
                    preEmotion = currentEmotion,
                    preRelationship = relationshipState,
                    preGoals = preGoalsSnapshot
                )
            )
        } else null
        if (holdStateForUser && baseline != null) {
            ConsistencyStateGuard.persistPending(
                TurnStateSnapshot(
                    userId = userId,
                    characterId = characterId,
                    entryId = insertedId,
                    versionId = savedVersion.id,
                    isConfirmed = false,
                    preEmotion = baseline.preEmotion,
                    preRelationship = baseline.preRelationship,
                    preGoals = baseline.preGoals,
                    pendingUserMessage = sanitizedUserMsg,
                    pendingBotResponse = finalBotText,
                    pendingReport = result.consistencyReport
                )
            )
            _lastContextInspection.value = result.contextInspection
            return ChatTurnOutcome(
                result.copy(text = finalBotText),
                recalledEntities,
                result.contextInspection,
                result.consistencyReport
            )
        }

        if (!isGuide && baseline != null) {
            val recentContextLines = historyBefore.takeLast(4)
                .flatMap { listOf(it.userMessage, it.botResponse) }
                .filter { it.isNotBlank() }
            applyValidatedTurnState(
                userId = userId,
                character = character,
                persona = persona,
                speakerName = persona?.name ?: user.displayName,
                entryId = insertedId,
                versionId = savedVersion.id,
                userMessage = sanitizedUserMsg,
                botResponse = finalBotText,
                recentContext = recentContextLines,
                baseline = baseline,
                includeRelationshipEvolution = true,
                includeEmotionMemoryNote = true
            )
            ContextCache.invalidateForCharacter(userId, characterId, ContextCacheDomain.ALL)
        }

        _lastContextInspection.value = result.contextInspection
        return ChatTurnOutcome(
            result.copy(text = finalBotText),
            recalledEntities,
            result.contextInspection,
            result.consistencyReport
        )
    }

    private suspend fun applyValidatedTurnState(
        userId: Long,
        character: CharacterEntity,
        persona: PersonaEntity?,
        speakerName: String,
        entryId: Long,
        versionId: Long,
        userMessage: String,
        botResponse: String,
        recentContext: List<String>,
        baseline: TurnStateSnapshot,
        emotionOverrideProposed: CharacterEmotionEntity? = null,
        includeRelationshipEvolution: Boolean = true,
        includeEmotionMemoryNote: Boolean = true
    ): TurnStateSnapshot {
        val preEmotion = baseline.preEmotion
        val preRel = baseline.preRelationship
        val preGoals = baseline.preGoals

        var latestEmotion = preEmotion
        var emotionShifted = false
        if (preEmotion != null) {
            val shifted = emotionOverrideProposed ?: EmotionAnalyzer.evaluateTurnShift(
                current = preEmotion,
                userMessage = userMessage,
                botResponse = botResponse,
                character = character,
                recentContext = recentContext
            )
            val emoCheck = CharacterConsistencyValidator.validateStateTransition(
                StateTransitionValidationRequest(
                    character = character,
                    versionIsConfirmed = true,
                    userMessage = userMessage,
                    botResponse = botResponse,
                    confirmedHistoryHints = recentContext,
                    currentEmotion = preEmotion,
                    proposedEmotion = shifted
                )
            )
            if (emoCheck.allowEmotionCommit) {
                db.emotionDao().upsert(shifted)
                latestEmotion = shifted
                emotionShifted = kotlin.math.abs(shifted.irritation - preEmotion.irritation) >= 8 ||
                    kotlin.math.abs(shifted.trust - preEmotion.trust) >= 5 ||
                    kotlin.math.abs(shifted.affection - preEmotion.affection) >= 5 ||
                    kotlin.math.abs(shifted.fear - preEmotion.fear) >= 7
                if (includeEmotionMemoryNote && emotionShifted && isAutoMemoryEnabled(userId)) {
                    val content = if (userMessage.isBlank()) {
                        "Эмоциональный сдвиг (${character.name}, инициатива): настроение «${shifted.moodLabel}»"
                    } else {
                        "Эмоциональный сдвиг (${character.name}): настроение «${shifted.moodLabel}» после реплики «${userMessage.take(100)}»"
                    }
                    upsertAutoMemoryDeduplicated(
                        userId = userId,
                        characterId = character.id,
                        personaId = persona?.id,
                        content = content,
                        memoryType = "EMOTIONAL",
                        category = "relationship",
                        importance = if (userMessage.isBlank()) 0.62f else 0.65f,
                        sourceEntryId = entryId
                    )
                }
            }
        }

        if (includeRelationshipEvolution) {
            applyChatTurnRelationshipEvolution(
                userId = userId,
                character = character,
                persona = persona,
                userDisplayName = speakerName,
                entryId = entryId,
                userMessage = userMessage,
                botResponse = botResponse,
                recentContext = recentContext,
                emotionState = latestEmotion
            )
        }
        val postRel = findDirectedPersonaRelationship(userId, character.id, persona?.id)

        applyChatGoalLifecycle(
            userId = userId,
            character = character,
            persona = persona,
            userDisplayName = speakerName,
            entryId = entryId,
            userMessage = userMessage,
            botResponse = botResponse,
            emotion = latestEmotion,
            relationship = postRel ?: preRel,
            confirmedHistoryHints = recentContext,
            versionIsConfirmed = true
        )

        if (isAutoMemoryEnabled(userId) && userMessage.isNotBlank()) {
            runMemoryPipelineForTurn(
                userId = userId,
                character = character,
                personaId = persona?.id,
                userDisplayName = speakerName,
                entryId = entryId,
                userMessage = userMessage,
                botResponse = botResponse,
                botEmotionShifted = emotionShifted,
                confirmedHistoryHints = recentContext,
                versionIsConfirmed = true
            )
        }

        val postGoals = getCharacterGoals(userId, character.id)
        val postMemories = db.memoryDao().getForCharacter(userId, character.id)
            .filter { it.sourceEntryId == entryId && it.isAuto && !it.isPinned }
        val entryBranchId = db.chatDao().getById(entryId, userId)?.branchId ?: 0L
        val relDeltaAbs = if (preRel != null && postRel != null) {
            maxOf(
                kotlin.math.abs(postRel.trust - preRel.trust),
                kotlin.math.abs(postRel.affection - preRel.affection),
                kotlin.math.abs(postRel.resentment - preRel.resentment),
                kotlin.math.abs(postRel.loyalty - preRel.loyalty)
            )
        } else 0
        val emoIntensity = if (preEmotion != null && latestEmotion != null) {
            (maxOf(
                kotlin.math.abs(latestEmotion.irritation - preEmotion.irritation),
                kotlin.math.abs(latestEmotion.trust - preEmotion.trust),
                kotlin.math.abs(latestEmotion.fear - preEmotion.fear),
                kotlin.math.abs(latestEmotion.affection - preEmotion.affection)
            ) / 30f).coerceIn(0f, 1f)
        } else 0f
        val goalShiftNote = if (postGoals.size != preGoals.size || postGoals.any { ng -> preGoals.firstOrNull { it.id == ng.id }?.let { it.status != ng.status || kotlin.math.abs(it.progress - ng.progress) >= 15 } == true }) {
            postGoals.firstOrNull()?.title.orEmpty()
        } else ""
        val devContent = listOf(userMessage, botResponse.take(180)).filter { it.isNotBlank() }.joinToString(" | ")
        if (devContent.isNotBlank()) {
            characterDevelopmentRepository.processConfirmedEvent(
                userId = userId,
                character = character,
                event = DevelopmentEventInput(
                    userId = userId,
                    characterId = character.id,
                    branchId = entryBranchId,
                    entryId = entryId,
                    versionId = versionId,
                    eventKey = "turn:${entryId}:${versionId}",
                    content = devContent,
                    userMessage = userMessage,
                    botResponse = botResponse,
                    sourceType = if (postMemories.isNotEmpty()) EventSourceType.MEMORY_ENGINE else EventSourceType.DIALOGUE,
                    emotionalIntensity = emoIntensity,
                    emotionalMoodLabel = latestEmotion?.moodLabel.orEmpty(),
                    relationshipDeltaAbs = relDeltaAbs,
                    relationshipSummary = if (relDeltaAbs >= 5 && postRel != null) "доверие=${postRel.trust}, привязанность=${postRel.affection}, обида=${postRel.resentment}" else "",
                    goalShiftSummary = goalShiftNote,
                    memorySummary = postMemories.firstOrNull()?.content.orEmpty(),
                    isConfirmed = true
                )
            )
        }
        val resultSnap = TurnStateSnapshot(
            userId = userId,
            characterId = character.id,
            entryId = entryId,
            versionId = versionId,
            isConfirmed = true,
            preEmotion = preEmotion,
            preRelationship = preRel,
            preGoals = preGoals,
            resultEmotion = latestEmotion,
            resultRelationship = postRel,
            resultGoals = postGoals,
            resultMemories = postMemories
        )
        ConsistencyStateGuard.persistVersionState(
            snapshot = resultSnap,
            eventKey = ConsistencySnapshotKinds.confirmEventKey(entryId, versionId)
        )
        return resultSnap
    }

    suspend fun triggerAutonomousTurn(
        userId: Long,
        characterId: Long,
        branchId: Long = 0L,
        personaId: Long?,
        mode: String,
        temperature: Float,
        maxTokens: Int,
        onStreamChunk: (suspend (String) -> Unit)? = null
    ): ChatTurnOutcome {
        val user = db.userDao().getById(userId) ?: throw IllegalStateException("Пользователь не найден")
        val character = db.characterDao().getById(characterId, userId)
            ?: throw IllegalStateException("Персонаж не найден")
        val persona = personaId?.let { db.personaDao().getById(it, userId) }
            ?: user.activePersonaId?.let { db.personaDao().getById(it, userId) }

        val history = db.chatDao().getHistory(userId, characterId, branchId)
        val recallSeed = character.goals?.ifBlank { null } ?: history.lastOrNull()?.botResponse ?: character.name
        val recalledEntities = findRelevantMemories(userId, characterId, recallSeed)
        val loreEntities = findRelevantLoreEntities(userId, character, recallSeed)
        val loreHints = loreEntities.take(4).map { "${it.title}: ${it.content.take(260)}" }
        val worldContext = buildWorldPromptContext(userId, character.worldId, speakerCharacterId = characterId)
        val emotionsOn = isEmotionEngineEnabled(userId)
        val currentEmotion = if (emotionsOn) getOrCreateEmotion(userId, characterId) else null
        val relationshipState = findDirectedPersonaRelationship(userId, characterId, persona?.id)

        val recentBotResponses = loadRecentBotResponses(userId, characterId, branchId, history)
        val forbiddenPrivate = loadForbiddenPrivateFactsForCharacter(userId, characterId)
        val autoGoalEntities = ensureCharacterGoalsSeeded(userId, characterId)
        val autoGoalPromptContext = buildChatGoalPromptContext(
            userId = userId,
            character = character,
            emotion = currentEmotion,
            relationship = relationshipState
        )
        val autoTaskKind = if (worldContext != null || mode != "friendship") LlmTaskType.ROLEPLAY else LlmTaskType.CHAT
        val autoBudgetProfile = resolveActiveBudgetProfile(userId, autoTaskKind, maxTokens)
        val result = aiRepository.generateAutonomousTurn(
            character = character,
            persona = persona,
            history = history,
            memories = formatMemoryHints(recalledEntities),
            loreHints = loreHints,
            mode = mode,
            temperature = temperature,
            maxTokens = maxTokens,
            allowNsfw = isNsfwEnabled(userId),
            worldContext = worldContext,
            emotionState = currentEmotion,
            narrativeSettings = resolveNarrativeSettings(userId, characterId),
            compactNarrativeForLocal = shouldUseCompactNarrativeForLocal(),
            recentBotResponses = recentBotResponses,
            repetitionGuardEnabled = true,
            forbiddenPrivateFacts = forbiddenPrivate,
            relationshipState = relationshipState,
            goalPromptContext = autoGoalPromptContext,
            executor = executorFor(userId),
            onStreamChunk = onStreamChunk,
            userId = userId,
            branchId = branchId,
            memoryEntities = recalledEntities,
            loreEntities = loreEntities,
            goalEntities = autoGoalEntities,
            budgetProfile = autoBudgetProfile,
            developmentState = characterDevelopmentRepository.getOrSeedState(userId, character, branchId)
        )
        _lastContextInspection.value = result.contextInspection

        val insertedEntry = ChatHistoryEntity(
            userId = userId,
            characterId = characterId,
            personaId = persona?.id,
            userMessage = "…(инициатива ${character.name})",
            botResponse = "",
            branchId = branchId
        )
        val autoEntryId = db.chatDao().insert(insertedEntry)
        val autoModelTag = result.meta?.let { "${it.providerName}/${it.modelName}" } ?: ""
        val autoSavedVersion = saveResponseVersionAndSync(
            userId = userId,
            entry = insertedEntry.copy(id = autoEntryId),
            content = result.text,
            repetitionScore = result.repetitionScore,
            modelInfo = autoModelTag
        )
        recordRepetitionHistory(userId, characterId, branchId, autoEntryId, result.text)
        val holdAutoState = result.consistencyReport?.recommendedAction == ConsistencyAction.LEAVE_TO_USER
        val preAutoGoals = getCharacterGoals(userId, characterId)
        val autoBaseline = ConsistencyStateGuard.persistBaselineIfAbsent(
            TurnStateSnapshot(
                userId = userId,
                characterId = characterId,
                entryId = autoEntryId,
                versionId = null,
                isConfirmed = false,
                preEmotion = currentEmotion,
                preRelationship = relationshipState,
                preGoals = preAutoGoals
            )
        )
        if (holdAutoState) {
            ConsistencyStateGuard.persistPending(
                TurnStateSnapshot(
                    userId = userId,
                    characterId = characterId,
                    entryId = autoEntryId,
                    versionId = autoSavedVersion.id,
                    isConfirmed = false,
                    preEmotion = autoBaseline.preEmotion,
                    preRelationship = autoBaseline.preRelationship,
                    preGoals = autoBaseline.preGoals,
                    pendingBotResponse = result.text,
                    pendingReport = result.consistencyReport
                )
            )
            return ChatTurnOutcome(result, recalledEntities, result.contextInspection, result.consistencyReport)
        }

        applyValidatedTurnState(
            userId = userId,
            character = character,
            persona = persona,
            speakerName = persona?.name ?: user.displayName,
            entryId = autoEntryId,
            versionId = autoSavedVersion.id,
            userMessage = "",
            botResponse = result.text,
            recentContext = history.takeLast(4).flatMap { listOf(it.userMessage, it.botResponse) }.filter { it.isNotBlank() },
            baseline = autoBaseline,
            includeRelationshipEvolution = false,
            includeEmotionMemoryNote = true
        )
        ContextCache.invalidateForCharacter(userId, characterId, ContextCacheDomain.ALL)
        return ChatTurnOutcome(result, recalledEntities, result.contextInspection, result.consistencyReport)
    }

    suspend fun regenerateEntry(
        userId: Long,
        entryId: Long,
        characterId: Long,
        branchId: Long = 0L,
        personaId: Long?,
        mode: String,
        temperature: Float,
        maxTokens: Int,
        onStreamChunk: (suspend (String) -> Unit)? = null
    ): ChatTurnOutcome {
        val user = db.userDao().getById(userId) ?: throw IllegalStateException("Пользователь не найден")
        val character = db.characterDao().getById(characterId, userId)
            ?: throw IllegalStateException("Персонаж не найден")
        val entry = db.chatDao().getById(entryId, userId)
            ?: throw IllegalStateException("Сообщение не найдено")
        val persona = personaId?.let { db.personaDao().getById(it, userId) }
            ?: user.activePersonaId?.let { db.personaDao().getById(it, userId) }

        val historyBefore = db.chatDao().getHistory(userId, characterId, branchId).filter { it.id < entry.id }
        val isGuide = If10AssistantGuide.isSystemIf10Guide(character)
        val recalledEntities = if (isGuide) emptyList() else findRelevantMemories(userId, characterId, entry.userMessage)
        val loreEntities = if (isGuide) emptyList() else findRelevantLoreEntities(userId, character, entry.userMessage)
        val loreHints = loreEntities.take(4).map { "${it.title}: ${it.content.take(260)}" }
        val worldContext = if (isGuide) null else buildWorldPromptContext(userId, character.worldId, speakerCharacterId = characterId)
        val currentEmotion = if (!isGuide && isEmotionEngineEnabled(userId)) getOrCreateEmotion(userId, characterId) else null
        val relationshipState = if (isGuide) null else findDirectedPersonaRelationship(userId, characterId, persona?.id)

        val priorVersions = db.responseVersionDao().getForEntry(entryId, userId).map { it.content }
        val recentBotResponses = if (isGuide) emptyList() else (
            priorVersions.reversed() +
                loadRecentBotResponses(userId, characterId, branchId, historyBefore, excludeEntryId = entryId)
            ).filter { it.isNotBlank() }.distinct().take(20)
        val regenHint = if (!isGuide && (priorVersions.isNotEmpty() || entry.botResponse.isNotBlank())) {
            "Создай содержательно другой вариант ответа в характере ${character.name}. " +
                "Не копируй формулировки, вступления, жесты и эмоциональные клише из предыдущих версий этого ответа."
        } else null

        val result = if (isGuide) {
            val missingKey = db.llmProviderDao().getAll(userId).any { provider ->
                !LlmRouter.isLocalKeylessUrl(provider.apiUrl) && !secureKeyStore.hasProviderApiKey(userId, provider.id)
            }
            val safeExec = if (hasConfiguredAi(userId)) executorFor(userId) else null
            If10AssistantGuide.generateGuideReply(
                history = historyBefore,
                userMessage = entry.userMessage,
                language = getAppLanguage(),
                hasMissingKeyProvider = missingKey,
                executor = safeExec
            )
        } else {
            val forbiddenPrivate = loadForbiddenPrivateFactsForCharacter(userId, characterId)
            val regenGoalEntities = ensureCharacterGoalsSeeded(userId, characterId)
            val regenGoalPromptCtx = buildChatGoalPromptContext(
                userId = userId,
                character = character,
                emotion = currentEmotion,
                relationship = relationshipState
            )
            val regenTaskKind = if (worldContext != null || mode in setOf("flirt", "romance", "nsfw", "adventure")) LlmTaskType.ROLEPLAY else LlmTaskType.CHAT
            val regenBudgetProfile = resolveActiveBudgetProfile(userId, regenTaskKind, maxTokens)
            aiRepository.generateChatReply(
                character = character,
                persona = persona,
                history = historyBefore,
                memories = formatMemoryHints(recalledEntities),
                loreHints = loreHints,
                userMessage = entry.userMessage,
                mode = mode,
                temperature = temperature,
                maxTokens = maxTokens,
                polzaApiKey = "",
                polzaModel = user.polzaModel,
                allowNsfw = isNsfwEnabled(userId),
                worldContext = worldContext,
                emotionState = currentEmotion,
                narrativeSettings = resolveNarrativeSettings(userId, characterId),
                compactNarrativeForLocal = shouldUseCompactNarrativeForLocal(),
                recentBotResponses = recentBotResponses,
                repetitionGuardEnabled = true,
                regenerationHint = regenHint,
                forbiddenPrivateFacts = forbiddenPrivate,
                relationshipState = relationshipState,
                goalPromptContext = regenGoalPromptCtx,
                executor = executorFor(userId),
                onStreamChunk = onStreamChunk,
                userId = userId,
                branchId = branchId,
                memoryEntities = recalledEntities,
                loreEntities = loreEntities,
                goalEntities = regenGoalEntities,
                isRegeneration = true,
                budgetProfile = regenBudgetProfile,
                developmentState = characterDevelopmentRepository.getOrSeedState(userId, character, branchId)
            )
        }
        _lastContextInspection.value = result.contextInspection

        val triggers = db.chatTriggerDao().getApplicable(userId, characterId)
        var finalText = result.text
        for (t in triggers) {
            val word = t.word.trim()
            if (word.isNotEmpty() && (t.action == "replace" || t.action == "block")) {
                finalText = finalText.replace(Regex(Regex.escape(word), RegexOption.IGNORE_CASE), t.replacement.ifBlank { "***" })
            }
        }

        val modelTag = result.meta?.let { "${it.providerName}/${it.modelName}" } ?: ""
        val regenVersion = saveResponseVersionAndSync(
            userId = userId,
            entry = entry,
            content = finalText,
            repetitionScore = result.repetitionScore,
            modelInfo = modelTag
        )
        if (!isGuide) {
            // Preserve the true pre-turn baseline so regenerating v1 -> v2 never stacks or loses v1's baseline.
            val trueBaseline = ConsistencyStateGuard.getBaselineDurable(userId, characterId, entryId)
                ?: ConsistencyStateGuard.persistBaselineIfAbsent(
                    TurnStateSnapshot(
                        userId = userId,
                        characterId = characterId,
                        entryId = entryId,
                        versionId = null,
                        isConfirmed = false,
                        preEmotion = currentEmotion,
                        preRelationship = relationshipState,
                        preGoals = getCharacterGoals(userId, characterId)
                    )
                )
            ConsistencyStateGuard.discardPendingDurable(userId, characterId, entryId)
            restoreTurnBaselineState(userId, characterId, entryId, trueBaseline)
            recordRepetitionHistory(userId, characterId, branchId, entryId, finalText)

            val holdRegenState = result.consistencyReport?.recommendedAction == ConsistencyAction.LEAVE_TO_USER
            if (holdRegenState) {
                ConsistencyStateGuard.persistPending(
                    TurnStateSnapshot(
                        userId = userId,
                        characterId = characterId,
                        entryId = entryId,
                        versionId = regenVersion.id,
                        isConfirmed = false,
                        preEmotion = trueBaseline.preEmotion,
                        preRelationship = trueBaseline.preRelationship,
                        preGoals = trueBaseline.preGoals,
                        pendingUserMessage = entry.userMessage,
                        pendingBotResponse = finalText,
                        pendingReport = result.consistencyReport
                    )
                )
            } else {
                val recentContextLines = historyBefore.takeLast(4)
                    .flatMap { listOf(it.userMessage, it.botResponse) }
                    .filter { it.isNotBlank() }
                applyValidatedTurnState(
                    userId = userId,
                    character = character,
                    persona = persona,
                    speakerName = persona?.name ?: user.displayName,
                    entryId = entryId,
                    versionId = regenVersion.id,
                    userMessage = entry.userMessage,
                    botResponse = finalText,
                    recentContext = recentContextLines,
                    baseline = trueBaseline,
                    includeRelationshipEvolution = entry.userMessage.isNotBlank(),
                    includeEmotionMemoryNote = true
                )
            }
            ContextCache.invalidateForCharacter(userId, characterId, ContextCacheDomain.ALL)
        }
        return ChatTurnOutcome(result.copy(text = finalText), recalledEntities, result.contextInspection, result.consistencyReport)
    }

    suspend fun editMessage(
        userId: Long,
        entryId: Long,
        isBot: Boolean,
        newContent: String
    ) {
        val entry = db.chatDao().getById(entryId, userId) ?: return
        val updated = if (isBot) {
            entry.copy(botResponse = newContent)
        } else {
            entry.copy(userMessage = newContent)
        }
        db.chatDao().update(updated)
        if (isBot) {
            val activeVersion = db.responseVersionDao().getForEntry(entryId, userId).firstOrNull { it.isActive }
            if (activeVersion != null) {
                db.responseVersionDao().updateContent(activeVersion.id, userId, newContent)
            }
            recordRepetitionHistory(userId, entry.characterId, entry.branchId, entryId, newContent)
        }
        ContextCache.invalidateForCharacter(userId, entry.characterId, ContextCacheDomain.ALL)
    }

    suspend fun clearChat(userId: Long, characterId: Long, branchId: Long = 0L) {
        db.chatDao().getHistory(userId, characterId, branchId).forEach { entry ->
            ConsistencyStateGuard.deleteEntryDurable(userId, characterId, entry.id)
        }
        db.responseVersionDao().deleteForBranch(userId, characterId, branchId)
        db.repetitionHistoryDao().deleteForBranch(userId, characterId, branchId)
        characterDevelopmentRepository.deleteBranchState(userId, characterId, branchId)
        db.chatDao().clearBranch(characterId, userId, branchId)
        if (branchId == 0L) {
            ensureGreetingInserted(userId, characterId)
        }
        ContextCache.invalidateForCharacter(userId, characterId, ContextCacheDomain.ALL)
    }

    suspend fun saveChatArchive(userId: Long, characterId: Long, characterName: String, branchId: Long = 0L): Boolean {
        val history = db.chatDao().getHistory(userId, characterId, branchId)
        if (history.isEmpty()) return false
        val arr = JSONArray()
        history.forEach {
            arr.put(JSONObject().put("user", it.userMessage).put("bot", it.botResponse))
        }
        val msgCount = history.sumOf {
            (if (it.userMessage.isNotBlank()) 1 else 0) + (if (it.botResponse.isNotBlank()) 1 else 0)
        }
        val previewText = history.firstOrNull { it.userMessage.isNotBlank() }?.userMessage
            ?: history.firstOrNull { it.botResponse.isNotBlank() }?.botResponse
            ?: ""
        db.chatDao().insertArchive(
            SavedChatArchiveEntity(
                userId = userId,
                characterId = characterId,
                title = "Диалог с $characterName",
                messagesJson = arr.toString(),
                messageCount = msgCount,
                preview = previewText.take(65)
            )
        )
        return true
    }

    suspend fun restoreChatArchive(userId: Long, archive: SavedChatArchiveEntity, branchId: Long = 0L) {
        db.responseVersionDao().deleteForBranch(userId, archive.characterId, branchId)
        db.repetitionHistoryDao().deleteForBranch(userId, archive.characterId, branchId)
        db.chatDao().clearBranch(archive.characterId, userId, branchId)
        val arr = runCatching { JSONArray(archive.messagesJson) }.getOrNull() ?: return
        val baseTime = System.currentTimeMillis() - arr.length() * 1000L
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val userMsg = obj.optNonNullString("user")
            val botMsg = sanitizeLlmOutputText(obj.optNonNullString("bot"))
            val entryTimestamp = baseTime + i * 1000L
            val newId = db.chatDao().insert(
                ChatHistoryEntity(
                    userId = userId,
                    characterId = archive.characterId,
                    userMessage = userMsg,
                    botResponse = botMsg,
                    timestamp = entryTimestamp,
                    branchId = branchId
                )
            )
            if (botMsg.isNotBlank()) {
                db.responseVersionDao().insert(
                    ResponseVersionEntity(
                        entryId = newId,
                        userId = userId,
                        characterId = archive.characterId,
                        branchId = branchId,
                        versionNumber = 1,
                        content = botMsg,
                        isActive = true,
                        createdAt = entryTimestamp
                    )
                )
            }
        }
    }

    suspend fun deleteArchive(userId: Long, archiveId: Long) =
        db.chatDao().deleteArchive(archiveId, userId)

    suspend fun deleteAllArchivesForCharacter(userId: Long, characterId: Long) =
        db.chatDao().deleteAllArchivesForCharacter(characterId, userId)

    // ============================================
    // AI GENERATION HELPERS
    // ============================================
    suspend fun generateCharacterDraft(userId: Long, prompt: String, fastMode: Boolean = true): CharacterDraft {
        val user = db.userDao().getById(userId)
        return aiRepository.generateCharacterDraft(
            prompt = prompt,
            polzaApiKey = "",
            polzaModel = user?.polzaModel.orEmpty(),
            fastMode = fastMode,
            executor = executorFor(userId)
        )
    }

    suspend fun generateWorldDraft(userId: Long, prompt: String, worldMode: String = WorldMode.SANDBOX.id): WorldDraft {
        val user = db.userDao().getById(userId)
        return aiRepository.generateWorldDraft(
            prompt = prompt,
            worldMode = worldMode,
            polzaApiKey = "",
            polzaModel = user?.polzaModel.orEmpty(),
            executor = executorFor(userId)
        )
    }

    // ============================================
    // MULTI-PROVIDER LLM ROUTER, SECURITY & COST CONTROL
    // ============================================
    fun observeProviders(userId: Long): Flow<List<LlmProviderEntity>> = db.llmProviderDao().observeAll(userId)

    fun observeTaskRoutes(userId: Long): Flow<List<LlmTaskRouteEntity>> = db.llmTaskRouteDao().observeAll(userId)

    fun observeUsageLogs(userId: Long): Flow<List<LlmUsageLogEntity>> = db.llmUsageDao().observeRecent(userId)

    fun hasStoredProviderKey(userId: Long, providerId: Long): Boolean =
        secureKeyStore.hasProviderApiKey(userId, providerId)

    fun getProviderRawKey(userId: Long, providerId: Long): String =
        secureKeyStore.getProviderApiKey(userId, providerId)

    fun getProviderMaskedKey(userId: Long, providerId: Long): String {
        val key = secureKeyStore.getProviderApiKey(userId, providerId)
        if (key.isBlank()) return "Не задан"
        return if (key.length <= 8) "••••" else "${key.take(4)}••••${key.takeLast(4)}"
    }

    suspend fun saveProvider(provider: LlmProviderEntity, rawApiKey: String?): Long {
        val normalizedUrl = LlmRouter.validateAndNormalizeChatUrl(provider.apiUrl)
            ?: throw IllegalArgumentException("Укажите корректный URL (например, https://polza.ai/api/v1/chat/completions)")
        val existingList = db.llmProviderDao().getAll(provider.userId)
        val shouldBeDefault = provider.isDefault || existingList.isEmpty()
        val cleanedKey = SecureKeyStore.sanitizeApiKey(rawApiKey.orEmpty())
        val stamped = provider.copy(
            name = provider.name.trim().ifBlank { "Провайдер" },
            apiUrl = normalizedUrl,
            defaultModel = provider.defaultModel.trim().ifBlank { LlmRouter.DEFAULT_MODEL },
            topP = provider.topP.coerceIn(0.05f, 1.0f),
            timeoutSec = provider.timeoutSec.coerceIn(10, 180),
            isDefault = shouldBeDefault,
            updatedAt = System.currentTimeMillis()
        )
        val savedId = if (stamped.id == 0L) {
            val insertedId = db.llmProviderDao().insert(stamped)
            if (cleanedKey.isNotBlank()) {
                try {
                    secureKeyStore.saveProviderApiKey(provider.userId, insertedId, cleanedKey)
                } catch (e: Throwable) {
                    runCatching { db.llmProviderDao().deleteById(insertedId, provider.userId) }
                    throw e
                }
                // Re-stamp updatedAt after key write so Room/UI observers never cache "Не задан"
                db.llmProviderDao().update(stamped.copy(id = insertedId, updatedAt = System.currentTimeMillis()))
            }
            insertedId
        } else {
            if (cleanedKey.isNotBlank()) {
                secureKeyStore.saveProviderApiKey(provider.userId, stamped.id, cleanedKey)
            }
            db.llmProviderDao().update(stamped)
            stamped.id
        }
        if (shouldBeDefault) {
            db.llmProviderDao().setDefault(provider.userId, savedId)
        }
        if (cleanedKey.isNotBlank()) {
            notifyKeyChanged()
        }
        return savedId
    }

    suspend fun setDefaultProvider(userId: Long, providerId: Long) {
        db.llmProviderDao().setDefault(userId, providerId)
    }

    suspend fun deleteProvider(userId: Long, providerId: Long) {
        secureKeyStore.deleteProviderApiKey(userId, providerId)
        db.llmProviderDao().deleteById(providerId, userId)
        val remaining = db.llmProviderDao().getAll(userId)
        if (remaining.isNotEmpty() && remaining.none { it.isDefault }) {
            db.llmProviderDao().setDefault(userId, remaining.first().id)
        }
        notifyKeyChanged()
    }

    suspend fun testProviderConnection(
        userId: Long,
        existingProviderId: Long?,
        apiUrl: String,
        rawApiKey: String,
        model: String,
        timeoutSec: Int
    ): ProviderTestResult {
        val cleanedInputKey = SecureKeyStore.sanitizeApiKey(rawApiKey)
        val effectiveKey = cleanedInputKey.ifBlank {
            if (existingProviderId != null && existingProviderId > 0L) {
                secureKeyStore.getProviderApiKey(userId, existingProviderId)
            } else ""
        }
        if (effectiveKey.isBlank() && !LlmRouter.isLocalKeylessUrl(apiUrl) && existingProviderId != null && existingProviderId > 0L) {
            return ProviderTestResult(
                success = false,
                latencyMs = 0L,
                preview = "",
                error = "У этого провайдера не сохранён API ключ — нажмите ✏️ «Изменить» и введите ключ"
            )
        }
        val res = llmRouter.testConnection(
            apiUrl = apiUrl,
            apiKey = effectiveKey,
            model = model,
            timeoutSec = timeoutSec
        )
        if (existingProviderId != null && existingProviderId > 0L) {
            db.llmProviderDao().getById(existingProviderId, userId)?.let { p ->
                val statusLabel = if (res.success) "OK (${res.latencyMs} мс)" else "Ошибка: ${res.error?.take(64)}"
                db.llmProviderDao().update(
                    p.copy(
                        lastTestStatus = statusLabel,
                        lastTestedAt = System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }
        return res
    }

    suspend fun saveTaskRoute(route: LlmTaskRouteEntity) {
        val existing = db.llmTaskRouteDao().getForTask(route.userId, route.taskType)
        db.llmTaskRouteDao().upsert(
            route.copy(
                id = existing?.id ?: route.id,
                topP = route.topP.coerceIn(0.05f, 1.0f),
                timeoutSec = route.timeoutSec.coerceIn(10, 180),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearUsageLogs(userId: Long) = db.llmUsageDao().deleteAllForUser(userId)

    private fun generateSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun hashPassword(password: String, salt: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest("$salt:$password".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    // ============================================
    // CHAT THEME & HOME CUSTOMIZATION
    // ============================================
    fun observeChatTheme(userId: Long, targetType: String, targetId: Long): Flow<ChatThemeEntity?> =
        db.chatThemeDao().observeTheme(userId, targetType, targetId)

    suspend fun saveChatTheme(theme: ChatThemeEntity) {
        val existing = db.chatThemeDao().getTheme(theme.userId, theme.targetType, theme.targetId)
        val stamped = theme.copy(
            id = existing?.id ?: 0L,
            updatedAt = System.currentTimeMillis()
        )
        if (existing != null) {
            db.chatThemeDao().update(stamped)
        } else {
            db.chatThemeDao().insert(stamped)
        }
    }

    suspend fun resetChatTheme(userId: Long, targetType: String, targetId: Long) {
        db.chatThemeDao().deleteTheme(userId, targetType, targetId)
    }

    fun observeHomeCustomization(userId: Long): Flow<HomeCustomizationEntity?> =
        db.homeCustomizationDao().observe(userId)

    suspend fun saveHomeCustomization(customization: HomeCustomizationEntity) {
        db.homeCustomizationDao().upsert(
            customization.copy(updatedAt = System.currentTimeMillis())
        )
    }

    suspend fun resetHomeCustomization(userId: Long) {
        db.homeCustomizationDao().deleteForUser(userId)
    }

    // ============================================
    // LOCAL MODELS & DEVICE COMPATIBILITY
    // ============================================
    suspend fun initLocalModels() = localModelManager.ensureSeeded()

    fun observeLocalModels(): Flow<List<LocalModelEntity>> = localModelManager.observeModels()

    val localDownloadStates: StateFlow<Map<String, DownloadProgressState>>
        get() = localModelManager.downloadStates

    val loadedLlamaModelId: StateFlow<String?>
        get() = localModelManager.loadedLlamaModelId

    val loadedSdModelId: StateFlow<String?>
        get() = localModelManager.loadedSdModelId

    val sdProgressText: StateFlow<String?>
        get() = localModelManager.sdProgressText

    fun inspectDevice(): DeviceHardwareInfo = localModelManager.inspectDevice()

    fun startOrResumeLocalModel(modelId: String) = localModelManager.startOrResumeDownload(modelId)

    suspend fun pauseLocalModel(modelId: String) = localModelManager.pauseDownload(modelId)

    suspend fun deleteLocalModel(modelId: String) = localModelManager.cancelOrDeleteModel(modelId)

    suspend fun importLocalModel(modelId: String, uri: Uri): Result<LocalModelEntity> =
        localModelManager.importLocalModelFile(modelId, uri)

    suspend fun importCustomLocalModel(category: String, uri: Uri): Result<LocalModelEntity> =
        localModelManager.importCustomModel(category, uri)

    suspend fun testLocalModel(modelId: String): Result<String> {
        val model = db.localModelDao().getById(modelId)
            ?: return Result.failure(IllegalArgumentException("Модель не найдена"))
        return if (model.category == "art") {
            localModelManager.testSdModelLoad(modelId)
        } else {
            localModelManager.testTextModelWithLlamaCpp(modelId)
        }
    }

    suspend fun unloadLlama() = localModelManager.unloadLlama()

    suspend fun unloadStableDiffusion() = localModelManager.unloadStableDiffusion()

    suspend fun activateLocalModel(userId: Long?, modelId: String): Result<LocalModelEntity> {
        val res = localModelManager.activateModel(modelId)
        res.onSuccess { model ->
            if (model.category == "text") {
                setPreferLocalLlm(true)
            } else if (model.category == "art" && userId != null) {
                val cur = db.imageProviderConfigDao().get(userId) ?: ImageProviderConfigEntity(userId = userId)
                db.imageProviderConfigDao().upsert(
                    cur.copy(engineMode = "local_sd", updatedAt = System.currentTimeMillis())
                )
            }
        }
        return res
    }

    suspend fun deactivateLocalModelCategory(category: String) {
        localModelManager.deactivateCategory(category)
        if (category == "text") {
            setPreferLocalLlm(false)
        }
    }

    // ============================================
    // ART ENGINE, IMAGE PROVIDER & GALLERY
    // ============================================
    fun observeImageProviderConfig(userId: Long): Flow<ImageProviderConfigEntity?> =
        db.imageProviderConfigDao().observe(userId)

    fun getImageProviderRawKey(userId: Long): String = secureKeyStore.getImageProviderApiKey(userId)

    fun getImageProviderMaskedKey(userId: Long): String {
        val key = secureKeyStore.getImageProviderApiKey(userId)
        if (key.isBlank()) return "Не задан"
        return if (key.length <= 8) "••••" else "${key.take(4)}••••${key.takeLast(4)}"
    }

    suspend fun saveImageProviderConfig(config: ImageProviderConfigEntity, rawKey: String?) {
        val clean = SecureKeyStore.sanitizeApiKey(rawKey.orEmpty())
        if (clean.isNotBlank()) {
            secureKeyStore.saveImageProviderApiKey(config.userId, clean)
        }
        db.imageProviderConfigDao().upsert(config.copy(updatedAt = System.currentTimeMillis()))
        if (clean.isNotBlank()) {
            notifyKeyChanged()
        }
    }

    fun deleteImageProviderKey(userId: Long) {
        secureKeyStore.deleteImageProviderApiKey(userId)
        notifyKeyChanged()
    }

    suspend fun testImageProvider(
        userId: Long,
        apiUrl: String,
        rawKey: String,
        model: String,
        timeoutSec: Int
    ): ProviderTestResult {
        val effectiveKey = SecureKeyStore.sanitizeApiKey(rawKey)
            .ifBlank { secureKeyStore.getImageProviderApiKey(userId) }
        val res = artEngine.testImageProviderConnection(apiUrl, effectiveKey, model, timeoutSec)
        val existing = db.imageProviderConfigDao().get(userId)
        if (existing != null) {
            val statusLabel = if (res.success) "OK (${res.latencyMs} мс)" else "Ошибка: ${res.error?.take(48)}"
            db.imageProviderConfigDao().upsert(
                existing.copy(lastTestStatus = statusLabel, lastTestedAt = System.currentTimeMillis())
            )
        }
        return res
    }

    fun observeArtGenerations(userId: Long): Flow<List<ArtGenerationEntity>> =
        db.artGenerationDao().observeAll(userId)

    suspend fun analyzeChatArtContext(
        userId: Long,
        characterId: Long,
        branchId: Long,
        roomId: Long?
    ): AnalyzedArtContext? = withContext(Dispatchers.IO) {
        val character = db.characterDao().getById(characterId, userId) ?: return@withContext null
        val user = db.userDao().getById(userId)
        val personaId = getChatPersonaId(userId, characterId) ?: user?.activePersonaId
        val persona = personaId?.let { db.personaDao().getById(it, userId) }
        val history = db.chatDao().getHistory(userId, characterId, branchId)
        val roomMsgs = if (roomId != null) db.roomChatDao().getRecentMessages(roomId, userId).reversed() else emptyList()
        val emotion = db.emotionDao().getForCharacter(userId, characterId)
        val world = character.worldId?.let { db.worldDao().getById(it, userId) }
        ArtContextAnalyzer.analyzeChatContext(
            character = character,
            personaName = persona?.name ?: user?.displayName,
            history = history,
            roomMessages = roomMsgs,
            emotion = emotion,
            world = world
        )
    }

    suspend fun generateManualArt(
        userId: Long,
        characterId: Long,
        roomId: Long?,
        scenePrompt: String,
        extraPrompt: String,
        overrideEngineMode: String?
    ): ArtGenerationEntity {
        val character = db.characterDao().getById(characterId, userId)
            ?: throw IllegalStateException("Персонаж не найден")
        val emotion = db.emotionDao().getForCharacter(userId, characterId)
        return artEngine.generateArt(
            userId = userId,
            character = character,
            roomId = roomId,
            emotion = emotion,
            scenePrompt = scenePrompt,
            extraPrompt = extraPrompt,
            overrideEngineMode = overrideEngineMode
        )
    }

    suspend fun deleteArt(userId: Long, artId: Long) = artEngine.deleteArt(userId, artId)

    suspend fun exportArtToGallery(art: ArtGenerationEntity): Result<String> = artEngine.exportToGallery(art)

    suspend fun copyArtToUri(art: ArtGenerationEntity, uri: Uri): Result<Unit> = artEngine.copyArtToUri(art, uri)

    fun getArtShareUri(imagePath: String): Uri? = artEngine.getShareUri(imagePath)

    // ============================================
    // VOICE ENGINE & PROVIDER
    // ============================================
    fun observeVoiceProviderConfig(userId: Long): Flow<VoiceProviderConfigEntity?> =
        db.voiceProviderConfigDao().observe(userId)

    fun getVoiceProviderRawKey(userId: Long): String = secureKeyStore.getVoiceProviderApiKey(userId)

    fun getVoiceProviderMaskedKey(userId: Long): String {
        val key = secureKeyStore.getVoiceProviderApiKey(userId)
        if (key.isBlank()) return "Не задан"
        return if (key.length <= 8) "••••" else "${key.take(4)}••••${key.takeLast(4)}"
    }

    suspend fun saveVoiceProviderConfig(config: VoiceProviderConfigEntity, rawKey: String?) {
        val clean = SecureKeyStore.sanitizeApiKey(rawKey.orEmpty())
        if (clean.isNotBlank()) {
            secureKeyStore.saveVoiceProviderApiKey(config.userId, clean)
        }
        db.voiceProviderConfigDao().upsert(config.copy(updatedAt = System.currentTimeMillis()))
        if (clean.isNotBlank()) {
            notifyKeyChanged()
        }
    }

    fun deleteVoiceProviderKey(userId: Long) {
        secureKeyStore.deleteVoiceProviderApiKey(userId)
        notifyKeyChanged()
    }

    // ============================================
    // USER DATA EXPORT & RESTORE (EXCLUDING SECRETS)
    // ============================================
    private val userDataBackupManager by lazy { UserDataBackupManager(db) }

    suspend fun exportUserDataToUri(userId: Long, targetUri: Uri): Result<UserBackupSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val snapshot = BackupSettingsSnapshot(
                    appLanguage = getAppLanguage(),
                    nsfwEnabled = isNsfwEnabled(userId),
                    autoMemoryEnabled = isAutoMemoryEnabled(userId),
                    memoryContextLimit = getMemoryContextLimit(userId),
                    emotionEngineEnabled = isEmotionEngineEnabled(userId),
                    narrativeSettings = getGlobalNarrativeSettings(userId)
                )
                val (json, summary) = userDataBackupManager.exportToJson(userId, snapshot)
                context.contentResolver.openOutputStream(targetUri)?.use { os ->
                    os.write(json.toByteArray(Charsets.UTF_8))
                } ?: throw IllegalStateException("Не удалось открыть файл для записи резервной копии")
                summary
            }
        }

    suspend fun restoreUserDataFromUri(
        userId: Long,
        sourceUri: Uri,
        mode: BackupRestoreMode = BackupRestoreMode.SKIP_DUPLICATES
    ): Result<UserBackupSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rawJson = context.contentResolver.openInputStream(sourceUri)?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    ?: throw IllegalStateException("Не удалось прочитать выбранный файл резервной копии")
                userDataBackupManager.restoreFromJson(
                    targetUserId = userId,
                    rawJson = rawJson,
                    mode = mode
                ) { restoredSettings ->
                    setAppLanguage(restoredSettings.appLanguage)
                    setNsfwEnabled(userId, restoredSettings.nsfwEnabled)
                    setAutoMemoryEnabled(userId, restoredSettings.autoMemoryEnabled)
                    setMemoryContextLimit(userId, restoredSettings.memoryContextLimit)
                    setEmotionEngineEnabled(userId, restoredSettings.emotionEngineEnabled)
                    setGlobalNarrativeSettings(userId, restoredSettings.narrativeSettings)
                }
            }
        }

    suspend fun testVoiceProvider(
        userId: Long,
        apiUrl: String,
        rawKey: String,
        model: String,
        voiceId: String,
        timeoutSec: Int
    ): ProviderTestResult {
        val effectiveKey = SecureKeyStore.sanitizeApiKey(rawKey)
            .ifBlank { secureKeyStore.getVoiceProviderApiKey(userId) }
        val res = voiceEngine.testVoiceConnection(apiUrl, effectiveKey, model, voiceId, timeoutSec)
        val existing = db.voiceProviderConfigDao().get(userId)
        if (existing != null) {
            val statusLabel = if (res.success) "OK (${res.latencyMs} мс)" else "Ошибка: ${res.error?.take(48)}"
            db.voiceProviderConfigDao().upsert(
                existing.copy(lastTestStatus = statusLabel, lastTestedAt = System.currentTimeMillis())
            )
        }
        return res
    }

    // ============================================
    // GLOBAL APP-WIDE THEME CUSTOMIZATION
    // ============================================
    fun getAppThemeConfig(): com.example.ui.theme.AppThemeConfig {
        val presetId = prefs.getString("app_theme_preset_id", "emerald") ?: "emerald"
        val prim = prefs.getString("app_theme_primary_hex", "#4CAF72") ?: "#4CAF72"
        val sec = prefs.getString("app_theme_secondary_hex", "#4A7CF7") ?: "#4A7CF7"
        val bg = prefs.getString("app_theme_bg_hex", "#050908") ?: "#050908"
        val iconBg = prefs.getString("app_theme_icon_bg_hex", "") ?: ""
        val iconStyle = prefs.getString("app_theme_icon_bg_style", "tinted") ?: "tinted"
        val iconCorner = prefs.getString("app_theme_icon_corner_shape", "rounded") ?: "rounded"
        return com.example.ui.theme.AppThemeConfig(
            presetId = presetId,
            primaryColorHex = prim,
            secondaryColorHex = sec,
            backgroundColorHex = bg,
            iconBgColorHex = iconBg,
            iconBgStyle = iconStyle,
            iconCornerShape = iconCorner
        )
    }

    fun saveAppThemeConfig(config: com.example.ui.theme.AppThemeConfig) {
        prefs.edit()
            .putString("app_theme_preset_id", config.presetId)
            .putString("app_theme_primary_hex", config.primaryColorHex)
            .putString("app_theme_secondary_hex", config.secondaryColorHex)
            .putString("app_theme_bg_hex", config.backgroundColorHex)
            .putString("app_theme_icon_bg_hex", config.iconBgColorHex)
            .putString("app_theme_icon_bg_style", config.iconBgStyle)
            .putString("app_theme_icon_corner_shape", config.iconCornerShape)
            .apply()
    }
}

