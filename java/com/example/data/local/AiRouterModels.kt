package com.example.data.local

enum class LlmTaskType(
    val id: String,
    val title: String,
    val subtitle: String,
    val defaultTopP: Float,
    val defaultTimeoutSec: Int,
    val defaultStreaming: Boolean
) {
    CHAT(
        id = "chat",
        title = "Обычное общение",
        subtitle = "Быстрая и недорогая модель для диалогов",
        defaultTopP = 0.92f,
        defaultTimeoutSec = 45,
        defaultStreaming = true
    ),
    ROLEPLAY(
        id = "roleplay",
        title = "Ролевая игра",
        subtitle = "Модель с глубоким пониманием контекста, лора и эмоций",
        defaultTopP = 0.95f,
        defaultTimeoutSec = 70,
        defaultStreaming = true
    ),
    CHARACTER_GEN(
        id = "character_gen",
        title = "Создание персонажа",
        subtitle = "Модель с сильными творческими способностями",
        defaultTopP = 0.96f,
        defaultTimeoutSec = 60,
        defaultStreaming = false
    ),
    MEMORY_ANALYSIS(
        id = "memory_analysis",
        title = "Анализ памяти",
        subtitle = "Аналитическая модель для извлечения фактов и эмоций",
        defaultTopP = 0.80f,
        defaultTimeoutSec = 45,
        defaultStreaming = false
    ),
    HISTORY_SUMMARY(
        id = "history_summary",
        title = "Суммаризация истории",
        subtitle = "Быстрая экономичная модель для сжатия сцен",
        defaultTopP = 0.75f,
        defaultTimeoutSec = 45,
        defaultStreaming = false
    ),
    WORLD_GEN(
        id = "world_gen",
        title = "Генерация мира и лора",
        subtitle = "Модель для построения сеттинга, вех и лорбука",
        defaultTopP = 0.94f,
        defaultTimeoutSec = 60,
        defaultStreaming = false
    );

    companion object {
        fun fromId(id: String?): LlmTaskType =
            entries.find { it.id == id } ?: CHAT
    }
}

object ModelPricingCatalog {
    /**
     * Returns approximate (inputPer1MUsd, outputPer1MUsd) if provider didn't override,
     * or uses provider's configured rates when present.
     */
    fun estimateCostUsd(
        modelName: String,
        promptTokens: Int,
        completionTokens: Int,
        customInputRate: Double?,
        customOutputRate: Double?
    ): Double {
        val m = modelName.lowercase()
        val (inRate, outRate) = when {
            customInputRate != null && customOutputRate != null && (customInputRate > 0.0 || customOutputRate > 0.0) ->
                customInputRate to customOutputRate
            m.contains("deepseek") -> 0.27 to 1.10
            m.contains("gpt-4o-mini") || m.contains("mini") || m.contains("flash") || m.contains("haiku") -> 0.15 to 0.60
            m.contains("gpt-4o") || m.contains("sonnet") || m.contains("pro") -> 2.50 to 10.00
            m.contains("opus") || m.contains("o1") || m.contains("o3") -> 10.00 to 30.00
            m.contains("llama") || m.contains("qwen") || m.contains("mistral") -> 0.20 to 0.50
            else -> 0.50 to 1.50
        }
        return (promptTokens / 1_000_000.0) * inRate + (completionTokens / 1_000_000.0) * outRate
    }
}

object EmotionAnalyzer {
    val MOOD_OPTIONS = listOf(
        "Спокойный",
        "Радостный",
        "Заинтересованный",
        "Тёплый",
        "Задумчивый",
        "Раздражённый",
        "Настороженный",
        "Взволнованный",
        "Уставший"
    )

    fun evaluateTurnShift(
        current: CharacterEmotionEntity,
        userMessage: String,
        botResponse: String,
        character: CharacterEntity? = null,
        nowMs: Long = System.currentTimeMillis(),
        recentContext: List<String> = emptyList(),
        otherCharacterNames: List<String> = emptyList(),
        isGroupContext: Boolean = false
    ): CharacterEmotionEntity = com.example.data.ai.EmotionPersonalityDynamics.evaluateTurnShift(
        current = current,
        userMessage = userMessage,
        botResponse = botResponse,
        character = character,
        nowMs = nowMs,
        recentContext = recentContext,
        otherCharacterNames = otherCharacterNames,
        isGroupContext = isGroupContext
    )

    fun formatPromptBlock(
        emotion: CharacterEmotionEntity,
        character: CharacterEntity? = null
    ): String = com.example.data.ai.EmotionPersonalityDynamics.formatPromptBlock(
        emotion = emotion,
        character = character
    )
}
