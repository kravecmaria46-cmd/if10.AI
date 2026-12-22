package com.example.data.ai

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Six independent personality dimensions managed by Character Development.
 */
enum class DevelopmentCategory(val id: String, val labelRu: String, val labelEn: String) {
    CORE("core", "Личностное ядро", "Personality Core"),
    BELIEF("belief", "Убеждения", "Beliefs"),
    VALUE("value", "Ценности", "Values"),
    HABIT("habit", "Привычки", "Habits"),
    SKILL("skill", "Навыки", "Skills"),
    CONFLICT("conflict", "Внутренние конфликты", "Internal Conflicts");

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu

    companion object {
        fun fromId(raw: String?): DevelopmentCategory =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: BELIEF
    }
}

/**
 * Five-level event significance scale.
 * Levels 1–2 never alter core personality beliefs on their own.
 */
enum class ExperienceSignificance(
    val level: Int,
    val id: String,
    val labelRu: String,
    val labelEn: String,
    val minScore: Float
) {
    TRIVIAL(1, "trivial", "Незначительное", "Trivial", 0.0f),
    ORDINARY(2, "ordinary", "Обычный опыт", "Ordinary Experience", 0.22f),
    MEANINGFUL(3, "meaningful", "Значимый опыт", "Meaningful Experience", 0.45f),
    MAJOR(4, "major", "Сильное жизненное событие", "Major Life Event", 0.68f),
    TURNING_POINT(5, "turning_point", "Переломное событие", "Turning Point", 0.86f);

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu

    companion object {
        fun fromLevel(level: Int): ExperienceSignificance =
            entries.firstOrNull { it.level == level } ?: ORDINARY

        fun fromScore(score: Float): ExperienceSignificance = when {
            score >= TURNING_POINT.minScore -> TURNING_POINT
            score >= MAJOR.minScore -> MAJOR
            score >= MEANINGFUL.minScore -> MEANINGFUL
            score >= ORDINARY.minScore -> ORDINARY
            else -> TRIVIAL
        }
    }
}

/**
 * Seven required transformation lifecycle states.
 */
enum class DevelopmentChangeState(val id: String, val labelRu: String, val labelEn: String) {
    NO_CHANGE("no_change", "Без изменений", "No Change"),
    DOUBT("doubt", "Сомнение", "Doubt"),
    FORMING("forming", "Формирование нового убеждения", "Forming New Belief"),
    GRADUAL_CHANGE("gradual_change", "Постепенное изменение", "Gradual Change"),
    CONSOLIDATION("consolidation", "Закрепление", "Consolidation"),
    ABANDONMENT("abandonment", "Отказ от прежнего убеждения", "Abandonment of Prior Belief"),
    REGRESSION("regression", "Возвращение к прежней позиции", "Regression to Prior Position");

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu

    companion object {
        fun fromId(raw: String?): DevelopmentChangeState =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: NO_CHANGE
    }
}

/**
 * Five required automation modes for Character Development.
 */
enum class DevelopmentAutomationMode(val id: String, val labelRu: String, val labelEn: String, val descRu: String, val descEn: String) {
    FULLY_AUTO(
        "fully_auto",
        "Полностью автоматический",
        "Fully Automatic",
        "Применяет все прошедшие валидацию изменения автоматически.",
        "Applies all validated changes automatically."
    ),
    AUTO_PROTECTED(
        "auto_protected",
        "Авто с защитой значимых изменений",
        "Auto with Significant Protection",
        "Лёгкие сдвиги применяются сами; переломные и ценностные сдвиги защищены и требуют проверки.",
        "Minor shifts apply automatically; major and value shifts are protected and queued."
    ),
    MANUAL_CONFIRM_SIGNIFICANT(
        "manual_confirm_significant",
        "Подтверждение значимых вручную",
        "Manual Confirm for Significant",
        "Автоматически применяются только привычки и слабые сомнения; уровень 3+ ждёт подтверждения.",
        "Only minor habits and doubts apply automatically; level 3+ changes await confirmation."
    ),
    FULLY_MANUAL(
        "fully_manual",
        "Полностью ручной",
        "Fully Manual",
        "Система только фиксирует предложения; любые изменения применяете вы.",
        "Engine only records proposals; you apply every change manually."
    ),
    DISABLED(
        "disabled",
        "Отключён",
        "Disabled",
        "Автоанализ развития личности приостановлен для этого персонажа.",
        "Automatic personality evolution is paused for this character."
    );

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu
    fun desc(lang: String): String = if (lang == "en") descEn else descRu

    companion object {
        fun fromId(raw: String?): DevelopmentAutomationMode =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: AUTO_PROTECTED
    }
}

enum class BeliefDomain(val id: String, val labelRu: String, val labelEn: String) {
    PEOPLE("people", "О людях", "About People"),
    SELF("self", "О себе", "About Self"),
    WORLD("world", "О мире", "About World"),
    MORALITY("morality", "Мораль и принципы", "Morality & Principles"),
    POLITICS_SOCIAL("politics_social", "Общество и политика", "Society & Politics"),
    JUSTICE("justice", "Справедливость и ответственность", "Justice & Responsibility");

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu

    companion object {
        fun fromId(raw: String?): BeliefDomain =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: WORLD
    }
}

enum class HabitKind(val id: String, val labelRu: String, val labelEn: String) {
    BEHAVIORAL("behavioral", "Поведенческая", "Behavioral"),
    SPEECH("speech", "Речевая", "Speech"),
    EMOTIONAL("emotional", "Эмоциональная реакция", "Emotional Reaction"),
    DAILY("daily", "Повседневное действие", "Daily Action"),
    LEARNED("learned", "Приобретённый паттерн", "Learned Pattern");

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu

    companion object {
        fun fromId(raw: String?): HabitKind =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: BEHAVIORAL
    }
}

enum class HabitStatus(val id: String, val labelRu: String, val labelEn: String) {
    FORMING("forming", "Формируется", "Forming"),
    ACTIVE("active", "Устойчивая", "Active"),
    WEAKENING("weakening", "Ослабевает", "Weakening"),
    EXTINCT("extinct", "Угасла", "Extinct");

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu

    companion object {
        fun fromId(raw: String?): HabitStatus =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: FORMING
    }
}

enum class SkillDomain(val id: String, val labelRu: String, val labelEn: String) {
    SOCIAL("social", "Социальный", "Social"),
    PROFESSIONAL("professional", "Профессиональный", "Professional"),
    INTELLECTUAL("intellectual", "Интеллектуальный", "Intellectual"),
    PRACTICAL("practical", "Практический", "Practical"),
    EXPERIENTIAL("experiential", "Приобретённый опытом", "Experience-Acquired");

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu

    companion object {
        fun fromId(raw: String?): SkillDomain =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: PRACTICAL
    }
}

enum class ValueCategory(val id: String, val labelRu: String, val labelEn: String) {
    PERSONAL_PRIORITY("personal_priority", "Личный приоритет", "Personal Priority"),
    MORAL_PRINCIPLE("moral_principle", "Моральный принцип", "Moral Principle"),
    LIFE_ANCHOR("life_anchor", "Жизненная опора", "Life Anchor"),
    RELATIONSHIP_PRIORITY("relationship_priority", "Ценность отношений", "Relationship Priority");

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu

    companion object {
        fun fromId(raw: String?): ValueCategory =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: PERSONAL_PRIORITY
    }
}

enum class ConflictKind(val id: String, val labelRu: String, val labelEn: String) {
    BELIEF_VS_BELIEF("belief_vs_belief", "Конфликт убеждений", "Belief vs Belief"),
    VALUE_VS_VALUE("value_vs_value", "Конфликт ценностей", "Value vs Value"),
    DESIRE_VS_PRINCIPLE("desire_vs_principle", "Желание против принципа", "Desire vs Principle"),
    PAST_VS_PRESENT("past_vs_present", "Прошлый опыт против настоящего", "Past vs Present"),
    SELF_VS_RELATIONSHIP("self_vs_relationship", "Личный интерес против отношений", "Self vs Relationship");

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu

    companion object {
        fun fromId(raw: String?): ConflictKind =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: BELIEF_VS_BELIEF
    }
}

enum class EventSourceType(val id: String, val labelRu: String, val labelEn: String, val baseReliability: Float) {
    DIRECT_EXPERIENCE("direct_experience", "Личный опыт", "Direct Experience", 0.94f),
    MEMORY_ENGINE("memory_engine", "Подтверждённое воспоминание", "Confirmed Memory", 0.90f),
    RELATIONSHIP_ENGINE("relationship_engine", "Событие отношений", "Relationship Event", 0.88f),
    GOAL_ENGINE("goal_engine", "Сдвиг цели", "Goal Shift", 0.82f),
    EMOTIONAL_EVENT("emotional_event", "Эмоциональное переживание", "Emotional Event", 0.72f),
    DIALOGUE("dialogue", "Реплика в диалоге", "Dialogue Turn", 0.65f),
    HEARSAY("hearsay", "Со слов других", "Hearsay", 0.42f),
    LLM_PROPOSAL("llm_proposal", "Предложение модели", "LLM Proposal", 0.50f),
    MANUAL_USER("manual_user", "Ручная запись пользователя", "Manual User Entry", 1.0f);

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu

    companion object {
        fun fromId(raw: String?): EventSourceType =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: DIALOGUE
    }
}

enum class ProposalStatus(val id: String, val labelRu: String, val labelEn: String) {
    PENDING("pending", "Ожидает подтверждения", "Pending"),
    APPROVED("approved", "Подтверждено", "Approved"),
    REJECTED("rejected", "Отклонено", "Rejected");

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu

    companion object {
        fun fromId(raw: String?): ProposalStatus =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: PENDING
    }
}

/**
 * Pure-Kotlin snapshot of the immutable baseline personality core (protected from arbitrary drift).
 */
data class CorePersonalitySnapshot(
    val name: String = "",
    val temperament: String = "",
    val stableTraits: List<String> = emptyList(),
    val characterSummary: String = "",
    val baselineBehaviors: List<String> = emptyList(),
    val worldviewLens: String = "",
    val personalLimits: List<String> = emptyList(),
    val speechStyle: String = ""
)

data class DevelopmentSettings(
    val automationMode: DevelopmentAutomationMode = DevelopmentAutomationMode.AUTO_PROTECTED,
    val autoDevelopmentEnabled: Boolean = true,
    val eventSensitivity: Float = 0.55f,
    val consolidationSpeed: Float = 0.45f
)

data class CharacterBelief(
    val id: Long = 0L,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val domain: BeliefDomain,
    val topicKey: String,
    val content: String,
    val priorContent: String? = null,
    val strength: Int = 50,
    val confidence: Float = 0.6f,
    val source: EventSourceType = EventSourceType.DIRECT_EXPERIENCE,
    val changeState: DevelopmentChangeState = DevelopmentChangeState.FORMING,
    val isBaseline: Boolean = false,
    val isLocked: Boolean = false,
    val isContradictoryActive: Boolean = false,
    val contradictoryWithId: Long? = null,
    val sourceEventKeys: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

data class CharacterValue(
    val id: Long = 0L,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val category: ValueCategory,
    val topicKey: String,
    val title: String,
    val description: String = "",
    val priority: Int = 50,
    val baselinePriority: Int = 50,
    val isBaseline: Boolean = false,
    val isLocked: Boolean = false,
    val conflictNote: String = "",
    val sourceEventKeys: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

data class CharacterHabit(
    val id: Long = 0L,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val kind: HabitKind,
    val topicKey: String,
    val description: String,
    val strength: Int = 25,
    val reinforcementCount: Int = 1,
    val status: HabitStatus = HabitStatus.FORMING,
    val isBaseline: Boolean = false,
    val isLocked: Boolean = false,
    val sourceEventKeys: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

data class CharacterSkill(
    val id: Long = 0L,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val domain: SkillDomain,
    val topicKey: String,
    val name: String,
    val description: String = "",
    val proficiency: Int = 15,
    val experienceCount: Int = 1,
    val acquiredReason: String = "",
    val isBaseline: Boolean = false,
    val isLocked: Boolean = false,
    val sourceEventKeys: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

data class CharacterInternalConflict(
    val id: Long = 0L,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val kind: ConflictKind,
    val topicKey: String,
    val title: String,
    val sideA: String,
    val sideB: String,
    val tension: Int = 50,
    val isResolved: Boolean = false,
    val resolutionNote: String = "",
    val isLocked: Boolean = false,
    val sourceEventKeys: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

data class DevelopmentEventInput(
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val entryId: Long? = null,
    val versionId: Long? = null,
    val eventKey: String,
    val content: String,
    val userMessage: String = "",
    val botResponse: String = "",
    val sourceType: EventSourceType = EventSourceType.DIALOGUE,
    val reliability: Float = sourceType.baseReliability,
    val emotionalIntensity: Float = 0.0f,
    val emotionalMoodLabel: String = "",
    val relationshipDeltaAbs: Int = 0,
    val relationshipSummary: String = "",
    val goalShiftSummary: String = "",
    val memorySummary: String = "",
    val isConfirmed: Boolean = true,
    val isCancelledOrRejected: Boolean = false,
    val hasExplicitTrainingOrPractice: Boolean = false,
    val isIncompleteOrAmbiguous: Boolean = false,
    val isMisunderstood: Boolean = false,
    val refusalToChangeCue: Boolean = false,
    val isDelayedTrigger: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

data class AnalyzedExperience(
    val eventKey: String,
    val content: String,
    val sourceType: EventSourceType,
    val reliability: Float,
    val emotionalSignificance: Float,
    val personalSignificance: Float,
    val repetitionFactor: Float,
    val consequenceWeight: Float,
    val compositeScore: Float,
    val significance: ExperienceSignificance,
    val linkedBeliefIds: List<Long> = emptyList(),
    val linkedEventKeys: List<String> = emptyList(),
    val isDuplicate: Boolean = false,
    val isMisunderstood: Boolean = false,
    val isIncompleteInfo: Boolean = false,
    val refusalToChange: Boolean = false,
    val isDelayedOpinionShift: Boolean = false,
    val reasoningRu: String = "",
    val suggestedBeliefDomain: BeliefDomain? = null,
    val suggestedHabitKind: HabitKind? = null,
    val suggestedSkillDomain: SkillDomain? = null,
    val suggestedSkillName: String? = null,
    val hasSkillEvidence: Boolean = false,
    val polarity: Int = 0 // -1 skeptical/negative, 0 neutral, +1 positive/trusting
)

data class DevelopmentHistoryRecord(
    val id: Long = 0L,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val entryId: Long? = null,
    val versionId: Long? = null,
    val eventKey: String = "",
    val category: DevelopmentCategory,
    val elementId: Long? = null,
    val elementLabel: String,
    val changeState: DevelopmentChangeState,
    val significanceLevel: Int = 1,
    val beforeSummary: String = "",
    val afterSummary: String = "",
    val reason: String,
    val sourceType: EventSourceType = EventSourceType.DIALOGUE,
    val appliedAutomatically: Boolean = true,
    val timestampMs: Long = System.currentTimeMillis()
)

data class DevelopmentChangeProposal(
    val id: Long = 0L,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val entryId: Long? = null,
    val versionId: Long? = null,
    val eventKey: String,
    val category: DevelopmentCategory,
    val changeState: DevelopmentChangeState,
    val significance: ExperienceSignificance,
    val targetTopicKey: String,
    val targetTitle: String,
    val proposedContent: String,
    val proposedDelta: Int = 0,
    val justification: String,
    val sourceType: EventSourceType,
    val domainOrKind: String = "",
    val status: ProposalStatus = ProposalStatus.PENDING,
    val createdAt: Long = System.currentTimeMillis(),
    val decidedAt: Long? = null
)

data class CharacterDevelopmentState(
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val core: CorePersonalitySnapshot,
    val settings: DevelopmentSettings = DevelopmentSettings(),
    val beliefs: List<CharacterBelief> = emptyList(),
    val values: List<CharacterValue> = emptyList(),
    val habits: List<CharacterHabit> = emptyList(),
    val skills: List<CharacterSkill> = emptyList(),
    val conflicts: List<CharacterInternalConflict> = emptyList(),
    val history: List<DevelopmentHistoryRecord> = emptyList(),
    val pendingProposals: List<DevelopmentChangeProposal> = emptyList(),
    val appliedEventKeys: Set<String> = emptySet(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class DevelopmentEvaluationResult(
    val analysis: AnalyzedExperience,
    val updatedState: CharacterDevelopmentState,
    val appliedHistory: List<DevelopmentHistoryRecord>,
    val queuedProposals: List<DevelopmentChangeProposal>,
    val rejectedReasons: List<String>,
    val changeState: DevelopmentChangeState
)

/**
 * Pure-Kotlin lossless codec (zero org.json dependency) matching IF10.ai's JVM test convention.
 */
object DevelopmentCodec {
    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
    private fun dec(s: String): String = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    fun encodeStringList(items: List<String>): String =
        items.filter { it.isNotBlank() }.joinToString("|") { enc(it) }

    fun decodeStringList(raw: String?): List<String> =
        if (raw.isNullOrBlank()) emptyList()
        else raw.split('|').filter { it.isNotEmpty() }.map { dec(it) }

    fun encodeCore(core: CorePersonalitySnapshot): String = listOf(
        "name=${enc(core.name)}",
        "temp=${enc(core.temperament)}",
        "traits=${enc(encodeStringList(core.stableTraits))}",
        "summary=${enc(core.characterSummary)}",
        "behaviors=${enc(encodeStringList(core.baselineBehaviors))}",
        "worldview=${enc(core.worldviewLens)}",
        "limits=${enc(encodeStringList(core.personalLimits))}",
        "speech=${enc(core.speechStyle)}"
    ).joinToString(";")

    fun decodeCore(raw: String?): CorePersonalitySnapshot {
        if (raw.isNullOrBlank()) return CorePersonalitySnapshot()
        val m = parseMap(raw)
        return CorePersonalitySnapshot(
            name = m["name"]?.let(::dec).orEmpty(),
            temperament = m["temp"]?.let(::dec).orEmpty(),
            stableTraits = m["traits"]?.let { decodeStringList(dec(it)) }.orEmpty(),
            characterSummary = m["summary"]?.let(::dec).orEmpty(),
            baselineBehaviors = m["behaviors"]?.let { decodeStringList(dec(it)) }.orEmpty(),
            worldviewLens = m["worldview"]?.let(::dec).orEmpty(),
            personalLimits = m["limits"]?.let { decodeStringList(dec(it)) }.orEmpty(),
            speechStyle = m["speech"]?.let(::dec).orEmpty()
        )
    }

    fun encodeEventKeyCsv(keys: List<String>): String =
        keys.map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(",")

    fun decodeEventKeyCsv(raw: String?): List<String> =
        if (raw.isNullOrBlank()) emptyList()
        else raw.split(',').map { it.trim() }.filter { it.isNotBlank() }.distinct()

    private fun parseMap(raw: String): Map<String, String> =
        buildMap {
            raw.split(';').forEach { part ->
                val idx = part.indexOf('=')
                if (idx > 0) put(part.substring(0, idx), part.substring(idx + 1))
            }
        }
}
