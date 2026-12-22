package com.example.data.ai

import com.example.data.local.CharacterGoalEntity

enum class GoalHorizon(val id: String, val labelRu: String, val labelEn: String) {
    SHORT_TERM("SHORT_TERM", "Ближайшая", "Short-term"),
    MEDIUM_TERM("MEDIUM_TERM", "Среднесрочная", "Medium-term"),
    LONG_TERM("LONG_TERM", "Долгосрочная", "Long-term");

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu

    companion object {
        fun fromId(raw: String?): GoalHorizon =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: MEDIUM_TERM
    }
}

enum class GoalStatus(val id: String, val labelRu: String, val labelEn: String) {
    ACTIVE("ACTIVE", "Активна", "Active"),
    PAUSED("PAUSED", "На паузе", "Paused"),
    BLOCKED("BLOCKED", "Заблокирована", "Blocked"),
    COMPLETED("COMPLETED", "Достигнута", "Completed"),
    FAILED("FAILED", "Провалена", "Failed"),
    ABANDONED("ABANDONED", "Отменена", "Abandoned");

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu

    val isTerminal: Boolean
        get() = this == COMPLETED || this == FAILED || this == ABANDONED

    val isExecutable: Boolean
        get() = this == ACTIVE

    companion object {
        fun fromId(raw: String?): GoalStatus =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: ACTIVE
    }
}

enum class GoalSecrecyLevel(val id: String, val labelRu: String, val labelEn: String) {
    SECRET("SECRET", "Тайная", "Secret"),
    PRIVATE_SHARED("PRIVATE_SHARED", "Доверена узкому кругу", "Shared privately"),
    KNOWN_IN_GROUP("KNOWN_IN_GROUP", "Известна группе", "Known in group"),
    PUBLIC("PUBLIC", "Открытая", "Public");

    fun label(lang: String): String = if (lang == "en") labelEn else labelRu

    companion object {
        fun fromId(raw: String?): GoalSecrecyLevel =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: SECRET
    }
}

enum class GoalEpistemicOrigin(val id: String) {
    CHARACTER_CORE("CHARACTER_CORE"),
    USER_DEFINED("USER_DEFINED"),
    EXPERIENCE("EXPERIENCE"),
    CONFIRMED_EVENT("CONFIRMED_EVENT"),
    GROUP_INTERACTION("GROUP_INTERACTION"),
    INFERRED("INFERRED");

    companion object {
        fun fromId(raw: String?): GoalEpistemicOrigin =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: CHARACTER_CORE
    }
}

enum class GoalConflictType(val id: String, val labelRu: String) {
    INTRA_GOAL("INTRA_GOAL", "конфликт между целями"),
    INTER_CHARACTER("INTER_CHARACTER", "столкновение интересов с другим персонажем"),
    VALUE_CONFLICT("VALUE_CONFLICT", "противоречие ценностям/принципам"),
    OBLIGATION_CONFLICT("OBLIGATION_CONFLICT", "конфликт с обязательствами"),
    CIRCUMSTANCE_CONFLICT("CIRCUMSTANCE_CONFLICT", "препятствие обстоятельств"),
    PAST_DECISION_CONFLICT("PAST_DECISION_CONFLICT", "последствия прошлых решений");

    companion object {
        fun fromId(raw: String?): GoalConflictType =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: INTRA_GOAL
    }
}

/**
 * Separates the three cognitive layers cleanly:
 * - GOAL: persistent internal objective
 * - INTENTION: current planned next step (never treated as accomplished fact!)
 * - REALIZED_ACTION: verified action executed in the narrative
 */
enum class GoalLayer(val id: String) {
    GOAL("GOAL"),
    INTENTION("INTENTION"),
    REALIZED_ACTION("REALIZED_ACTION")
}

data class GoalObstacle(
    val id: String,
    val description: String,
    val severity: Int = 5, // 1..10 (>= 6 blocks execution)
    val resolved: Boolean = false,
    val resolvedReason: String = "",
    val createdAt: Long = 0L
)

data class GoalConflict(
    val id: String,
    val type: GoalConflictType,
    val description: String,
    val conflictingGoalId: Long? = null,
    val conflictingParticipant: String? = null,
    val severity: Int = 5,
    val resolved: Boolean = false
)

data class GoalHistoryEntry(
    val timestamp: Long,
    val eventType: String,
    val previousStatus: String,
    val newStatus: String,
    val reason: String,
    val progressAfter: Int,
    val layer: GoalLayer = GoalLayer.GOAL
)

data class GoalIntentionPlan(
    val goalId: Long,
    val goalTitle: String,
    val layer: GoalLayer,
    val plannedStep: String,
    val alternativeStrategy: String,
    val effectiveScore: Float,
    val delayedDueToConflictOrRisk: Boolean,
    val delayReason: String = "",
    val waitingOnGoalId: Long? = null
)

data class GoalPriorityEvaluation(
    val selectedFocus: GoalIntentionPlan?,
    val rankedPlans: List<GoalIntentionPlan>,
    val activeConflicts: List<GoalConflict>
)

data class GoalTurnSignal(
    val eventKey: String,
    val speakerName: String,
    val actorIsUser: Boolean,
    val messageText: String,
    val timestampMs: Long,
    val confirmedPresentNames: Set<String>? = null,
    val sceneStartedAtMs: Long = 0L,
    val isHypotheticalOrQuoted: Boolean = false
)

enum class GroupGoalRelationType {
    COOPERATION_SHARED_MOTIVE,
    COOPERATION_DIFFERENT_MOTIVES,
    COMPETITION_OR_CONFLICT,
    INDEPENDENT
}

data class GroupGoalDynamic(
    val actorName: String,
    val targetName: String,
    val relationType: GroupGoalRelationType,
    val actorGoalTitle: String,
    val targetGoalTitle: String,
    val note: String
)

data class GoalMemorySignal(
    val goalId: Long,
    val eventType: String,
    val content: String,
    val memoryType: MemoryType2,
    val reliability: MemoryReliability,
    val contextTags: Set<ContextTag>,
    val importance: Float,
    val isPermanent: Boolean,
    val layer: GoalLayer
)

data class GoalEvaluationResult(
    val updatedGoals: List<CharacterGoalEntity>,
    val changedGoalIds: Set<Long>,
    val priorityEvaluation: GoalPriorityEvaluation,
    val memorySignals: List<GoalMemorySignal>
)

/**
 * Pure-Kotlin deterministic serializer for Goal sub-structures (zero org.json dependency)
 * so Android runtime and local JVM tests share identical encoding/decoding.
 */
object GoalCodec {
    private const val RECORD_SEP = "\u001E"
    private const val FIELD_SEP = "\u001F"

    private fun cleanField(raw: String): String =
        raw.replace(RECORD_SEP, " ").replace(FIELD_SEP, " ").replace("\n", " ").trim()

    fun encodeStringList(items: List<String>): String =
        items.map(::cleanField).filter { it.isNotEmpty() }.distinct().joinToString(RECORD_SEP)

    fun decodeStringList(raw: String?): List<String> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text == "[]") return emptyList()
        if (text.contains(RECORD_SEP)) {
            return text.split(RECORD_SEP).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        }
        return text.removePrefix("[").removeSuffix("]")
            .split(",", ";")
            .map { it.trim().trim('"', '\'') }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    fun encodeObstacles(obstacles: List<GoalObstacle>): String =
        obstacles.joinToString(RECORD_SEP) { o ->
            listOf(
                cleanField(o.id),
                cleanField(o.description),
                o.severity.coerceIn(1, 10).toString(),
                o.resolved.toString(),
                cleanField(o.resolvedReason),
                o.createdAt.toString()
            ).joinToString(FIELD_SEP)
        }

    fun decodeObstacles(raw: String?): List<GoalObstacle> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text == "[]") return emptyList()
        return text.split(RECORD_SEP).mapNotNull { rec ->
            val p = rec.split(FIELD_SEP)
            if (p.size < 4) return@mapNotNull null
            GoalObstacle(
                id = p[0].ifBlank { "obs_${p[1].hashCode()}" },
                description = p[1],
                severity = p[2].toIntOrNull()?.coerceIn(1, 10) ?: 5,
                resolved = p[3].toBooleanStrictOrNull() ?: false,
                resolvedReason = p.getOrNull(4).orEmpty(),
                createdAt = p.getOrNull(5)?.toLongOrNull() ?: 0L
            )
        }
    }

    fun encodeConflicts(conflicts: List<GoalConflict>): String =
        conflicts.joinToString(RECORD_SEP) { c ->
            listOf(
                cleanField(c.id),
                c.type.id,
                cleanField(c.description),
                c.conflictingGoalId?.toString().orEmpty(),
                cleanField(c.conflictingParticipant.orEmpty()),
                c.severity.coerceIn(1, 10).toString(),
                c.resolved.toString()
            ).joinToString(FIELD_SEP)
        }

    fun decodeConflicts(raw: String?): List<GoalConflict> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text == "[]") return emptyList()
        return text.split(RECORD_SEP).mapNotNull { rec ->
            val p = rec.split(FIELD_SEP)
            if (p.size < 3) return@mapNotNull null
            GoalConflict(
                id = p[0].ifBlank { "conf_${p[2].hashCode()}" },
                type = GoalConflictType.fromId(p[1]),
                description = p[2],
                conflictingGoalId = p.getOrNull(3)?.toLongOrNull(),
                conflictingParticipant = p.getOrNull(4)?.takeIf { it.isNotBlank() },
                severity = p.getOrNull(5)?.toIntOrNull()?.coerceIn(1, 10) ?: 5,
                resolved = p.getOrNull(6)?.toBooleanStrictOrNull() ?: false
            )
        }
    }

    fun encodeHistory(entries: List<GoalHistoryEntry>): String =
        entries.takeLast(24).joinToString(RECORD_SEP) { h ->
            listOf(
                h.timestamp.toString(),
                cleanField(h.eventType),
                cleanField(h.previousStatus),
                cleanField(h.newStatus),
                cleanField(h.reason),
                h.progressAfter.coerceIn(0, 100).toString(),
                h.layer.id
            ).joinToString(FIELD_SEP)
        }

    fun decodeHistory(raw: String?): List<GoalHistoryEntry> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text == "[]") return emptyList()
        return text.split(RECORD_SEP).mapNotNull { rec ->
            val p = rec.split(FIELD_SEP)
            if (p.size < 6) return@mapNotNull null
            GoalHistoryEntry(
                timestamp = p[0].toLongOrNull() ?: 0L,
                eventType = p[1],
                previousStatus = p[2],
                newStatus = p[3],
                reason = p[4],
                progressAfter = p[5].toIntOrNull()?.coerceIn(0, 100) ?: 0,
                layer = p.getOrNull(6)?.let { l ->
                    GoalLayer.entries.firstOrNull { it.id == l }
                } ?: GoalLayer.GOAL
            )
        }
    }

    fun decodeCsv(raw: String?): List<String> =
        raw.orEmpty()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    fun encodeCsv(items: Collection<String>): String =
        items.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(",")

    fun decodeLongCsv(raw: String?): List<Long> =
        raw.orEmpty()
            .split(",")
            .mapNotNull { it.trim().toLongOrNull() }
            .filter { it > 0L }
            .distinct()

    fun encodeLongCsv(ids: Collection<Long>): String =
        ids.filter { it > 0L }.distinct().joinToString(",")
}
