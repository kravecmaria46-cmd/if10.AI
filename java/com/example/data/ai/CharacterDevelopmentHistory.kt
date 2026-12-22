package com.example.data.ai

/**
 * Audit-history builders and baseline diff helpers for Character Development.
 */
object CharacterDevelopmentHistory {

    data class PersonalityDiffItem(
        val category: DevelopmentCategory,
        val label: String,
        val baselineSummary: String,
        val currentSummary: String,
        val deltaNote: String
    )

    fun record(
        state: CharacterDevelopmentState,
        event: DevelopmentEventInput?,
        category: DevelopmentCategory,
        elementId: Long?,
        elementLabel: String,
        changeState: DevelopmentChangeState,
        significanceLevel: Int,
        beforeSummary: String,
        afterSummary: String,
        reason: String,
        sourceType: EventSourceType,
        appliedAutomatically: Boolean
    ): DevelopmentHistoryRecord = DevelopmentHistoryRecord(
        userId = state.userId,
        characterId = state.characterId,
        branchId = state.branchId,
        entryId = event?.entryId,
        versionId = event?.versionId,
        eventKey = event?.eventKey.orEmpty(),
        category = category,
        elementId = elementId,
        elementLabel = elementLabel,
        changeState = changeState,
        significanceLevel = significanceLevel.coerceIn(1, 5),
        beforeSummary = beforeSummary,
        afterSummary = afterSummary,
        reason = reason,
        sourceType = sourceType,
        appliedAutomatically = appliedAutomatically,
        timestampMs = event?.timestampMs ?: System.currentTimeMillis()
    )

    /**
     * Computes human-readable diffs between the protected initial baseline and current developed state.
     */
    fun computeBaselineDiff(state: CharacterDevelopmentState, lang: String = "ru"): List<PersonalityDiffItem> {
        val diffs = mutableListOf<PersonalityDiffItem>()

        state.beliefs.forEach { b ->
            val changed = !b.isBaseline || !b.priorContent.isNullOrBlank() || b.changeState in setOf(
                DevelopmentChangeState.DOUBT,
                DevelopmentChangeState.GRADUAL_CHANGE,
                DevelopmentChangeState.CONSOLIDATION,
                DevelopmentChangeState.ABANDONMENT,
                DevelopmentChangeState.REGRESSION
            )
            if (changed) {
                diffs += PersonalityDiffItem(
                    category = DevelopmentCategory.BELIEF,
                    label = b.domain.label(lang),
                    baselineSummary = b.priorContent?.takeIf { it.isNotBlank() }
                        ?: if (lang == "en") "Not present initially" else "Не было в исходном профиле",
                    currentSummary = "${b.content} (${b.strength}%)",
                    deltaNote = b.changeState.label(lang)
                )
            }
        }

        state.values.forEach { v ->
            if (!v.isBaseline || v.priority != v.baselinePriority) {
                val delta = v.priority - v.baselinePriority
                val sign = if (delta >= 0) "+$delta" else "$delta"
                diffs += PersonalityDiffItem(
                    category = DevelopmentCategory.VALUE,
                    label = v.title,
                    baselineSummary = if (v.isBaseline) "${v.baselinePriority}%" else if (lang == "en") "Acquired" else "Приобретено",
                    currentSummary = "${v.priority}%",
                    deltaNote = if (v.isBaseline) sign else if (lang == "en") "New" else "Новая"
                )
            }
        }

        state.habits.filter { !it.isBaseline }.forEach { h ->
            diffs += PersonalityDiffItem(
                category = DevelopmentCategory.HABIT,
                label = h.kind.label(lang),
                baselineSummary = if (lang == "en") "New habit" else "Не было",
                currentSummary = "${h.description} (${h.strength}%, ${h.status.label(lang)})",
                deltaNote = if (lang == "en") "Reinforced ${h.reinforcementCount}x" else "Повторений: ${h.reinforcementCount}"
            )
        }

        state.skills.filter { !it.isBaseline }.forEach { s ->
            diffs += PersonalityDiffItem(
                category = DevelopmentCategory.SKILL,
                label = s.name,
                baselineSummary = if (lang == "en") "Not trained" else "Без опыта",
                currentSummary = "${s.proficiency}% (${s.domain.label(lang)})",
                deltaNote = if (lang == "en") "Practice ${s.experienceCount}x" else "Практика: ${s.experienceCount}"
            )
        }

        state.conflicts.filter { !it.isResolved }.forEach { c ->
            diffs += PersonalityDiffItem(
                category = DevelopmentCategory.CONFLICT,
                label = c.title,
                baselineSummary = c.sideA,
                currentSummary = c.sideB,
                deltaNote = if (lang == "en") "Tension ${c.tension}%" else "Напряжение ${c.tension}%"
            )
        }

        return diffs
    }
}
