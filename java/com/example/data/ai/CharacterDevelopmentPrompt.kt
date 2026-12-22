package com.example.data.ai

/**
 * Formats the active Character Development state for system prompts and Context Manager 2.0.
 * Supports both full cloud budgets and compact local model budgets.
 */
object CharacterDevelopmentPrompt {

    fun buildPromptBlock(
        state: CharacterDevelopmentState?,
        compactForLocal: Boolean = false
    ): String {
        if (state == null) return ""

        val activeBeliefs = state.beliefs
            .filter { it.changeState != DevelopmentChangeState.ABANDONMENT }
            .sortedByDescending { it.strength }
            .take(if (compactForLocal) 3 else 7)
        val abandonedBeliefs = state.beliefs
            .filter { it.changeState == DevelopmentChangeState.ABANDONMENT }
            .take(if (compactForLocal) 1 else 3)
        val topValues = state.values
            .sortedByDescending { it.priority }
            .take(if (compactForLocal) 3 else 6)
        val activeHabits = state.habits
            .filter { it.status != HabitStatus.EXTINCT }
            .sortedByDescending { it.strength }
            .take(if (compactForLocal) 2 else 6)
        val topSkills = state.skills
            .sortedByDescending { it.proficiency }
            .take(if (compactForLocal) 2 else 6)
        val activeConflicts = state.conflicts
            .filter { !it.isResolved }
            .sortedByDescending { it.tension }
            .take(if (compactForLocal) 2 else 4)
        val recentReasons = state.history
            .filter { it.changeState != DevelopmentChangeState.NO_CHANGE }
            .take(if (compactForLocal) 2 else 4)

        val hasAnyData = activeBeliefs.isNotEmpty() ||
            topValues.isNotEmpty() ||
            activeHabits.isNotEmpty() ||
            topSkills.isNotEmpty() ||
            activeConflicts.isNotEmpty() ||
            recentReasons.isNotEmpty()

        if (!hasAnyData && state.core.stableTraits.isEmpty() && state.core.temperament.isBlank()) {
            return ""
        }

        return if (compactForLocal) {
            buildCompactBlock(state, activeBeliefs, topValues, activeHabits, topSkills, activeConflicts, recentReasons)
        } else {
            buildFullBlock(state, activeBeliefs, abandonedBeliefs, topValues, activeHabits, topSkills, activeConflicts, recentReasons)
        }
    }

    private fun buildCompactBlock(
        state: CharacterDevelopmentState,
        beliefs: List<CharacterBelief>,
        values: List<CharacterValue>,
        habits: List<CharacterHabit>,
        skills: List<CharacterSkill>,
        conflicts: List<CharacterInternalConflict>,
        recentReasons: List<DevelopmentHistoryRecord>
    ): String = buildString {
        append("РАЗВИТИЕ ЛИЧНОСТИ (актуально):")
        if (state.core.stableTraits.isNotEmpty()) {
            append("\nЯдро: ${state.core.stableTraits.take(4).joinToString(", ")}.")
        }
        if (beliefs.isNotEmpty()) {
            append("\nУбеждения: ")
            append(beliefs.joinToString("; ") { "${it.content} (${it.strength}%${if (it.isContradictoryActive) ", спорно" else ""})" })
        }
        if (values.isNotEmpty()) {
            append("\nЦенности: ${values.joinToString(", ") { "${it.title} (${it.priority}%)" }}")
        }
        if (habits.isNotEmpty()) {
            append("\nПривычки: ${habits.joinToString("; ") { it.description }}")
        }
        if (skills.isNotEmpty()) {
            append("\nНавыки: ${skills.joinToString(", ") { "${it.name} (${it.proficiency}%)" }}")
        }
        if (conflicts.isNotEmpty()) {
            append("\nКонфликт: ${conflicts.joinToString("; ") { "${it.title}: ${it.sideA} vs ${it.sideB}" }}")
        }
        if (recentReasons.isNotEmpty()) {
            append("\nНедавние сдвиги: ${recentReasons.joinToString("; ") { "${it.elementLabel} — ${it.reason.take(60)}" }}")
        }
        append("\nПравило: не выдумывай уже произошедшие перемены характера и навыки без истории.")
    }.trim()

    private fun buildFullBlock(
        state: CharacterDevelopmentState,
        beliefs: List<CharacterBelief>,
        abandoned: List<CharacterBelief>,
        values: List<CharacterValue>,
        habits: List<CharacterHabit>,
        skills: List<CharacterSkill>,
        conflicts: List<CharacterInternalConflict>,
        recentReasons: List<DevelopmentHistoryRecord>
    ): String = buildString {
        append("ДОЛГОСРОЧНОЕ РАЗВИТИЕ ЛИЧНОСТИ (используй вместе с базовым описанием):")
        if (state.core.temperament.isNotBlank() || state.core.stableTraits.isNotEmpty() || state.core.personalLimits.isNotEmpty()) {
            append("\nИсходное личностное ядро (защищено от случайной ломки):")
            if (state.core.temperament.isNotBlank()) append("\n- Темперамент: ${state.core.temperament}")
            if (state.core.stableTraits.isNotEmpty()) append("\n- Устойчивые черты: ${state.core.stableTraits.joinToString(", ")}")
            if (state.core.personalLimits.isNotEmpty()) append("\n- Личные границы: ${state.core.personalLimits.joinToString("; ")}")
        }
        if (beliefs.isNotEmpty()) {
            append("\nАктуальные убеждения:")
            beliefs.forEach { b ->
                val stateTag = b.changeState.labelRu
                val conflictTag = if (b.isContradictoryActive) " [внутреннее противоречие]" else ""
                val priorTag = b.priorContent?.takeIf { it.isNotBlank() }?.let { " (ранее: $it)" } ?: ""
                append("\n- [${b.domain.labelRu}] ${b.content} — сила ${b.strength}%, статус: $stateTag$conflictTag$priorTag")
            }
        }
        if (abandoned.isNotEmpty()) {
            append("\nПересмотренные/отвергнутые убеждения:")
            abandoned.forEach { b ->
                append("\n- [отказался] ${b.content}")
            }
        }
        if (values.isNotEmpty()) {
            append("\nЦенности и приоритеты:")
            values.forEach { v ->
                val diff = v.priority - v.baselinePriority
                val diffText = when {
                    !v.isBaseline -> " [приобретено]"
                    diff > 0 -> " [было ${v.baselinePriority}%, +$diff]"
                    diff < 0 -> " [было ${v.baselinePriority}%, $diff]"
                    else -> ""
                }
                append("\n- ${v.title}: ${v.priority}%$diffText")
            }
        }
        if (habits.isNotEmpty()) {
            append("\nПривычки и паттерны:")
            habits.forEach { h ->
                append("\n- [${h.kind.labelRu}, ${h.status.labelRu}] ${h.description} (${h.strength}%)")
            }
        }
        if (skills.isNotEmpty()) {
            append("\nПодтверждённые навыки (не приписывай отсутствующие навыки):")
            skills.forEach { s ->
                append("\n- ${s.name} (${s.domain.labelRu}): ${s.proficiency}%")
            }
        }
        if (conflicts.isNotEmpty()) {
            append("\nАктивные внутренние конфликты:")
            conflicts.forEach { c ->
                append("\n- ${c.title} (${c.tension}%): «${c.sideA}» против «${c.sideB}»")
            }
        }
        if (recentReasons.isNotEmpty()) {
            append("\nПричины последних изменений:")
            recentReasons.forEach { r ->
                append("\n- ${r.elementLabel} [${r.changeState.labelRu}]: ${r.reason}")
            }
        }
        append("\nОграничение: НЕ объявляй мгновенную перемену характера, новые убеждения или навыки как уже свершившийся факт, если их нет выше.")
    }.trim()

    fun buildNarrativeTraitNote(state: CharacterDevelopmentState?): String {
        if (state == null) return ""
        val parts = mutableListOf<String>()
        state.habits.filter { it.status == HabitStatus.ACTIVE || it.strength >= 40 }.take(2).forEach {
            parts += "привычка: ${it.description}"
        }
        state.conflicts.filter { !it.isResolved && it.tension >= 45 }.take(1).forEach {
            parts += "внутренний конфликт: ${it.title}"
        }
        state.beliefs.filter { it.isContradictoryActive || it.changeState == DevelopmentChangeState.DOUBT }.take(1).forEach {
            parts += "колеблется насчёт: ${it.content.take(70)}"
        }
        if (parts.isEmpty()) return ""
        return "Проявления текущего этапа развития в поведении (тонко, без лобового пересказа): ${parts.joinToString("; ")}."
    }
}
