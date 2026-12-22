package com.example.data.ai

import com.example.data.local.*
import org.json.JSONArray
import org.json.JSONObject

/**
 * Unified message representation used identically across Cloud APIs and Local llama.cpp GGUF inference.
 */
data class UnifiedMessage(
    val role: String, // "system", "user", "assistant"
    val content: String,
    val authorName: String? = null
) {
    fun toOpenAiJson(): JSONObject = JSONObject().apply {
        put("role", role)
        put("content", content)
        if (!authorName.isNullOrBlank()) {
            put("name", authorName.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64))
        }
    }

    fun toChatPair(): Pair<String, String> = role to content
}

/**
 * Personality Engine — enforces identical personality depth, speech patterns,
 * action formatting (*...*), direct speech in quotes, temperament, and goals for both cloud and local models.
 */
object PersonalityEngine {

    fun buildPersonalityBlock(
        character: CharacterEntity,
        mode: String,
        allowNsfw: Boolean,
        isRoomContext: Boolean = false,
        compactForLocal: Boolean = false
    ): String = CharacterCoreBuilder.buildPromptBlock(
        character = character,
        mode = mode,
        allowNsfw = allowNsfw,
        isRoomContext = isRoomContext,
        compactForLocal = compactForLocal
    )
}

/**
 * Memory Engine — prepares semantic vector memories, episodic events, and shared room context.
 */
object MemoryEngine {

    fun buildMemoryBlock(
        memories: List<String>,
        roomSharedMemories: List<String> = emptyList()
    ): String = buildString {
        if (roomSharedMemories.isNotEmpty()) {
            append("ОБЩАЯ ПАМЯТЬ КОМНАТЫ (только события, свидетелем которых ты был):\n")
            roomSharedMemories.forEach { append("- $it\n") }
        }
        if (memories.isNotEmpty()) {
            if (isNotEmpty()) append("\n")
            append("ЛИЧНАЯ ПАМЯТЬ ПЕРСОНАЖА (личные события, слова других, наблюдения, обещания и отношения):\n")
            memories.forEach { append("- $it\n") }
            append("Инструкция по памяти: различай личный опыт, общую сцену, услышанное со слов других, собственные наблюдения и неподтверждённые предположения (INFERRED/UNCERTAIN); учитывай противоречия и не приписывай себе знания о событиях, свидетелем которых ты не был.")
        }
    }
}

/**
 * Context Manager — prepares sliding dialogue history, windowing, and message sequences
 * identically for both cloud providers and local llama.cpp GGUF inference.
 */
object ContextManager {

    fun prepareChatTurnSequence(
        systemPrompt: String,
        history: List<ChatHistoryEntity>,
        userMessage: String,
        characterGreeting: String? = null,
        historyLimit: Int = 18
    ): List<UnifiedMessage> {
        val list = mutableListOf<UnifiedMessage>()
        list += UnifiedMessage(role = "system", content = systemPrompt)

        if (history.isEmpty() && !characterGreeting.isNullOrBlank()) {
            list += UnifiedMessage(role = "assistant", content = characterGreeting)
        }

        history.takeLast(historyLimit).forEach { turn ->
            if (turn.userMessage.isNotBlank()) {
                list += UnifiedMessage(role = "user", content = turn.userMessage)
            }
            if (turn.botResponse.isNotBlank()) {
                list += UnifiedMessage(role = "assistant", content = turn.botResponse)
            }
        }

        if (userMessage.isNotBlank()) {
            list += UnifiedMessage(role = "user", content = userMessage)
        }
        return list
    }

    fun prepareRoomTurnSequence(
        systemPrompt: String,
        recentMessages: List<RoomChatMessageEntity>,
        userMessage: String,
        personaName: String?,
        historyLimit: Int = 14
    ): List<UnifiedMessage> {
        val list = mutableListOf<UnifiedMessage>()
        list += UnifiedMessage(role = "system", content = systemPrompt)

        recentMessages.takeLast(historyLimit).forEach { msg ->
            val role = if (msg.senderType == "user") "user" else "assistant"
            list += UnifiedMessage(
                role = role,
                content = "${msg.senderName}: ${msg.content}",
                authorName = msg.senderName
            )
        }

        if (userMessage.isNotBlank()) {
            val speaker = personaName ?: "Игрок"
            list += UnifiedMessage(
                role = "user",
                content = "$speaker: $userMessage",
                authorName = speaker
            )
        }
        return list
    }

    fun toJsonArray(messages: List<UnifiedMessage>): JSONArray {
        val arr = JSONArray()
        messages.forEach { arr.put(it.toOpenAiJson()) }
        return arr
    }

    fun toChatPairs(messages: List<UnifiedMessage>): List<Pair<String, String>> =
        messages.map { it.toChatPair() }
}

/**
 * Prompt Builder — single canonical constructor of system prompts across IF10.ai.
 * Combines PersonalityEngine, MemoryEngine, EmotionEngine, WorldEngine, UserPersona, and Lore.
 */
object PromptBuilder {

    fun buildSystemPrompt(
        character: CharacterEntity,
        persona: PersonaEntity?,
        memories: List<String>,
        loreHints: List<String>,
        mode: String,
        allowNsfw: Boolean,
        worldContext: WorldPromptContext?,
        emotionState: CharacterEmotionEntity?,
        additionalInstructions: String? = null,
        narrativeSettings: NarrativeSettings? = null,
        compactNarrativeForLocal: Boolean = false,
        relationshipState: CharacterRelationshipEntity? = null,
        goalPromptContext: String = ""
    ): String = buildSystemPromptCore(
        corePersonalityBlock = PersonalityEngine.buildPersonalityBlock(
            character = character,
            mode = mode,
            allowNsfw = allowNsfw,
            isRoomContext = false,
            compactForLocal = compactNarrativeForLocal
        ),
        character = character,
        persona = persona,
        memories = memories,
        loreHints = loreHints,
        mode = mode,
        allowNsfw = allowNsfw,
        worldContext = worldContext,
        emotionState = emotionState,
        additionalInstructions = additionalInstructions,
        narrativeSettings = narrativeSettings,
        compactNarrativeForLocal = compactNarrativeForLocal,
        relationshipState = relationshipState,
        goalPromptContext = goalPromptContext
    )

    internal fun buildSystemPromptCore(
        corePersonalityBlock: String,
        character: CharacterEntity,
        persona: PersonaEntity?,
        memories: List<String>,
        loreHints: List<String>,
        mode: String,
        allowNsfw: Boolean,
        worldContext: WorldPromptContext?,
        emotionState: CharacterEmotionEntity?,
        additionalInstructions: String? = null,
        narrativeSettings: NarrativeSettings? = null,
        compactNarrativeForLocal: Boolean = false,
        relationshipState: CharacterRelationshipEntity? = null,
        goalPromptContext: String = "",
        emotionBlockOverride: String? = null,
        relationBlockOverride: String? = null,
        skipDirectEmotionAndRelation: Boolean = false,
        compactWorld: Boolean = false,
        includePersonaDetails: Boolean = true,
        compactRulesOverride: Boolean? = null
    ): String {
        val useCompactRules = compactRulesOverride ?: compactNarrativeForLocal
        val basePrompt = buildString {
            append(corePersonalityBlock)

            val resolvedEmotion = if (skipDirectEmotionAndRelation) {
                emotionBlockOverride
            } else {
                emotionState?.let { EmotionAnalyzer.formatPromptBlock(it, character) }
            }
            if (!resolvedEmotion.isNullOrBlank()) {
                append("\n\n$resolvedEmotion")
            }

            if (worldContext != null) {
                append("\n\n")
                appendWorldContext(this, worldContext, compact = compactWorld)
            }

            if (persona != null) {
                append("\n\nСОБЕСЕДНИК: ${persona.name}")
                if (includePersonaDetails) {
                    if (!persona.personality.isNullOrBlank()) append("\nХарактер собеседника: ${persona.personality}")
                    if (!persona.appearance.isNullOrBlank()) append("\nВнешность собеседника: ${persona.appearance}")
                    if (!persona.skills.isNullOrBlank()) append("\nНавыки и род занятий: ${persona.skills}")
                    if (!persona.goal.isNullOrBlank()) append("\nЦель собеседника: ${persona.goal}")
                }
            }

            val relationBlock = if (skipDirectEmotionAndRelation) {
                relationBlockOverride.orEmpty()
            } else {
                RelationshipPromptFormatter.buildChatRelationContext(
                    character = character,
                    persona = persona,
                    relationship = relationshipState,
                    compactForLocal = useCompactRules
                )
            }
            if (relationBlock.isNotBlank()) {
                append("\n\n$relationBlock")
            }

            if (goalPromptContext.isNotBlank()) {
                append("\n\n$goalPromptContext")
            }

            val memoryBlock = MemoryEngine.buildMemoryBlock(memories)
            if (memoryBlock.isNotBlank()) {
                append("\n\n$memoryBlock")
            }

            if (loreHints.isNotEmpty()) {
                append("\n\nРЕЛЕВАНТНЫЙ ЛОР МИРА:\n")
                loreHints.distinct().forEach { append("- $it\n") }
            }

            append("\n\n")
            if (useCompactRules) {
                append(RepetitionGuard.COMPACT_CORE_RULES)
            } else {
                append(RepetitionGuard.ANTI_REPETITION_RULES)
                append("\n\n")
                append(RepetitionGuard.MEMORY_CONSISTENCY_RULES)
                append("\n\n")
                append(RepetitionGuard.NARRATIVE_CONTINUITY_RULES)
            }
        }
        return PromptComposer.composeSystemPrompt(
            baseCharacterAndContextPrompt = basePrompt,
            narrativeSettings = narrativeSettings,
            additionalInstructions = additionalInstructions,
            compactForLocal = useCompactRules
        )
    }

    fun buildRoomSystemPrompt(
        character: CharacterEntity,
        persona: PersonaEntity?,
        roomName: String,
        roomDescription: String?,
        otherCharacters: List<CharacterEntity>,
        characterRelationsSummary: List<String>,
        memories: List<String>,
        roomSharedMemories: List<String>,
        loreHints: List<String>,
        allowNsfw: Boolean,
        worldContext: WorldPromptContext?,
        emotionState: CharacterEmotionEntity?,
        narrativeSettings: NarrativeSettings? = null,
        compactNarrativeForLocal: Boolean = false,
        goalPromptContext: String = ""
    ): String = buildRoomSystemPromptCore(
        corePersonalityBlock = PersonalityEngine.buildPersonalityBlock(
            character = character,
            mode = "all",
            allowNsfw = allowNsfw,
            isRoomContext = true,
            compactForLocal = compactNarrativeForLocal
        ),
        character = character,
        persona = persona,
        roomName = roomName,
        roomDescription = roomDescription,
        otherCharacters = otherCharacters,
        characterRelationsSummary = characterRelationsSummary,
        memories = memories,
        roomSharedMemories = roomSharedMemories,
        loreHints = loreHints,
        allowNsfw = allowNsfw,
        worldContext = worldContext,
        emotionState = emotionState,
        narrativeSettings = narrativeSettings,
        compactNarrativeForLocal = compactNarrativeForLocal,
        goalPromptContext = goalPromptContext,
        additionalInstructions = null
    )

    internal fun buildRoomSystemPromptCore(
        corePersonalityBlock: String,
        character: CharacterEntity,
        persona: PersonaEntity?,
        roomName: String,
        roomDescription: String?,
        otherCharacters: List<CharacterEntity>,
        characterRelationsSummary: List<String>,
        memories: List<String>,
        roomSharedMemories: List<String>,
        loreHints: List<String>,
        allowNsfw: Boolean,
        worldContext: WorldPromptContext?,
        emotionState: CharacterEmotionEntity?,
        narrativeSettings: NarrativeSettings? = null,
        compactNarrativeForLocal: Boolean = false,
        goalPromptContext: String = "",
        additionalInstructions: String? = null,
        emotionBlockOverride: String? = null,
        skipDirectEmotionAndRelation: Boolean = false,
        compactWorld: Boolean = false,
        includePersonaDetails: Boolean = true,
        compactRulesOverride: Boolean? = null
    ): String {
        val useCompactRules = compactRulesOverride ?: compactNarrativeForLocal
        val basePrompt = buildString {
            // Full Character Core is preserved in Group Rooms so characters never lose voice or depth.
            append(corePersonalityBlock)
            append("\n\nСЦЕНА: ОБЩИЙ ЧАТ КОМНАТЫ «$roomName».")
            if (!roomDescription.isNullOrBlank()) append("\nОбстановка комнаты: $roomDescription.")

            if (otherCharacters.isNotEmpty()) {
                append("\n\nДругие участники комнаты (обращайся к ним, спорь, поддерживай или сохраняй позицию согласно характеру):")
                otherCharacters.forEach { other ->
                    val role = other.role?.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""
                    append("\n- ${other.name}$role")
                }
            }
            if (characterRelationsSummary.isNotEmpty()) {
                append("\n\nОтношения и конфликты между участниками:")
                characterRelationsSummary.distinct().forEach { append("\n- $it") }
            }
            if (goalPromptContext.isNotBlank()) {
                append("\n\n$goalPromptContext")
            }
            val resolvedEmotion = if (skipDirectEmotionAndRelation) {
                emotionBlockOverride
            } else {
                emotionState?.let { EmotionAnalyzer.formatPromptBlock(it, character) }
            }
            if (!resolvedEmotion.isNullOrBlank()) {
                append("\n\n$resolvedEmotion")
            }
            if (worldContext != null) {
                append("\n\n")
                appendWorldContext(this, worldContext, compact = compactWorld)
            }
            if (persona != null) {
                append("\n\nИГРОК В КОМНАТЕ: ${persona.name}")
                if (includePersonaDetails && !persona.personality.isNullOrBlank()) append(" (${persona.personality.take(160)})")
            }
            val memoryBlock = MemoryEngine.buildMemoryBlock(memories, roomSharedMemories)
            if (memoryBlock.isNotBlank()) {
                append("\n\n$memoryBlock")
            }
            if (loreHints.isNotEmpty()) {
                append("\n\nРелевантный лор мира:\n")
                loreHints.distinct().forEach { append("- $it\n") }
            }
            if (allowNsfw) {
                append("\nРежим 18+ (NSFW) включён для совершеннолетних вымышленных персонажей.")
            }
            append(
                """
                |
                |ПРАВИЛА КОМНАТЫ:
                |1. Отвечай живо, строго в своём индивидуальном голосе (2–4 предложения), не подстраиваясь под манеру речи других участников.
                |2. Действия и мимику выделяй в *звёздочках*, прямую речь — в кавычках "...".
                |3. Не повторяй чужую мысль или формулировки предыдущего говорящего и не соглашайся искусственно: у тебя есть собственная позиция, ты можешь возражать, сомневаться или сосредоточиться на важной именно тебе теме.
                |4. Учитывай отношения с другими участниками; не приписывай себе чужие знания и события, свидетелем которых ты не был, и не управляй персонажем игрока.
                """.trimMargin()
            )
            append("\n\n")
            if (useCompactRules) {
                append(RepetitionGuard.COMPACT_CORE_RULES)
            } else {
                append(RepetitionGuard.ANTI_REPETITION_RULES)
                append("\n\n")
                append(RepetitionGuard.MEMORY_CONSISTENCY_RULES)
            }
        }
        return PromptComposer.composeSystemPrompt(
            baseCharacterAndContextPrompt = basePrompt,
            narrativeSettings = narrativeSettings,
            additionalInstructions = additionalInstructions,
            compactForLocal = useCompactRules
        )
    }

    private fun appendWorldContext(sb: StringBuilder, ctx: WorldPromptContext, compact: Boolean = false) {
        val w = ctx.world
        val worldMode = WorldMode.fromId(w.worldMode)
        sb.append("МИР: ${w.name}")
        if (!w.genre.isNullOrBlank()) sb.append(" (${w.genre})")
        if (compact) {
            if (!w.rules.isNullOrBlank()) sb.append("\nПравила: ${w.rules.take(180)}")
            if (!w.storyPremise.isNullOrBlank()) sb.append("\nЗавязка: ${w.storyPremise.take(140)}")
            return
        }
        if (!w.description.isNullOrBlank()) sb.append("\nОписание мира: ${w.description}")
        if (!w.setting.isNullOrBlank()) sb.append("\nСеттинг и атмосфера: ${w.setting}")
        if (!w.geography.isNullOrBlank()) sb.append("\nГеография и ключевые локации: ${w.geography}")
        if (!w.worldHistory.isNullOrBlank()) sb.append("\nИстория мира: ${w.worldHistory}")
        if (!w.organizations.isNullOrBlank()) sb.append("\nОрганизации и силы мира: ${w.organizations}")
        if (!w.npcsSummary.isNullOrBlank()) sb.append("\nВторостепенные NPC мира: ${w.npcsSummary}")
        if (!w.rules.isNullOrBlank()) sb.append("\nЗаконы и правила мира:\n${w.rules}")
        if (!w.playerConsequences.isNullOrBlank()) sb.append("\nПоследствия решений игрока:\n${w.playerConsequences}")

        when (worldMode) {
            WorldMode.SANDBOX -> {
                sb.append(
                    """
                    |
                    |РЕЖИМ МИРА — ПЕСОЧНИЦА (SANDBOX):
                    |- Предопределённого сюжета нет: игрок волен делать что угодно.
                    |- Окружение, NPC и организации реагируют на поступки логично и в рамках правил мира.
                    """.trimMargin()
                )
            }
            WorldMode.STORY -> {
                sb.append("\nРЕЖИМ МИРА — СЮЖЕТНАЯ ИСТОРИЯ:")
                if (!w.storyPremise.isNullOrBlank()) sb.append("\nЗавязка сюжета: ${w.storyPremise}")
                val milestones = WorldMilestoneCodec.decode(w.milestonesJson)
                if (milestones.isNotEmpty()) {
                    sb.append("\nАвторские вехи сюжета:")
                    milestones.forEachIndexed { idx, m ->
                        val mark = if (m.isCompleted) "[✓ Пройдена]" else "[ ]"
                        val desc = if (m.description.isNotBlank()) " — ${m.description}" else ""
                        sb.append("\n${idx + 1}. $mark ${m.title}$desc")
                    }
                }
                sb.append(
                    """
                    |
                    |- Мягко веди историю через вехи, но уважай свободу выбора игрока.
                    |- Если игрок отклоняется от курса, события и последствия органично догоняют его.
                    """.trimMargin()
                )
            }
            WorldMode.SCENARIO -> {
                sb.append("\nРЕЖИМ МИРА — СЦЕНАРИЙ (ГИБРИД С КОНФЛИКТАМИ):")
                if (!w.storyPremise.isNullOrBlank()) sb.append("\nОбщая история и узел конфликта: ${w.storyPremise}")
                if (ctx.castCharacters.isNotEmpty()) {
                    sb.append("\nДействующие персонажи мира: ")
                    sb.append(ctx.castCharacters.joinToString(", ") { ch ->
                        ch.role?.takeIf { it.isNotBlank() }?.let { "${ch.name} ($it)" } ?: ch.name
                    })
                }
                if (ctx.characterRelationsSummary.isNotEmpty()) {
                    sb.append("\nВзаимоотношения и конфликты между персонажами:")
                    ctx.characterRelationsSummary.take(12).forEach { line -> sb.append("\n- $line") }
                }
                sb.append(
                    """
                    |
                    |- Игрок свободен в действиях, а персонажи живут общей историей и конфликтуют не только с игроком, но и между собой.
                    """.trimMargin()
                )
            }
        }
    }
}

/**
 * Model Adapter interface — abstracts the invocation protocol between Cloud and Local llama.cpp engines.
 */
interface ModelAdapter {
    val id: String
    val name: String
    val isLocal: Boolean
    suspend fun execute(
        messages: List<UnifiedMessage>,
        temperature: Float,
        maxTokens: Int,
        onStreamChunk: (suspend (String) -> Unit)?
    ): LlmCallResponse
}

class CloudModelAdapter(
    private val llmRouter: LlmRouter,
    private val userId: Long,
    private val taskType: LlmTaskType
) : ModelAdapter {
    override val id: String = "cloud_router"
    override val name: String = "Cloud AI Router"
    override val isLocal: Boolean = false

    override suspend fun execute(
        messages: List<UnifiedMessage>,
        temperature: Float,
        maxTokens: Int,
        onStreamChunk: (suspend (String) -> Unit)?
    ): LlmCallResponse {
        val jsonArray = ContextManager.toJsonArray(messages)
        val resp = llmRouter.executeCompletion(
            userId = userId,
            taskType = taskType,
            messages = jsonArray,
            temperature = temperature,
            maxTokens = maxTokens,
            onStreamChunk = onStreamChunk
        )
        return resp ?: throw IllegalStateException("Облачный провайдер не настроен или вернул пустой ответ")
    }
}

class LocalLlamaModelAdapter(
    private val localModelManager: LocalModelManager,
    private val model: LocalModelEntity
) : ModelAdapter {
    override val id: String = model.id
    override val name: String = "llama.cpp (${model.name})"
    override val isLocal: Boolean = true

    override suspend fun execute(
        messages: List<UnifiedMessage>,
        temperature: Float,
        maxTokens: Int,
        onStreamChunk: (suspend (String) -> Unit)?
    ): LlmCallResponse {
        val jsonArray = ContextManager.toJsonArray(messages)
        return localModelManager.executeLocalTextCompletion(
            model = model,
            messages = jsonArray,
            temperature = temperature,
            maxTokens = maxTokens,
            onStreamChunk = onStreamChunk
        )
    }
}
