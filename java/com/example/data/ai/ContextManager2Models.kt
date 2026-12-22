package com.example.data.ai

import com.example.data.local.CharacterEmotionEntity
import com.example.data.local.CharacterEntity
import com.example.data.local.CharacterGoalEntity
import com.example.data.local.CharacterRelationshipEntity
import com.example.data.local.ChatHistoryEntity
import com.example.data.local.LoreEntryEntity
import com.example.data.local.MemoryEntity
import com.example.data.local.PersonaEntity
import com.example.data.local.RoomChatMessageEntity

/**
 * Structured context categories managed by Context Manager 2.0.
 */
enum class ContextCategory(val id: String, val labelRu: String) {
    FACT("FACT", "Факт"),
    EVENT("EVENT", "Событие"),
    MEMORY("MEMORY", "Воспоминание"),
    BELIEF("BELIEF", "Убеждение"),
    ASSUMPTION("ASSUMPTION", "Предположение"),
    INTENTION("INTENTION", "Намерение"),
    GOAL("GOAL", "Цель"),
    EMOTION("EMOTION", "Эмоция"),
    RELATIONSHIP("RELATIONSHIP", "Отношение"),
    KNOWLEDGE("KNOWLEDGE", "Знание"),
    SECRET("SECRET", "Тайна"),
    SCENE("SCENE", "Сцена"),
    WORLD_STATE("WORLD_STATE", "Мир"),
    PROMISE("PROMISE", "Обещание"),
    UNRESOLVED("UNRESOLVED", "Незавершённое")
}

/**
 * Epistemic origin of a context marker — prevents guesses or claims from becoming confirmed canon.
 */
enum class ContextEpistemicSource(val id: String, val labelRu: String, val reliabilityWeight: Float) {
    SYSTEM_CORE("system_core", "Канон / система", 1.0f),
    CONFIRMED_EVENT("confirmed_event", "Подтверждённое событие", 0.96f),
    OBSERVATION("observation", "Личное наблюдение", 0.86f),
    USER_STATEMENT("user_statement", "Заявление пользователя", 0.68f),
    CHARACTER_OPINION("character_opinion", "Позиция/мнение персонажа", 0.64f),
    HEARSAY("hearsay", "Пересказано со слов", 0.48f),
    SUSPICION("suspicion", "Подозрение", 0.36f),
    ASSUMPTION("assumption", "Предположение", 0.28f)
}

enum class ContextConfirmationStatus(val id: String, val labelRu: String) {
    CONFIRMED("confirmed", "Подтверждено"),
    UNCONFIRMED("unconfirmed", "Не подтверждено"),
    DISPUTED("disputed", "Спорно / расхождение"),
    PROSPECTIVE("prospective", "Намерение / план")
}

enum class ContextPriorityLevel(val id: String, val labelRu: String, val weight: Int) {
    CRITICAL("critical", "Критический", 5),
    HIGH("high", "Высокий", 4),
    NORMAL("normal", "Обычный", 3),
    LOW("low", "Низкий", 2),
    OPTIONAL("optional", "Опциональный", 1)
}

enum class ContextVisibility(val id: String, val labelRu: String) {
    SYSTEM_PUBLIC("system_public", "Публично в сцене"),
    GROUP_VISIBLE("group_visible", "Видимо группе"),
    SCENE_WITNESSES("scene_witnesses", "Только свидетели сцены"),
    PRIVATE_SHARED("private_shared", "Приватно (1:1 / двое)"),
    OWNER_ONLY("owner_only", "Только владелец")
}

/**
 * Fine-grained conflict / epistemic relationship taxonomy used by ContextConflictResolver.
 */
enum class ContextConflictType(val id: String, val labelRu: String) {
    FACT_CONTRADICTION("FACT_CONTRADICTION", "Фактическое противоречие"),
    PERSPECTIVE_DIFFERENCE("PERSPECTIVE_DIFFERENCE", "Разные точки зрения"),
    INFORMATION_OVERLAP("INFORMATION_OVERLAP", "Совпадающие сведения"),
    TEMPORAL_CHANGE("TEMPORAL_CHANGE", "Изменение во времени"),
    UNCERTAIN_INFORMATION("UNCERTAIN_INFORMATION", "Недостаточная достоверность"),
    SOURCE_CONFLICT("SOURCE_CONFLICT", "Конфликт источников"),
    UNVERIFIED_CLAIM("UNVERIFIED_CLAIM", "Неподтверждённое утверждение")
}

enum class ConflictStatus(val id: String, val labelRu: String) {
    OPEN("OPEN", "Открыт"),
    PRESERVED_DIVERGENCE("PRESERVED_DIVERGENCE", "Позиции сохранены раздельно"),
    SUPERSEDED("SUPERSEDED", "Обновлён во времени"),
    UNCERTAIN("UNCERTAIN", "Неопределённость"),
    CONFIRMED_OVERLAP("CONFIRMED_OVERLAP", "Подтверждённое совпадение"),
    RESOLVED("RESOLVED", "Разрешён")
}

data class ConflictHistoryEntry(
    val timestampMs: Long,
    val previousStatus: ConflictStatus?,
    val newStatus: ConflictStatus,
    val note: String
)

/**
 * Atomic, typed context record carried through Collect -> Filter -> ConflictResolve -> Rank -> Budget -> Assemble -> Validate.
 */
data class ContextMarker(
    val id: String,
    val source: String,
    val category: ContextCategory,
    val content: String,
    val ownerCharacterId: Long? = null,
    val ownerName: String? = null,
    val ownerUserId: Long? = null,
    val timestampMs: Long = 0L,
    val reliability: MemoryReliability = MemoryReliability.EXPLICIT,
    val epistemicSource: ContextEpistemicSource = ContextEpistemicSource.CONFIRMED_EVENT,
    val confirmationStatus: ContextConfirmationStatus = ContextConfirmationStatus.CONFIRMED,
    val importance: Float = 0.5f,
    val relevanceScore: Float = 0f,
    val priorityLevel: ContextPriorityLevel = ContextPriorityLevel.NORMAL,
    val expiresAtMs: Long? = null,
    val sceneId: String? = null,
    val visibility: ContextVisibility = ContextVisibility.SYSTEM_PUBLIC,
    val witnessNames: Set<String> = emptySet(),
    val participantNames: Set<String> = emptySet(),
    val relatedEventIds: Set<String> = emptySet(),
    val tags: Set<String> = emptySet(),
    val isSecret: Boolean = false,
    val isPermanent: Boolean = false,
    val isRelayed: Boolean = false,
    val scoreBreakdown: ContextScoreBreakdown? = null
)

data class ContextScoreBreakdown(
    val queryRelevance: Float,
    val importance: Float,
    val timeRelevance: Float,
    val reliability: Float,
    val sceneLink: Float,
    val characterLink: Float,
    val goalLink: Float,
    val emotionalWeight: Float,
    val relationshipImpact: Float,
    val unresolvedObligation: Float,
    val totalScore: Float
)

data class ContextConflictRecord(
    val id: String,
    val topic: String,
    val markerAId: String,
    val markerBId: String,
    val summary: String,
    val resolutionMode: String,
    val conflictType: ContextConflictType = ContextConflictType.FACT_CONTRADICTION,
    val status: ConflictStatus = ConflictStatus.OPEN,
    val sourceA: String = "",
    val sourceB: String = "",
    val ownerA: String? = null,
    val ownerB: String? = null,
    val timestampAMs: Long = 0L,
    val timestampBMs: Long = 0L,
    val history: List<ConflictHistoryEntry> = emptyList()
)

data class ContextExclusionRecord(
    val markerId: String,
    val category: ContextCategory,
    val preview: String,
    val reason: String,
    val score: Float = 0f,
    val isSecurityRestriction: Boolean = false,
    val visibility: ContextVisibility? = null,
    val timestampMs: Long = 0L
)

data class ContextSelectedRecord(
    val markerId: String,
    val category: ContextCategory,
    val source: String,
    val preview: String,
    val epistemicLabel: String,
    val priorityLevel: ContextPriorityLevel,
    val score: Float,
    val estimatedTokens: Int,
    val ownerName: String? = null,
    val visibility: ContextVisibility = ContextVisibility.SYSTEM_PUBLIC,
    val timestampMs: Long = 0L,
    val inclusionReason: String = "ranked_within_budget"
)

data class ContextBudgetBreakdown(
    val totalModelContextTokens: Int,
    val generationReserveTokens: Int,
    val maxInputTokens: Int,
    val estimatedInputTokens: Int,
    val safetyAndCoreTokens: Int,
    val sceneTokens: Int,
    val dialogueHistoryTokens: Int,
    val memoryAndPromiseTokens: Int,
    val relationshipTokens: Int,
    val goalTokens: Int,
    val worldAndLoreTokens: Int,
    val providerOrModelLabel: String,
    val isLocalModel: Boolean,
    val providerProfile: String = "default",
    val tokenizerMode: String = "conservative_estimated"
)

/**
 * Developer-facing diagnostic report (never leaks hidden NPC secrets into regular chat bubbles or technical logs).
 */
data class ContextInspectionReport(
    val generatedAtMs: Long,
    val scopeLabel: String,
    val speakerName: String,
    val isGroupRoom: Boolean,
    val cacheHit: Boolean,
    val cacheInvalidationsSeen: Long,
    val sourcesUsed: List<String>,
    val selectedItems: List<ContextSelectedRecord>,
    val excludedItems: List<ContextExclusionRecord>,
    val detectedConflicts: List<ContextConflictRecord>,
    val isolationRestrictionsApplied: List<String>,
    val validationWarnings: List<String>,
    val budget: ContextBudgetBreakdown,
    val optimizationStepsApplied: List<String> = emptyList(),
    val finalValidationPassed: Boolean = true,
    val actualMessagesSummary: List<String> = emptyList(),
    val securityExcludedCount: Int = 0,
    val cacheVersionTag: String = "",
    val cacheBypassReason: String? = null,
    val tokenizerWarning: String? = null
)

/**
 * Controlled error thrown when a request cannot fit inside maxInputTokens even after full sequential optimization.
 * Prevents silently sending an oversized prompt to any LLM provider.
 */
class ContextBudgetExceededException(
    val report: ContextInspectionReport,
    message: String
) : IllegalStateException(message)

/**
 * Model-aware dynamic token budgeting profile.
 */
data class ModelBudgetProfile(
    val providerName: String,
    val modelName: String,
    val isLocal: Boolean,
    val contextWindowTokens: Int,
    val generationReserveTokens: Int,
    val maxInputTokens: Int,
    val maxHistoryTurns: Int,
    val maxMemoryItems: Int,
    val maxLoreItems: Int,
    val maxGoalLines: Int,
    val maxRelationshipLines: Int,
    val coreFloorTokens: Int,
    val safetyFloorTokens: Int
) {
    companion object {
        fun resolve(
            isLocal: Boolean,
            localContextTokens: Int? = null,
            providerName: String = "",
            modelName: String = "",
            requestedReplyMaxTokens: Int = 520
        ): ModelBudgetProfile {
            val rawCtx = when {
                isLocal -> (localContextTokens ?: 2048).coerceIn(512, 16384)
                else -> inferCloudContextWindow(providerName, modelName)
            }
            val safeReserveCap = if (rawCtx <= 1024) (rawCtx / 3).coerceAtLeast(120) else if (isLocal) 640 else 1800
            val safeReserve = requestedReplyMaxTokens.coerceIn(120, safeReserveCap)
            val usableTotal = (rawCtx - safeReserve).coerceAtLeast((rawCtx - 120).coerceAtLeast(128))
            val workingInputCap = if (isLocal) {
                usableTotal
            } else {
                usableTotal.coerceAtMost(14000)
            }
            val tightLocal = isLocal && rawCtx <= 2400
            return ModelBudgetProfile(
                providerName = providerName.ifBlank { if (isLocal) "Local llama.cpp" else "Cloud LLM" },
                modelName = modelName.ifBlank { if (isLocal) "GGUF" else "default" },
                isLocal = isLocal,
                contextWindowTokens = rawCtx,
                generationReserveTokens = safeReserve,
                maxInputTokens = workingInputCap,
                maxHistoryTurns = when {
                    tightLocal -> 8
                    isLocal -> 14
                    else -> 24
                },
                maxMemoryItems = when {
                    tightLocal -> 5
                    isLocal -> 8
                    else -> 14
                },
                maxLoreItems = when {
                    tightLocal -> 2
                    isLocal -> 3
                    else -> 6
                },
                maxGoalLines = when {
                    tightLocal -> 4
                    isLocal -> 6
                    else -> 10
                },
                maxRelationshipLines = when {
                    tightLocal -> 4
                    isLocal -> 6
                    else -> 10
                },
                coreFloorTokens = if (rawCtx <= 1024) 120 else if (tightLocal) 240 else if (isLocal) 440 else 850,
                safetyFloorTokens = if (rawCtx <= 1024) 80 else if (tightLocal) 140 else 280
            )
        }

        private fun inferCloudContextWindow(providerName: String, modelName: String): Int {
            val low = "$providerName $modelName".lowercase()
            return when {
                low.contains("gemini") -> 65536
                low.contains("claude") -> 65536
                low.contains("gpt-4o") || low.contains("gpt-4.1") || low.contains("o3") || low.contains("o4") -> 65536
                low.contains("deepseek") -> 32768
                low.contains("qwen") -> 32768
                low.contains("polza") -> 32768
                low.contains("mistral") || low.contains("llama-3") || low.contains("gemma") -> 16384
                else -> 16384
            }
        }
    }
}

data class ContextBuildRequest(
    val userId: Long = 0L,
    val speaker: CharacterEntity,
    val persona: PersonaEntity? = null,
    val branchId: Long = 0L,
    val roomId: Long? = null,
    val roomName: String? = null,
    val roomDescription: String? = null,
    val sceneId: String? = null,
    val sceneStartedAtMs: Long = 0L,
    val sceneState: ScenePresenceState? = null,
    val otherCharacters: List<CharacterEntity> = emptyList(),
    val chatHistory: List<ChatHistoryEntity> = emptyList(),
    val roomMessages: List<RoomChatMessageEntity> = emptyList(),
    val currentUserMessage: String = "",
    val mode: String = "all",
    val allowNsfw: Boolean = false,
    val compactNarrativeForLocal: Boolean = false,
    val narrativeSettings: NarrativeSettings? = null,
    val additionalInstructions: String? = null,
    val emotionState: CharacterEmotionEntity? = null,
    val relationshipState: CharacterRelationshipEntity? = null,
    val characterRelationsSummary: List<String> = emptyList(),
    val goalEntities: List<CharacterGoalEntity> = emptyList(),
    val goalPromptContext: String = "",
    val developmentState: CharacterDevelopmentState? = null,
    val memoryEntities: List<MemoryEntity> = emptyList(),
    val memoryHints: List<String> = emptyList(),
    val roomSharedMemoryEntities: List<MemoryEntity> = emptyList(),
    val roomSharedMemoryHints: List<String> = emptyList(),
    val loreEntities: List<LoreEntryEntity> = emptyList(),
    val loreHints: List<String> = emptyList(),
    val worldContext: WorldPromptContext? = null,
    val forbiddenPrivateFacts: List<String> = emptyList(),
    val isAutonomousTurn: Boolean = false,
    val isRegeneration: Boolean = false,
    val budgetProfile: ModelBudgetProfile = ModelBudgetProfile.resolve(isLocal = false),
    val nowMs: Long = System.currentTimeMillis(),
    val accessPolicyVersion: Long = 0L,
    val selectedVersionId: Long? = null,
    val activeVersionContent: String? = null,
    val knownParticipantRelayMap: Map<Long, Set<String>> = emptyMap(),
    val allowUnverifiedRoomHistory: Boolean = false,
    val previousConflicts: List<ContextConflictRecord> = emptyList(),
    val tokenizer: ((String) -> Int)? = null,
    val cacheDisabled: Boolean = false,
    val failOnBudgetExceeded: Boolean = true
)

data class AssembledContextResult(
    val systemPrompt: String,
    val messages: List<UnifiedMessage>,
    val selectedMarkers: List<ContextMarker>,
    val conflicts: List<ContextConflictRecord>,
    val inspectionReport: ContextInspectionReport,
    val optimizationSteps: List<String> = emptyList(),
    val finalValidationPassed: Boolean = true
)

enum class ContextCacheDomain {
    CHARACTER,
    RELATIONSHIP,
    GOAL,
    EMOTION,
    MEMORY,
    LORE,
    WORLD,
    SCENE,
    ACCESS,
    HISTORY,
    ALL
}
