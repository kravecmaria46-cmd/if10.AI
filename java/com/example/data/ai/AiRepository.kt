package com.example.data.ai

import com.example.data.local.CharacterEmotionEntity
import com.example.data.local.CharacterEntity
import com.example.data.local.CharacterGoalEntity
import com.example.data.local.CharacterRelationshipEntity
import com.example.data.local.ChatHistoryEntity
import com.example.data.local.EmotionAnalyzer
import com.example.data.local.LlmTaskType
import com.example.data.local.LoreEntryEntity
import com.example.data.local.MemoryEntity
import com.example.data.local.PersonaEntity
import com.example.data.local.RoomChatMessageEntity
import com.example.data.local.WorldEntity
import com.example.data.local.WorldMilestone
import com.example.data.local.WorldMilestoneCodec
import com.example.data.local.WorldMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

typealias LlmExecutor = suspend (
    taskType: LlmTaskType,
    messages: JSONArray,
    temperature: Float,
    maxTokens: Int,
    onStreamChunk: (suspend (String) -> Unit)?
) -> LlmCallResponse?

internal typealias UnifiedSequenceExecutor = suspend (
    taskType: LlmTaskType,
    messages: List<UnifiedMessage>,
    temperature: Float,
    maxTokens: Int,
    onStreamChunk: (suspend (String) -> Unit)?
) -> LlmCallResponse?

data class AiTextResult(
    val text: String,
    val isSample: Boolean = false,
    val meta: LlmCallResponse? = null,
    val repetitionScore: Float = 0f,
    val repetitionRetries: Int = 0,
    val contextInspection: ContextInspectionReport? = null,
    val consistencyReport: ConsistencyValidationReport? = null
)

data class CharacterDraft(
    val name: String,
    val role: String,
    val description: String,
    val personality: String,
    val temperament: String = "",
    val backstory: String,
    val appearance: String,
    val voice: String = "",
    val speechStyle: String = "",
    val goals: String = "",
    val fearsAndSecrets: String = "",
    val userRelation: String = "",
    val greeting: String,
    val keyTraits: String,
    val faceHairEyes: String = "",
    val bodyBuild: String = "",
    val distinguishingFeatures: String = "",
    val baseOutfit: String = "",
    val isSample: Boolean = false
)

data class WorldDraft(
    val name: String,
    val worldMode: String = WorldMode.SANDBOX.id,
    val genre: String,
    val description: String,
    val setting: String,
    val rules: String,
    val storyPremise: String = "",
    val milestones: List<WorldMilestone> = emptyList(),
    val geography: String = "",
    val worldHistory: String = "",
    val organizations: String = "",
    val npcsSummary: String = "",
    val playerConsequences: String = "",
    val isSample: Boolean = false
)

data class WorldPromptContext(
    val world: WorldEntity,
    val castCharacters: List<CharacterEntity> = emptyList(),
    val characterRelationsSummary: List<String> = emptyList()
)

data class LoreDraft(
    val title: String,
    val content: String,
    val category: String,
    val loreType: String,
    val location: String,
    val tagsCsv: String,
    val importance: Int
)

data class MemoryDraft(
    val content: String,
    val memoryType: String,
    val category: String,
    val importance: Float
)

interface AiRepository {
    suspend fun generateChatReply(
        character: CharacterEntity,
        persona: PersonaEntity?,
        history: List<ChatHistoryEntity>,
        memories: List<String>,
        loreHints: List<String>,
        userMessage: String,
        mode: String,
        temperature: Float,
        maxTokens: Int,
        polzaApiKey: String,
        polzaModel: String,
        allowNsfw: Boolean = false,
        worldContext: WorldPromptContext? = null,
        emotionState: CharacterEmotionEntity? = null,
        narrativeSettings: NarrativeSettings? = null,
        compactNarrativeForLocal: Boolean = false,
        recentBotResponses: List<String> = emptyList(),
        repetitionGuardEnabled: Boolean = true,
        regenerationHint: String? = null,
        forbiddenPrivateFacts: List<String> = emptyList(),
        relationshipState: CharacterRelationshipEntity? = null,
        goalPromptContext: String = "",
        executor: LlmExecutor? = null,
        onStreamChunk: (suspend (String) -> Unit)? = null,
        userId: Long = 0L,
        branchId: Long = 0L,
        memoryEntities: List<MemoryEntity> = emptyList(),
        loreEntities: List<LoreEntryEntity> = emptyList(),
        goalEntities: List<CharacterGoalEntity> = emptyList(),
        isRegeneration: Boolean = false,
        budgetProfile: ModelBudgetProfile? = null,
        developmentState: CharacterDevelopmentState? = null
    ): AiTextResult

    suspend fun generateAutonomousTurn(
        character: CharacterEntity,
        persona: PersonaEntity?,
        history: List<ChatHistoryEntity>,
        memories: List<String>,
        loreHints: List<String>,
        mode: String,
        temperature: Float,
        maxTokens: Int,
        allowNsfw: Boolean = false,
        worldContext: WorldPromptContext? = null,
        emotionState: CharacterEmotionEntity? = null,
        narrativeSettings: NarrativeSettings? = null,
        compactNarrativeForLocal: Boolean = false,
        recentBotResponses: List<String> = emptyList(),
        repetitionGuardEnabled: Boolean = true,
        forbiddenPrivateFacts: List<String> = emptyList(),
        relationshipState: CharacterRelationshipEntity? = null,
        goalPromptContext: String = "",
        executor: LlmExecutor? = null,
        onStreamChunk: (suspend (String) -> Unit)? = null,
        userId: Long = 0L,
        branchId: Long = 0L,
        memoryEntities: List<MemoryEntity> = emptyList(),
        loreEntities: List<LoreEntryEntity> = emptyList(),
        goalEntities: List<CharacterGoalEntity> = emptyList(),
        budgetProfile: ModelBudgetProfile? = null,
        developmentState: CharacterDevelopmentState? = null
    ): AiTextResult

    suspend fun generateRoomReply(
        character: CharacterEntity,
        persona: PersonaEntity?,
        roomName: String,
        roomDescription: String?,
        recentMessages: List<RoomChatMessageEntity>,
        memories: List<String>,
        roomSharedMemories: List<String> = emptyList(),
        otherCharacters: List<CharacterEntity> = emptyList(),
        characterRelationsSummary: List<String> = emptyList(),
        emotionState: CharacterEmotionEntity? = null,
        userMessage: String,
        polzaApiKey: String,
        polzaModel: String,
        allowNsfw: Boolean = false,
        loreHints: List<String> = emptyList(),
        worldContext: WorldPromptContext? = null,
        narrativeSettings: NarrativeSettings? = null,
        compactNarrativeForLocal: Boolean = false,
        recentBotResponses: List<String> = emptyList(),
        repetitionGuardEnabled: Boolean = true,
        forbiddenPrivateFacts: List<String> = emptyList(),
        goalPromptContext: String = "",
        executor: LlmExecutor? = null,
        userId: Long = 0L,
        roomId: Long? = null,
        sceneState: ScenePresenceState? = null,
        memoryEntities: List<MemoryEntity> = emptyList(),
        roomSharedMemoryEntities: List<MemoryEntity> = emptyList(),
        loreEntities: List<LoreEntryEntity> = emptyList(),
        goalEntities: List<CharacterGoalEntity> = emptyList(),
        budgetProfile: ModelBudgetProfile? = null,
        developmentState: CharacterDevelopmentState? = null
    ): AiTextResult

    suspend fun generateCharacterDraft(
        prompt: String,
        polzaApiKey: String,
        polzaModel: String,
        fastMode: Boolean = true,
        executor: LlmExecutor? = null
    ): CharacterDraft

    suspend fun generateWorldDraft(
        prompt: String,
        worldMode: String = WorldMode.SANDBOX.id,
        polzaApiKey: String,
        polzaModel: String,
        executor: LlmExecutor? = null
    ): WorldDraft

    suspend fun generateLoreFromChat(
        character: CharacterEntity,
        history: List<ChatHistoryEntity>,
        polzaApiKey: String,
        polzaModel: String,
        executor: LlmExecutor? = null
    ): List<LoreDraft>

    suspend fun extractMemoriesFromChat(
        character: CharacterEntity,
        persona: PersonaEntity?,
        history: List<ChatHistoryEntity>,
        polzaApiKey: String,
        polzaModel: String,
        executor: LlmExecutor? = null
    ): List<MemoryDraft>

    suspend fun summarizeHistoryToEpisodic(
        character: CharacterEntity,
        persona: PersonaEntity?,
        history: List<ChatHistoryEntity>,
        executor: LlmExecutor? = null
    ): String

    suspend fun extractRoomMemories(
        roomName: String,
        recentMessages: List<RoomChatMessageEntity>,
        executor: LlmExecutor? = null
    ): List<MemoryDraft>
}

class HybridAiRepository : AiRepository {

    override suspend fun generateChatReply(
        character: CharacterEntity,
        persona: PersonaEntity?,
        history: List<ChatHistoryEntity>,
        memories: List<String>,
        loreHints: List<String>,
        userMessage: String,
        mode: String,
        temperature: Float,
        maxTokens: Int,
        polzaApiKey: String,
        polzaModel: String,
        allowNsfw: Boolean,
        worldContext: WorldPromptContext?,
        emotionState: CharacterEmotionEntity?,
        narrativeSettings: NarrativeSettings?,
        compactNarrativeForLocal: Boolean,
        recentBotResponses: List<String>,
        repetitionGuardEnabled: Boolean,
        regenerationHint: String?,
        forbiddenPrivateFacts: List<String>,
        relationshipState: CharacterRelationshipEntity?,
        goalPromptContext: String,
        executor: LlmExecutor?,
        onStreamChunk: (suspend (String) -> Unit)?,
        userId: Long,
        branchId: Long,
        memoryEntities: List<MemoryEntity>,
        loreEntities: List<LoreEntryEntity>,
        goalEntities: List<CharacterGoalEntity>,
        isRegeneration: Boolean,
        budgetProfile: ModelBudgetProfile?,
        developmentState: CharacterDevelopmentState?
    ): AiTextResult = executeChatReplySequence(
        character = character,
        persona = persona,
        history = history,
        memories = memories,
        loreHints = loreHints,
        userMessage = userMessage,
        mode = mode,
        temperature = temperature,
        maxTokens = maxTokens,
        allowNsfw = allowNsfw,
        worldContext = worldContext,
        emotionState = emotionState,
        narrativeSettings = narrativeSettings,
        compactNarrativeForLocal = compactNarrativeForLocal,
        recentBotResponses = recentBotResponses,
        repetitionGuardEnabled = repetitionGuardEnabled,
        regenerationHint = regenerationHint,
        forbiddenPrivateFacts = forbiddenPrivateFacts,
        relationshipState = relationshipState,
        goalPromptContext = goalPromptContext,
        executor = executor.toUnifiedExecutor(),
        onStreamChunk = onStreamChunk,
        userId = userId,
        branchId = branchId,
        memoryEntities = memoryEntities,
        loreEntities = loreEntities,
        goalEntities = goalEntities,
        isRegeneration = isRegeneration,
        budgetProfile = budgetProfile,
        developmentState = developmentState
    )

    internal suspend fun executeChatReplySequence(
        character: CharacterEntity,
        persona: PersonaEntity?,
        history: List<ChatHistoryEntity>,
        memories: List<String>,
        loreHints: List<String>,
        userMessage: String,
        mode: String,
        temperature: Float,
        maxTokens: Int,
        allowNsfw: Boolean = false,
        worldContext: WorldPromptContext? = null,
        emotionState: CharacterEmotionEntity? = null,
        narrativeSettings: NarrativeSettings? = null,
        compactNarrativeForLocal: Boolean = false,
        recentBotResponses: List<String> = emptyList(),
        repetitionGuardEnabled: Boolean = true,
        regenerationHint: String? = null,
        forbiddenPrivateFacts: List<String> = emptyList(),
        relationshipState: CharacterRelationshipEntity? = null,
        goalPromptContext: String = "",
        executor: UnifiedSequenceExecutor?,
        onStreamChunk: (suspend (String) -> Unit)? = null,
        userId: Long = 0L,
        branchId: Long = 0L,
        memoryEntities: List<MemoryEntity> = emptyList(),
        loreEntities: List<LoreEntryEntity> = emptyList(),
        goalEntities: List<CharacterGoalEntity> = emptyList(),
        isRegeneration: Boolean = false,
        budgetProfile: ModelBudgetProfile? = null,
        developmentState: CharacterDevelopmentState? = null
    ): AiTextResult = withContext(Dispatchers.IO) {
        val effectiveMode = if (mode == "nsfw" && !allowNsfw) "all" else mode
        val taskType = if (worldContext != null || effectiveMode in setOf("flirt", "romance", "nsfw", "adventure")) {
            LlmTaskType.ROLEPLAY
        } else {
            LlmTaskType.CHAT
        }
        val resolvedBudget = budgetProfile ?: ModelBudgetProfile.resolve(
            isLocal = compactNarrativeForLocal,
            requestedReplyMaxTokens = maxTokens
        )
        val assembled = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = userId,
                speaker = character,
                persona = persona,
                branchId = branchId,
                chatHistory = history,
                currentUserMessage = userMessage,
                mode = effectiveMode,
                allowNsfw = allowNsfw,
                compactNarrativeForLocal = compactNarrativeForLocal,
                narrativeSettings = narrativeSettings,
                additionalInstructions = regenerationHint,
                emotionState = emotionState,
                relationshipState = relationshipState,
                goalEntities = goalEntities,
                goalPromptContext = goalPromptContext,
                developmentState = developmentState,
                memoryEntities = memoryEntities,
                memoryHints = memories,
                loreEntities = loreEntities,
                loreHints = loreHints,
                worldContext = worldContext,
                forbiddenPrivateFacts = forbiddenPrivateFacts,
                isAutonomousTurn = false,
                isRegeneration = isRegeneration,
                budgetProfile = resolvedBudget
            )
        )
        val unifiedSeq = assembled.messages

        val callResult = executor?.invoke(taskType, unifiedSeq, temperature, maxTokens, onStreamChunk)
            ?: throw IllegalStateException(
                "Модель ИИ не подключена. Добавьте API-ключ провайдера в «ИИ-Роутере» или установите локальную модель в «Библиотеке моделей»."
            )

        val effectiveRecent = recentBotResponses
            .map { sanitizeLlmOutputText(it) }
            .filter { it.isNotBlank() }
            .ifEmpty {
                history.map { sanitizeLlmOutputText(it.botResponse) }
                    .filter { it.isNotBlank() }
                    .asReversed()
                    .take(20)
            }
        val names = buildSet {
            add(character.name)
            persona?.name?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        val historyHints = memories + history.takeLast(6).flatMap { listOf(it.userMessage, it.botResponse) }.filter { it.isNotBlank() }
        val elapsedMs = history.lastOrNull()?.timestamp?.takeIf { it > 0L }?.let { (System.currentTimeMillis() - it).coerceAtLeast(0L) } ?: 0L
        val guarded = refineWithCanonAndRepetitionGuard(
            rawResponse = callResult.text,
            character = character,
            emotionState = emotionState,
            relationshipState = relationshipState,
            memories = memoryEntities,
            goals = goalEntities,
            userMessage = userMessage,
            forbiddenPrivateFacts = forbiddenPrivateFacts,
            isRoomContext = false,
            confirmedHistoryHints = historyHints,
            knownFactStatements = memories,
            recentPeerResponses = emptyList(),
            sceneState = null,
            sceneLocationOrDescription = worldContext?.world?.setting,
            activeParticipantNames = names,
            timeElapsedMs = elapsedMs,
            messages = unifiedSeq,
            temperature = temperature,
            maxTokens = maxTokens,
            taskType = taskType,
            recentResponses = effectiveRecent,
            protectedNames = names,
            repetitionGuardEnabled = repetitionGuardEnabled,
            executor = executor,
            developmentState = developmentState
        )

        AiTextResult(
            text = guarded.text,
            isSample = false,
            meta = callResult,
            repetitionScore = guarded.repetitionScore,
            repetitionRetries = guarded.repetitionRetries,
            contextInspection = assembled.inspectionReport,
            consistencyReport = guarded.consistencyReport
        )
    }

    override suspend fun generateAutonomousTurn(
        character: CharacterEntity,
        persona: PersonaEntity?,
        history: List<ChatHistoryEntity>,
        memories: List<String>,
        loreHints: List<String>,
        mode: String,
        temperature: Float,
        maxTokens: Int,
        allowNsfw: Boolean,
        worldContext: WorldPromptContext?,
        emotionState: CharacterEmotionEntity?,
        narrativeSettings: NarrativeSettings?,
        compactNarrativeForLocal: Boolean,
        recentBotResponses: List<String>,
        repetitionGuardEnabled: Boolean,
        forbiddenPrivateFacts: List<String>,
        relationshipState: CharacterRelationshipEntity?,
        goalPromptContext: String,
        executor: LlmExecutor?,
        onStreamChunk: (suspend (String) -> Unit)?,
        userId: Long,
        branchId: Long,
        memoryEntities: List<MemoryEntity>,
        loreEntities: List<LoreEntryEntity>,
        goalEntities: List<CharacterGoalEntity>,
        budgetProfile: ModelBudgetProfile?,
        developmentState: CharacterDevelopmentState?
    ): AiTextResult = executeAutonomousTurnSequence(
        character = character,
        persona = persona,
        history = history,
        memories = memories,
        loreHints = loreHints,
        mode = mode,
        temperature = temperature,
        maxTokens = maxTokens,
        allowNsfw = allowNsfw,
        worldContext = worldContext,
        emotionState = emotionState,
        narrativeSettings = narrativeSettings,
        compactNarrativeForLocal = compactNarrativeForLocal,
        recentBotResponses = recentBotResponses,
        repetitionGuardEnabled = repetitionGuardEnabled,
        forbiddenPrivateFacts = forbiddenPrivateFacts,
        relationshipState = relationshipState,
        goalPromptContext = goalPromptContext,
        executor = executor.toUnifiedExecutor(),
        onStreamChunk = onStreamChunk,
        userId = userId,
        branchId = branchId,
        memoryEntities = memoryEntities,
        loreEntities = loreEntities,
        goalEntities = goalEntities,
        budgetProfile = budgetProfile,
        developmentState = developmentState
    )

    internal suspend fun executeAutonomousTurnSequence(
        character: CharacterEntity,
        persona: PersonaEntity?,
        history: List<ChatHistoryEntity>,
        memories: List<String>,
        loreHints: List<String>,
        mode: String,
        temperature: Float,
        maxTokens: Int,
        allowNsfw: Boolean = false,
        worldContext: WorldPromptContext? = null,
        emotionState: CharacterEmotionEntity? = null,
        narrativeSettings: NarrativeSettings? = null,
        compactNarrativeForLocal: Boolean = false,
        recentBotResponses: List<String> = emptyList(),
        repetitionGuardEnabled: Boolean = true,
        forbiddenPrivateFacts: List<String> = emptyList(),
        relationshipState: CharacterRelationshipEntity? = null,
        goalPromptContext: String = "",
        executor: UnifiedSequenceExecutor?,
        onStreamChunk: (suspend (String) -> Unit)? = null,
        userId: Long = 0L,
        branchId: Long = 0L,
        memoryEntities: List<MemoryEntity> = emptyList(),
        loreEntities: List<LoreEntryEntity> = emptyList(),
        goalEntities: List<CharacterGoalEntity> = emptyList(),
        budgetProfile: ModelBudgetProfile? = null,
        developmentState: CharacterDevelopmentState? = null
    ): AiTextResult = withContext(Dispatchers.IO) {
        val effectiveMode = if (mode == "nsfw" && !allowNsfw) "all" else mode
        val taskType = if (worldContext != null || effectiveMode != "friendship") LlmTaskType.ROLEPLAY else LlmTaskType.CHAT
        val goalsText = character.goals?.takeIf { it.isNotBlank() && it != "null" } ?: "личным мотивам"
        val autoDirective = """
            РЕЖИМ АВТОНОМНОГО АГЕНТА (ИНИЦИАТИВА ГЕРОЯ):
            Игрок сейчас молчит или ждёт твоей самостоятельной реакции. Прояви живую инициативу:
            - Вернись к незавершённой теме из истории или воспоминаний, если она осталась без ответа.
            - Действуй согласно своим активным целям и внутреннему состоянию ($goalsText), не превращая намерение в уже завершённый факт и не приписывая пользователю несовершённых действий.
            - Инициируй естественное действие, вопрос или небольшое событие в сцене, не дожидаясь подсказки игрока.
        """.trimIndent()
        val autoPrompt = "[Пауза в диалоге — прояви самостоятельную инициативу в роли ${character.name}: вернись к незавершённому вопросу, продвинь свою цель или начни новое действие в сцене.]"
        val resolvedBudget = budgetProfile ?: ModelBudgetProfile.resolve(
            isLocal = compactNarrativeForLocal,
            requestedReplyMaxTokens = maxTokens
        )
        val assembled = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = userId,
                speaker = character,
                persona = persona,
                branchId = branchId,
                chatHistory = history,
                currentUserMessage = autoPrompt,
                mode = effectiveMode,
                allowNsfw = allowNsfw,
                compactNarrativeForLocal = compactNarrativeForLocal,
                narrativeSettings = narrativeSettings,
                additionalInstructions = autoDirective,
                emotionState = emotionState,
                relationshipState = relationshipState,
                goalEntities = goalEntities,
                goalPromptContext = goalPromptContext,
                developmentState = developmentState,
                memoryEntities = memoryEntities,
                memoryHints = memories,
                loreEntities = loreEntities,
                loreHints = loreHints,
                worldContext = worldContext,
                forbiddenPrivateFacts = forbiddenPrivateFacts,
                isAutonomousTurn = true,
                budgetProfile = resolvedBudget
            )
        )
        val unifiedSeq = assembled.messages
        val autoTemp = (temperature + 0.08f).coerceAtMost(1.3f)

        val callResult = executor?.invoke(taskType, unifiedSeq, autoTemp, maxTokens, onStreamChunk)
            ?: throw IllegalStateException(
                "Модель ИИ не подключена. Добавьте API-ключ провайдера в «ИИ-Роутере» или установите локальную модель в «Библиотеке моделей»."
            )

        val effectiveRecent = recentBotResponses
            .map { sanitizeLlmOutputText(it) }
            .filter { it.isNotBlank() }
            .ifEmpty {
                history.map { sanitizeLlmOutputText(it.botResponse) }
                    .filter { it.isNotBlank() }
                    .asReversed()
                    .take(20)
            }
        val names = buildSet {
            add(character.name)
            persona?.name?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        val historyHints = memories + history.takeLast(6).flatMap { listOf(it.userMessage, it.botResponse) }.filter { it.isNotBlank() }
        val elapsedMs = history.lastOrNull()?.timestamp?.takeIf { it > 0L }?.let { (System.currentTimeMillis() - it).coerceAtLeast(0L) } ?: 0L
        val guarded = refineWithCanonAndRepetitionGuard(
            rawResponse = callResult.text,
            character = character,
            emotionState = emotionState,
            relationshipState = relationshipState,
            memories = memoryEntities,
            goals = goalEntities,
            userMessage = "",
            forbiddenPrivateFacts = forbiddenPrivateFacts,
            isRoomContext = false,
            confirmedHistoryHints = historyHints,
            knownFactStatements = memories,
            recentPeerResponses = emptyList(),
            sceneState = null,
            sceneLocationOrDescription = worldContext?.world?.setting,
            activeParticipantNames = names,
            timeElapsedMs = elapsedMs,
            messages = unifiedSeq,
            temperature = autoTemp,
            maxTokens = maxTokens,
            taskType = taskType,
            recentResponses = effectiveRecent,
            protectedNames = names,
            repetitionGuardEnabled = repetitionGuardEnabled,
            executor = executor
        )

        AiTextResult(
            text = guarded.text,
            isSample = false,
            meta = callResult,
            repetitionScore = guarded.repetitionScore,
            repetitionRetries = guarded.repetitionRetries,
            contextInspection = assembled.inspectionReport,
            consistencyReport = guarded.consistencyReport
        )
    }

    override suspend fun generateRoomReply(
        character: CharacterEntity,
        persona: PersonaEntity?,
        roomName: String,
        roomDescription: String?,
        recentMessages: List<RoomChatMessageEntity>,
        memories: List<String>,
        roomSharedMemories: List<String>,
        otherCharacters: List<CharacterEntity>,
        characterRelationsSummary: List<String>,
        emotionState: CharacterEmotionEntity?,
        userMessage: String,
        polzaApiKey: String,
        polzaModel: String,
        allowNsfw: Boolean,
        loreHints: List<String>,
        worldContext: WorldPromptContext?,
        narrativeSettings: NarrativeSettings?,
        compactNarrativeForLocal: Boolean,
        recentBotResponses: List<String>,
        repetitionGuardEnabled: Boolean,
        forbiddenPrivateFacts: List<String>,
        goalPromptContext: String,
        executor: LlmExecutor?,
        userId: Long,
        roomId: Long?,
        sceneState: ScenePresenceState?,
        memoryEntities: List<MemoryEntity>,
        roomSharedMemoryEntities: List<MemoryEntity>,
        loreEntities: List<LoreEntryEntity>,
        goalEntities: List<CharacterGoalEntity>,
        budgetProfile: ModelBudgetProfile?,
        developmentState: CharacterDevelopmentState?
    ): AiTextResult = executeRoomReplySequence(
        character = character,
        persona = persona,
        roomName = roomName,
        roomDescription = roomDescription,
        recentMessages = recentMessages,
        memories = memories,
        roomSharedMemories = roomSharedMemories,
        otherCharacters = otherCharacters,
        characterRelationsSummary = characterRelationsSummary,
        emotionState = emotionState,
        userMessage = userMessage,
        allowNsfw = allowNsfw,
        loreHints = loreHints,
        worldContext = worldContext,
        narrativeSettings = narrativeSettings,
        compactNarrativeForLocal = compactNarrativeForLocal,
        recentBotResponses = recentBotResponses,
        repetitionGuardEnabled = repetitionGuardEnabled,
        forbiddenPrivateFacts = forbiddenPrivateFacts,
        goalPromptContext = goalPromptContext,
        executor = executor.toUnifiedExecutor(),
        userId = userId,
        roomId = roomId,
        sceneState = sceneState,
        memoryEntities = memoryEntities,
        roomSharedMemoryEntities = roomSharedMemoryEntities,
        loreEntities = loreEntities,
        goalEntities = goalEntities,
        budgetProfile = budgetProfile,
        developmentState = developmentState
    )

    internal suspend fun executeRoomReplySequence(
        character: CharacterEntity,
        persona: PersonaEntity?,
        roomName: String,
        roomDescription: String?,
        recentMessages: List<RoomChatMessageEntity>,
        memories: List<String>,
        roomSharedMemories: List<String> = emptyList(),
        otherCharacters: List<CharacterEntity> = emptyList(),
        characterRelationsSummary: List<String> = emptyList(),
        emotionState: CharacterEmotionEntity? = null,
        userMessage: String,
        allowNsfw: Boolean = false,
        loreHints: List<String> = emptyList(),
        worldContext: WorldPromptContext? = null,
        narrativeSettings: NarrativeSettings? = null,
        compactNarrativeForLocal: Boolean = false,
        recentBotResponses: List<String> = emptyList(),
        repetitionGuardEnabled: Boolean = true,
        forbiddenPrivateFacts: List<String> = emptyList(),
        goalPromptContext: String = "",
        executor: UnifiedSequenceExecutor?,
        userId: Long = 0L,
        roomId: Long? = null,
        sceneState: ScenePresenceState? = null,
        memoryEntities: List<MemoryEntity> = emptyList(),
        roomSharedMemoryEntities: List<MemoryEntity> = emptyList(),
        loreEntities: List<LoreEntryEntity> = emptyList(),
        goalEntities: List<CharacterGoalEntity> = emptyList(),
        budgetProfile: ModelBudgetProfile? = null,
        developmentState: CharacterDevelopmentState? = null
    ): AiTextResult = withContext(Dispatchers.IO) {
        val roomTemp = 0.85f
        val roomMaxTokens = 360
        val resolvedBudget = budgetProfile ?: ModelBudgetProfile.resolve(
            isLocal = compactNarrativeForLocal,
            requestedReplyMaxTokens = roomMaxTokens
        )
        val assembled = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = userId,
                speaker = character,
                persona = persona,
                roomId = roomId ?: -1L,
                roomName = roomName,
                roomDescription = roomDescription,
                sceneId = sceneState?.currentScene?.sceneId,
                sceneStartedAtMs = sceneState?.currentScene?.startedAtMs ?: 0L,
                sceneState = sceneState,
                otherCharacters = otherCharacters,
                roomMessages = recentMessages,
                currentUserMessage = userMessage,
                mode = "all",
                allowNsfw = allowNsfw,
                compactNarrativeForLocal = compactNarrativeForLocal,
                narrativeSettings = narrativeSettings,
                emotionState = emotionState,
                characterRelationsSummary = characterRelationsSummary,
                goalEntities = goalEntities,
                goalPromptContext = goalPromptContext,
                developmentState = developmentState,
                memoryEntities = memoryEntities,
                memoryHints = memories,
                roomSharedMemoryEntities = roomSharedMemoryEntities,
                roomSharedMemoryHints = roomSharedMemories,
                loreEntities = loreEntities,
                loreHints = loreHints,
                worldContext = worldContext,
                forbiddenPrivateFacts = forbiddenPrivateFacts,
                budgetProfile = resolvedBudget
            )
        )
        val unifiedSeq = assembled.messages

        val callResult = executor?.invoke(LlmTaskType.ROLEPLAY, unifiedSeq, roomTemp, roomMaxTokens, null)
            ?: throw IllegalStateException(
                "Модель ИИ не подключена. Добавьте API-ключ провайдера в «ИИ-Роутере» или установите локальную модель в «Библиотеке моделей»."
            )

        val effectiveRecent = recentBotResponses
            .map { sanitizeLlmOutputText(it) }
            .filter { it.isNotBlank() }
            .ifEmpty {
                val ownRecent = recentMessages.asReversed()
                    .filter { it.senderType == "character" && (it.characterId == character.id || it.senderName == character.name) }
                    .map { sanitizeLlmOutputText(it.content) }
                    .filter { it.isNotBlank() }
                val castRecent = recentMessages.asReversed()
                    .filter { it.senderType == "character" && it.characterId != character.id && it.senderName != character.name }
                    .map { sanitizeLlmOutputText(it.content) }
                    .filter { it.isNotBlank() }
                (ownRecent + castRecent).distinct().take(20)
            }
        val names = buildSet {
            add(character.name)
            persona?.name?.takeIf { it.isNotBlank() }?.let { add(it) }
            otherCharacters.mapNotNull { it.name.takeIf(String::isNotBlank) }.forEach(::add)
        }
        val peerResponses = recentMessages.asReversed()
            .filter { it.senderType == "character" && it.characterId != character.id && it.senderName != character.name }
            .map { sanitizeLlmOutputText(it.content) }
            .filter { it.isNotBlank() }
            .take(4)
        val roomHistoryHints = memories + roomSharedMemories + recentMessages.takeLast(8).map { it.content }.filter { it.isNotBlank() }
        val roomElapsedMs = recentMessages.lastOrNull()?.timestamp?.takeIf { it > 0L }?.let { (System.currentTimeMillis() - it).coerceAtLeast(0L) } ?: 0L
        val guarded = refineWithCanonAndRepetitionGuard(
            rawResponse = callResult.text,
            character = character,
            emotionState = emotionState,
            relationshipState = null,
            memories = (memoryEntities + roomSharedMemoryEntities).distinctBy { it.id.takeIf { id -> id > 0L } ?: it.content },
            goals = goalEntities,
            userMessage = userMessage,
            forbiddenPrivateFacts = forbiddenPrivateFacts,
            isRoomContext = true,
            confirmedHistoryHints = roomHistoryHints,
            knownFactStatements = roomSharedMemories + memories,
            recentPeerResponses = peerResponses,
            sceneState = sceneState,
            sceneLocationOrDescription = roomDescription ?: roomName,
            activeParticipantNames = sceneState?.let { ScenePresenceTracker.activeParticipants(it, System.currentTimeMillis()) } ?: names,
            timeElapsedMs = roomElapsedMs,
            messages = unifiedSeq,
            temperature = roomTemp,
            maxTokens = roomMaxTokens,
            taskType = LlmTaskType.ROLEPLAY,
            recentResponses = effectiveRecent,
            protectedNames = names,
            repetitionGuardEnabled = repetitionGuardEnabled,
            executor = executor,
            developmentState = developmentState
        )

        AiTextResult(
            text = guarded.text,
            isSample = false,
            meta = callResult,
            repetitionScore = guarded.repetitionScore,
            repetitionRetries = guarded.repetitionRetries,
            contextInspection = assembled.inspectionReport,
            consistencyReport = guarded.consistencyReport
        )
    }

    override suspend fun generateCharacterDraft(
        prompt: String,
        polzaApiKey: String,
        polzaModel: String,
        fastMode: Boolean,
        executor: LlmExecutor?
    ): CharacterDraft = withContext(Dispatchers.IO) {
        val style = if (fastMode) "БЫСТРЫЙ (КАНОН ПО КОРОТКОМУ ОПИСАНИЮ/ИМЕНИ)" else "ПОДРОБНЫЙ"
        val modeHint = if (fastMode) {
            "РЕЖИМ «БЫСТРО»: пользователь указал только имя или короткий ориентир (например, «Максим Кац» или «Шото Тодороки»). " +
                "Самостоятельно определи первоисточник (реальный человек, публичная/историческая личность, аниме, манга, книга, фильм, сериал, игра) " +
                "и максимально точно восстанови каноничный профиль, манеру речи и внешность."
        } else {
            "РЕЖИМ «ПОДРОБНО»: опирайся на детальное описание пользователя, сохраняя канон, если упомянуты известные персонажи или реальные люди."
        }
        val system = """
            Ты — эксперт по созданию персонажей, включая каноничных героев аниме, книг, фильмов, сериалов, игр и реальных исторических или современных публичных личностей.
            Запрос пользователя ($style): "${prompt}".
            $modeHint
            ТРЕБОВАНИЯ:
            - Если указан известный человек или персонаж (например: «Максим Кац», «Шото Тодороки», «Гэндальф», «Шерлок Холмс»), НЕ выдумывай фэнтезийные клише — используй настоящее/каноническое имя, реальную сферу деятельности или фандом в role, достоверную биографию в backstory и description, характерную манеру речи и фразы-маркеры в speech_style и voice, каноничные цели и внутренние конфликты.
            - Составь аутентичное первое сообщение от первого лица (greeting), с которого начинается диалог.
            - ОБЯЗАТЕЛЬНО заполни визуальный профиль для генерации артов:
              • face_hair_eyes — лицо, причёска, цвет волос и глаз;
              • body_build — телосложение и примерный рост;
              • distinguishing_features — особые приметы (шрамы, очки, родинки, аксессуары, мимика);
              • base_outfit — характерная/каноничная базовая одежда.
            Верни ТОЛЬКО JSON-объект с полями:
            name, role, description, personality, temperament, backstory, appearance, voice, speech_style, goals, fears_and_secrets, user_relation, greeting, key_traits, face_hair_eyes, body_build, distinguishing_features, base_outfit.
            Все поля заполни выразительно на русском языке. key_traits — строка через запятую. Только один персонаж. Без markdown и лишнего текста.
        """.trimIndent()
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", prompt))

        val callResult = executor?.invoke(LlmTaskType.CHARACTER_GEN, messages, 0.85f, 2400, null)
            ?: throw IllegalStateException(
                "Модель ИИ не подключена. Добавьте API-ключ в «ИИ-Роутере» или установите локальную модель в «Библиотеке моделей»."
            )
        val raw = callResult.text
        val json = extractJsonObject(raw)
            ?: throw IllegalStateException("Модель вернула некорректный формат профиля. Попробуйте ещё раз.")
        val traitsVal = json.opt("key_traits")
        val traits = when (traitsVal) {
            is JSONArray -> (0 until traitsVal.length()).joinToString(", ") { traitsVal.optString(it).takeIf { s -> s != "null" }.orEmpty() }
            else -> json.optNonNullString("key_traits")
        }
        val appearanceVal = json.optNonNullString("appearance")
        val faceHairEyesVal = json.optNonNullString("face_hair_eyes")
            .ifBlank { appearanceVal.take(120) }
        CharacterDraft(
            name = json.optNonNullString("name", "Безымянный герой").ifBlank { "Безымянный герой" },
            role = json.optNonNullString("role"),
            description = json.optNonNullString("description", raw.take(300)),
            personality = json.optNonNullString("personality"),
            temperament = json.optNonNullString("temperament"),
            backstory = json.optNonNullString("backstory"),
            appearance = appearanceVal,
            voice = json.optNonNullString("voice"),
            speechStyle = json.optNonNullString("speech_style"),
            goals = json.optNonNullString("goals"),
            fearsAndSecrets = json.optNonNullString("fears_and_secrets"),
            userRelation = json.optNonNullString("user_relation"),
            greeting = json.optNonNullString("greeting", "Привет! Рад нашей встрече."),
            keyTraits = traits,
            faceHairEyes = faceHairEyesVal,
            bodyBuild = json.optNonNullString("body_build"),
            distinguishingFeatures = json.optNonNullString("distinguishing_features"),
            baseOutfit = json.optNonNullString("base_outfit"),
            isSample = false
        )
    }

    override suspend fun generateWorldDraft(
        prompt: String,
        worldMode: String,
        polzaApiKey: String,
        polzaModel: String,
        executor: LlmExecutor?
    ): WorldDraft = withContext(Dispatchers.IO) {
        val modeEnum = WorldMode.fromId(worldMode)
        val isShort = prompt.split(Regex("\\s+")).size < 10
        val style = if (isShort) "КОРОТКИЙ" else "ПОДРОБНЫЙ"
        val modeSpec = when (modeEnum) {
            WorldMode.SANDBOX -> "Режим «Песочница»: без линейного сюжета, упор на логику среды, быт и законы. Поле story_premise оставь пустым, milestones — []."
            WorldMode.STORY -> "Режим «Сюжетная история»: заполни story_premise (завязка) и milestones (3-4 сюжетные вехи вида [{\"title\":\"...\",\"description\":\"...\"}])."
            WorldMode.SCENARIO -> "Режим «Сценарий»: заполни story_premise (общая история и ключевой узел конфликта между персонажами) и milestones (опционально 2 точки напряжения)."
        }
        val system = """
            Ты — архитектор живых RPG-миров. Запрос $style.
            $modeSpec
            Верни ТОЛЬКО JSON-объект с полями:
            name, description, genre, setting, rules, story_premise, milestones, geography, world_history, organizations, npcs_summary, player_consequences.
            Только один мир. Без markdown и лишнего текста.
        """.trimIndent()
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", prompt))

        val callResult = executor?.invoke(LlmTaskType.WORLD_GEN, messages, 0.9f, 2000, null)
            ?: throw IllegalStateException(
                "Модель ИИ не подключена. Добавьте API-ключ в «ИИ-Роутере» или установите локальную модель в «Библиотеке моделей»."
            )
        val raw = callResult.text
        val json = extractJsonObject(raw)
            ?: throw IllegalStateException("Модель вернула некорректный формат мира. Попробуйте ещё раз.")
        val rulesVal = json.opt("rules")
        val rules = when (rulesVal) {
            is JSONArray -> (0 until rulesVal.length()).joinToString("\n") { "• ${rulesVal.optString(it).takeIf { s -> s != "null" }.orEmpty()}" }
            else -> json.optNonNullString("rules")
        }
        val msArr = json.optJSONArray("milestones")
        val parsedMilestones = buildList {
            if (msArr != null) {
                for (i in 0 until msArr.length()) {
                    val item = msArr.opt(i)
                    when (item) {
                        is JSONObject -> {
                            val t = item.optNonNullString("title").trim()
                            if (t.isNotEmpty()) {
                                add(WorldMilestone(title = t, description = item.optNonNullString("description").trim()))
                            }
                        }
                        is String -> if (item.isNotBlank()) add(WorldMilestone(title = item.trim()))
                    }
                }
            }
        }
        WorldDraft(
            name = json.optNonNullString("name", "Новый мир").ifBlank { "Новый мир" },
            worldMode = modeEnum.id,
            genre = json.optNonNullString("genre", "Реализм / Приключения"),
            description = json.optNonNullString("description", raw.take(300)),
            setting = json.optNonNullString("setting"),
            rules = rules,
            storyPremise = json.optNonNullString("story_premise"),
            milestones = parsedMilestones,
            geography = json.optNonNullString("geography"),
            worldHistory = json.optNonNullString("world_history"),
            organizations = json.optNonNullString("organizations"),
            npcsSummary = json.optNonNullString("npcs_summary"),
            playerConsequences = json.optNonNullString("player_consequences"),
            isSample = false
        )
    }

    override suspend fun generateLoreFromChat(
        character: CharacterEntity,
        history: List<ChatHistoryEntity>,
        polzaApiKey: String,
        polzaModel: String,
        executor: LlmExecutor?
    ): List<LoreDraft> = withContext(Dispatchers.IO) {
        val recent = history.takeLast(12)
        if (recent.isEmpty()) return@withContext emptyList()
        val transcript = formatTurnTranscript("Игрок", character.name, recent)

        val system = """
            Извлеки 1-2 важных факта, события или локации из диалога для RPG-лорбука.
            Верни ТОЛЬКО JSON-объект вида {"entries":[{"title":"...","content":"...","category":"events","lore_type":"event","location":"","tags":"...","importance":3}]}.
        """.trimIndent()
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", transcript.take(3500)))
        val raw = runCatching {
            executor?.invoke(LlmTaskType.MEMORY_ANALYSIS, messages, 0.5f, 900, null)?.text
        }.getOrNull()
        val json = raw?.let { extractJsonObject(it) }
        val arr = json?.optJSONArray("entries")
        if (arr != null && arr.length() > 0) {
            val out = mutableListOf<LoreDraft>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val title = o.optNonNullString("title").trim()
                val content = o.optNonNullString("content").trim()
                if (title.isNotBlank() && content.isNotBlank()) {
                    out.add(
                        LoreDraft(
                            title = title,
                            content = content,
                            category = o.optNonNullString("category", "events").ifBlank { "events" },
                            loreType = o.optNonNullString("lore_type", "event").ifBlank { "event" },
                            location = o.optNonNullString("location"),
                            tagsCsv = o.optNonNullString("tags", character.name),
                            importance = o.optInt("importance", 3).coerceIn(1, 5)
                        )
                    )
                }
            }
            if (out.isNotEmpty()) return@withContext out
        }

        val last = recent.last()
        val keySnippet = recent.takeLast(3)
            .mapNotNull { it.userMessage.ifBlank { it.botResponse }.take(90).takeIf { s -> s.isNotBlank() } }
            .joinToString(" ")
        val titleAnchor = last.userMessage.ifBlank { last.botResponse }.take(28)
        listOf(
            LoreDraft(
                title = "Хроника с ${character.name}: $titleAnchor".trim(),
                content = "Событие из диалога с ${character.name}: $keySnippet\nИтог сцены: ${last.botResponse.take(220)}",
                category = "events",
                loreType = "event",
                location = "",
                tagsCsv = "${character.name}, авто-лор",
                importance = 3
            )
        )
    }

    override suspend fun extractMemoriesFromChat(
        character: CharacterEntity,
        persona: PersonaEntity?,
        history: List<ChatHistoryEntity>,
        polzaApiKey: String,
        polzaModel: String,
        executor: LlmExecutor?
    ): List<MemoryDraft> = withContext(Dispatchers.IO) {
        val recent = history.takeLast(16)
        if (recent.isEmpty()) return@withContext emptyList()
        val speaker = persona?.name ?: "Игрок"
        val transcript = formatTurnTranscript(speaker, character.name, recent)

        val system = """
            Извлеки 1-4 важных воспоминания для памяти персонажа ${character.name}.
            Классифицируй тип:
            - "fact" (факт о пользователе/собеседнике)
            - "episodic" (эпизодическое событие/сцена)
            - "emotion" (эмоциональная реакция/сдвиг отношений)
            - "long" (долгосрочный вывод/обещание)
            - "short" (актуальный краткосрочный контекст)
            Верни ТОЛЬКО JSON: {"memories":[{"content":"...","type":"fact|episodic|emotion|long|short","category":"fact|preference|promise|event|relationship","importance":1.4}]}.
        """.trimIndent()
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", transcript.take(4000)))
        val raw = runCatching {
            executor?.invoke(LlmTaskType.MEMORY_ANALYSIS, messages, 0.3f, 900, null)?.text
        }.getOrNull()
        val json = raw?.let { extractJsonObject(it) }
        val arr = json?.optJSONArray("memories")
        if (arr != null && arr.length() > 0) {
            val out = mutableListOf<MemoryDraft>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val content = o.optNonNullString("content").trim()
                if (content.length >= 6) {
                    out.add(
                        MemoryDraft(
                            content = content.take(260),
                            memoryType = o.optNonNullString("type", "long").ifBlank { "long" },
                            category = o.optNonNullString("category", "fact").ifBlank { "fact" },
                            importance = o.optDouble("importance", 1.3).toFloat().coerceIn(0.3f, 2.0f)
                        )
                    )
                }
            }
            if (out.isNotEmpty()) return@withContext out
        }

        val drafts = mutableListOf<MemoryDraft>()
        val factRegex = Regex(
            "(меня зовут|зови меня|я люблю|мне нравится|я ненавижу|я боюсь|обещаю|клянусь|мой |моя |моё |секрет|тайна|подарил|договорились|встретимся)",
            RegexOption.IGNORE_CASE
        )
        for (entry in recent.reversed()) {
            val u = entry.userMessage.trim()
            if (u.length >= 10 && factRegex.containsMatchIn(u)) {
                val category = when {
                    u.contains("обеща", true) || u.contains("клян", true) -> "promise"
                    u.contains("любл", true) || u.contains("нрав", true) || u.contains("ненав", true) -> "preference"
                    u.contains("секрет", true) || u.contains("тайн", true) -> "relationship"
                    else -> "fact"
                }
                drafts.add(
                    MemoryDraft(
                        content = "$speaker: ${u.take(200)}",
                        memoryType = "personal",
                        category = category,
                        importance = 1.4f
                    )
                )
            }
            if (drafts.size >= 3) break
        }
        if (drafts.isEmpty()) {
            val last = recent.last()
            val lastUser = last.userMessage.ifBlank { "(приветствие)" }
            val lastBot = last.botResponse.ifBlank { "..." }
            drafts.add(
                MemoryDraft(
                    content = "Эпизод с $speaker: «${lastUser.take(110)}» -> ${character.name}: «${lastBot.take(100)}»",
                    memoryType = "episodic",
                    category = "event",
                    importance = 1.2f
                )
            )
        }
        drafts
    }

    override suspend fun summarizeHistoryToEpisodic(
        character: CharacterEntity,
        persona: PersonaEntity?,
        history: List<ChatHistoryEntity>,
        executor: LlmExecutor?
    ): String = withContext(Dispatchers.IO) {
        if (history.isEmpty()) return@withContext ""
        val speaker = persona?.name ?: "Игрок"
        val transcript = formatTurnTranscript(speaker, character.name, history.takeLast(24))
        val system = """
            Сделай компактную эпизодическую суммаризацию сцены (2–3 предложения на русском языке):
            укажи главные события, договорённости, открытые вопросы и эмоциональный итог между $speaker и ${character.name}.
            Без вступлений и списков.
        """.trimIndent()
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", transcript.take(4500)))

        val aiText = runCatching {
            executor?.invoke(LlmTaskType.HISTORY_SUMMARY, messages, 0.35f, 320, null)?.text
        }.getOrNull()
        if (!aiText.isNullOrBlank()) return@withContext aiText.trim().take(280)

        val first = history.firstOrNull { it.userMessage.isNotBlank() || it.botResponse.isNotBlank() }
            ?.let { it.userMessage.ifBlank { it.botResponse } }?.take(70).orEmpty()
        val last = history.last()
        val lastUser = last.userMessage.ifBlank { last.botResponse }.take(60)
        "Эпизод ($speaker ↔ ${character.name}, ${history.size} ходов): начали с «$first», " +
            "дошли до «$lastUser» (ответ: «${last.botResponse.take(75)}»)."
    }

    private fun formatTurnTranscript(
        userLabel: String,
        botLabel: String,
        turns: List<ChatHistoryEntity>
    ): String = turns.joinToString("\n") { turn ->
        buildString {
            if (turn.userMessage.isNotBlank()) {
                append("$userLabel: ${turn.userMessage}")
            }
            if (turn.botResponse.isNotBlank()) {
                if (isNotEmpty()) append('\n')
                append("$botLabel: ${turn.botResponse}")
            }
        }
    }.trim()

    override suspend fun extractRoomMemories(
        roomName: String,
        recentMessages: List<RoomChatMessageEntity>,
        executor: LlmExecutor?
    ): List<MemoryDraft> = withContext(Dispatchers.IO) {
        if (recentMessages.isEmpty()) return@withContext emptyList()
        val transcript = recentMessages.takeLast(18).joinToString("\n") { "${it.senderName}: ${it.content}" }
        val system = """
            Извлеки 1–3 ключевых общих события или договорённости из групповой сцены в комнате «$roomName».
            Верни ТОЛЬКО JSON: {"memories":[{"content":"...","type":"episodic|fact|emotion","category":"event|relationship","importance":1.4}]}.
        """.trimIndent()
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", transcript.take(4000)))
        val raw = runCatching {
            executor?.invoke(LlmTaskType.MEMORY_ANALYSIS, messages, 0.35f, 700, null)?.text
        }.getOrNull()
        val json = raw?.let { extractJsonObject(it) }
        val arr = json?.optJSONArray("memories")
        if (arr != null && arr.length() > 0) {
            val out = mutableListOf<MemoryDraft>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val content = o.optNonNullString("content").trim()
                if (content.length >= 6) {
                    out.add(
                        MemoryDraft(
                            content = content.take(260),
                            memoryType = o.optNonNullString("type", "episodic").ifBlank { "episodic" },
                            category = o.optNonNullString("category", "event").ifBlank { "event" },
                            importance = o.optDouble("importance", 1.35).toFloat().coerceIn(0.4f, 2.0f)
                        )
                    )
                }
            }
            if (out.isNotEmpty()) return@withContext out
        }

        val last = recentMessages.last()
        listOf(
            MemoryDraft(
                content = "Событие в «$roomName»: ${last.senderName} — «${last.content.take(150)}»",
                memoryType = "episodic",
                category = "event",
                importance = 1.3f
            )
        )
    }



    private fun LlmExecutor?.toUnifiedExecutor(): UnifiedSequenceExecutor? {
        val delegate = this ?: return null
        return { taskType, messages, temperature, maxTokens, onStreamChunk ->
            delegate.invoke(taskType, ContextManager.toJsonArray(messages), temperature, maxTokens, onStreamChunk)
        }
    }

    private data class GuardedTextOutput(
        val text: String,
        val repetitionScore: Float,
        val repetitionRetries: Int,
        val consistencyReport: ConsistencyValidationReport
    )

    private suspend fun refineWithCanonAndRepetitionGuard(
        rawResponse: String,
        character: CharacterEntity,
        emotionState: CharacterEmotionEntity?,
        relationshipState: CharacterRelationshipEntity?,
        memories: List<MemoryEntity>,
        goals: List<CharacterGoalEntity>,
        userMessage: String,
        forbiddenPrivateFacts: List<String>,
        isRoomContext: Boolean,
        confirmedHistoryHints: List<String>,
        knownFactStatements: List<String>,
        recentPeerResponses: List<String>,
        sceneState: ScenePresenceState?,
        sceneLocationOrDescription: String?,
        activeParticipantNames: Set<String>,
        timeElapsedMs: Long,
        messages: List<UnifiedMessage>,
        temperature: Float,
        maxTokens: Int,
        taskType: LlmTaskType,
        recentResponses: List<String>,
        protectedNames: Set<String>,
        repetitionGuardEnabled: Boolean,
        executor: UnifiedSequenceExecutor?,
        developmentState: CharacterDevelopmentState? = null
    ): GuardedTextOutput {
        val cleanedInitial = sanitizeLlmOutputText(rawResponse)
        val (canonRaw, consistencyReport) = enforceCanonFallback(
            response = cleanedInitial,
            character = character,
            emotionState = emotionState,
            relationshipState = relationshipState,
            memories = memories,
            goals = goals,
            userMessage = userMessage,
            forbiddenPrivateFacts = forbiddenPrivateFacts,
            isRoomContext = isRoomContext,
            confirmedHistoryHints = confirmedHistoryHints,
            knownFactStatements = knownFactStatements,
            recentPeerResponses = recentPeerResponses,
            recentOwnResponses = recentResponses,
            sceneState = sceneState,
            sceneLocationOrDescription = sceneLocationOrDescription,
            activeParticipantNames = activeParticipantNames,
            timeElapsedMs = timeElapsedMs,
            messages = messages,
            temperature = temperature,
            maxTokens = maxTokens,
            executor = executor,
            taskType = taskType,
            developmentState = developmentState
        )
        val canonChecked = sanitizeLlmOutputText(canonRaw)

        var retriesUsed = 0
        val (finalChecked, repReport) = if (repetitionGuardEnabled && recentResponses.isNotEmpty() && executor != null && !consistencyReport.hasBlockingIssue) {
            RepetitionGuard.evaluateWithAutoRegen(
                initialCandidate = canonChecked,
                recentResponses = recentResponses,
                protectedNames = protectedNames,
                config = RepetitionGuard.DEFAULT_CONFIG
            ) { attempt, retryInstruction ->
                retriesUsed = attempt
                val retryMessages = injectRetrySystemInstruction(messages, retryInstruction)
                val retried = try {
                    executor.invoke(
                        taskType,
                        retryMessages,
                        (temperature + 0.08f * attempt).coerceAtMost(1.35f),
                        maxTokens,
                        null
                    )?.text
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                retried?.let { sanitizeLlmOutputText(it) }?.takeIf { it.isNotBlank() }
            }
        } else {
            canonChecked to RepetitionReport(0f, false, emptyList())
        }

        val finalSanitized = sanitizeLlmOutputText(finalChecked)
            .ifBlank { canonChecked }
        val finalReport = if (finalSanitized != canonChecked) {
            CharacterConsistencyValidator.validateResponse(
                ConsistencyValidationRequest(
                    candidateResponse = finalSanitized,
                    character = character,
                    userMessage = userMessage,
                    emotionState = emotionState,
                    relationshipState = relationshipState,
                    memories = memories,
                    goals = goals,
                    forbiddenPrivateFacts = forbiddenPrivateFacts,
                    confirmedHistoryHints = confirmedHistoryHints,
                    knownFactStatements = knownFactStatements,
                    recentPeerResponses = recentPeerResponses,
                    recentOwnResponses = recentResponses,
                    isRoomContext = isRoomContext,
                    sceneState = sceneState,
                    sceneLocationOrDescription = sceneLocationOrDescription,
                    activeParticipantNames = activeParticipantNames,
                    timeElapsedMs = timeElapsedMs,
                    hasPriorCorrectionAttempt = true,
                    developmentState = developmentState
                )
            )
        } else {
            consistencyReport
        }
        return GuardedTextOutput(
            text = finalSanitized,
            repetitionScore = repReport.score,
            repetitionRetries = retriesUsed,
            consistencyReport = finalReport
        )
    }

    private fun injectRetrySystemInstruction(
        messages: List<UnifiedMessage>,
        instruction: String
    ): List<UnifiedMessage> {
        val retryMsg = UnifiedMessage(role = "system", content = instruction)
        if (messages.isEmpty()) return listOf(retryMsg)
        return buildList(messages.size + 1) {
            addAll(messages.dropLast(1))
            add(retryMsg)
            add(messages.last())
        }
    }

    private suspend fun enforceCanonFallback(
        response: String,
        character: CharacterEntity,
        emotionState: CharacterEmotionEntity?,
        relationshipState: CharacterRelationshipEntity?,
        memories: List<MemoryEntity>,
        goals: List<CharacterGoalEntity>,
        userMessage: String,
        forbiddenPrivateFacts: List<String>,
        isRoomContext: Boolean,
        confirmedHistoryHints: List<String>,
        knownFactStatements: List<String>,
        recentPeerResponses: List<String>,
        recentOwnResponses: List<String>,
        sceneState: ScenePresenceState?,
        sceneLocationOrDescription: String?,
        activeParticipantNames: Set<String>,
        timeElapsedMs: Long,
        messages: List<UnifiedMessage>,
        temperature: Float,
        maxTokens: Int,
        executor: UnifiedSequenceExecutor?,
        taskType: LlmTaskType,
        developmentState: CharacterDevelopmentState? = null
    ): Pair<String, ConsistencyValidationReport> {
        val cleanResponse = sanitizeLlmOutputText(response)
        val initialRequest = ConsistencyValidationRequest(
            candidateResponse = cleanResponse,
            character = character,
            userMessage = userMessage,
            emotionState = emotionState,
            relationshipState = relationshipState,
            memories = memories,
            goals = goals,
            forbiddenPrivateFacts = forbiddenPrivateFacts,
            confirmedHistoryHints = confirmedHistoryHints,
            knownFactStatements = knownFactStatements,
            recentPeerResponses = recentPeerResponses,
            recentOwnResponses = recentOwnResponses,
            isRoomContext = isRoomContext,
            sceneState = sceneState,
            sceneLocationOrDescription = sceneLocationOrDescription,
            activeParticipantNames = activeParticipantNames,
            timeElapsedMs = timeElapsedMs,
            hasPriorCorrectionAttempt = false,
            developmentState = developmentState
        )
        val initialReport = CharacterConsistencyValidator.validateResponse(initialRequest)

        if (initialReport.requiresRetry && executor != null) {
            val correctionInstruction = CharacterConsistencyValidator.buildCorrectionInstruction(
                character = character,
                report = initialReport
            )
            // Bounded single targeted correction pass (FIX or REGENERATE) — never loops infinitely.
            val retryTemp = if (initialReport.recommendedAction == ConsistencyAction.REGENERATE) {
                (temperature + 0.05f).coerceAtMost(1.0f)
            } else {
                (temperature - 0.05f).coerceAtLeast(0.4f)
            }
            val retryMessages = injectRetrySystemInstruction(messages, correctionInstruction)
            val retried = try {
                executor.invoke(taskType, retryMessages, retryTemp, maxTokens, null)?.text
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }?.let { sanitizeLlmOutputText(it) }

            if (!retried.isNullOrBlank()) {
                val retryReport = CharacterConsistencyValidator.validateResponse(
                    initialRequest.copy(
                        candidateResponse = retried,
                        hasPriorCorrectionAttempt = true
                    )
                )
                if (retryReport.score <= initialReport.score) {
                    return retried to retryReport
                }
            }
            // Retry failed or did not improve: escalate unresolved serious/critical issue to LEAVE_TO_USER.
            val escalated = if (initialReport.highestSeverity in setOf(ConsistencySeverity.CRITICAL, ConsistencySeverity.SERIOUS)) {
                initialReport.copy(recommendedAction = ConsistencyAction.LEAVE_TO_USER)
            } else {
                initialReport
            }
            return cleanResponse.ifBlank { "*${character.name} задумчиво молчит, оценивая сказанное.* «О чём ты говорил?»" } to escalated
        }
        val finalReport = if (executor == null && initialReport.highestSeverity in setOf(ConsistencySeverity.CRITICAL, ConsistencySeverity.SERIOUS)) {
            initialReport.copy(recommendedAction = ConsistencyAction.LEAVE_TO_USER)
        } else {
            initialReport
        }
        return cleanResponse.ifBlank { "*${character.name} задумчиво молчит, оценивая сказанное.* «О чём ты говорил?»" } to finalReport
    }

    private fun extractJsonObject(raw: String): JSONObject? {
        val cleaned = raw
            .replace(Regex("```(?:json)?", RegexOption.IGNORE_CASE), "")
            .replace("```", "")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start == -1 || end <= start) return null
        val slice = cleaned.substring(start, end + 1)
        return runCatching { JSONObject(slice) }.getOrElse {
            val withoutTrailingCommas = slice.replace(Regex(",\\s*([}\\]])"), "$1")
            runCatching { JSONObject(withoutTrailingCommas) }.getOrNull()
        }
    }
}
