package com.example.data.ai

import kotlin.math.abs

/**
 * Guardrails protecting Character Development from illogical, abrupt, duplicate,
 * locked, ungrounded, or cross-character/cross-branch mutations.
 */
object CharacterDevelopmentValidator {

    data class ValidationDecision(
        val allowed: Boolean,
        val reasonRu: String,
        val clampedDelta: Int = 0,
        val requiresManualApproval: Boolean = false
    )

    private const val MAX_SINGLE_BELIEF_DELTA = 28
    private const val MAX_SINGLE_VALUE_DELTA = 18
    private const val MAX_SINGLE_HABIT_DELTA = 20
    private const val MAX_SINGLE_SKILL_DELTA = 18

    fun validateEventScope(
        event: DevelopmentEventInput,
        state: CharacterDevelopmentState
    ): ValidationDecision {
        if (!event.isConfirmed || event.isCancelledOrRejected) {
            return ValidationDecision(
                allowed = false,
                reasonRu = "Неподтверждённое или отменённое событие не может изменять личность персонажа."
            )
        }
        if (event.userId != state.userId || event.characterId != state.characterId || event.branchId != state.branchId) {
            return ValidationDecision(
                allowed = false,
                reasonRu = "Изоляция нарушена: событие принадлежит другому пользователю, персонажу или ветке диалога."
            )
        }
        if (event.eventKey.isNotBlank() && event.eventKey in state.appliedEventKeys) {
            return ValidationDecision(
                allowed = false,
                reasonRu = "Дубликат события «${event.eventKey}» отклонён."
            )
        }
        if (!state.settings.autoDevelopmentEnabled || state.settings.automationMode == DevelopmentAutomationMode.DISABLED) {
            return ValidationDecision(
                allowed = false,
                reasonRu = "Автоматическое развитие личности отключено в настройках персонажа."
            )
        }
        return ValidationDecision(allowed = true, reasonRu = "ОК")
    }

    fun validateMutation(
        category: DevelopmentCategory,
        significance: ExperienceSignificance,
        changeState: DevelopmentChangeState,
        proposedDelta: Int,
        isLocked: Boolean,
        isCoreTraitAttempt: Boolean,
        hasSkillEvidence: Boolean,
        automationMode: DevelopmentAutomationMode,
        sourceType: EventSourceType,
        core: CorePersonalitySnapshot? = null,
        proposedText: String = ""
    ): ValidationDecision {
        if (isCoreTraitAttempt || category == DevelopmentCategory.CORE) {
            return ValidationDecision(
                allowed = false,
                reasonRu = "Личностное ядро защищено от произвольного автоматического изменения."
            )
        }
        if (isLocked && sourceType != EventSourceType.MANUAL_USER) {
            return ValidationDecision(
                allowed = false,
                reasonRu = "Элемент закреплён пользователем (manual lock) — автоизменение запрещено."
            )
        }
        if (sourceType == EventSourceType.MANUAL_USER) {
            return ValidationDecision(allowed = true, reasonRu = "Ручное изменение пользователя.", clampedDelta = proposedDelta)
        }
        if (category == DevelopmentCategory.SKILL && !hasSkillEvidence) {
            return ValidationDecision(
                allowed = false,
                reasonRu = "Навык не может появиться или вырасти без подтверждённого опыта, практики или обучения."
            )
        }
        if (significance == ExperienceSignificance.TRIVIAL && category != DevelopmentCategory.HABIT) {
            return ValidationDecision(
                allowed = false,
                reasonRu = "Незначительное событие (уровень 1) не изменяет личность."
            )
        }
        if (significance == ExperienceSignificance.ORDINARY && category in setOf(DevelopmentCategory.BELIEF, DevelopmentCategory.VALUE) &&
            changeState !in setOf(DevelopmentChangeState.DOUBT, DevelopmentChangeState.NO_CHANGE)
        ) {
            return ValidationDecision(
                allowed = false,
                reasonRu = "Обычного единичного опыта (уровень 2) недостаточно для устойчивого сдвига убеждений или ценностей."
            )
        }
        // Protect core limits against casual reversal by weak/LLM proposals
        if (core != null && proposedText.isNotBlank() && core.personalLimits.isNotEmpty() && significance.level < 5) {
            val violatesLimit = core.personalLimits.any { limit ->
                val overlap = CharacterDevelopmentAnalyzer.tokenOverlap(limit, proposedText)
                overlap >= 0.5f && Regex("(больше\\s+не|откаж|плевать\\s+на|наруш)", RegexOption.IGNORE_CASE).containsMatchIn(proposedText)
            }
            if (violatesLimit) {
                return ValidationDecision(
                    allowed = false,
                    reasonRu = "Предложенное изменение противоречит устойчивым личным границам ядра персонажа."
                )
            }
        }

        val maxCap = when (category) {
            DevelopmentCategory.BELIEF -> MAX_SINGLE_BELIEF_DELTA
            DevelopmentCategory.VALUE -> MAX_SINGLE_VALUE_DELTA
            DevelopmentCategory.HABIT -> MAX_SINGLE_HABIT_DELTA
            DevelopmentCategory.SKILL -> MAX_SINGLE_SKILL_DELTA
            DevelopmentCategory.CONFLICT -> 30
            DevelopmentCategory.CORE -> 0
        }
        val clamped = proposedDelta.coerceIn(-maxCap, maxCap)
        val clampedNotice = if (abs(proposedDelta) > maxCap) " (дельта ограничена с $proposedDelta до $clamped)" else ""

        val needsApproval = when (automationMode) {
            DevelopmentAutomationMode.DISABLED -> return ValidationDecision(
                allowed = false,
                reasonRu = "Развитие личности отключено."
            )
            DevelopmentAutomationMode.FULLY_MANUAL -> true
            DevelopmentAutomationMode.MANUAL_CONFIRM_SIGNIFICANT ->
                significance.level >= 3 || category == DevelopmentCategory.VALUE || sourceType == EventSourceType.LLM_PROPOSAL
            DevelopmentAutomationMode.AUTO_PROTECTED ->
                significance.level >= 4 ||
                    category == DevelopmentCategory.VALUE ||
                    changeState == DevelopmentChangeState.ABANDONMENT ||
                    sourceType == EventSourceType.LLM_PROPOSAL
            DevelopmentAutomationMode.FULLY_AUTO ->
                sourceType == EventSourceType.LLM_PROPOSAL && significance.level >= 5
        }

        return ValidationDecision(
            allowed = true,
            reasonRu = if (needsApproval) {
                "Прошло валидацию; требуется подтверждение пользователя$clampedNotice"
            } else {
                "Прошло валидацию$clampedNotice"
            },
            clampedDelta = clamped,
            requiresManualApproval = needsApproval
        )
    }

    /**
     * Strict guard against LLM inventing already-applied personality shifts or impossible skills.
     */
    fun validateLlmProposal(
        proposal: DevelopmentChangeProposal,
        state: CharacterDevelopmentState,
        eventEvidenceText: String,
        hasExplicitTrainingOrPractice: Boolean
    ): ValidationDecision {
        if (proposal.userId != state.userId || proposal.characterId != state.characterId || proposal.branchId != state.branchId) {
            return ValidationDecision(allowed = false, reasonRu = "Изоляция персонажа/ветки для предложения LLM нарушена.")
        }
        if (proposal.justification.isBlank()) {
            return ValidationDecision(allowed = false, reasonRu = "Предложение LLM без обоснования отклонено.")
        }
        if (proposal.category == DevelopmentCategory.CORE) {
            return ValidationDecision(allowed = false, reasonRu = "LLM не может менять личностное ядро напрямую.")
        }
        if (proposal.category == DevelopmentCategory.SKILL && !hasExplicitTrainingOrPractice) {
            return ValidationDecision(allowed = false, reasonRu = "LLM предложила навык без подтверждённой практики/обучения.")
        }
        if (eventEvidenceText.isNotBlank() && CharacterDevelopmentAnalyzer.tokenOverlap(eventEvidenceText, proposal.proposedContent + " " + proposal.justification) < 0.08f && proposal.significance.level >= 3) {
            return ValidationDecision(allowed = false, reasonRu = "Предложение LLM не опирается на подтверждённые факты текущей сцены.")
        }
        val locked = when (proposal.category) {
            DevelopmentCategory.BELIEF -> state.beliefs.any { it.topicKey == proposal.targetTopicKey && it.isLocked }
            DevelopmentCategory.VALUE -> state.values.any { it.topicKey == proposal.targetTopicKey && it.isLocked }
            DevelopmentCategory.HABIT -> state.habits.any { it.topicKey == proposal.targetTopicKey && it.isLocked }
            DevelopmentCategory.SKILL -> state.skills.any { it.topicKey == proposal.targetTopicKey && it.isLocked }
            DevelopmentCategory.CONFLICT -> state.conflicts.any { it.topicKey == proposal.targetTopicKey && it.isLocked }
            DevelopmentCategory.CORE -> true
        }
        return validateMutation(
            category = proposal.category,
            significance = proposal.significance,
            changeState = proposal.changeState,
            proposedDelta = proposal.proposedDelta,
            isLocked = locked,
            isCoreTraitAttempt = proposal.category == DevelopmentCategory.CORE,
            hasSkillEvidence = hasExplicitTrainingOrPractice,
            automationMode = state.settings.automationMode,
            sourceType = EventSourceType.LLM_PROPOSAL,
            core = state.core,
            proposedText = proposal.proposedContent
        )
    }
}
