package com.example.data.ai

import com.example.data.local.ChatHistoryEntity
import com.example.data.local.RoomChatMessageEntity
import kotlin.math.abs
import kotlin.math.exp

/**
 * Classifies and tracks relationships between context markers across 7 semantic categories:
 * FACT_CONTRADICTION, PERSPECTIVE_DIFFERENCE, INFORMATION_OVERLAP, TEMPORAL_CHANGE,
 * UNCERTAIN_INFORMATION, SOURCE_CONFLICT, UNVERIFIED_CLAIM.
 *
 * Rules:
 * - Different owners alone NEVER create a conflict.
 * - Corroborating facts become INFORMATION_OVERLAP (not conflict).
 * - Newer confirmed states become TEMPORAL_CHANGE (retaining old markers).
 * - Subjective beliefs stay separated as PERSPECTIVE_DIFFERENCE.
 * - Suspicions/hearsay stay UNCERTAIN_INFORMATION and never become facts.
 * - Idempotent canonical pair keys prevent duplicate conflict proliferation and keep status history.
 */
object ContextConflictResolver {

    private const val TEMPORAL_SUPERSEDE_GAP_MS = 1_000L

    private val antonymPairs = listOf(
        setOf("жив", "живой", "жива", "выжил", "уцелел") to setOf("погиб", "мёртв", "мертв", "умер", "погибла", "убит"),
        setOf("доверяет", "верю", "союзник", "друг", "поддерживает") to setOf("предал", "враг", "лжёт", "лжет", "ненавидит", "подозревает"),
        setOf("открыт", "открыта", "доступен", "разблокирован") to setOf("закрыт", "закрыта", "заперт", "заперта", "заблокирован"),
        setOf("присутствует", "здесь", "внутри", "пришёл", "пришел", "остался") to setOf("ушёл", "ушел", "ушла", "покинул", "отсутствует", "вышел"),
        setOf("помнит", "знает", "видел", "слышал") to setOf("забыл", "не знает", "не видел", "не слышал", "скрыто"),
        setOf("нашёл", "нашел", "найден", "найдена", "найдено", "найдены", "получил", "получен", "владеет", "держит") to setOf("потерял", "потерян", "потеряна", "потеряно", "потеряны", "украли", "украден", "украдена", "исчез", "исчезла", "утратил", "утрачен", "утрачена", "отдал"),
        setOf("виновен", "виноват", "украл", "совершил") to setOf("невиновен", "невиноват", "алиби", "оправдан"),
        setOf("готов", "завершен", "завершён", "выполнен", "сделан") to setOf("отложен", "сорван", "провален", "не выполнен", "не готов")
    )

    private val stopWords = setOf(
        "этот", "этой", "того", "этого", "было", "были", "быть", "будет", "очень", "просто",
        "если", "когда", "через", "после", "перед", "около", "свой", "свою", "своём", "себя",
        "себе", "тебя", "меня", "него", "нее", "неё", "ними", "также", "тоже", "только", "чтобы",
        "здесь", "туда", "сюда", "сейчас", "потом", "раньше", "снова", "всегда", "никогда", "ещё",
        "ходе", "ранее", "комнате", "утверждает", "истории", "словам", "слов", "других", "намерение",
        "цель", "ещё", "завершено", "приоритет", "прогресс"
    )

    data class ResolutionOutput(
        val markers: List<ContextMarker>,
        val conflicts: List<ContextConflictRecord>,
        val conflictPromptLines: List<String>,
        val overlapCount: Int = 0
    )

    fun resolve(
        markers: List<ContextMarker>,
        previousConflicts: List<ContextConflictRecord> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ): ResolutionOutput {
        val prevById = previousConflicts.associateBy { it.id }
        val conflictsById = linkedMapOf<String, ContextConflictRecord>()
        val conflictNotes = linkedSetOf<String>()
        val annotated = markers.toMutableList()
        var overlapCount = 0

        // 1. Preserve pre-existing MemoryConsolidator contradictions idempotently
        markers.filter { it.confirmationStatus == ContextConfirmationStatus.DISPUTED }.forEach { m ->
            val recId = "conf_mem_${m.id}"
            val prev = prevById[recId]
            val rec = buildRecordWithHistory(
                id = recId,
                topic = extractTopicLabel(m.content),
                markerAId = m.id,
                markerBId = m.relatedEventIds.firstOrNull() ?: m.id,
                summary = "Историческое противоречие сохранено: ${m.content.take(140)}",
                resolutionMode = "historical_contradiction",
                conflictType = ContextConflictType.FACT_CONTRADICTION,
                status = ConflictStatus.OPEN,
                sourceA = m.source,
                sourceB = "MemoryConsolidator",
                ownerA = m.ownerName,
                ownerB = null,
                tsA = m.timestampMs,
                tsB = 0L,
                previous = prev,
                nowMs = nowMs
            )
            conflictsById[recId] = rec
            conflictNotes += "[Противоречие в памяти] ${m.content.take(160)}"
        }

        // 2. Pairwise semantic evaluation across factual, belief, scene, memory, and relationship markers
        val candidates = markers.filter {
            it.category in setOf(
                ContextCategory.FACT,
                ContextCategory.EVENT,
                ContextCategory.MEMORY,
                ContextCategory.BELIEF,
                ContextCategory.ASSUMPTION,
                ContextCategory.SCENE,
                ContextCategory.RELATIONSHIP,
                ContextCategory.INTENTION,
                ContextCategory.GOAL,
                ContextCategory.KNOWLEDGE
            )
        }

        for (i in candidates.indices) {
            for (j in i + 1 until candidates.size) {
                val a = candidates[i]
                val b = candidates[j]
                if (a.id == b.id) continue

                val overlap = sharedMeaningfulTokens(a.content, b.content)
                if (overlap.size < 2) continue

                val polarityClash = detectsPolarityClash(a.content, b.content)
                val sameNormText = normalizeForCompare(a.content) == normalizeForCompare(b.content)
                val highSim = sameNormText || TextSimilarity.similarity(a.content, b.content) >= 0.72f
                val topic = overlap.take(3).joinToString(", ")

                // Canonical symmetric ID guarantees idempotency across re-runs
                val ordered = listOf(a, b).sortedBy { it.id }
                val recId = "conf_${ordered[0].id}__${ordered[1].id}"
                val prev = prevById[recId]

                val aIsUncertain = isUncertainOrHearsay(a)
                val bIsUncertain = isUncertainOrHearsay(b)
                val aIsUnverified = isUnverifiedClaim(a)
                val bIsUnverified = isUnverifiedClaim(b)
                val aIsSubjective = isSubjectivePerspective(a)
                val bIsSubjective = isSubjectivePerspective(b)
                val aIsConfirmed = isConfirmedEvidence(a)
                val bIsConfirmed = isConfirmedEvidence(b)
                val aIsProspective = a.confirmationStatus == ContextConfirmationStatus.PROSPECTIVE ||
                    a.category in setOf(ContextCategory.INTENTION, ContextCategory.GOAL)
                val bIsProspective = b.confirmationStatus == ContextConfirmationStatus.PROSPECTIVE ||
                    b.category in setOf(ContextCategory.INTENTION, ContextCategory.GOAL)
                val differentOwners = !a.ownerName.isNullOrBlank() &&
                    !b.ownerName.isNullOrBlank() &&
                    !a.ownerName.equals(b.ownerName, ignoreCase = true)
                val differentSources = !a.source.equals(b.source, ignoreCase = true)

                // Rule 1 & 2: No polarity clash AND compatible statements -> INFORMATION_OVERLAP (even with different owners!)
                if (!polarityClash) {
                    if (highSim || (!aIsSubjective && !bIsSubjective && overlap.size >= 3)) {
                        overlapCount++
                        // Record overlap only if neither side is uncertain/prospective, without treating it as a contradiction
                        if (aIsConfirmed && bIsConfirmed && !conflictsById.containsKey(recId)) {
                            conflictsById[recId] = buildRecordWithHistory(
                                id = recId,
                                topic = topic,
                                markerAId = ordered[0].id,
                                markerBId = ordered[1].id,
                                summary = "Совпадающие сведения по теме «$topic» подтверждают друг друга.",
                                resolutionMode = "information_overlap",
                                conflictType = ContextConflictType.INFORMATION_OVERLAP,
                                status = ConflictStatus.CONFIRMED_OVERLAP,
                                sourceA = ordered[0].source,
                                sourceB = ordered[1].source,
                                ownerA = ordered[0].ownerName,
                                ownerB = ordered[1].ownerName,
                                tsA = ordered[0].timestampMs,
                                tsB = ordered[1].timestampMs,
                                previous = prev,
                                nowMs = nowMs
                            )
                        }
                    }
                    continue
                }

                // Polarity clash exists — classify precisely without inventing certainty or deleting history
                val classification = when {
                    aIsProspective || bIsProspective -> Triple(
                        ContextConflictType.UNVERIFIED_CLAIM,
                        ConflictStatus.UNCERTAIN,
                        "intention_vs_fact" to "Намерение/цель ещё не означает свершившийся факт по теме «$topic»."
                    )
                    aIsUncertain || bIsUncertain -> Triple(
                        ContextConflictType.UNCERTAIN_INFORMATION,
                        ConflictStatus.UNCERTAIN,
                        "uncertain_information" to "Недостаточно достоверные сведения/подозрения по теме «$topic»: не трактуй их как установленный факт."
                    )
                    (aIsUnverified && bIsConfirmed) || (bIsUnverified && aIsConfirmed) -> Triple(
                        ContextConflictType.UNVERIFIED_CLAIM,
                        ConflictStatus.UNCERTAIN,
                        "unverified_claim" to "Неподтверждённое утверждение расходится с подтверждёнными сведениями по теме «$topic»: сохраняй приоритет проверенного факта, не стирая утверждение."
                    )
                    aIsUnverified && bIsUnverified -> Triple(
                        ContextConflictType.UNCERTAIN_INFORMATION,
                        ConflictStatus.UNCERTAIN,
                        "insufficient_data" to "Оба сообщения по теме «$topic» не подтверждены: статус остаётся неопределённым."
                    )
                    aIsSubjective && bIsSubjective && differentOwners -> Triple(
                        ContextConflictType.PERSPECTIVE_DIFFERENCE,
                        ConflictStatus.PRESERVED_DIVERGENCE,
                        "perspective_difference" to "Разные субъективные точки зрения (${a.ownerName} vs ${b.ownerName}) по теме «$topic» — сохраняй обе позиции раздельно."
                    )
                    (aIsSubjective || bIsSubjective) && differentOwners -> Triple(
                        ContextConflictType.PERSPECTIVE_DIFFERENCE,
                        ConflictStatus.PRESERVED_DIVERGENCE,
                        "perspective_difference" to "Субъективная оценка (${a.ownerName} vs ${b.ownerName}) по теме «$topic» — учитывай источник мнения."
                    )
                    isTemporalTransition(a, b) -> {
                        val newer = if (a.timestampMs >= b.timestampMs) a else b
                        val older = if (newer.id == a.id) b else a
                        Triple(
                            ContextConflictType.TEMPORAL_CHANGE,
                            ConflictStatus.SUPERSEDED,
                            "temporal_change" to "Изменение состояния во времени по теме «$topic»: более новое подтверждённое состояние (${newer.source}) актуально, прошлое (${older.source}) сохранено в истории."
                        )
                    }
                    differentSources && aIsConfirmed && bIsConfirmed -> Triple(
                        ContextConflictType.SOURCE_CONFLICT,
                        ConflictStatus.OPEN,
                        "source_conflict" to "Конфликт источников (${a.source} vs ${b.source}) по теме «$topic»: оба подтверждённых источника расходятся."
                    )
                    else -> Triple(
                        ContextConflictType.FACT_CONTRADICTION,
                        ConflictStatus.OPEN,
                        "fact_contradiction" to "Фактическое противоречие по теме «$topic»: сохраняй обе записи и проверяй достоверность."
                    )
                }

                val (conflictType, status, modeAndSummary) = classification
                val (mode, summary) = modeAndSummary

                val rec = buildRecordWithHistory(
                    id = recId,
                    topic = topic,
                    markerAId = ordered[0].id,
                    markerBId = ordered[1].id,
                    summary = summary,
                    resolutionMode = mode,
                    conflictType = conflictType,
                    status = status,
                    sourceA = ordered[0].source,
                    sourceB = ordered[1].source,
                    ownerA = ordered[0].ownerName,
                    ownerB = ordered[1].ownerName,
                    tsA = ordered[0].timestampMs,
                    tsB = ordered[1].timestampMs,
                    previous = prev,
                    nowMs = nowMs
                )
                conflictsById[recId] = rec

                if (conflictType != ContextConflictType.INFORMATION_OVERLAP) {
                    conflictNotes += summary
                }

                // Annotate unconfirmed/disputed markers WITHOUT ever deleting historical memory
                if (conflictType in setOf(ContextConflictType.FACT_CONTRADICTION, ContextConflictType.SOURCE_CONFLICT)) {
                    markDisputedIfUnconfirmed(annotated, a.id)
                    markDisputedIfUnconfirmed(annotated, b.id)
                } else if (conflictType == ContextConflictType.UNVERIFIED_CLAIM) {
                    if (aIsUnverified) markDisputedIfUnconfirmed(annotated, a.id)
                    if (bIsUnverified) markDisputedIfUnconfirmed(annotated, b.id)
                }

                if (conflictsById.size >= 16) break
            }
            if (conflictsById.size >= 16) break
        }

        // Preserve prompt notes for real conflicts/uncertainties only (never clutter prompt with overlaps)
        return ResolutionOutput(
            markers = annotated,
            conflicts = conflictsById.values.toList(),
            conflictPromptLines = conflictNotes.toList().take(5),
            overlapCount = overlapCount
        )
    }

    private fun buildRecordWithHistory(
        id: String,
        topic: String,
        markerAId: String,
        markerBId: String,
        summary: String,
        resolutionMode: String,
        conflictType: ContextConflictType,
        status: ConflictStatus,
        sourceA: String,
        sourceB: String,
        ownerA: String?,
        ownerB: String?,
        tsA: Long,
        tsB: Long,
        previous: ContextConflictRecord?,
        nowMs: Long
    ): ContextConflictRecord {
        val history = if (previous == null) {
            listOf(
                ConflictHistoryEntry(
                    timestampMs = nowMs,
                    previousStatus = null,
                    newStatus = status,
                    note = "${conflictType.id}: $resolutionMode"
                )
            )
        } else if (previous.status != status || previous.conflictType != conflictType) {
            (previous.history + ConflictHistoryEntry(
                timestampMs = nowMs,
                previousStatus = previous.status,
                newStatus = status,
                note = "Обновление статуса ${previous.conflictType.id} -> ${conflictType.id}"
            )).takeLast(12)
        } else {
            previous.history
        }
        return ContextConflictRecord(
            id = id,
            topic = topic,
            markerAId = markerAId,
            markerBId = markerBId,
            summary = summary,
            resolutionMode = resolutionMode,
            conflictType = conflictType,
            status = status,
            sourceA = sourceA,
            sourceB = sourceB,
            ownerA = ownerA,
            ownerB = ownerB,
            timestampAMs = tsA,
            timestampBMs = tsB,
            history = history
        )
    }

    private fun markDisputedIfUnconfirmed(annotated: MutableList<ContextMarker>, id: String) {
        val idx = annotated.indexOfFirst { it.id == id }
        if (idx >= 0 && annotated[idx].confirmationStatus == ContextConfirmationStatus.UNCONFIRMED) {
            annotated[idx] = annotated[idx].copy(confirmationStatus = ContextConfirmationStatus.DISPUTED)
        }
    }

    private fun isUncertainOrHearsay(m: ContextMarker): Boolean =
        m.epistemicSource in setOf(
            ContextEpistemicSource.SUSPICION,
            ContextEpistemicSource.ASSUMPTION,
            ContextEpistemicSource.HEARSAY
        ) || m.reliability == MemoryReliability.UNCERTAIN || m.category == ContextCategory.ASSUMPTION

    private fun isUnverifiedClaim(m: ContextMarker): Boolean =
        m.confirmationStatus == ContextConfirmationStatus.UNCONFIRMED ||
            m.epistemicSource == ContextEpistemicSource.USER_STATEMENT

    private fun isSubjectivePerspective(m: ContextMarker): Boolean =
        m.category in setOf(ContextCategory.BELIEF, ContextCategory.EMOTION, ContextCategory.RELATIONSHIP) ||
            m.epistemicSource == ContextEpistemicSource.CHARACTER_OPINION

    private fun isConfirmedEvidence(m: ContextMarker): Boolean =
        m.confirmationStatus == ContextConfirmationStatus.CONFIRMED &&
            m.epistemicSource in setOf(
                ContextEpistemicSource.SYSTEM_CORE,
                ContextEpistemicSource.CONFIRMED_EVENT,
                ContextEpistemicSource.OBSERVATION
            )

    private fun isTemporalTransition(a: ContextMarker, b: ContextMarker): Boolean {
        if (a.category == ContextCategory.SCENE || b.category == ContextCategory.SCENE) return true
        if (a.timestampMs <= 0L || b.timestampMs <= 0L) return false
        if (abs(a.timestampMs - b.timestampMs) < TEMPORAL_SUPERSEDE_GAP_MS) return false
        // Only treat as temporal change when same source or compatible confirmed state update
        val bothConfirmed = isConfirmedEvidence(a) && isConfirmedEvidence(b)
        val sameOwner = a.ownerCharacterId == b.ownerCharacterId &&
            (a.ownerName.isNullOrBlank() || b.ownerName.isNullOrBlank() || a.ownerName.equals(b.ownerName, ignoreCase = true))
        val sameSource = a.source.equals(b.source, ignoreCase = true)
        return bothConfirmed && (sameSource || sameOwner)
    }

    private fun detectsPolarityClash(a: String, b: String): Boolean {
        val lowA = a.lowercase()
        val lowB = b.lowercase()
        val hasNegA = hasNegationCue(lowA)
        val hasNegB = hasNegationCue(lowB)
        if (hasNegA != hasNegB) {
            return true
        }
        return antonymPairs.any { (left, right) ->
            (left.any { containsWordStem(lowA, it) } && right.any { containsWordStem(lowB, it) }) ||
                (right.any { containsWordStem(lowA, it) } && left.any { containsWordStem(lowB, it) })
        }
    }

    private fun hasNegationCue(lowerText: String): Boolean =
        Regex("(?:^|[\\s,.;:!?(\\[«])(?:не|нет|ни|нельзя|отрицает)(?:$|[\\s,.;:!?\\])»])").containsMatchIn(lowerText)

    private fun containsWordStem(lowerText: String, stem: String): Boolean {
        if (stem.contains(" ")) return lowerText.contains(stem)
        return Regex("(?:^|[^\\p{L}])${Regex.escape(stem)}").containsMatchIn(lowerText)
    }

    private fun normalizeForCompare(text: String): String =
        text.lowercase()
            .replace(Regex("[^\\p{L}\\p{Nd}\\s]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun sharedMeaningfulTokens(a: String, b: String): List<String> {
        val ta = tokensOf(a)
        val tb = tokensOf(b)
        return ta.filter { it in tb }
    }

    private fun tokensOf(text: String): Set<String> =
        text.lowercase()
            .split(Regex("[^\\p{L}\\p{Nd}]+"))
            .filter { it.length >= 4 && it !in stopWords }
            .toSet()

    private fun extractTopicLabel(content: String): String =
        tokensOf(content).take(3).joinToString(", ").ifBlank { "контекст" }
}

/**
 * 10-factor relevance & priority scorer. Never sorts purely by recency!
 */
object ContextRanker {

    private val relationshipTopicCue = Regex("(?:люб|друж|ненавид|доверя|обид|прости|отношени|предал|верн)", RegexOption.IGNORE_CASE)
    private val goalTopicCue = Regex("(?:цель|план|хоч|собира|нужно|задач|сдела|добить|найти)", RegexOption.IGNORE_CASE)
    private val loreTopicCue = Regex("(?:мир|закон|маги|город|орден|легенд|истори|лор|кто так)", RegexOption.IGNORE_CASE)

    fun rank(markers: List<ContextMarker>, request: ContextBuildRequest): List<ContextMarker> {
        val query = request.currentUserMessage.trim()
        val isRelTopic = relationshipTopicCue.containsMatchIn(query)
        val isGoalTopic = goalTopicCue.containsMatchIn(query)
        val isLoreTopic = loreTopicCue.containsMatchIn(query)
        val activeSceneId = request.sceneState?.currentScene?.sceneId ?: request.sceneId
        val activeGoalText = request.goalPromptContext.ifBlank {
            request.goalEntities.joinToString(" ") { it.title }
        }

        return markers.map { m ->
            val queryRel = if (query.isBlank()) {
                0.45f
            } else {
                val sim = TextSimilarity.similarity(query, m.content)
                val tok = tokenOverlap(query, m.content)
                (sim * 0.65f + tok * 0.35f).coerceIn(0f, 1f)
            }

            val imp = m.importance.coerceIn(0f, 1f)

            val ageHours = if (m.timestampMs > 0L && request.nowMs >= m.timestampMs) {
                ((request.nowMs - m.timestampMs) / 3_600_000.0).toFloat()
            } else {
                0f
            }
            val rawDecay = exp(-ageHours / 96.0).toFloat().coerceIn(0.15f, 1.0f)
            val timeRel = when {
                m.category == ContextCategory.PROMISE || m.category == ContextCategory.UNRESOLVED -> maxOf(rawDecay, 0.85f)
                m.isPermanent || m.category == ContextCategory.SECRET -> maxOf(rawDecay, 0.72f)
                else -> rawDecay
            }

            val relWeight = when {
                m.confirmationStatus == ContextConfirmationStatus.CONFIRMED -> m.epistemicSource.reliabilityWeight
                m.confirmationStatus == ContextConfirmationStatus.DISPUTED -> 0.55f
                m.confirmationStatus == ContextConfirmationStatus.PROSPECTIVE -> 0.72f
                else -> (m.epistemicSource.reliabilityWeight * 0.75f).coerceAtMost(0.55f)
            }

            val sceneLink = when {
                m.category == ContextCategory.SCENE -> 1.0f
                !activeSceneId.isNullOrBlank() && m.sceneId == activeSceneId -> 0.80f
                else -> 0.30f
            }

            val charLink = when {
                m.ownerCharacterId == request.speaker.id -> 0.95f
                m.participantNames.any { it.equals(request.speaker.name, ignoreCase = true) } -> 0.85f
                else -> 0.45f
            }

            val goalLink = when {
                m.category in setOf(ContextCategory.GOAL, ContextCategory.INTENTION) -> if (isGoalTopic) 1.0f else 0.82f
                activeGoalText.isNotBlank() && tokenOverlap(activeGoalText, m.content) >= 0.2f -> 0.85f
                else -> 0.25f
            }

            val emoWeight = when (m.category) {
                ContextCategory.EMOTION -> 0.92f
                else -> if (m.tags.isNotEmpty()) 0.70f else 0.35f
            }

            val relImpact = when (m.category) {
                ContextCategory.RELATIONSHIP -> if (isRelTopic) 1.0f else 0.84f
                ContextCategory.PROMISE -> 0.90f
                else -> 0.35f
            }

            val unresolvedBoost = when (m.category) {
                ContextCategory.UNRESOLVED, ContextCategory.PROMISE -> 1.0f
                ContextCategory.SCENE -> 0.85f
                ContextCategory.KNOWLEDGE, ContextCategory.WORLD_STATE -> if (isLoreTopic) 0.78f else 0.42f
                else -> 0.25f
            }

            val total = (
                queryRel * 0.22f +
                    imp * 0.14f +
                    timeRel * 0.08f +
                    relWeight * 0.10f +
                    sceneLink * 0.09f +
                    charLink * 0.09f +
                    goalLink * 0.08f +
                    emoWeight * 0.05f +
                    relImpact * 0.07f +
                    unresolvedBoost * 0.08f
                ).coerceIn(0f, 1.0f)

            val level = when {
                m.category in setOf(ContextCategory.SCENE, ContextCategory.PROMISE, ContextCategory.UNRESOLVED) && total >= 0.62f ->
                    ContextPriorityLevel.CRITICAL
                total >= 0.72f -> ContextPriorityLevel.CRITICAL
                total >= 0.56f -> ContextPriorityLevel.HIGH
                total >= 0.40f -> ContextPriorityLevel.NORMAL
                total >= 0.25f -> ContextPriorityLevel.LOW
                else -> ContextPriorityLevel.OPTIONAL
            }

            m.copy(
                relevanceScore = total,
                priorityLevel = level,
                scoreBreakdown = ContextScoreBreakdown(
                    queryRelevance = queryRel,
                    importance = imp,
                    timeRelevance = timeRel,
                    reliability = relWeight,
                    sceneLink = sceneLink,
                    characterLink = charLink,
                    goalLink = goalLink,
                    emotionalWeight = emoWeight,
                    relationshipImpact = relImpact,
                    unresolvedObligation = unresolvedBoost,
                    totalScore = total
                )
            )
        }.sortedWith(
            compareByDescending<ContextMarker> { it.priorityLevel.weight }
                .thenByDescending { it.relevanceScore }
                .thenByDescending { it.timestampMs }
        )
    }

    private fun tokenOverlap(a: String, b: String): Float {
        val ta = a.lowercase().split(Regex("[^\\p{L}\\p{Nd}]+")).filter { it.length >= 3 }.toSet()
        if (ta.isEmpty()) return 0f
        val tb = b.lowercase().split(Regex("[^\\p{L}\\p{Nd}]+")).filter { it.length >= 3 }.toSet()
        if (tb.isEmpty()) return 0f
        return ta.count { it in tb }.toFloat() / ta.size.toFloat()
    }
}

/**
 * Deduplicates markers, compresses/selects context within dynamic model token budgets,
 * and builds an optimal sliding dialogue sequence that never drops critical instructions.
 */
object ContextBudgetManager {

    data class BudgetSelection(
        val selected: List<ContextMarker>,
        val excluded: List<ContextExclusionRecord>,
        val selectedChatHistory: List<ChatHistoryEntity>,
        val selectedRoomMessages: List<RoomChatMessageEntity>,
        val historyAnchorNotes: List<String>,
        val breakdown: ContextBudgetBreakdown,
        val tokenizerWarning: String? = null
    )

    fun allocate(
        rankedMarkers: List<ContextMarker>,
        request: ContextBuildRequest,
        coreAndSafetyTokens: Int,
        visibleRoomMessages: List<RoomChatMessageEntity>
    ): BudgetSelection {
        val profile = request.budgetProfile
        val estProfile = ContextTokenEstimator.profileFor(profile)
        val selected = mutableListOf<ContextMarker>()
        val excluded = mutableListOf<ContextExclusionRecord>()
        var tokWarning: String? = null

        fun est(text: String): Int {
            val r = ContextTokenEstimator.estimateDetailed(text, profile, request.tokenizer)
            if (r.warning != null && tokWarning == null) tokWarning = r.warning
            return r.tokens
        }

        // 1. Semantic deduplication across all ranked markers (preserving highest-priority / highest-reliability)
        val deduplicated = mutableListOf<ContextMarker>()
        for (m in rankedMarkers) {
            val dupOf = deduplicated.firstOrNull { existing ->
                existing.content.equals(m.content, ignoreCase = true) ||
                    (existing.category == m.category && TextSimilarity.similarity(existing.content, m.content) >= 0.80f) ||
                    (TextSimilarity.similarity(existing.content, m.content) >= 0.88f)
            }
            if (dupOf != null) {
                excluded += ContextExclusionRecord(
                    markerId = m.id,
                    category = m.category,
                    preview = if (m.isSecret) "[REDACTED_SECRET]" else m.content.take(90),
                    reason = "duplicate_merged_with_${dupOf.id}",
                    score = m.relevanceScore,
                    visibility = m.visibility,
                    timestampMs = m.timestampMs
                )
            } else {
                deduplicated += m
            }
        }

        // 2. Reserve budget buckets strictly from working input limit
        val fixedPromptFloor = coreAndSafetyTokens
        val currentTurnTokens = est(request.currentUserMessage) + estProfile.messageWrapperTokens + 2
        val remainingBudget = (profile.maxInputTokens - fixedPromptFloor - currentTurnTokens).coerceAtLeast(0)

        // Allocate ~45% of remaining budget to sliding recent dialogue, ~55% to structured context sections
        val dialogueBudget = (remainingBudget * 0.45f).toInt()
        val structuredBudget = (remainingBudget - dialogueBudget).coerceAtLeast(0)

        // 3. Fill structured markers in strict priority/category caps strictly within structuredBudget
        var usedStructured = 0
        var sceneTok = 0
        var memTok = 0
        var relTok = 0
        var goalTok = 0
        var loreTok = 0

        var memCount = 0
        var loreCount = 0
        var relCount = 0
        var goalCount = 0

        for (m in deduplicated) {
            if (m.id == "current_user_turn" && m.category == ContextCategory.BELIEF) {
                excluded += ContextExclusionRecord(m.id, m.category, m.content.take(80), "already_in_current_turn", m.relevanceScore, visibility = m.visibility, timestampMs = m.timestampMs)
                continue
            }
            if (m.priorityLevel == ContextPriorityLevel.OPTIONAL && m.relevanceScore < 0.28f && !m.isPermanent) {
                excluded += ContextExclusionRecord(m.id, m.category, if (m.isSecret) "[REDACTED_SECRET]" else m.content.take(80), "low_relevance_pruned", m.relevanceScore, visibility = m.visibility, timestampMs = m.timestampMs)
                continue
            }

            val hitCap = when (m.category) {
                ContextCategory.MEMORY, ContextCategory.PROMISE, ContextCategory.EVENT, ContextCategory.UNRESOLVED ->
                    memCount >= profile.maxMemoryItems && m.category != ContextCategory.PROMISE && m.category != ContextCategory.UNRESOLVED
                ContextCategory.KNOWLEDGE, ContextCategory.WORLD_STATE ->
                    loreCount >= profile.maxLoreItems && m.category != ContextCategory.WORLD_STATE
                ContextCategory.RELATIONSHIP -> relCount >= profile.maxRelationshipLines
                ContextCategory.GOAL, ContextCategory.INTENTION -> goalCount >= profile.maxGoalLines
                else -> false
            }
            if (hitCap) {
                excluded += ContextExclusionRecord(m.id, m.category, if (m.isSecret) "[REDACTED_SECRET]" else m.content.take(80), "category_cap_reached", m.relevanceScore, visibility = m.visibility, timestampMs = m.timestampMs)
                continue
            }

            val tok = est(m.content) + 4
            if (usedStructured + tok > structuredBudget) {
                // Allow a very small cushion ONLY for PROMISE/SCENE when remainingBudget is healthy
                val isVitalAnchor = m.category in setOf(ContextCategory.SCENE, ContextCategory.PROMISE)
                if (!isVitalAnchor || usedStructured + tok > remainingBudget) {
                    excluded += ContextExclusionRecord(m.id, m.category, if (m.isSecret) "[REDACTED_SECRET]" else m.content.take(80), "token_budget_exceeded", m.relevanceScore, visibility = m.visibility, timestampMs = m.timestampMs)
                    continue
                }
            }

            selected += m
            usedStructured += tok
            when (m.category) {
                ContextCategory.SCENE -> sceneTok += tok
                ContextCategory.MEMORY, ContextCategory.PROMISE, ContextCategory.EVENT, ContextCategory.UNRESOLVED, ContextCategory.ASSUMPTION, ContextCategory.BELIEF, ContextCategory.FACT -> {
                    memTok += tok
                    memCount++
                }
                ContextCategory.RELATIONSHIP -> {
                    relTok += tok
                    relCount++
                }
                ContextCategory.GOAL, ContextCategory.INTENTION -> {
                    goalTok += tok
                    goalCount++
                }
                ContextCategory.EMOTION, ContextCategory.SECRET -> goalTok += tok
                ContextCategory.KNOWLEDGE, ContextCategory.WORLD_STATE -> {
                    loreTok += tok
                    loreCount++
                }
            }
        }

        // 4. Trim chatHistory or roomMessages strictly within actual remaining dialogue budget
        val actualDialogueBudget = (remainingBudget - usedStructured).coerceAtLeast(0).coerceAtMost(maxOf(dialogueBudget, remainingBudget - usedStructured))
        val fittedChat = fitChatHistory(request.chatHistory, profile.maxHistoryTurns, actualDialogueBudget, profile, request.tokenizer)
        val fittedRoom = fitRoomMessages(visibleRoomMessages, profile.maxHistoryTurns, actualDialogueBudget, profile, request.tokenizer)

        val anchorNotes = selected.filter {
            it.source in setOf("ChatArchive", "RoomArchive") &&
                it.category in setOf(ContextCategory.PROMISE, ContextCategory.UNRESOLVED, ContextCategory.EVENT, ContextCategory.SCENE)
        }.map { formatMarkerForPrompt(it) }.distinct().take(6)

        val actualDialogueTokens = if (request.roomId != null) {
            fittedRoom.sumOf { est("${it.senderName}: ${it.content}") + estProfile.messageWrapperTokens } + currentTurnTokens
        } else {
            fittedChat.sumOf {
                est(it.userMessage) + est(it.botResponse) + estProfile.messageWrapperTokens * 2
            } + currentTurnTokens
        }

        val breakdown = ContextBudgetBreakdown(
            totalModelContextTokens = profile.contextWindowTokens,
            generationReserveTokens = profile.generationReserveTokens,
            maxInputTokens = profile.maxInputTokens,
            estimatedInputTokens = fixedPromptFloor + usedStructured + actualDialogueTokens,
            safetyAndCoreTokens = fixedPromptFloor,
            sceneTokens = sceneTok,
            dialogueHistoryTokens = actualDialogueTokens,
            memoryAndPromiseTokens = memTok,
            relationshipTokens = relTok,
            goalTokens = goalTok,
            worldAndLoreTokens = loreTok,
            providerOrModelLabel = "${profile.providerName} / ${profile.modelName}",
            isLocalModel = profile.isLocal,
            providerProfile = estProfile.id,
            tokenizerMode = when {
                request.tokenizer != null && tokWarning == null -> "custom_tokenizer"
                request.tokenizer != null && tokWarning != null -> "${estProfile.id}_fallback"
                else -> estProfile.id
            }
        )

        return BudgetSelection(
            selected = selected,
            excluded = excluded,
            selectedChatHistory = fittedChat,
            selectedRoomMessages = fittedRoom,
            historyAnchorNotes = anchorNotes,
            breakdown = breakdown,
            tokenizerWarning = tokWarning
        )
    }

    internal fun fitChatHistory(
        history: List<ChatHistoryEntity>,
        maxTurns: Int,
        dialogueBudgetTokens: Int,
        profile: ModelBudgetProfile? = null,
        tokenizer: ((String) -> Int)? = null
    ): List<ChatHistoryEntity> {
        if (history.isEmpty() || dialogueBudgetTokens <= 0 || maxTurns <= 0) return emptyList()
        val wrap = ContextTokenEstimator.profileFor(profile).messageWrapperTokens * 2
        val window = history.takeLast(maxTurns)
        val kept = mutableListOf<ChatHistoryEntity>()
        var used = 0
        for (turn in window.asReversed()) {
            val tok = ContextTokenEstimator.estimate(turn.userMessage, profile, tokenizer) +
                ContextTokenEstimator.estimate(turn.botResponse, profile, tokenizer) + wrap
            if (used + tok > dialogueBudgetTokens) break
            kept.add(0, turn)
            used += tok
        }
        return kept
    }

    internal fun fitRoomMessages(
        messages: List<RoomChatMessageEntity>,
        maxTurns: Int,
        dialogueBudgetTokens: Int,
        profile: ModelBudgetProfile? = null,
        tokenizer: ((String) -> Int)? = null
    ): List<RoomChatMessageEntity> {
        if (messages.isEmpty() || dialogueBudgetTokens <= 0 || maxTurns <= 0) return emptyList()
        val wrap = ContextTokenEstimator.profileFor(profile).messageWrapperTokens
        val window = messages.takeLast(maxTurns)
        val kept = mutableListOf<RoomChatMessageEntity>()
        var used = 0
        for (msg in window.asReversed()) {
            val tok = ContextTokenEstimator.estimate("${msg.senderName}: ${msg.content}", profile, tokenizer) + wrap
            if (used + tok > dialogueBudgetTokens) break
            kept.add(0, msg)
            used += tok
        }
        return kept
    }

    fun formatMarkerForPrompt(m: ContextMarker): String {
        val epistemicPrefix = when (m.epistemicSource) {
            ContextEpistemicSource.USER_STATEMENT -> "[Заявление игрока] "
            ContextEpistemicSource.ASSUMPTION -> "[Предположение — не факт] "
            ContextEpistemicSource.SUSPICION -> "[Подозрение — не факт] "
            ContextEpistemicSource.HEARSAY -> "[Со слов других — не наблюдалось лично] "
            else -> ""
        }
        return if (m.content.startsWith("[") || epistemicPrefix.isEmpty()) {
            m.content
        } else {
            "$epistemicPrefix${m.content}"
        }
    }
}

/**
 * Validates final assembled prompt and message sequence against safety, epistemic, and STRICT budget invariants.
 */
object ContextValidator {

    data class ValidationResult(
        val warnings: List<String>,
        val actualTokens: Int,
        val passed: Boolean,
        val budgetExceeded: Boolean,
        val tokenizerWarning: String? = null
    )

    fun validate(
        systemPrompt: String,
        messages: List<UnifiedMessage>,
        request: ContextBuildRequest
    ): ValidationResult {
        val warnings = mutableListOf<String>()
        val est = ContextTokenEstimator.estimateMessagesDetailed(messages, request.budgetProfile, request.tokenizer)
        val totalTokens = est.tokens
        var budgetExceeded = false
        if (est.warning != null) {
            warnings += est.warning
        }
        if (totalTokens > request.budgetProfile.maxInputTokens) {
            budgetExceeded = true
            warnings += "Фактическая оценка итогового запроса ($totalTokens ток.) превышает рабочий лимит (${request.budgetProfile.maxInputTokens} ток.)"
        }
        if (!systemPrompt.contains(request.speaker.name)) {
            warnings += "В systemPrompt отсутствует имя активного персонажа (${request.speaker.name})"
        }
        if (request.forbiddenPrivateFacts.isNotEmpty()) {
            val lowerSys = systemPrompt.lowercase()
            val leaked = request.forbiddenPrivateFacts.any { f ->
                f.length >= 12 && lowerSys.contains(f.lowercase())
            }
            if (leaked) {
                warnings += "Обнаружено совпадение с запрещённым приватным фактом в systemPrompt"
            }
        }
        val lines = systemPrompt.lines().map { it.trim() }.filter { it.startsWith("- ") && it.length > 20 }
        if (lines.size != lines.distinct().size) {
            warnings += "В итоговом systemPrompt остались повторяющиеся пункты"
        }
        val criticalMissing = !systemPrompt.contains(request.speaker.name)
        val leakFound = warnings.any { it.contains("запрещённым приватным") }
        return ValidationResult(
            warnings = warnings,
            actualTokens = totalTokens,
            passed = !budgetExceeded && !criticalMissing && !leakFound,
            budgetExceeded = budgetExceeded,
            tokenizerWarning = est.warning
        )
    }
}

/**
 * Assembles the final prompt & unified message list strictly from budgeted, validated slices.
 * PromptBuilder NEVER bypasses ContextBudgetManager (emotion, relations, goals, world, lore, persona details,
 * and repetition rules are strictly controlled by assembly flags).
 */
object ContextAssembler {

    data class AssemblyConfig(
        val compactWorld: Boolean = false,
        val dropWorldAndLore: Boolean = false,
        val includePersonaDetails: Boolean = true,
        val compactRulesOverride: Boolean? = null,
        val includeGreeting: Boolean = true,
        val compressedHistoryNote: String? = null
    )

    fun assemble(
        request: ContextBuildRequest,
        coreBlock: String,
        cacheHit: Boolean,
        cacheVersionTag: String,
        cacheBypassReason: String?,
        filtered: ContextFilter.FilterOutput,
        conflictOut: ContextConflictResolver.ResolutionOutput,
        budgetOut: ContextBudgetManager.BudgetSelection,
        selectedMarkersOverride: List<ContextMarker> = budgetOut.selected,
        chatHistoryOverride: List<ChatHistoryEntity> = budgetOut.selectedChatHistory,
        roomMessagesOverride: List<RoomChatMessageEntity> = budgetOut.selectedRoomMessages,
        conflictLinesOverride: List<String> = conflictOut.conflictPromptLines,
        extraExcluded: List<ContextExclusionRecord> = emptyList(),
        optimizationSteps: List<String> = emptyList(),
        config: AssemblyConfig = AssemblyConfig(),
        collectionWarnings: List<String> = emptyList()
    ): AssembledContextResult {
        val isRoom = request.roomId != null
        val selected = selectedMarkersOverride

        // Separate categories cleanly so PROMISE/UNRESOLVED are NEVER duplicated across two sections
        val unresolvedAndPromiseLines = selected.filter {
            it.category in setOf(ContextCategory.PROMISE, ContextCategory.UNRESOLVED) ||
                it.source in setOf("ChatArchive", "RoomArchive")
        }.map { ContextBudgetManager.formatMarkerForPrompt(it) }.distinct()

        val selectedMemories = selected.filter {
            it.category in setOf(ContextCategory.MEMORY, ContextCategory.EVENT, ContextCategory.ASSUMPTION) &&
                it.source != "RoomMemory" && it.source != "RoomMemoryHint" &&
                it.source !in setOf("ChatArchive", "RoomArchive") &&
                it.id != "current_user_turn"
        }.map { ContextBudgetManager.formatMarkerForPrompt(it) }.distinct()

        val selectedRoomShared = selected.filter {
            it.source in setOf("RoomMemory", "RoomMemoryHint") &&
                it.category !in setOf(ContextCategory.PROMISE, ContextCategory.UNRESOLVED)
        }.map { ContextBudgetManager.formatMarkerForPrompt(it) }.distinct()

        val selectedLore = if (config.dropWorldAndLore) emptyList() else selected.filter {
            it.category == ContextCategory.KNOWLEDGE
        }.map { it.content }.distinct()

        // STRICT: NEVER fall back to raw request.characterRelationsSummary when BudgetManager excluded them!
        val selectedRoomRels = selected.filter {
            it.category == ContextCategory.RELATIONSHIP && it.id.startsWith("room_rel_")
        }.map { it.content }.distinct()

        val selectedChatRelBlock = selected.firstOrNull {
            it.category == ContextCategory.RELATIONSHIP && it.id.startsWith("rel_${request.speaker.id}_")
        }?.content

        // STRICT: emotion block ONLY when EMOTION marker was actually selected
        val selectedEmotionBlock = selected.firstOrNull {
            it.category == ContextCategory.EMOTION && it.ownerCharacterId == request.speaker.id
        }?.content

        // STRICT: goal block ONLY from actually selected own GOAL / INTENTION markers (never raw dump when dropped!)
        val selectedOwnGoalMarkers = selected.filter {
            it.category in setOf(ContextCategory.GOAL, ContextCategory.INTENTION) &&
                it.ownerCharacterId == request.speaker.id
        }
        val effectiveGoalPrompt = selectedOwnGoalMarkers.joinToString("\n") { it.content }.trim()

        // STRICT: worldContext ONLY when WORLD_STATE marker was actually selected (never bypass on window size!)
        val effectiveWorld = if (!config.dropWorldAndLore && selected.any { it.category == ContextCategory.WORLD_STATE }) {
            request.worldContext
        } else {
            null
        }

        val assumptionLines = selected.filter {
            it.category == ContextCategory.ASSUMPTION && it.id == "current_user_turn"
        }.map { ContextBudgetManager.formatMarkerForPrompt(it) }.distinct()

        val devPromptBlock = CharacterDevelopmentPrompt.buildPromptBlock(
            state = request.developmentState,
            compactForLocal = request.budgetProfile.isLocal || request.compactNarrativeForLocal
        )
        val devNarrativeNote = CharacterDevelopmentPrompt.buildNarrativeTraitNote(request.developmentState)

        val extraContextBlock = buildString {
            if (devPromptBlock.isNotBlank()) {
                append(devPromptBlock).append("\n")
            }
            if (devNarrativeNote.isNotBlank() && !request.budgetProfile.isLocal) {
                if (isNotEmpty()) append("\n")
                append(devNarrativeNote).append("\n")
            }
            if (!config.compressedHistoryNote.isNullOrBlank()) {
                if (isNotEmpty()) append("\n")
                append("СЖАТАЯ СВОДКА РАННЕЙ ИСТОРИИ:\n- ${config.compressedHistoryNote}\n")
            }
            if (unresolvedAndPromiseLines.isNotEmpty()) {
                if (isNotEmpty()) append("\n")
                append("АКТУАЛЬНЫЕ ОБЕЩАНИЯ, НЕЗАКРЫТЫЕ ВОПРОСЫ И ЯКОРЯ ИЗ ИСТОРИИ:\n")
                unresolvedAndPromiseLines.forEach { append("- $it\n") }
            }
            if (conflictLinesOverride.isNotEmpty()) {
                if (isNotEmpty()) append("\n")
                append("ПРОТИВОРЕЧИЯ И РАЗНЫЕ ТОЧКИ ЗРЕНИЯ (сохраняй точность и не сглаживай искусственно):\n")
                conflictLinesOverride.forEach { append("- $it\n") }
            }
            if (assumptionLines.isNotEmpty()) {
                if (isNotEmpty()) append("\n")
                append("ЭПИСТЕМИЧЕСКАЯ ПОМЕТКА К ТЕКУЩЕЙ РЕПЛИКЕ:\n")
                assumptionLines.forEach { append("- $it\n") }
            }
            if (!request.additionalInstructions.isNullOrBlank()) {
                if (isNotEmpty()) append("\n")
                append(request.additionalInstructions.trim())
            }
        }.trim().ifBlank { null }

        val systemPrompt = if (isRoom) {
            PromptBuilder.buildRoomSystemPromptCore(
                corePersonalityBlock = coreBlock,
                character = request.speaker,
                persona = request.persona,
                roomName = request.roomName.orEmpty(),
                roomDescription = request.roomDescription,
                otherCharacters = request.otherCharacters,
                characterRelationsSummary = selectedRoomRels,
                memories = selectedMemories,
                roomSharedMemories = selectedRoomShared,
                loreHints = selectedLore,
                allowNsfw = request.allowNsfw,
                worldContext = effectiveWorld,
                emotionState = null,
                narrativeSettings = request.narrativeSettings,
                compactNarrativeForLocal = request.compactNarrativeForLocal,
                goalPromptContext = effectiveGoalPrompt,
                additionalInstructions = extraContextBlock,
                emotionBlockOverride = selectedEmotionBlock,
                skipDirectEmotionAndRelation = true,
                compactWorld = config.compactWorld,
                includePersonaDetails = config.includePersonaDetails,
                compactRulesOverride = config.compactRulesOverride
            )
        } else {
            PromptBuilder.buildSystemPromptCore(
                corePersonalityBlock = coreBlock,
                character = request.speaker,
                persona = request.persona,
                memories = selectedMemories,
                loreHints = selectedLore,
                mode = request.mode,
                allowNsfw = request.allowNsfw,
                worldContext = effectiveWorld,
                emotionState = null,
                additionalInstructions = extraContextBlock,
                narrativeSettings = request.narrativeSettings,
                compactNarrativeForLocal = request.compactNarrativeForLocal,
                relationshipState = null,
                goalPromptContext = effectiveGoalPrompt,
                emotionBlockOverride = selectedEmotionBlock,
                relationBlockOverride = selectedChatRelBlock,
                skipDirectEmotionAndRelation = true,
                compactWorld = config.compactWorld,
                includePersonaDetails = config.includePersonaDetails,
                compactRulesOverride = config.compactRulesOverride
            )
        }

        val messages = if (isRoom) {
            ContextManager.prepareRoomTurnSequence(
                systemPrompt = systemPrompt,
                recentMessages = roomMessagesOverride,
                userMessage = request.currentUserMessage,
                personaName = request.persona?.name,
                historyLimit = request.budgetProfile.maxHistoryTurns
            )
        } else {
            ContextManager.prepareChatTurnSequence(
                systemPrompt = systemPrompt,
                history = chatHistoryOverride,
                userMessage = request.currentUserMessage,
                characterGreeting = if (request.isAutonomousTurn || !config.includeGreeting) null else request.speaker.greeting,
                historyLimit = request.budgetProfile.maxHistoryTurns
            )
        }

        val validation = ContextValidator.validate(systemPrompt, messages, request)
        val allWarnings = (collectionWarnings + validation.warnings).distinct()
        val tokenizerWarn = budgetOut.tokenizerWarning ?: validation.tokenizerWarning

        val selectedRecords = selected.map { m ->
            ContextSelectedRecord(
                markerId = m.id,
                category = m.category,
                source = m.source,
                preview = if (m.isSecret) "[Секрет персонажа — защищено]" else m.content.take(120),
                epistemicLabel = m.epistemicSource.labelRu,
                priorityLevel = m.priorityLevel,
                score = m.relevanceScore,
                estimatedTokens = ContextTokenEstimator.estimate(m.content, request.budgetProfile, request.tokenizer),
                ownerName = m.ownerName,
                visibility = m.visibility,
                timestampMs = m.timestampMs,
                inclusionReason = when {
                    m.category == ContextCategory.PROMISE -> "promise_preserved"
                    m.category == ContextCategory.UNRESOLVED -> "unresolved_preserved"
                    m.category == ContextCategory.SCENE -> "active_scene"
                    m.priorityLevel == ContextPriorityLevel.CRITICAL -> "critical_priority"
                    else -> "ranked_within_budget"
                }
            )
        }
        val allExcluded = filtered.excluded + budgetOut.excluded + extraExcluded
        val securityExcludedCount = allExcluded.count { it.isSecurityRestriction }
        val sourcesUsed = (listOf("CharacterCore") + selected.map { it.source }).distinct()
        val actualInputTokens = validation.actualTokens
        val actualMsgSummary = messages.mapIndexed { idx, msg ->
            val t = ContextTokenEstimator.estimate(msg.content, request.budgetProfile, request.tokenizer)
            val author = msg.authorName?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
            val preview = if (msg.role == "system") "[system prompt: ~${t}t]" else msg.content.replace("\n", " ").take(72)
            "#${idx + 1} ${msg.role}$author (~${t}t): $preview"
        }

        val report = ContextInspectionReport(
            generatedAtMs = request.nowMs,
            scopeLabel = if (isRoom) "Комната: ${request.roomName ?: request.roomId}" else "Чат 1:1 (${request.speaker.name})",
            speakerName = request.speaker.name,
            isGroupRoom = isRoom,
            cacheHit = cacheHit,
            cacheInvalidationsSeen = ContextCache.invalidationCount(),
            sourcesUsed = sourcesUsed,
            selectedItems = selectedRecords,
            excludedItems = allExcluded,
            detectedConflicts = conflictOut.conflicts,
            isolationRestrictionsApplied = filtered.restrictionsApplied,
            validationWarnings = allWarnings,
            budget = budgetOut.breakdown.copy(
                estimatedInputTokens = actualInputTokens,
                tokenizerMode = if (request.tokenizer != null && tokenizerWarn != null && !budgetOut.breakdown.tokenizerMode.endsWith("_fallback")) {
                    "${budgetOut.breakdown.providerProfile}_fallback"
                } else {
                    budgetOut.breakdown.tokenizerMode
                }
            ),
            optimizationStepsApplied = optimizationSteps,
            finalValidationPassed = validation.passed,
            actualMessagesSummary = actualMsgSummary,
            securityExcludedCount = securityExcludedCount,
            cacheVersionTag = cacheVersionTag,
            cacheBypassReason = cacheBypassReason,
            tokenizerWarning = tokenizerWarn
        )

        return AssembledContextResult(
            systemPrompt = systemPrompt,
            messages = messages,
            selectedMarkers = selected,
            conflicts = conflictOut.conflicts,
            inspectionReport = report,
            optimizationSteps = optimizationSteps,
            finalValidationPassed = validation.passed
        )
    }
}

/**
 * Context Manager 2.0 — single centralized coordinator for collecting, filtering,
 * resolving conflicts, ranking, budgeting (with 7-step guaranteed re-optimization loop),
 * assembling, and validating LLM context identically across Cloud APIs and Local llama.cpp models.
 */
object ContextManager2 {

    fun buildContext(request: ContextBuildRequest): AssembledContextResult {
        // 1. Cached Character Core with strict domain-version verification
        val cacheRes = ContextCache.getOrBuildCoreBlockDetailed(request)
        val coreBlock = cacheRes.coreBlock
        val coreTokens = ContextTokenEstimator.estimate(coreBlock, request.budgetProfile, request.tokenizer)
        val overheadReserve = coreTokens + request.budgetProfile.safetyFloorTokens

        // 2. Collect typed ContextMarkers across all engines + full dialogue archive (fault-isolated)
        val collection = ContextCollector.collectWithDiagnostics(request)

        // 3. Enforce strict fail-closed epistemic isolation, witness boundaries, multi-tenant userId & forbidden facts
        val filtered = ContextFilter.filter(collection.markers, request)
        val (visibleRoomMsgs, roomExcluded) = if (request.roomId != null) {
            ContextFilter.filterVisibleRoomMessages(request.roomMessages, request)
        } else {
            emptyList<RoomChatMessageEntity>() to emptyList()
        }
        val combinedFilter = filtered.copy(excluded = filtered.excluded + roomExcluded)

        // 4. Semantic 7-type conflict classification with idempotent history
        val resolvedConflicts = ContextConflictResolver.resolve(
            markers = combinedFilter.allowed,
            previousConflicts = request.previousConflicts,
            nowMs = request.nowMs
        )

        // 5. 10-factor relevance & priority ranking
        val ranked = ContextRanker.rank(resolvedConflicts.markers, request)

        // 6. Deduplicate & allocate initial budget
        val budgetSelection = ContextBudgetManager.allocate(
            rankedMarkers = ranked,
            request = request,
            coreAndSafetyTokens = overheadReserve,
            visibleRoomMessages = visibleRoomMsgs
        )

        // 7. Sequential bounded 7-step optimization loop ensuring final assembled messages NEVER bypass maxInputTokens
        val stepsApplied = mutableListOf<String>()
        val extraExcluded = mutableListOf<ContextExclusionRecord>()
        var currentSelected = budgetSelection.selected.toMutableList()
        var currentChat = budgetSelection.selectedChatHistory.toMutableList()
        var currentRoom = budgetSelection.selectedRoomMessages.toMutableList()
        var currentConflictLines = resolvedConflicts.conflictPromptLines.toMutableList()
        var currentCoreBlock = coreBlock
        var config = ContextAssembler.AssemblyConfig()
        val maxInput = request.budgetProfile.maxInputTokens

        fun buildCandidate(): AssembledContextResult = ContextAssembler.assemble(
            request = request,
            coreBlock = currentCoreBlock,
            cacheHit = cacheRes.cacheHit,
            cacheVersionTag = cacheRes.versionTag,
            cacheBypassReason = cacheRes.bypassReason,
            filtered = combinedFilter,
            conflictOut = resolvedConflicts,
            budgetOut = budgetSelection,
            selectedMarkersOverride = currentSelected,
            chatHistoryOverride = currentChat,
            roomMessagesOverride = currentRoom,
            conflictLinesOverride = currentConflictLines,
            extraExcluded = extraExcluded,
            optimizationSteps = stepsApplied.toList(),
            config = config,
            collectionWarnings = collection.warnings
        )

        var assembled = buildCandidate()
        var actualTok = assembled.inspectionReport.budget.estimatedInputTokens

        // Step 1: Compact rules & remove greeting/persona verbosity when over budget
        if (actualTok > maxInput) {
            stepsApplied += "step_1_compact_rules_and_dedupe"
            config = config.copy(compactRulesOverride = true, includeGreeting = false, includePersonaDetails = false)
            assembled = buildCandidate()
            actualTok = assembled.inspectionReport.budget.estimatedInputTokens
        }

        // Step 2: Drop low-priority & optional secondary markers
        if (actualTok > maxInput) {
            stepsApplied += "step_2_drop_low_priority"
            val toDrop = currentSelected.filter {
                it.priorityLevel in setOf(ContextPriorityLevel.OPTIONAL, ContextPriorityLevel.LOW) && !it.isPermanent &&
                    it.category !in setOf(ContextCategory.SCENE, ContextCategory.PROMISE)
            }
            if (toDrop.isNotEmpty()) {
                val ids = toDrop.map { it.id }.toSet()
                currentSelected.removeAll { it.id in ids }
                toDrop.forEach {
                    extraExcluded += ContextExclusionRecord(it.id, it.category, if (it.isSecret) "[REDACTED_SECRET]" else it.content.take(70), "opt_drop_low_priority", it.relevanceScore, visibility = it.visibility, timestampMs = it.timestampMs)
                }
            }
            assembled = buildCandidate()
            actualTok = assembled.inspectionReport.budget.estimatedInputTokens
        }

        // Step 3: Trim long marker content cleanly at sentence/word boundaries
        if (actualTok > maxInput) {
            stepsApplied += "step_3_truncate_marker_details"
            currentSelected = currentSelected.map { m ->
                if (m.category != ContextCategory.SCENE && m.content.length > 140) {
                    m.copy(content = truncateAtBoundary(m.content, 120))
                } else m
            }.toMutableList()
            currentConflictLines = currentConflictLines.map { truncateAtBoundary(it, 110) }.toMutableList()
            assembled = buildCandidate()
            actualTok = assembled.inspectionReport.budget.estimatedInputTokens
        }

        // Step 4: Compress older dialogue turns while preserving meaning & latest exchange
        if (actualTok > maxInput) {
            stepsApplied += "step_4_compress_dialogue_history"
            if (currentChat.size > 1) {
                val keepCount = 1
                val dropped = currentChat.dropLast(keepCount)
                val anchor = dropped.takeLast(2).joinToString("; ") {
                    truncateAtBoundary(it.userMessage, 50)
                }.takeIf { it.isNotBlank() }
                currentChat = currentChat.takeLast(keepCount).toMutableList()
                config = config.copy(compressedHistoryNote = anchor)
            } else {
                currentChat.clear()
            }
            if (currentRoom.size > 1) {
                val keepCount = 2
                val dropped = currentRoom.dropLast(keepCount)
                val anchor = dropped.takeLast(2).joinToString("; ") {
                    "${it.senderName}: ${truncateAtBoundary(it.content, 40)}"
                }.takeIf { it.isNotBlank() }
                currentRoom = currentRoom.takeLast(keepCount).toMutableList()
                config = config.copy(compressedHistoryNote = anchor)
            } else {
                currentRoom.clear()
            }
            assembled = buildCandidate()
            actualTok = assembled.inspectionReport.budget.estimatedInputTokens
        }

        // Step 5: Compact/drop secondary world and lore details
        if (actualTok > maxInput) {
            stepsApplied += "step_5_compact_world_and_drop_lore"
            config = config.copy(compactWorld = true)
            val loreToDrop = currentSelected.filter { it.category == ContextCategory.KNOWLEDGE }
            if (loreToDrop.isNotEmpty()) {
                val ids = loreToDrop.map { it.id }.toSet()
                currentSelected.removeAll { it.id in ids }
                loreToDrop.forEach {
                    extraExcluded += ContextExclusionRecord(it.id, it.category, it.content.take(70), "opt_drop_lore_world", it.relevanceScore, visibility = it.visibility, timestampMs = it.timestampMs)
                }
            }
            assembled = buildCandidate()
            actualTok = assembled.inspectionReport.budget.estimatedInputTokens
            if (actualTok > maxInput) {
                config = config.copy(dropWorldAndLore = true)
                val worldToDrop = currentSelected.filter { it.category == ContextCategory.WORLD_STATE }
                if (worldToDrop.isNotEmpty()) {
                    val ids = worldToDrop.map { it.id }.toSet()
                    currentSelected.removeAll { it.id in ids }
                    worldToDrop.forEach {
                        extraExcluded += ContextExclusionRecord(it.id, it.category, it.content.take(70), "opt_drop_world_state", it.relevanceScore, visibility = it.visibility, timestampMs = it.timestampMs)
                    }
                }
                assembled = buildCandidate()
                actualTok = assembled.inspectionReport.budget.estimatedInputTokens
            }
        }

        // Step 6: Trim non-critical remaining structured markers & compressed note (never drop speaker identity or safety)
        if (actualTok > maxInput) {
            stepsApplied += "step_6_trim_optional_structured"
            config = config.copy(compressedHistoryNote = null)
            currentConflictLines.clear()
            currentChat.clear()
            currentRoom.clear()
            val iter = currentSelected.iterator()
            while (iter.hasNext() && actualTok > maxInput) {
                val item = iter.next()
                if (item.category == ContextCategory.SCENE && currentSelected.count { it.category == ContextCategory.SCENE } == 1) {
                    continue
                }
                iter.remove()
                extraExcluded += ContextExclusionRecord(
                    item.id, item.category,
                    if (item.isSecret) "[REDACTED_SECRET]" else item.content.take(70),
                    "opt_emergency_trim",
                    item.relevanceScore,
                    visibility = item.visibility,
                    timestampMs = item.timestampMs
                )
                assembled = buildCandidate()
                actualTok = assembled.inspectionReport.budget.estimatedInputTokens
            }
            assembled = buildCandidate()
            actualTok = assembled.inspectionReport.budget.estimatedInputTokens
        }

        // Step 7: Final rebuild using minimal safe character core if verbose core alone pushed past cap
        if (actualTok > maxInput) {
            stepsApplied += "step_7_minimal_core_rebuild"
            currentSelected.clear()
            currentCoreBlock = buildMinimalSafeCore(request.speaker.name, request.speaker.personality, maxInput)
            assembled = buildCandidate()
            actualTok = assembled.inspectionReport.budget.estimatedInputTokens
        }

        // Final strict budget enforcement — NEVER send a guaranteed-overflow prompt silently
        if (!assembled.finalValidationPassed && actualTok > maxInput && request.failOnBudgetExceeded) {
            throw ContextBudgetExceededException(
                report = assembled.inspectionReport,
                message = "Запрос не помещается в бюджет модели после 7 шагов оптимизации (~$actualTok > $maxInput ток. для ${request.budgetProfile.providerName}/${request.budgetProfile.modelName})."
            )
        }

        return assembled
    }

    private fun buildMinimalSafeCore(name: String, personality: String?, maxInputTokens: Int): String {
        val base = "Ты — $name. Отвечай строго в своём характере, не выдумывай чужие знания и не управляй игроком."
        if (maxInputTokens < 220 || personality.isNullOrBlank()) return base
        val snippet = truncateAtBoundary(personality, 140)
        return "$base Характер: $snippet"
    }

    private fun truncateAtBoundary(text: String, maxChars: Int): String {
        val clean = text.trim()
        if (clean.length <= maxChars) return clean
        val cut = clean.take(maxChars)
        val lastBreak = maxOf(cut.lastIndexOf('.'), cut.lastIndexOf(' '), cut.lastIndexOf(','))
        val safe = if (lastBreak >= maxChars / 2) cut.substring(0, lastBreak) else cut
        return "${safe.trimEnd(',', ';', ' ')}…"
    }
}
