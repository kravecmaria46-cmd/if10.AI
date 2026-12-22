package com.example.data.ai

import com.example.data.local.CharacterEntity
import com.example.data.local.CharacterGoalEntity
import com.example.data.local.ChatHistoryEntity
import com.example.data.local.LoreEntryEntity
import com.example.data.local.MemoryEntity
import com.example.data.local.RoomChatMessageEntity
import kotlin.math.ceil

/**
 * Provider- and Cyrillic-aware token estimator used by ContextBudgetManager & ContextValidator.
 * Supports an optional model-specific tokenizer callback with safe conservative fallback.
 */
object ContextTokenEstimator {

    data class TokenEstimateProfile(
        val id: String,
        val cyrillicCharsPerToken: Float,
        val latinCharsPerToken: Float,
        val otherCharsPerToken: Float,
        val messageWrapperTokens: Int,
        val conversationPrimingTokens: Int
    )

    data class EstimationResult(
        val tokens: Int,
        val mode: String,
        val warning: String? = null
    )

    private val defaultProfile = TokenEstimateProfile(
        id = "conservative_default",
        cyrillicCharsPerToken = 2.2f,
        latinCharsPerToken = 3.5f,
        otherCharsPerToken = 2.4f,
        messageWrapperTokens = 5,
        conversationPrimingTokens = 3
    )

    fun profileFor(budgetProfile: ModelBudgetProfile?): TokenEstimateProfile {
        if (budgetProfile == null) return defaultProfile
        val key = "${budgetProfile.providerName} ${budgetProfile.modelName}".lowercase()
        return when {
            budgetProfile.isLocal -> TokenEstimateProfile(
                id = "local_gguf_conservative",
                cyrillicCharsPerToken = 2.0f,
                latinCharsPerToken = 3.3f,
                otherCharsPerToken = 2.1f,
                messageWrapperTokens = 6,
                conversationPrimingTokens = 4
            )
            key.contains("gemini") -> TokenEstimateProfile(
                id = "gemini_estimated",
                cyrillicCharsPerToken = 2.6f,
                latinCharsPerToken = 3.8f,
                otherCharsPerToken = 2.5f,
                messageWrapperTokens = 4,
                conversationPrimingTokens = 2
            )
            key.contains("claude") -> TokenEstimateProfile(
                id = "claude_estimated",
                cyrillicCharsPerToken = 2.5f,
                latinCharsPerToken = 3.7f,
                otherCharsPerToken = 2.4f,
                messageWrapperTokens = 5,
                conversationPrimingTokens = 3
            )
            key.contains("deepseek") || key.contains("qwen") -> TokenEstimateProfile(
                id = "deepseek_qwen_estimated",
                cyrillicCharsPerToken = 2.2f,
                latinCharsPerToken = 3.5f,
                otherCharsPerToken = 2.3f,
                messageWrapperTokens = 5,
                conversationPrimingTokens = 3
            )
            key.contains("polza") || key.contains("gpt") || key.contains("openai") -> TokenEstimateProfile(
                id = "openai_compat_estimated",
                cyrillicCharsPerToken = 2.1f,
                latinCharsPerToken = 3.6f,
                otherCharsPerToken = 2.3f,
                messageWrapperTokens = 5,
                conversationPrimingTokens = 3
            )
            else -> defaultProfile
        }
    }

    fun estimate(
        text: String,
        budgetProfile: ModelBudgetProfile? = null,
        tokenizer: ((String) -> Int)? = null
    ): Int = estimateDetailed(text, budgetProfile, tokenizer).tokens

    fun estimateDetailed(
        text: String,
        budgetProfile: ModelBudgetProfile? = null,
        tokenizer: ((String) -> Int)? = null
    ): EstimationResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return EstimationResult(0, if (tokenizer != null) "custom_tokenizer" else profileFor(budgetProfile).id)
        }
        val profile = profileFor(budgetProfile)
        if (tokenizer != null) {
            try {
                val exact = tokenizer(trimmed)
                if (exact >= 0) {
                    return EstimationResult(exact, "custom_tokenizer")
                }
            } catch (e: Exception) {
                val fallback = estimateConservative(trimmed, profile)
                return EstimationResult(
                    tokens = fallback,
                    mode = "${profile.id}_fallback",
                    warning = "Ошибка токенизатора (${e.message ?: e::class.simpleName}), применена консервативная оценка"
                )
            }
        }
        return EstimationResult(estimateConservative(trimmed, profile), profile.id)
    }

    fun estimateMessages(
        messages: List<UnifiedMessage>,
        budgetProfile: ModelBudgetProfile? = null,
        tokenizer: ((String) -> Int)? = null
    ): Int = estimateMessagesDetailed(messages, budgetProfile, tokenizer).tokens

    fun estimateMessagesDetailed(
        messages: List<UnifiedMessage>,
        budgetProfile: ModelBudgetProfile? = null,
        tokenizer: ((String) -> Int)? = null
    ): EstimationResult {
        if (messages.isEmpty()) return EstimationResult(0, profileFor(budgetProfile).id)
        val profile = profileFor(budgetProfile)
        var total = profile.conversationPrimingTokens
        var warning: String? = null
        var usedMode = if (tokenizer != null) "custom_tokenizer" else profile.id
        for (msg in messages) {
            val authorOverhead = msg.authorName?.takeIf { it.isNotBlank() }?.let {
                estimateConservative(it, profile) + 1
            } ?: 0
            val est = estimateDetailed(msg.content, budgetProfile, tokenizer)
            if (est.warning != null && warning == null) {
                warning = est.warning
                usedMode = est.mode
            }
            total += est.tokens + authorOverhead + profile.messageWrapperTokens
        }
        return EstimationResult(total, usedMode, warning)
    }

    private fun estimateConservative(text: String, profile: TokenEstimateProfile): Int {
        var cyrillic = 0
        var latin = 0
        var other = 0
        for (ch in text) {
            when {
                ch in '\u0400'..'\u04FF' -> cyrillic++
                ch in 'a'..'z' || ch in 'A'..'Z' -> latin++
                else -> other++
            }
        }
        val raw = (cyrillic / profile.cyrillicCharsPerToken) +
            (latin / profile.latinCharsPerToken) +
            (other / profile.otherCharsPerToken)
        return ceil(raw).toInt().coerceAtLeast(1)
    }
}

/**
 * Thread-safe LRU cache for reusable context slices (CharacterCore block)
 * with strict multi-tenant isolation (userId, characterId, roomId, branchId, sceneId, model config),
 * full domain-version verification across every invalidation domain, and safe rebuild fallback.
 */
object ContextCache {
    private const val MAX_ENTRIES = 64

    data class ScopeKey(
        val userId: Long,
        val characterId: Long,
        val roomId: Long? = null,
        val branchId: Long = 0L,
        val sceneId: String = "",
        val compactForLocal: Boolean = false,
        val providerName: String = "",
        val modelName: String = "",
        val contextWindowTokens: Int = 0,
        val maxInputTokens: Int = 0
    )

    data class CachedCoreSlice(
        val key: ScopeKey,
        val coreSignature: String,
        val domainVersionSnapshot: String,
        val coreBlock: String,
        val createdAtMs: Long
    )

    data class CacheLookupResult(
        val coreBlock: String,
        val cacheHit: Boolean,
        val versionTag: String,
        val bypassReason: String? = null
    )

    private val lock = Any()
    private val coreCache = object : LinkedHashMap<ScopeKey, CachedCoreSlice>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<ScopeKey, CachedCoreSlice>?): Boolean =
            size > MAX_ENTRIES
    }
    private val domainVersions = mutableMapOf<String, Long>()
    private var totalHits: Long = 0L
    private var totalMisses: Long = 0L
    private var totalInvalidations: Long = 0L

    fun getOrBuildCoreBlock(
        request: ContextBuildRequest,
        observedNotes: List<String> = emptyList()
    ): Pair<String, Boolean> {
        val detailed = getOrBuildCoreBlockDetailed(request, observedNotes)
        return detailed.coreBlock to detailed.cacheHit
    }

    fun getOrBuildCoreBlockDetailed(
        request: ContextBuildRequest,
        observedNotes: List<String> = emptyList()
    ): CacheLookupResult {
        val sceneTag = request.sceneState?.currentScene?.sceneId ?: request.sceneId.orEmpty()
        val worldId = request.worldContext?.world?.id
        val versionSnapshot = computeVersionSnapshot(
            userId = request.userId,
            characterId = request.speaker.id,
            roomId = request.roomId,
            worldId = worldId
        )

        if (request.cacheDisabled) {
            val built = buildCoreSafely(request, observedNotes)
            synchronized(lock) { totalMisses++ }
            return CacheLookupResult(built, cacheHit = false, versionTag = versionSnapshot, bypassReason = "cache_disabled")
        }

        val key = ScopeKey(
            userId = request.userId,
            characterId = request.speaker.id,
            roomId = request.roomId,
            branchId = request.branchId,
            sceneId = sceneTag,
            compactForLocal = request.compactNarrativeForLocal,
            providerName = request.budgetProfile.providerName,
            modelName = request.budgetProfile.modelName,
            contextWindowTokens = request.budgetProfile.contextWindowTokens,
            maxInputTokens = request.budgetProfile.maxInputTokens
        )
        val signature = buildCoreSignature(request, sceneTag, observedNotes)

        try {
            synchronized(lock) {
                val cached = coreCache[key]
                if (cached != null &&
                    cached.key.userId == request.userId &&
                    cached.key.characterId == request.speaker.id &&
                    cached.coreSignature == signature &&
                    cached.domainVersionSnapshot == versionSnapshot
                ) {
                    totalHits++
                    return CacheLookupResult(
                        coreBlock = cached.coreBlock,
                        cacheHit = true,
                        versionTag = versionSnapshot
                    )
                }
                if (cached != null) {
                    coreCache.remove(key)
                }
                totalMisses++
            }
        } catch (_: Exception) {
            val built = buildCoreSafely(request, observedNotes)
            return CacheLookupResult(built, cacheHit = false, versionTag = versionSnapshot, bypassReason = "cache_read_error_rebuilt")
        }

        val built = buildCoreSafely(request, observedNotes)
        try {
            synchronized(lock) {
                // Re-check version snapshot before storing so concurrent mutations never store stale slices
                val latestSnapshot = computeVersionSnapshot(
                    userId = request.userId,
                    characterId = request.speaker.id,
                    roomId = request.roomId,
                    worldId = worldId
                )
                if (latestSnapshot == versionSnapshot) {
                    coreCache[key] = CachedCoreSlice(
                        key = key,
                        coreSignature = signature,
                        domainVersionSnapshot = latestSnapshot,
                        coreBlock = built,
                        createdAtMs = request.nowMs
                    )
                }
            }
        } catch (_: Exception) {
            return CacheLookupResult(built, cacheHit = false, versionTag = versionSnapshot, bypassReason = "cache_write_error")
        }
        return CacheLookupResult(built, cacheHit = false, versionTag = versionSnapshot)
    }

    private fun buildCoreSafely(request: ContextBuildRequest, observedNotes: List<String>): String =
        CharacterCoreBuilder.buildPromptBlock(
            character = request.speaker,
            mode = request.mode,
            allowNsfw = request.allowNsfw,
            isRoomContext = request.roomId != null,
            compactForLocal = request.compactNarrativeForLocal,
            observedHistoryNotes = observedNotes
        )

    fun invalidateForCharacter(
        userId: Long,
        characterId: Long,
        domain: ContextCacheDomain = ContextCacheDomain.ALL
    ) {
        synchronized(lock) {
            totalInvalidations++
            bumpVersion("u:$userId:c:$characterId:${domain.name}")
            if (domain == ContextCacheDomain.ALL || domain == ContextCacheDomain.CHARACTER ||
                domain == ContextCacheDomain.MEMORY || domain == ContextCacheDomain.RELATIONSHIP ||
                domain == ContextCacheDomain.EMOTION || domain == ContextCacheDomain.GOAL ||
                domain == ContextCacheDomain.SCENE || domain == ContextCacheDomain.ACCESS ||
                domain == ContextCacheDomain.HISTORY || domain == ContextCacheDomain.WORLD ||
                domain == ContextCacheDomain.LORE
            ) {
                coreCache.keys.removeAll { it.userId == userId && it.characterId == characterId }
            }
        }
    }

    fun invalidateForRoom(
        userId: Long,
        roomId: Long,
        domain: ContextCacheDomain = ContextCacheDomain.ALL
    ) {
        synchronized(lock) {
            totalInvalidations++
            bumpVersion("u:$userId:r:$roomId:${domain.name}")
            coreCache.keys.removeAll { it.userId == userId && it.roomId == roomId }
        }
    }

    fun invalidateForWorld(userId: Long, worldId: Long) {
        synchronized(lock) {
            totalInvalidations++
            bumpVersion("u:$userId:w:$worldId")
            coreCache.keys.removeAll { it.userId == userId }
        }
    }

    fun invalidateForAccess(userId: Long, characterId: Long? = null, roomId: Long? = null) {
        synchronized(lock) {
            totalInvalidations++
            if (characterId != null) {
                bumpVersion("u:$userId:c:$characterId:${ContextCacheDomain.ACCESS.name}")
                coreCache.keys.removeAll { it.userId == userId && it.characterId == characterId }
            }
            if (roomId != null) {
                bumpVersion("u:$userId:r:$roomId:${ContextCacheDomain.ACCESS.name}")
                coreCache.keys.removeAll { it.userId == userId && it.roomId == roomId }
            }
            if (characterId == null && roomId == null) {
                bumpVersion("u:$userId:${ContextCacheDomain.ACCESS.name}")
                coreCache.keys.removeAll { it.userId == userId }
            }
        }
    }

    fun invalidateForUser(userId: Long) {
        synchronized(lock) {
            totalInvalidations++
            bumpVersion("u:$userId")
            coreCache.keys.removeAll { it.userId == userId }
        }
    }

    fun clearAllForTests() {
        synchronized(lock) {
            coreCache.clear()
            domainVersions.clear()
            totalHits = 0L
            totalMisses = 0L
            totalInvalidations = 0L
        }
    }

    fun stats(): Triple<Long, Long, Long> = synchronized(lock) {
        Triple(totalHits, totalMisses, totalInvalidations)
    }

    fun invalidationCount(): Long = synchronized(lock) { totalInvalidations }

    fun entryCount(): Int = synchronized(lock) { coreCache.size }

    private fun bumpVersion(tag: String) {
        domainVersions[tag] = (domainVersions[tag] ?: 0L) + 1L
    }

    private fun computeVersionSnapshot(
        userId: Long,
        characterId: Long,
        roomId: Long?,
        worldId: Long?
    ): String = synchronized(lock) {
        val parts = mutableListOf<String>()
        parts += "u=${domainVersions["u:$userId"] ?: 0L}"
        parts += "ua=${domainVersions["u:$userId:${ContextCacheDomain.ACCESS.name}"] ?: 0L}"
        for (d in ContextCacheDomain.entries) {
            val v = domainVersions["u:$userId:c:$characterId:${d.name}"] ?: 0L
            if (v > 0L) parts += "c.${d.name}=$v"
        }
        if (roomId != null) {
            for (d in ContextCacheDomain.entries) {
                val v = domainVersions["u:$userId:r:$roomId:${d.name}"] ?: 0L
                if (v > 0L) parts += "r.${d.name}=$v"
            }
        }
        if (worldId != null) {
            val wv = domainVersions["u:$userId:w:$worldId"] ?: 0L
            if (wv > 0L) parts += "w=$wv"
        }
        parts.joinToString("|")
    }

    private fun buildCoreSignature(
        request: ContextBuildRequest,
        sceneTag: String,
        observedNotes: List<String>
    ): String {
        val c = request.speaker
        return listOf(
            request.userId,
            c.id,
            c.userId,
            c.updatedAt,
            c.name,
            c.role.orEmpty(),
            c.personality.orEmpty(),
            c.temperament.orEmpty(),
            c.backstory.orEmpty(),
            c.appearance.orEmpty(),
            c.speechStyle.orEmpty(),
            c.voice.orEmpty(),
            c.goals.orEmpty(),
            c.fearsAndSecrets.orEmpty(),
            c.userRelation.orEmpty(),
            c.keyTraits.orEmpty(),
            request.mode,
            request.allowNsfw,
            request.roomId != null,
            request.compactNarrativeForLocal,
            request.accessPolicyVersion,
            request.selectedVersionId ?: -1L,
            sceneTag,
            request.budgetProfile.providerName,
            request.budgetProfile.modelName,
            request.budgetProfile.contextWindowTokens,
            request.budgetProfile.maxInputTokens,
            request.emotionState?.updatedAt ?: 0L,
            request.relationshipState?.updatedAt ?: 0L,
            request.goalEntities.maxOfOrNull { it.updatedAt } ?: 0L,
            request.memoryEntities.size,
            request.memoryEntities.maxOfOrNull { it.updatedAt } ?: 0L,
            request.chatHistory.size,
            request.chatHistory.lastOrNull()?.id ?: 0L,
            request.roomMessages.size,
            request.roomMessages.lastOrNull()?.id ?: 0L,
            observedNotes.joinToString("|")
        ).joinToString("#")
    }
}

/**
 * Collects heterogeneous context signals (character core, emotion, memories, lore, relationships,
 * autonomous goals, world state, scene presence, and full chat/room history including older unresolved items)
 * into typed [ContextMarker]s with strict multi-tenant scoping and fault isolation for optional sources.
 */
object ContextCollector {

    data class CollectionResult(
        val markers: List<ContextMarker>,
        val warnings: List<String> = emptyList()
    )

    private val promiseCueRegex = Regex(
        "(?:обеща[юешь]|клянусь|даю слово|договорились|обязательно\\s+(?:верну|принесу|сделаю|помогу|приду|расскажу)|не\\s+подведу|promise|swear)",
        RegexOption.IGNORE_CASE
    )
    private val assumptionCueRegex = Regex(
        "(?:может\\s+быть|возможно|наверное|кажется|подозреваю|допускаю|предполагаю|если\\s+не\\s+ошибаюсь|вроде\\s+бы|maybe|perhaps|suspect)",
        RegexOption.IGNORE_CASE
    )
    private val sceneShiftCueRegex = Regex(
        "(?:перешл[иа]|вошл[иа]\\s+в|вышл[иа]\\s+из|ушл[иа]\\s+из|оказал(?:ся|ась|ись)\\s+в|наступил[оа]?\\s+(?:утро|ночь|вечер)|сменилась\\s+сцена|покинул[аи]?)",
        RegexOption.IGNORE_CASE
    )
    internal val privateWhisperRegex = Regex(
        "^\\s*\\[(?:лично|ш[её]пот|приватно|whisper|private)(?:\\s+(?:для|to|:))?\\s*([^\\]]+)\\]",
        RegexOption.IGNORE_CASE
    )

    fun collect(request: ContextBuildRequest): List<ContextMarker> = collectWithDiagnostics(request).markers

    fun collectWithDiagnostics(request: ContextBuildRequest): CollectionResult {
        val out = mutableListOf<ContextMarker>()
        val warnings = mutableListOf<String>()
        val sp = request.speaker
        val currentSceneId = request.sceneState?.currentScene?.sceneId ?: request.sceneId
        val reqUserId = request.userId

        // Guard: if speaker belongs to another account, do NOT collect their private context
        val speakerAccountMismatch = reqUserId > 0L && sp.userId > 0L && sp.userId != reqUserId
        if (speakerAccountMismatch) {
            warnings += "Нарушение принадлежности аккаунта: speaker.userId=${sp.userId} != request.userId=$reqUserId"
            return CollectionResult(emptyList(), warnings)
        }

        // 1. Own fears & secrets (STRICTLY OWNER_ONLY so they never bleed across speakers in rooms)
        runOptionalSource("CharacterProfile", warnings) {
            sp.fearsAndSecrets?.takeIf { it.isNotBlank() }?.let { secretText ->
                out += ContextMarker(
                    id = "char_secret_${sp.id}",
                    source = "CharacterProfile",
                    category = ContextCategory.SECRET,
                    content = secretText.trim(),
                    ownerCharacterId = sp.id,
                    ownerName = sp.name,
                    ownerUserId = sp.userId,
                    timestampMs = safeTimestamp(sp.updatedAt),
                    reliability = MemoryReliability.EXPLICIT,
                    epistemicSource = ContextEpistemicSource.SYSTEM_CORE,
                    confirmationStatus = ContextConfirmationStatus.CONFIRMED,
                    importance = 0.88f,
                    sceneId = currentSceneId,
                    visibility = ContextVisibility.OWNER_ONLY,
                    witnessNames = setOf(sp.name),
                    isSecret = true,
                    isPermanent = true
                )
            }
        }

        // 2. Emotion state (OWNER_ONLY)
        runOptionalSource("EmotionEngine", warnings) {
            request.emotionState?.let { emo ->
                if (reqUserId > 0L && emo.userId > 0L && emo.userId != reqUserId) return@let
                if (emo.characterId != sp.id) return@let
                val emoText = EmotionPersonalityDynamics.formatPromptBlock(emo, sp)
                if (emoText.isNotBlank()) {
                    out += ContextMarker(
                        id = "emo_${sp.id}_${safeTimestamp(emo.updatedAt)}",
                        source = "EmotionEngine",
                        category = ContextCategory.EMOTION,
                        content = emoText,
                        ownerCharacterId = sp.id,
                        ownerName = sp.name,
                        ownerUserId = emo.userId,
                        timestampMs = safeTimestamp(emo.updatedAt),
                        reliability = MemoryReliability.EXPLICIT,
                        epistemicSource = ContextEpistemicSource.CHARACTER_OPINION,
                        confirmationStatus = ContextConfirmationStatus.CONFIRMED,
                        importance = 0.82f,
                        sceneId = currentSceneId,
                        visibility = ContextVisibility.OWNER_ONLY,
                        witnessNames = setOf(sp.name)
                    )
                }
            }
        }

        // 3. Scene status & room cast
        runOptionalSource("ScenePresenceTracker", warnings) {
            if (request.roomId != null) {
                val activePresent = request.sceneState?.let {
                    try {
                        ScenePresenceTracker.activeParticipants(it, request.nowMs)
                    } catch (_: Exception) {
                        emptySet()
                    }
                }.orEmpty()
                val sceneDesc = buildString {
                    append("СЦЕНА: КОМНАТА «${request.roomName.orEmpty()}»")
                    if (!request.roomDescription.isNullOrBlank()) append(" — ${request.roomDescription.trim()}")
                    if (activePresent.isNotEmpty()) append(". Сейчас в сцене: ${activePresent.joinToString(", ")}")
                    else append(". Присутствие участников не подтверждено.")
                }
                out += ContextMarker(
                    id = "scene_room_${request.roomId}_${currentSceneId ?: "active"}",
                    source = "ScenePresenceTracker",
                    category = ContextCategory.SCENE,
                    content = sceneDesc,
                    ownerCharacterId = null,
                    ownerUserId = reqUserId.takeIf { it > 0L },
                    timestampMs = safeTimestamp(request.sceneStartedAtMs.takeIf { it > 0L } ?: request.nowMs),
                    reliability = if (request.sceneState != null) MemoryReliability.EXPLICIT else MemoryReliability.UNCERTAIN,
                    epistemicSource = if (request.sceneState != null) ContextEpistemicSource.CONFIRMED_EVENT else ContextEpistemicSource.ASSUMPTION,
                    confirmationStatus = if (request.sceneState != null) ContextConfirmationStatus.CONFIRMED else ContextConfirmationStatus.UNCONFIRMED,
                    importance = 0.94f,
                    sceneId = currentSceneId,
                    visibility = ContextVisibility.GROUP_VISIBLE,
                    witnessNames = activePresent
                )
            }
        }

        // 4. Relationships
        runOptionalSource("RelationshipEngine", warnings) {
            request.relationshipState?.let { rel ->
                if (reqUserId > 0L && rel.userId > 0L && rel.userId != reqUserId) return@let
                val relBlock = RelationshipPromptFormatter.buildChatRelationContext(
                    character = sp,
                    persona = request.persona,
                    relationship = rel,
                    compactForLocal = request.compactNarrativeForLocal
                )
                if (relBlock.isNotBlank()) {
                    out += ContextMarker(
                        id = "rel_${sp.id}_${rel.id}",
                        source = "RelationshipEngine",
                        category = ContextCategory.RELATIONSHIP,
                        content = relBlock,
                        ownerCharacterId = sp.id,
                        ownerName = sp.name,
                        ownerUserId = rel.userId,
                        timestampMs = safeTimestamp(rel.updatedAt),
                        reliability = MemoryReliability.EXPLICIT,
                        epistemicSource = ContextEpistemicSource.OBSERVATION,
                        confirmationStatus = ContextConfirmationStatus.CONFIRMED,
                        importance = 0.85f,
                        sceneId = currentSceneId,
                        visibility = ContextVisibility.PRIVATE_SHARED,
                        witnessNames = setOfNotNull(sp.name, request.persona?.name),
                        participantNames = setOfNotNull(sp.name, request.persona?.name)
                    )
                }
            }
            request.characterRelationsSummary.forEachIndexed { idx, line ->
                if (line.isNotBlank()) {
                    out += ContextMarker(
                        id = "room_rel_${sp.id}_$idx",
                        source = "RelationshipEngine",
                        category = ContextCategory.RELATIONSHIP,
                        content = line.trim(),
                        ownerCharacterId = sp.id,
                        ownerName = sp.name,
                        ownerUserId = reqUserId.takeIf { it > 0L },
                        timestampMs = safeTimestamp(request.nowMs),
                        reliability = MemoryReliability.EXPLICIT,
                        epistemicSource = ContextEpistemicSource.CHARACTER_OPINION,
                        confirmationStatus = ContextConfirmationStatus.CONFIRMED,
                        importance = 0.80f,
                        sceneId = currentSceneId,
                        visibility = ContextVisibility.OWNER_ONLY,
                        witnessNames = setOf(sp.name)
                    )
                }
            }
        }

        // 5. Autonomous Goals & Intentions (marked PROSPECTIVE so intentions never become realized facts)
        runOptionalSource("AutonomousGoalEngine", warnings) {
            if (request.goalEntities.isNotEmpty()) {
                request.goalEntities.forEach { goal ->
                    if (reqUserId > 0L && goal.userId > 0L && goal.userId != reqUserId) return@forEach
                    if (goal.status == GoalStatus.ABANDONED.id || goal.status == GoalStatus.COMPLETED.id) return@forEach
                    if (goal.title.isBlank()) return@forEach
                    val isOwn = goal.characterId == sp.id
                    val isSecretGoal = goal.secrecyLevel == GoalSecrecyLevel.SECRET.id
                    val cat = if (isSecretGoal && isOwn) ContextCategory.SECRET else ContextCategory.GOAL
                    val importanceNorm = ((goal.importance * 0.6f + goal.urgency * 0.4f) / 10f).coerceIn(0.35f, 0.96f)
                    out += ContextMarker(
                        id = "goal_${goal.id}",
                        source = "AutonomousGoalEngine",
                        category = cat,
                        content = formatSingleGoalMarker(goal),
                        ownerCharacterId = goal.characterId,
                        ownerName = if (isOwn) sp.name else request.otherCharacters.find { it.id == goal.characterId }?.name,
                        ownerUserId = goal.userId,
                        timestampMs = safeTimestamp(goal.updatedAt),
                        reliability = MemoryReliability.EXPLICIT,
                        epistemicSource = ContextEpistemicSource.CHARACTER_OPINION,
                        confirmationStatus = ContextConfirmationStatus.PROSPECTIVE,
                        importance = importanceNorm,
                        sceneId = currentSceneId,
                        visibility = ContextVisibility.OWNER_ONLY,
                        witnessNames = setOf(sp.name),
                        isSecret = isSecretGoal
                    )
                }
            }
            if (request.goalPromptContext.isNotBlank()) {
                out += ContextMarker(
                    id = "goal_ctx_${sp.id}",
                    source = "AutonomousGoalEngine",
                    category = ContextCategory.INTENTION,
                    content = request.goalPromptContext.trim(),
                    ownerCharacterId = sp.id,
                    ownerName = sp.name,
                    ownerUserId = reqUserId.takeIf { it > 0L },
                    timestampMs = safeTimestamp(request.nowMs),
                    reliability = MemoryReliability.EXPLICIT,
                    epistemicSource = ContextEpistemicSource.CHARACTER_OPINION,
                    confirmationStatus = ContextConfirmationStatus.PROSPECTIVE,
                    importance = 0.84f,
                    sceneId = currentSceneId,
                    visibility = ContextVisibility.OWNER_ONLY,
                    witnessNames = setOf(sp.name)
                )
            }
        }

        // 6. Structured MemoryEntity records + string fallback memory hints
        runOptionalSource("MemoryEngine2", warnings) {
            collectMemoryMarkers(request.memoryEntities, reqUserId, isRoomShared = false, currentSceneId = currentSceneId, out = out)
            collectMemoryMarkers(request.roomSharedMemoryEntities, reqUserId, isRoomShared = true, currentSceneId = currentSceneId, out = out)

            if (request.memoryEntities.isEmpty()) {
                request.memoryHints.forEachIndexed { idx, line ->
                    if (line.isNotBlank()) out += markerFromMemoryLine("mem_hint_${sp.id}_$idx", line, isRoomShared = false, sp = sp, userId = reqUserId, sceneId = currentSceneId, nowMs = request.nowMs)
                }
            }
            if (request.roomSharedMemoryEntities.isEmpty()) {
                request.roomSharedMemoryHints.forEachIndexed { idx, line ->
                    if (line.isNotBlank()) out += markerFromMemoryLine("room_mem_hint_${sp.id}_$idx", line, isRoomShared = true, sp = sp, userId = reqUserId, sceneId = currentSceneId, nowMs = request.nowMs)
                }
            }
        }

        // 7. Lore & World State
        runOptionalSource("Lorebook", warnings) {
            if (request.loreEntities.isNotEmpty()) {
                request.loreEntities.forEach { lore ->
                    if (reqUserId > 0L && lore.userId > 0L && lore.userId != reqUserId) return@forEach
                    if (lore.title.isBlank() && lore.content.isBlank()) return@forEach
                    out += ContextMarker(
                        id = "lore_${lore.id}",
                        source = "Lorebook",
                        category = if (lore.isSecret) ContextCategory.SECRET else ContextCategory.KNOWLEDGE,
                        content = "${lore.title}: ${lore.content.take(260)}",
                        ownerCharacterId = lore.characterId,
                        ownerUserId = lore.userId,
                        timestampMs = safeTimestamp(lore.updatedAt),
                        reliability = MemoryReliability.EXPLICIT,
                        epistemicSource = ContextEpistemicSource.SYSTEM_CORE,
                        confirmationStatus = ContextConfirmationStatus.CONFIRMED,
                        importance = (lore.importance / 10f).coerceIn(0.3f, 0.95f),
                        sceneId = currentSceneId,
                        visibility = if (lore.isSecret) ContextVisibility.OWNER_ONLY else ContextVisibility.SYSTEM_PUBLIC,
                        isSecret = lore.isSecret
                    )
                }
            } else {
                request.loreHints.forEachIndexed { idx, loreLine ->
                    if (loreLine.isNotBlank()) {
                        out += ContextMarker(
                            id = "lore_hint_$idx",
                            source = "Lorebook",
                            category = ContextCategory.KNOWLEDGE,
                            content = loreLine.trim(),
                            ownerUserId = reqUserId.takeIf { it > 0L },
                            timestampMs = safeTimestamp(request.nowMs),
                            reliability = MemoryReliability.EXPLICIT,
                            epistemicSource = ContextEpistemicSource.SYSTEM_CORE,
                            confirmationStatus = ContextConfirmationStatus.CONFIRMED,
                            importance = 0.62f,
                            sceneId = currentSceneId,
                            visibility = ContextVisibility.SYSTEM_PUBLIC
                        )
                    }
                }
            }
        }

        runOptionalSource("WorldEngine", warnings) {
            request.worldContext?.let { wc ->
                if (reqUserId > 0L && wc.world.userId > 0L && wc.world.userId != reqUserId) return@let
                val worldSummary = buildString {
                    append("МИР: ${wc.world.name}")
                    if (!wc.world.genre.isNullOrBlank()) append(" (${wc.world.genre})")
                    if (!wc.world.rules.isNullOrBlank()) append(" — Правила: ${wc.world.rules.take(220)}")
                    if (!wc.world.storyPremise.isNullOrBlank()) append(" — Конфликт/завязка: ${wc.world.storyPremise.take(180)}")
                }
                out += ContextMarker(
                    id = "world_${wc.world.id}",
                    source = "WorldEngine",
                    category = ContextCategory.WORLD_STATE,
                    content = worldSummary,
                    ownerUserId = wc.world.userId,
                    timestampMs = safeTimestamp(wc.world.updatedAt),
                    reliability = MemoryReliability.EXPLICIT,
                    epistemicSource = ContextEpistemicSource.SYSTEM_CORE,
                    confirmationStatus = ContextConfirmationStatus.CONFIRMED,
                    importance = 0.78f,
                    sceneId = currentSceneId,
                    visibility = ContextVisibility.SYSTEM_PUBLIC,
                    isPermanent = true
                )
            }
        }

        // 8. Full Chat / Room History scan for older PROMISE / UNRESOLVED / SCENE shifts / ASSUMPTION markers
        runOptionalSource("ChatArchive", warnings) {
            scanChatHistoryMarkers(request, currentSceneId, out)
        }
        runOptionalSource("RoomArchive", warnings) {
            scanRoomHistoryMarkers(request, currentSceneId, out)
        }

        // 9. Current user message epistemic classification (statement vs assumption)
        if (request.currentUserMessage.isNotBlank() && !request.isAutonomousTurn) {
            val isAssumption = assumptionCueRegex.containsMatchIn(request.currentUserMessage)
            out += ContextMarker(
                id = "current_user_turn",
                source = "CurrentTurn",
                category = if (isAssumption) ContextCategory.ASSUMPTION else ContextCategory.BELIEF,
                content = "${request.persona?.name ?: "Пользователь"} утверждает: ${request.currentUserMessage.take(220)}",
                ownerCharacterId = null,
                ownerName = request.persona?.name ?: "Пользователь",
                ownerUserId = reqUserId.takeIf { it > 0L },
                timestampMs = safeTimestamp(request.nowMs),
                reliability = if (isAssumption) MemoryReliability.UNCERTAIN else MemoryReliability.INFERRED,
                epistemicSource = if (isAssumption) ContextEpistemicSource.ASSUMPTION else ContextEpistemicSource.USER_STATEMENT,
                confirmationStatus = ContextConfirmationStatus.UNCONFIRMED,
                importance = 0.85f,
                sceneId = currentSceneId,
                visibility = ContextVisibility.GROUP_VISIBLE
            )
        }

        return CollectionResult(out, warnings)
    }

    private fun runOptionalSource(name: String, warnings: MutableList<String>, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            warnings += "Необязательный источник $name недоступен: ${e.message ?: e::class.simpleName}"
        }
    }

    private fun safeTimestamp(raw: Long): Long = if (raw > 0L) raw else 0L

    private fun collectMemoryMarkers(
        entities: List<MemoryEntity>,
        requestUserId: Long,
        isRoomShared: Boolean,
        currentSceneId: String?,
        out: MutableList<ContextMarker>
    ) {
        entities.filter { it.isEnabled }.forEach { mem ->
            if (requestUserId > 0L && mem.userId > 0L && mem.userId != requestUserId) return@forEach
            if (mem.content.isBlank()) return@forEach
            val rel = MemoryReliability.fromRaw(mem.reliability)
            val tags = mem.contextTagsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            val participants = mem.participantsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            val isPromise = ContextTag.PROMISE.id in tags || promiseCueRegex.containsMatchIn(mem.content)
            val isHearsay = mem.sourceType == "hearsay"
            val isUserTold = mem.perspective == "user_told" || mem.sourceType == "user_message"
            val isSecret = ContextTag.SECRET.id in tags || mem.category.equals("secret", ignoreCase = true)

            val category = when {
                isPromise -> ContextCategory.PROMISE
                isSecret -> ContextCategory.SECRET
                rel == MemoryReliability.UNCERTAIN || isHearsay -> ContextCategory.ASSUMPTION
                mem.memoryType == MemoryType2.RELATIONAL.id -> ContextCategory.RELATIONSHIP
                mem.memoryType == MemoryType2.EMOTIONAL.id -> ContextCategory.EMOTION
                mem.memoryType == MemoryType2.EPISODIC.id -> ContextCategory.EVENT
                else -> ContextCategory.MEMORY
            }
            val epistemic = when {
                isHearsay -> ContextEpistemicSource.HEARSAY
                isUserTold -> ContextEpistemicSource.USER_STATEMENT
                rel == MemoryReliability.UNCERTAIN -> ContextEpistemicSource.SUSPICION
                rel == MemoryReliability.INFERRED -> ContextEpistemicSource.ASSUMPTION
                mem.perspective == "observed" -> ContextEpistemicSource.OBSERVATION
                else -> ContextEpistemicSource.CONFIRMED_EVENT
            }
            val confStatus = when {
                rel == MemoryReliability.CONTRADICTED || !mem.contradictionNote.isNullOrBlank() -> ContextConfirmationStatus.DISPUTED
                epistemic == ContextEpistemicSource.CONFIRMED_EVENT || epistemic == ContextEpistemicSource.OBSERVATION -> ContextConfirmationStatus.CONFIRMED
                else -> ContextConfirmationStatus.UNCONFIRMED
            }
            val visibility = when {
                isSecret && mem.characterId != null -> ContextVisibility.OWNER_ONLY
                isRoomShared || mem.roomId != null -> ContextVisibility.SCENE_WITNESSES
                else -> ContextVisibility.PRIVATE_SHARED
            }
            out += ContextMarker(
                id = "mem_${mem.id}",
                source = if (isRoomShared) "RoomMemory" else "MemoryEngine2",
                category = category,
                content = MemoryRetriever.formatMemoryBlockLine(mem),
                ownerCharacterId = mem.characterId,
                ownerUserId = mem.userId,
                timestampMs = safeTimestamp(mem.eventDate.takeIf { it > 0L } ?: mem.updatedAt),
                reliability = rel,
                epistemicSource = epistemic,
                confirmationStatus = confStatus,
                importance = MemoryScorer.normalizeLegacyImportance(mem.importance),
                sceneId = currentSceneId,
                visibility = visibility,
                witnessNames = participants,
                participantNames = participants,
                tags = tags,
                isSecret = isSecret,
                isPermanent = mem.isPermanent || isPromise || isSecret
            )
        }
    }

    private fun markerFromMemoryLine(
        id: String,
        line: String,
        isRoomShared: Boolean,
        sp: CharacterEntity,
        userId: Long,
        sceneId: String?,
        nowMs: Long
    ): ContextMarker {
        val low = line.lowercase()
        val isPromise = promiseCueRegex.containsMatchIn(low)
        val isUncertain = low.contains("[неподтвержден") || low.contains("hearsay") || low.contains("со слов") || low.contains("uncertain")
        val isInferred = low.contains("inferred") || low.contains("предполож")
        val isContradicted = low.contains("противореч") || low.contains("contradict")
        val epistemic = when {
            low.contains("со слов") -> ContextEpistemicSource.HEARSAY
            isUncertain -> ContextEpistemicSource.SUSPICION
            isInferred -> ContextEpistemicSource.ASSUMPTION
            else -> ContextEpistemicSource.CONFIRMED_EVENT
        }
        return ContextMarker(
            id = id,
            source = if (isRoomShared) "RoomMemoryHint" else "MemoryHint",
            category = when {
                isPromise -> ContextCategory.PROMISE
                isUncertain || isInferred -> ContextCategory.ASSUMPTION
                else -> ContextCategory.MEMORY
            },
            content = line.trim(),
            ownerCharacterId = sp.id,
            ownerName = sp.name,
            ownerUserId = userId.takeIf { it > 0L },
            timestampMs = safeTimestamp(nowMs),
            reliability = when {
                isContradicted -> MemoryReliability.CONTRADICTED
                isUncertain -> MemoryReliability.UNCERTAIN
                isInferred -> MemoryReliability.INFERRED
                else -> MemoryReliability.EXPLICIT
            },
            epistemicSource = epistemic,
            confirmationStatus = when {
                isContradicted -> ContextConfirmationStatus.DISPUTED
                epistemic == ContextEpistemicSource.CONFIRMED_EVENT -> ContextConfirmationStatus.CONFIRMED
                else -> ContextConfirmationStatus.UNCONFIRMED
            },
            importance = if (isPromise) 0.88f else 0.68f,
            sceneId = sceneId,
            visibility = if (isRoomShared) ContextVisibility.SCENE_WITNESSES else ContextVisibility.PRIVATE_SHARED,
            witnessNames = setOf(sp.name),
            isPermanent = isPromise
        )
    }

    private fun scanChatHistoryMarkers(
        request: ContextBuildRequest,
        currentSceneId: String?,
        out: MutableList<ContextMarker>
    ) {
        val history = request.chatHistory.filter {
            request.userId <= 0L || it.userId <= 0L || it.userId == request.userId
        }
        if (history.isEmpty()) return
        val recentCutoff = (history.size - request.budgetProfile.maxHistoryTurns).coerceAtLeast(0)
        val latestSceneShiftIdx = history.indexOfLast {
            sceneShiftCueRegex.containsMatchIn("${it.userMessage} ${it.botResponse}")
        }

        history.forEachIndexed { idx, turn ->
            val botText = if (request.isRegeneration && request.activeVersionContent != null && idx == history.lastIndex) {
                request.activeVersionContent
            } else {
                turn.botResponse
            }
            val combined = "${turn.userMessage} $botText".trim()
            if (combined.isBlank()) return@forEachIndexed
            val isOutsideRecentWindow = idx < recentCutoff
            val safeTs = safeTimestamp(turn.timestamp)

            if (promiseCueRegex.containsMatchIn(combined)) {
                val snippet = extractMatchingSnippet(combined, promiseCueRegex)
                out += ContextMarker(
                    id = "hist_promise_${turn.id}_$idx",
                    source = "ChatArchive",
                    category = ContextCategory.PROMISE,
                    content = "Обещание из истории (ход #${idx + 1}): $snippet",
                    ownerCharacterId = request.speaker.id,
                    ownerName = request.speaker.name,
                    ownerUserId = turn.userId,
                    timestampMs = safeTs,
                    reliability = MemoryReliability.EXPLICIT,
                    epistemicSource = ContextEpistemicSource.CONFIRMED_EVENT,
                    confirmationStatus = ContextConfirmationStatus.CONFIRMED,
                    importance = 0.89f,
                    sceneId = currentSceneId,
                    visibility = ContextVisibility.PRIVATE_SHARED,
                    isPermanent = true
                )
            }

            val userQuestion = turn.userMessage.trim()
            if (userQuestion.contains("?") && (botText.isBlank() || idx >= history.size - 12)) {
                val answeredClearly = botText.length > 45 && !botText.contains("?")
                if (!answeredClearly || botText.isBlank()) {
                    out += ContextMarker(
                        id = "hist_unresolved_${turn.id}_$idx",
                        source = "ChatArchive",
                        category = ContextCategory.UNRESOLVED,
                        content = "Незакрытый вопрос (ход #${idx + 1}): ${userQuestion.take(180)}",
                        ownerCharacterId = request.speaker.id,
                        ownerUserId = turn.userId,
                        timestampMs = safeTs,
                        reliability = MemoryReliability.EXPLICIT,
                        epistemicSource = ContextEpistemicSource.USER_STATEMENT,
                        confirmationStatus = ContextConfirmationStatus.UNCONFIRMED,
                        importance = 0.84f,
                        sceneId = currentSceneId,
                        visibility = ContextVisibility.PRIVATE_SHARED
                    )
                }
            }

            if (latestSceneShiftIdx in (idx + 1)..history.lastIndex && sceneShiftCueRegex.containsMatchIn(combined)) {
                out += ContextMarker(
                    id = "hist_old_scene_${turn.id}_$idx",
                    source = "ChatArchive",
                    category = ContextCategory.SCENE,
                    content = "Прошлая сцена (ход #${idx + 1}): ${combined.take(140)}",
                    ownerUserId = turn.userId,
                    timestampMs = safeTs,
                    sceneId = "archived_scene_$idx",
                    expiresAtMs = safeTimestamp(history[latestSceneShiftIdx].timestamp).takeIf { it > 0L } ?: request.nowMs,
                    visibility = ContextVisibility.PRIVATE_SHARED
                )
            } else if (idx == latestSceneShiftIdx && latestSceneShiftIdx >= 0) {
                out += ContextMarker(
                    id = "hist_cur_scene_${turn.id}_$idx",
                    source = "ChatArchive",
                    category = ContextCategory.SCENE,
                    content = "Текущая смена обстановки (ход #${idx + 1}): ${combined.take(160)}",
                    ownerUserId = turn.userId,
                    timestampMs = safeTs,
                    importance = 0.90f,
                    sceneId = currentSceneId,
                    visibility = ContextVisibility.PRIVATE_SHARED
                )
            }

            if (isOutsideRecentWindow && request.currentUserMessage.isNotBlank()) {
                val sim = TextSimilarity.similarity(request.currentUserMessage, combined)
                val tokenHits = overlapRatio(request.currentUserMessage, combined)
                if (sim >= 0.16f || tokenHits >= 0.25f) {
                    out += ContextMarker(
                        id = "hist_anchor_${turn.id}_$idx",
                        source = "ChatArchive",
                        category = ContextCategory.EVENT,
                        content = "Ранний диалог (ход #${idx + 1}): ${turn.userMessage.take(90)} -> ${botText.take(110)}",
                        ownerCharacterId = request.speaker.id,
                        ownerUserId = turn.userId,
                        timestampMs = safeTs,
                        reliability = MemoryReliability.EXPLICIT,
                        epistemicSource = ContextEpistemicSource.CONFIRMED_EVENT,
                        confirmationStatus = ContextConfirmationStatus.CONFIRMED,
                        importance = (0.58f + sim * 0.4f).coerceIn(0.55f, 0.94f),
                        sceneId = currentSceneId,
                        visibility = ContextVisibility.PRIVATE_SHARED
                    )
                }
            }
        }
    }

    private fun scanRoomHistoryMarkers(
        request: ContextBuildRequest,
        currentSceneId: String?,
        out: MutableList<ContextMarker>
    ) {
        val msgs = request.roomMessages.filter {
            request.userId <= 0L || it.userId <= 0L || it.userId == request.userId
        }
        if (msgs.isEmpty()) return
        val recentCutoff = (msgs.size - request.budgetProfile.maxHistoryTurns).coerceAtLeast(0)
        val state = request.sceneState
        val speakerName = request.speaker.name
        val hasPresenceTrack = state != null && state.events.any { it.participantName.equals(speakerName, ignoreCase = true) }

        msgs.forEachIndexed { idx, msg ->
            if (msg.content.isBlank()) return@forEachIndexed
            val isFromSpeaker = msg.characterId == request.speaker.id || msg.senderName.equals(speakerName, ignoreCase = true)
            val isRelayed = request.knownParticipantRelayMap[msg.id]?.any {
                it.equals(speakerName, ignoreCase = true)
            } == true
            val isPrivateToOther = isPrivateMessageExcludingSpeaker(msg.content, speakerName, isFromSpeaker)
            if (isPrivateToOther) return@forEachIndexed

            val safeTs = safeTimestamp(msg.timestamp)
            val witnessSet = if (state != null && safeTs > 0L) {
                try {
                    ScenePresenceTracker.activeParticipants(state, safeTs)
                } catch (_: Exception) {
                    emptySet()
                }
            } else {
                emptySet()
            }

            // FAIL-CLOSED: absent sceneState or missing presence track NEVER assumes the speaker witnessed the message
            val speakerWasPresent = when {
                isFromSpeaker -> true
                isRelayed -> true
                state == null -> request.allowUnverifiedRoomHistory
                safeTs <= 0L -> false
                state.currentScene.startedAtMs > 0L && safeTs < state.currentScene.startedAtMs -> false
                !hasPresenceTrack -> false
                else -> try {
                    ScenePresenceTracker.isPresentAt(state, speakerName, safeTs)
                } catch (_: Exception) {
                    false
                }
            }
            if (!speakerWasPresent) return@forEachIndexed

            val explicitWitnesses = when {
                isFromSpeaker -> (witnessSet + speakerName).toSet()
                isRelayed -> (witnessSet + speakerName).toSet()
                witnessSet.isNotEmpty() -> witnessSet
                request.allowUnverifiedRoomHistory -> setOf(speakerName, msg.senderName)
                else -> emptySet()
            }

            val epistemic = when {
                isRelayed -> ContextEpistemicSource.HEARSAY
                msg.senderType == "user" -> ContextEpistemicSource.USER_STATEMENT
                else -> ContextEpistemicSource.OBSERVATION
            }
            val relayPrefix = if (isRelayed && !isFromSpeaker) "[Со слов участника] " else ""

            if (promiseCueRegex.containsMatchIn(msg.content)) {
                out += ContextMarker(
                    id = "room_promise_${msg.id}_$idx",
                    source = "RoomArchive",
                    category = ContextCategory.PROMISE,
                    content = "${relayPrefix}Обещание в комнате (${msg.senderName}): ${extractMatchingSnippet(msg.content, promiseCueRegex)}",
                    ownerCharacterId = msg.characterId,
                    ownerName = msg.senderName,
                    ownerUserId = msg.userId,
                    timestampMs = safeTs,
                    reliability = if (isRelayed) MemoryReliability.INFERRED else MemoryReliability.EXPLICIT,
                    epistemicSource = epistemic,
                    confirmationStatus = if (isRelayed) ContextConfirmationStatus.UNCONFIRMED else ContextConfirmationStatus.CONFIRMED,
                    importance = 0.87f,
                    sceneId = currentSceneId,
                    visibility = ContextVisibility.SCENE_WITNESSES,
                    witnessNames = explicitWitnesses,
                    isPermanent = !isRelayed,
                    isRelayed = isRelayed
                )
            }

            if (idx < recentCutoff && request.currentUserMessage.isNotBlank()) {
                val sim = TextSimilarity.similarity(request.currentUserMessage, msg.content)
                if (sim >= 0.18f) {
                    out += ContextMarker(
                        id = "room_anchor_${msg.id}_$idx",
                        source = "RoomArchive",
                        category = ContextCategory.EVENT,
                        content = "${relayPrefix}Ранее в комнате (${msg.senderName}): ${msg.content.take(160)}",
                        ownerCharacterId = msg.characterId,
                        ownerName = msg.senderName,
                        ownerUserId = msg.userId,
                        timestampMs = safeTs,
                        reliability = if (isRelayed) MemoryReliability.INFERRED else MemoryReliability.EXPLICIT,
                        epistemicSource = epistemic,
                        confirmationStatus = if (isRelayed) ContextConfirmationStatus.UNCONFIRMED else ContextConfirmationStatus.CONFIRMED,
                        importance = (0.58f + sim * 0.38f).coerceIn(0.55f, 0.92f),
                        sceneId = currentSceneId,
                        visibility = ContextVisibility.SCENE_WITNESSES,
                        witnessNames = explicitWitnesses,
                        isRelayed = isRelayed
                    )
                }
            }
        }
    }

    internal fun isPrivateMessageExcludingSpeaker(
        content: String,
        speakerName: String,
        isFromSpeaker: Boolean
    ): Boolean {
        if (isFromSpeaker) return false
        val match = privateWhisperRegex.find(content) ?: return false
        val targetList = match.groupValues[1].trim()
        if (targetList.isBlank()) return true
        return !targetList.contains(speakerName, ignoreCase = true)
    }

    private fun formatSingleGoalMarker(goal: CharacterGoalEntity): String {
        val label = GoalStatus.fromId(goal.status).labelRu
        val horizon = GoalHorizon.fromId(goal.timeHorizon).labelRu
        val secrecy = GoalSecrecyLevel.fromId(goal.secrecyLevel).labelRu
        val intentionNote = goal.currentIntention.takeIf { it.isNotBlank() }?.let { " | Текущее намерение: ${it.take(120)}" } ?: ""
        return "[Намерение/Цель — ещё не завершено] «${goal.title}» ($horizon, $label, $secrecy, важн. ${goal.importance}/10, срочн. ${goal.urgency}/10, прогресс ${goal.progress}%)$intentionNote"
    }

    private fun extractMatchingSnippet(text: String, regex: Regex): String {
        val m = regex.find(text) ?: return text.take(160)
        val start = (m.range.first - 30).coerceAtLeast(0)
        val end = (m.range.last + 110).coerceAtMost(text.length)
        return text.substring(start, end).trim()
    }

    private fun overlapRatio(a: String, b: String): Float {
        val ta = a.lowercase().split(Regex("[^\\p{L}\\p{Nd}]+")).filter { it.length >= 3 }.toSet()
        if (ta.isEmpty()) return 0f
        val tb = b.lowercase().split(Regex("[^\\p{L}\\p{Nd}]+")).filter { it.length >= 3 }.toSet()
        if (tb.isEmpty()) return 0f
        return ta.count { it in tb }.toFloat() / ta.size.toFloat()
    }
}

/**
 * Enforces strict fail-closed epistemic boundaries, multi-tenant userId isolation,
 * group witness isolation, expiration, closed scenes, and forbidden fact protection.
 */
object ContextFilter {

    data class FilterOutput(
        val allowed: List<ContextMarker>,
        val excluded: List<ContextExclusionRecord>,
        val restrictionsApplied: List<String>
    )

    fun filter(markers: List<ContextMarker>, request: ContextBuildRequest): FilterOutput {
        val speaker = request.speaker
        val currentSceneId = request.sceneState?.currentScene?.sceneId ?: request.sceneId
        val activeNames = request.sceneState?.let {
            try {
                ScenePresenceTracker.activeParticipants(it, request.nowMs)
            } catch (_: Exception) {
                emptySet()
            }
        }.orEmpty()
        val isRoom = request.roomId != null || request.otherCharacters.isNotEmpty()
        val allowed = mutableListOf<ContextMarker>()
        val excluded = mutableListOf<ContextExclusionRecord>()
        val restrictions = linkedSetOf<String>()

        for (m in markers) {
            // 0. Strict cross-account isolation
            if (request.userId > 0L && m.ownerUserId != null && m.ownerUserId > 0L && m.ownerUserId != request.userId) {
                excluded += ContextExclusionRecord(
                    markerId = m.id,
                    category = m.category,
                    preview = "[CROSS_ACCOUNT_BLOCKED]",
                    reason = "cross_account_isolation",
                    isSecurityRestriction = true,
                    visibility = m.visibility,
                    timestampMs = m.timestampMs
                )
                restrictions += "Межаккаунтная изоляция данных (userId mismatch)"
                continue
            }

            // 1. Expiration / closed archived scene check
            if (m.expiresAtMs != null && m.expiresAtMs in 1..request.nowMs && !m.isPermanent) {
                excluded += ContextExclusionRecord(
                    markerId = m.id,
                    category = m.category,
                    preview = m.content.take(90),
                    reason = "expired_or_closed_scene",
                    isSecurityRestriction = false,
                    visibility = m.visibility,
                    timestampMs = m.timestampMs
                )
                restrictions += "Фильтрация устаревшей сцены/истёкшего контекста"
                continue
            }
            if (!m.sceneId.isNullOrBlank() && !currentSceneId.isNullOrBlank() &&
                m.sceneId != currentSceneId && m.category == ContextCategory.SCENE && !m.isPermanent
            ) {
                excluded += ContextExclusionRecord(
                    markerId = m.id,
                    category = m.category,
                    preview = m.content.take(90),
                    reason = "closed_scene_mismatch",
                    isSecurityRestriction = false,
                    visibility = m.visibility,
                    timestampMs = m.timestampMs
                )
                restrictions += "Исключение неактуального статуса закрытой сцены"
                continue
            }

            // 2. Owner-only & secret isolation across characters
            val ownedByOther = m.ownerCharacterId != null && m.ownerCharacterId != speaker.id
            if (ownedByOther && (m.visibility == ContextVisibility.OWNER_ONLY || m.isSecret || m.category == ContextCategory.SECRET)) {
                excluded += ContextExclusionRecord(
                    markerId = m.id,
                    category = m.category,
                    preview = "[REDACTED_SECRET]",
                    reason = "epistemic_owner_only_isolation",
                    isSecurityRestriction = true,
                    visibility = m.visibility,
                    timestampMs = m.timestampMs
                )
                restrictions += "Изоляция чужих тайн/мыслей/скрытых целей (OWNER_ONLY)"
                continue
            }

            // 3. Private 1:1 memory cannot leak into a different character in a group room
            if (isRoom && ownedByOther && m.visibility == ContextVisibility.PRIVATE_SHARED) {
                val speakerIsParticipant = m.participantNames.any { it.equals(speaker.name, ignoreCase = true) }
                if (!speakerIsParticipant) {
                    excluded += ContextExclusionRecord(
                        markerId = m.id,
                        category = m.category,
                        preview = "[PRIVATE_DIALOGUE_ISOLATED]",
                        reason = "private_dialogue_isolation",
                        isSecurityRestriction = true,
                        visibility = m.visibility,
                        timestampMs = m.timestampMs
                    )
                    restrictions += "Изоляция приватных воспоминаний другого персонажа"
                    continue
                }
            }

            // 4. FAIL-CLOSED Group room witness isolation
            if (isRoom && m.visibility == ContextVisibility.SCENE_WITNESSES) {
                val isWitness = m.ownerCharacterId == speaker.id ||
                    m.isRelayed ||
                    m.witnessNames.any { it.equals(speaker.name, ignoreCase = true) } ||
                    (request.allowUnverifiedRoomHistory && m.witnessNames.isEmpty() && activeNames.any { it.equals(speaker.name, ignoreCase = true) })
                if (!isWitness) {
                    excluded += ContextExclusionRecord(
                        markerId = m.id,
                        category = m.category,
                        preview = "[UNWITNESSED_EVENT]",
                        reason = "not_a_scene_witness",
                        isSecurityRestriction = true,
                        visibility = m.visibility,
                        timestampMs = m.timestampMs
                    )
                    restrictions += "Свидетельская изоляция комнаты (${speaker.name}: присутствие не подтверждено)"
                    continue
                }
            }

            // 5. Forbidden private facts cross-check (only when marker is NOT owned by speaker himself)
            if (ownedByOther && request.forbiddenPrivateFacts.isNotEmpty()) {
                val leaksForbidden = request.forbiddenPrivateFacts.any { forbidden ->
                    forbidden.length >= 12 && (
                        TextSimilarity.similarity(m.content, forbidden) >= 0.68f ||
                            m.content.contains(forbidden, ignoreCase = true)
                        )
                }
                if (leaksForbidden) {
                    excluded += ContextExclusionRecord(
                        markerId = m.id,
                        category = m.category,
                        preview = "[FORBIDDEN_FACT]",
                        reason = "forbidden_private_fact_guard",
                        isSecurityRestriction = true,
                        visibility = m.visibility,
                        timestampMs = m.timestampMs
                    )
                    restrictions += "Блокировка чужого приватного факта"
                    continue
                }
            }

            allowed += m
        }

        return FilterOutput(
            allowed = allowed,
            excluded = excluded,
            restrictionsApplied = restrictions.toList()
        )
    }

    /**
     * FAIL-CLOSED room transcript filter.
     * Absence of ScenePresenceState, missing speaker track, or corrupted timestamps NEVER grant access to other participants' messages.
     */
    fun filterVisibleRoomMessages(
        messages: List<RoomChatMessageEntity>,
        request: ContextBuildRequest
    ): Pair<List<RoomChatMessageEntity>, List<ContextExclusionRecord>> {
        val speakerName = request.speaker.name
        val state = request.sceneState
        val sceneStart = state?.currentScene?.startedAtMs ?: 0L
        val hasPresenceTrack = state != null && state.events.any {
            it.participantName.equals(speakerName, ignoreCase = true)
        }
        val visible = mutableListOf<RoomChatMessageEntity>()
        val excluded = mutableListOf<ContextExclusionRecord>()

        for (msg in messages) {
            // 1. Cross-account isolation
            if (request.userId > 0L && msg.userId > 0L && msg.userId != request.userId) {
                excluded += ContextExclusionRecord(
                    markerId = "room_msg_${msg.id}",
                    category = ContextCategory.SCENE,
                    preview = "[CROSS_ACCOUNT_BLOCKED]",
                    reason = "cross_account_isolation",
                    isSecurityRestriction = true,
                    timestampMs = msg.timestamp
                )
                continue
            }

            val isOwn = msg.characterId == request.speaker.id || msg.senderName.equals(speakerName, ignoreCase = true)

            // 2. Private/whispered message addressed to someone else
            if (ContextCollector.isPrivateMessageExcludingSpeaker(msg.content, speakerName, isOwn)) {
                excluded += ContextExclusionRecord(
                    markerId = "room_msg_${msg.id}",
                    category = ContextCategory.SECRET,
                    preview = "[PRIVATE_MESSAGE_REDACTED]",
                    reason = "private_room_message_isolation",
                    isSecurityRestriction = true,
                    visibility = ContextVisibility.OWNER_ONLY,
                    timestampMs = msg.timestamp
                )
                continue
            }

            // 3. Forbidden private fact guard on non-own messages
            if (!isOwn && request.forbiddenPrivateFacts.any { f -> f.length >= 12 && msg.content.contains(f, ignoreCase = true) }) {
                excluded += ContextExclusionRecord(
                    markerId = "room_msg_${msg.id}",
                    category = ContextCategory.SECRET,
                    preview = "[FORBIDDEN_FACT]",
                    reason = "forbidden_private_fact_guard",
                    isSecurityRestriction = true,
                    timestampMs = msg.timestamp
                )
                continue
            }

            // 4. Own messages are always visible to their author
            if (isOwn) {
                visible += msg
                continue
            }

            // 5. Explicit relay grants indirect knowledge even if speaker was absent during original turn
            val relayedToSpeaker = request.knownParticipantRelayMap[msg.id]?.any {
                it.equals(speakerName, ignoreCase = true)
            } == true
            if (relayedToSpeaker) {
                visible += msg
                continue
            }

            // 6. FAIL-CLOSED: missing ScenePresenceState denies unverified access unless explicitly opted in
            if (state == null) {
                if (request.allowUnverifiedRoomHistory) {
                    visible += msg
                } else {
                    excluded += ContextExclusionRecord(
                        markerId = "room_msg_${msg.id}",
                        category = ContextCategory.SCENE,
                        preview = "[UNVERIFIED_PRESENCE]",
                        reason = "missing_scene_presence_fail_closed",
                        isSecurityRestriction = true,
                        visibility = ContextVisibility.SCENE_WITNESSES,
                        timestampMs = msg.timestamp
                    )
                }
                continue
            }

            // 7. Corrupted or non-positive timestamps cannot confirm presence
            if (msg.timestamp <= 0L) {
                excluded += ContextExclusionRecord(
                    markerId = "room_msg_${msg.id}",
                    category = ContextCategory.SCENE,
                    preview = "[INVALID_TIMESTAMP]",
                    reason = "corrupted_timestamp_fail_closed",
                    isSecurityRestriction = true,
                    visibility = ContextVisibility.SCENE_WITNESSES,
                    timestampMs = msg.timestamp
                )
                continue
            }

            // 8. Messages from a prior closed scene are excluded
            if (sceneStart > 0L && msg.timestamp < sceneStart) {
                excluded += ContextExclusionRecord(
                    markerId = "room_msg_${msg.id}",
                    category = ContextCategory.SCENE,
                    preview = "[PRIOR_SCENE_MESSAGE]",
                    reason = "prior_closed_scene_message",
                    isSecurityRestriction = true,
                    visibility = ContextVisibility.SCENE_WITNESSES,
                    timestampMs = msg.timestamp
                )
                continue
            }

            // 9. FAIL-CLOSED: no presence track for speaker in state -> exclude unverified message
            if (!hasPresenceTrack) {
                excluded += ContextExclusionRecord(
                    markerId = "room_msg_${msg.id}",
                    category = ContextCategory.SCENE,
                    preview = "[UNCONFIRMED_PRESENCE]",
                    reason = "unconfirmed_speaker_presence_fail_closed",
                    isSecurityRestriction = true,
                    visibility = ContextVisibility.SCENE_WITNESSES,
                    timestampMs = msg.timestamp
                )
                continue
            }

            // 10. Strict timestamp interval presence check
            val present = try {
                ScenePresenceTracker.isPresentAt(state, speakerName, msg.timestamp)
            } catch (_: Exception) {
                false
            }
            if (!present) {
                excluded += ContextExclusionRecord(
                    markerId = "room_msg_${msg.id}",
                    category = ContextCategory.SCENE,
                    preview = "[ABSENT_DURING_TURN]",
                    reason = "speaker_absent_at_event",
                    isSecurityRestriction = true,
                    visibility = ContextVisibility.SCENE_WITNESSES,
                    timestampMs = msg.timestamp
                )
                continue
            }

            visible += msg
        }
        return visible to excluded
    }
}
