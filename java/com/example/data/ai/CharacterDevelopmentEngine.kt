package com.example.data.ai

import com.example.data.local.CharacterEntity
import kotlin.math.abs

/**
 * Core deterministic Character Development Engine (0 extra LLM calls).
 *
 * Transformation pipeline:
 * Event -> Scope/Duplicate Validation -> Experience Analysis -> Significance Evaluation
 * -> Existing Belief Check -> Internal Conflict Formation -> Non-Linear Change Calculation
 * -> Guardrail Validation -> History & Proposal Output.
 */
object CharacterDevelopmentEngine {

    /**
     * Seeds the initial baseline personality state strictly from explicit character fields
     * via [CharacterCoreBuilder] — never invents stereotypes or fake skills.
     */
    fun seedInitialState(
        userId: Long,
        character: CharacterEntity,
        branchId: Long = 0L,
        nowMs: Long = System.currentTimeMillis()
    ): CharacterDevelopmentState {
        val coreProfile = CharacterCoreBuilder.build(character)
        val baselineBehaviors = listOfNotNull(
            coreProfile.decisionStyle,
            coreProfile.conflictBehavior,
            coreProfile.stressReaction,
            coreProfile.affectionStyle,
            coreProfile.distrustStyle
        )
        val core = CorePersonalitySnapshot(
            name = character.name,
            temperament = coreProfile.temperament.orEmpty(),
            stableTraits = coreProfile.traits,
            characterSummary = character.personality.orEmpty().trim().ifBlank { coreProfile.identitySummary.take(240) },
            baselineBehaviors = baselineBehaviors,
            worldviewLens = character.backstory.orEmpty().trim().take(240),
            personalLimits = coreProfile.personalLimits,
            speechStyle = listOfNotNull(character.speechStyle?.trim(), character.voice?.trim())
                .filter { it.isNotBlank() }
                .joinToString("; ")
        )

        val beliefs = mutableListOf<CharacterBelief>()
        val values = mutableListOf<CharacterValue>()
        val conflicts = mutableListOf<CharacterInternalConflict>()

        val lowPers = "${character.personality.orEmpty()} ${character.keyTraits.orEmpty()} ${character.fearsAndSecrets.orEmpty()} ${character.userRelation.orEmpty()}".lowercase()
        if (Regex("(недовер|подозр|цинич|закрыт|осторож|distrust|suspicious|cynic)").containsMatchIn(lowPers)) {
            beliefs += CharacterBelief(
                userId = userId,
                characterId = character.id,
                branchId = branchId,
                domain = BeliefDomain.PEOPLE,
                topicKey = "belief:people_trust",
                content = "Людям нельзя доверять безоговорочно — сначала нужны поступки.",
                strength = 68,
                confidence = 0.78f,
                source = EventSourceType.MANUAL_USER,
                changeState = DevelopmentChangeState.CONSOLIDATION,
                isBaseline = true,
                createdAt = nowMs,
                updatedAt = nowMs
            )
        } else if (Regex("(доверчив|добр|отзывчив|эмпат|вера\\s+в\\s+людей|trusting|kind|empath)").containsMatchIn(lowPers)) {
            beliefs += CharacterBelief(
                userId = userId,
                characterId = character.id,
                branchId = branchId,
                domain = BeliefDomain.PEOPLE,
                topicKey = "belief:people_trust",
                content = "В большинстве людей есть добро, и доверие стоит риска.",
                strength = 64,
                confidence = 0.72f,
                source = EventSourceType.MANUAL_USER,
                changeState = DevelopmentChangeState.CONSOLIDATION,
                isBaseline = true,
                createdAt = nowMs,
                updatedAt = nowMs
            )
        }

        if (Regex("(чест|справедлив|принцип|долг|кодекс|верн|honor|duty|honest|justice)").containsMatchIn(lowPers)) {
            values += CharacterValue(
                userId = userId,
                characterId = character.id,
                branchId = branchId,
                category = ValueCategory.MORAL_PRINCIPLE,
                topicKey = "value:honor_justice",
                title = "Честь и верность принципам",
                description = "Сформировано из исходного описания персонажа.",
                priority = 78,
                baselinePriority = 78,
                isBaseline = true,
                createdAt = nowMs,
                updatedAt = nowMs
            )
        }
        if (Regex("(семь|дружб|любовь|близк|защит|забот|family|loyalty|protect|caring)").containsMatchIn(lowPers)) {
            values += CharacterValue(
                userId = userId,
                characterId = character.id,
                branchId = branchId,
                category = ValueCategory.RELATIONSHIP_PRIORITY,
                topicKey = "value:loyalty_close",
                title = "Защита близких и верность",
                description = "Сформировано из исходного описания персонажа.",
                priority = 74,
                baselinePriority = 74,
                isBaseline = true,
                createdAt = nowMs,
                updatedAt = nowMs
            )
        }
        if (Regex("(свобод|независим|автоном|freedom|independent)").containsMatchIn(lowPers)) {
            values += CharacterValue(
                userId = userId,
                characterId = character.id,
                branchId = branchId,
                category = ValueCategory.PERSONAL_PRIORITY,
                topicKey = "value:freedom",
                title = "Личная свобода и независимость",
                description = "Сформировано из исходного описания персонажа.",
                priority = 76,
                baselinePriority = 76,
                isBaseline = true,
                createdAt = nowMs,
                updatedAt = nowMs
            )
        }

        coreProfile.contradictions?.takeIf { it.isNotBlank() }?.let { contra ->
            conflicts += CharacterInternalConflict(
                userId = userId,
                characterId = character.id,
                branchId = branchId,
                kind = ConflictKind.DESIRE_VS_PRINCIPLE,
                topicKey = CharacterDevelopmentAnalyzer.canonicalTopicKey(DevelopmentCategory.CONFLICT, contra),
                title = "Исходное внутреннее противоречие",
                sideA = "Заявленные принципы и роль",
                sideB = contra.take(140),
                tension = 52,
                createdAt = nowMs,
                updatedAt = nowMs
            )
        }

        return CharacterDevelopmentState(
            userId = userId,
            characterId = character.id,
            branchId = branchId,
            core = core,
            settings = DevelopmentSettings(),
            beliefs = beliefs,
            values = values,
            habits = emptyList(),
            skills = emptyList(),
            conflicts = conflicts,
            history = listOf(
                DevelopmentHistoryRecord(
                    userId = userId,
                    characterId = character.id,
                    branchId = branchId,
                    category = DevelopmentCategory.CORE,
                    elementLabel = character.name,
                    changeState = DevelopmentChangeState.NO_CHANGE,
                    significanceLevel = 1,
                    beforeSummary = "",
                    afterSummary = "Создан защищённый базовый профиль личности",
                    reason = "Первичная инициализация из карточки персонажа без додумывания стереотипов.",
                    sourceType = EventSourceType.MANUAL_USER,
                    appliedAutomatically = true,
                    timestampMs = nowMs
                )
            ),
            updatedAt = nowMs
        )
    }

    /**
     * Runs the complete validated transformation pipeline for a confirmed event.
     */
    fun processEvent(
        state: CharacterDevelopmentState,
        event: DevelopmentEventInput
    ): DevelopmentEvaluationResult {
        val scopeCheck = CharacterDevelopmentValidator.validateEventScope(event, state)
        val analysis = CharacterDevelopmentAnalyzer.analyze(event, state)
        if (!scopeCheck.allowed || analysis.isDuplicate) {
            return DevelopmentEvaluationResult(
                analysis = analysis,
                updatedState = state,
                appliedHistory = emptyList(),
                queuedProposals = emptyList(),
                rejectedReasons = listOf(if (!scopeCheck.allowed) scopeCheck.reasonRu else analysis.reasoningRu),
                changeState = DevelopmentChangeState.NO_CHANGE
            )
        }

        var beliefs = state.beliefs.toMutableList()
        var values = state.values.toMutableList()
        var habits = state.habits.toMutableList()
        var skills = state.skills.toMutableList()
        var conflicts = state.conflicts.toMutableList()
        val appliedHistory = mutableListOf<DevelopmentHistoryRecord>()
        val queuedProposals = mutableListOf<DevelopmentChangeProposal>()
        val rejectedReasons = mutableListOf<String>()
        var overallState = DevelopmentChangeState.NO_CHANGE

        val maxStep = CharacterDevelopmentAnalyzer.significanceDeltaCap(analysis.significance, state.settings.consolidationSpeed)
        val mode = state.settings.automationMode

        // 1. Trivial events never alter beliefs, values, skills, or conflicts
        if (analysis.significance == ExperienceSignificance.TRIVIAL && !analysis.hasSkillEvidence && analysis.suggestedHabitKind == null) {
            val nextEvents = state.appliedEventKeys + event.eventKey
            return DevelopmentEvaluationResult(
                analysis = analysis,
                updatedState = state.copy(appliedEventKeys = nextEvents, updatedAt = event.timestampMs),
                appliedHistory = emptyList(),
                queuedProposals = emptyList(),
                rejectedReasons = listOf("Незначительное событие (уровень 1) — личность без изменений."),
                changeState = DevelopmentChangeState.NO_CHANGE
            )
        }

        // 2. Skill acquisition / growth (strictly requires explicit practice/training/experience evidence)
        if (analysis.hasSkillEvidence && analysis.suggestedSkillName != null && analysis.suggestedSkillDomain != null) {
            val skillName = analysis.suggestedSkillName
            val topicKey = CharacterDevelopmentAnalyzer.canonicalTopicKey(DevelopmentCategory.SKILL, skillName)
            val existingIdx = skills.indexOfFirst { it.topicKey == topicKey || it.name.equals(skillName, ignoreCase = true) }
            val existing = skills.getOrNull(existingIdx)
            val proposedDelta = maxOf(6, maxStep / 2).coerceAtMost(18)
            val validation = CharacterDevelopmentValidator.validateMutation(
                category = DevelopmentCategory.SKILL,
                significance = maxOfByLevel(analysis.significance, ExperienceSignificance.ORDINARY),
                changeState = if (existing == null) DevelopmentChangeState.FORMING else DevelopmentChangeState.CONSOLIDATION,
                proposedDelta = proposedDelta,
                isLocked = existing?.isLocked == true,
                isCoreTraitAttempt = false,
                hasSkillEvidence = true,
                automationMode = mode,
                sourceType = event.sourceType,
                core = state.core,
                proposedText = skillName
            )
            if (!validation.allowed) {
                rejectedReasons += validation.reasonRu
            } else if (validation.requiresManualApproval) {
                queuedProposals += DevelopmentChangeProposal(
                    userId = state.userId,
                    characterId = state.characterId,
                    branchId = state.branchId,
                    entryId = event.entryId,
                    versionId = event.versionId,
                    eventKey = event.eventKey,
                    category = DevelopmentCategory.SKILL,
                    changeState = if (existing == null) DevelopmentChangeState.FORMING else DevelopmentChangeState.GRADUAL_CHANGE,
                    significance = analysis.significance,
                    targetTopicKey = topicKey,
                    targetTitle = skillName,
                    proposedContent = skillName,
                    proposedDelta = validation.clampedDelta,
                    justification = analysis.reasoningRu,
                    sourceType = event.sourceType,
                    domainOrKind = analysis.suggestedSkillDomain.id,
                    createdAt = event.timestampMs
                )
            } else {
                if (existing == null) {
                    val created = CharacterSkill(
                        userId = state.userId,
                        characterId = state.characterId,
                        branchId = state.branchId,
                        domain = analysis.suggestedSkillDomain,
                        topicKey = topicKey,
                        name = skillName,
                        description = event.content.take(140),
                        proficiency = (12 + validation.clampedDelta).coerceIn(5, 100),
                        experienceCount = 1,
                        acquiredReason = event.content.take(160),
                        sourceEventKeys = listOf(event.eventKey),
                        createdAt = event.timestampMs,
                        updatedAt = event.timestampMs
                    )
                    skills += created
                    overallState = DevelopmentChangeState.FORMING
                    appliedHistory += CharacterDevelopmentHistory.record(
                        state, event, DevelopmentCategory.SKILL, null, skillName,
                        DevelopmentChangeState.FORMING, analysis.significance.level,
                        "Не был сформирован", "Уровень ${created.proficiency}%",
                        "Приобретён на основе практики/обучения: ${analysis.reasoningRu}",
                        event.sourceType, true
                    )
                } else {
                    val newProf = (existing.proficiency + validation.clampedDelta).coerceIn(0, 100)
                    val updated = existing.copy(
                        proficiency = newProf,
                        experienceCount = existing.experienceCount + 1,
                        sourceEventKeys = (existing.sourceEventKeys + event.eventKey).distinct(),
                        updatedAt = event.timestampMs
                    )
                    skills[existingIdx] = updated
                    overallState = DevelopmentChangeState.CONSOLIDATION
                    appliedHistory += CharacterDevelopmentHistory.record(
                        state, event, DevelopmentCategory.SKILL, existing.id, existing.name,
                        DevelopmentChangeState.CONSOLIDATION, analysis.significance.level,
                        "Уровень ${existing.proficiency}%", "Уровень $newProf%",
                        "Закреплён опытом: ${analysis.reasoningRu}",
                        event.sourceType, true
                    )
                }
            }
        }

        // 3. Habit formation / modification
        val habitKind = analysis.suggestedHabitKind
        if (habitKind != null) {
            val isExtinction = Regex("(перестал[а]?|избавил(?:ся|ась)|больше\\s+не)", RegexOption.IGNORE_CASE).containsMatchIn(event.content)
            val topicKey = CharacterDevelopmentAnalyzer.canonicalTopicKey(DevelopmentCategory.HABIT, event.content)
            val existingIdx = habits.indexOfFirst {
                it.topicKey == topicKey || CharacterDevelopmentAnalyzer.tokenOverlap(it.description, event.content) >= 0.55f
            }
            val existing = habits.getOrNull(existingIdx)
            val proposedDelta = if (isExtinction) -18 else maxOf(10, maxStep)
            val changeState = when {
                isExtinction -> DevelopmentChangeState.ABANDONMENT
                existing == null -> DevelopmentChangeState.FORMING
                else -> DevelopmentChangeState.CONSOLIDATION
            }
            val validation = CharacterDevelopmentValidator.validateMutation(
                category = DevelopmentCategory.HABIT,
                significance = analysis.significance,
                changeState = changeState,
                proposedDelta = proposedDelta,
                isLocked = existing?.isLocked == true,
                isCoreTraitAttempt = false,
                hasSkillEvidence = false,
                automationMode = mode,
                sourceType = event.sourceType,
                core = state.core,
                proposedText = event.content
            )
            if (!validation.allowed) {
                rejectedReasons += validation.reasonRu
            } else if (validation.requiresManualApproval) {
                queuedProposals += DevelopmentChangeProposal(
                    userId = state.userId,
                    characterId = state.characterId,
                    branchId = state.branchId,
                    entryId = event.entryId,
                    versionId = event.versionId,
                    eventKey = event.eventKey,
                    category = DevelopmentCategory.HABIT,
                    changeState = changeState,
                    significance = analysis.significance,
                    targetTopicKey = existing?.topicKey ?: topicKey,
                    targetTitle = existing?.description ?: event.content.take(80),
                    proposedContent = event.content.take(160),
                    proposedDelta = validation.clampedDelta,
                    justification = analysis.reasoningRu,
                    sourceType = event.sourceType,
                    domainOrKind = habitKind.id,
                    createdAt = event.timestampMs
                )
            } else if (existing == null && !isExtinction) {
                val created = CharacterHabit(
                    userId = state.userId,
                    characterId = state.characterId,
                    branchId = state.branchId,
                    kind = habitKind,
                    topicKey = topicKey,
                    description = event.content.trim().take(160),
                    strength = (22 + abs(validation.clampedDelta)).coerceIn(10, 100),
                    reinforcementCount = 1,
                    status = HabitStatus.FORMING,
                    sourceEventKeys = listOf(event.eventKey),
                    createdAt = event.timestampMs,
                    updatedAt = event.timestampMs
                )
                habits += created
                overallState = DevelopmentChangeState.FORMING
                appliedHistory += CharacterDevelopmentHistory.record(
                    state, event, DevelopmentCategory.HABIT, null, created.description.take(60),
                    DevelopmentChangeState.FORMING, analysis.significance.level,
                    "Отсутствовала", "${created.strength}% (${created.status.labelRu})",
                    analysis.reasoningRu, event.sourceType, true
                )
            } else if (existing != null) {
                val nextStrength = (existing.strength + validation.clampedDelta).coerceIn(0, 100)
                val nextStatus = when {
                    nextStrength <= 10 -> HabitStatus.EXTINCT
                    isExtinction || validation.clampedDelta < 0 -> HabitStatus.WEAKENING
                    nextStrength >= 60 -> HabitStatus.ACTIVE
                    else -> HabitStatus.FORMING
                }
                habits[existingIdx] = existing.copy(
                    strength = nextStrength,
                    reinforcementCount = existing.reinforcementCount + 1,
                    status = nextStatus,
                    sourceEventKeys = (existing.sourceEventKeys + event.eventKey).distinct(),
                    updatedAt = event.timestampMs
                )
                overallState = if (isExtinction) DevelopmentChangeState.ABANDONMENT else DevelopmentChangeState.CONSOLIDATION
                appliedHistory += CharacterDevelopmentHistory.record(
                    state, event, DevelopmentCategory.HABIT, existing.id, existing.description.take(60),
                    overallState, analysis.significance.level,
                    "${existing.strength}% (${existing.status.labelRu})",
                    "$nextStrength% (${nextStatus.labelRu})",
                    analysis.reasoningRu, event.sourceType, true
                )
            }
        }

        // 4. Belief check, conflict formation, and non-linear evolution (doubt, gradual shift, consolidation, abandonment, regression, coexistence)
        val domain = analysis.suggestedBeliefDomain
        if (domain != null && analysis.significance.level >= 2 && analysis.polarity != 0) {
            val matchingIdx = beliefs.indexOfFirst { it.domain == domain && it.changeState != DevelopmentChangeState.ABANDONMENT }
            val existing = beliefs.getOrNull(matchingIdx)

            // Character explicitly refuses to change: form doubt/conflict rather than forcing a shift
            if (analysis.refusalToChange && existing != null) {
                val conflict = CharacterInternalConflict(
                    userId = state.userId,
                    characterId = state.characterId,
                    branchId = state.branchId,
                    kind = ConflictKind.PAST_VS_PRESENT,
                    topicKey = CharacterDevelopmentAnalyzer.canonicalTopicKey(DevelopmentCategory.CONFLICT, "${existing.topicKey}_${event.eventKey}"),
                    title = "Сопротивление пересмотру (${domain.labelRu})",
                    sideA = existing.content.take(120),
                    sideB = event.content.take(120),
                    tension = (42 + analysis.significance.level * 7).coerceIn(20, 95),
                    sourceEventKeys = listOf(event.eventKey),
                    createdAt = event.timestampMs,
                    updatedAt = event.timestampMs
                )
                conflicts += conflict
                overallState = DevelopmentChangeState.DOUBT
                appliedHistory += CharacterDevelopmentHistory.record(
                    state, event, DevelopmentCategory.CONFLICT, null, conflict.title,
                    DevelopmentChangeState.DOUBT, analysis.significance.level,
                    "Устойчивое убеждение", "Сформирован внутренний конфликт (${conflict.tension}%)",
                    "Персонаж отказался сразу менять позицию: ${analysis.reasoningRu}",
                    event.sourceType, true
                )
            } else if (existing == null) {
                // Forming a brand-new belief requires significance >= 3 (meaningful) or delayed realization
                if (analysis.significance.level >= 3 || analysis.isDelayedOpinionShift) {
                    val topicKey = if (domain == BeliefDomain.PEOPLE) "belief:people_trust"
                    else CharacterDevelopmentAnalyzer.canonicalTopicKey(DevelopmentCategory.BELIEF, event.content)
                    val content = synthesizeBeliefText(domain, analysis.polarity, event.content)
                    val delta = maxOf(12, maxStep)
                    val validation = CharacterDevelopmentValidator.validateMutation(
                        category = DevelopmentCategory.BELIEF,
                        significance = analysis.significance,
                        changeState = DevelopmentChangeState.FORMING,
                        proposedDelta = delta,
                        isLocked = false,
                        isCoreTraitAttempt = false,
                        hasSkillEvidence = false,
                        automationMode = mode,
                        sourceType = event.sourceType,
                        core = state.core,
                        proposedText = content
                    )
                    if (!validation.allowed) {
                        rejectedReasons += validation.reasonRu
                    } else if (validation.requiresManualApproval) {
                        queuedProposals += DevelopmentChangeProposal(
                            userId = state.userId,
                            characterId = state.characterId,
                            branchId = state.branchId,
                            entryId = event.entryId,
                            versionId = event.versionId,
                            eventKey = event.eventKey,
                            category = DevelopmentCategory.BELIEF,
                            changeState = DevelopmentChangeState.FORMING,
                            significance = analysis.significance,
                            targetTopicKey = topicKey,
                            targetTitle = domain.labelRu,
                            proposedContent = content,
                            proposedDelta = validation.clampedDelta,
                            justification = analysis.reasoningRu,
                            sourceType = event.sourceType,
                            domainOrKind = domain.id,
                            createdAt = event.timestampMs
                        )
                    } else {
                        val created = CharacterBelief(
                            userId = state.userId,
                            characterId = state.characterId,
                            branchId = state.branchId,
                            domain = domain,
                            topicKey = topicKey,
                            content = content,
                            strength = (26 + validation.clampedDelta).coerceIn(15, 85),
                            confidence = (0.45f + analysis.reliability * 0.35f).coerceIn(0.2f, 0.95f),
                            source = event.sourceType,
                            changeState = DevelopmentChangeState.FORMING,
                            sourceEventKeys = listOf(event.eventKey),
                            createdAt = event.timestampMs,
                            updatedAt = event.timestampMs
                        )
                        beliefs += created
                        overallState = DevelopmentChangeState.FORMING
                        appliedHistory += CharacterDevelopmentHistory.record(
                            state, event, DevelopmentCategory.BELIEF, null, domain.labelRu,
                            DevelopmentChangeState.FORMING, analysis.significance.level,
                            "Отсутствовало", "${created.content} (${created.strength}%)",
                            analysis.reasoningRu, event.sourceType, true
                        )
                    }
                }
            } else {
                val existingPolarity = CharacterDevelopmentAnalyzer.detectPolarity(existing.content.lowercase())
                val matchesExisting = existingPolarity == 0 || existingPolarity == analysis.polarity
                val isRegressionToPrior = !matchesExisting && !existing.priorContent.isNullOrBlank() &&
                    CharacterDevelopmentAnalyzer.detectPolarity(existing.priorContent.lowercase()) == analysis.polarity

                val nextChangeState = when {
                    isRegressionToPrior -> DevelopmentChangeState.REGRESSION
                    matchesExisting && existing.strength >= 60 -> DevelopmentChangeState.CONSOLIDATION
                    matchesExisting -> DevelopmentChangeState.GRADUAL_CHANGE
                    analysis.significance == ExperienceSignificance.ORDINARY -> DevelopmentChangeState.DOUBT
                    analysis.significance == ExperienceSignificance.TURNING_POINT && existing.strength <= 35 -> DevelopmentChangeState.ABANDONMENT
                    else -> DevelopmentChangeState.GRADUAL_CHANGE
                }

                val signedDelta = when {
                    matchesExisting -> maxOf(4, maxStep / 2)
                    nextChangeState == DevelopmentChangeState.DOUBT -> -maxOf(3, maxStep / 3)
                    else -> -maxOf(6, maxStep)
                }

                val validation = CharacterDevelopmentValidator.validateMutation(
                    category = DevelopmentCategory.BELIEF,
                    significance = analysis.significance,
                    changeState = nextChangeState,
                    proposedDelta = signedDelta,
                    isLocked = existing.isLocked,
                    isCoreTraitAttempt = false,
                    hasSkillEvidence = false,
                    automationMode = mode,
                    sourceType = event.sourceType,
                    core = state.core,
                    proposedText = event.content
                )

                if (!validation.allowed) {
                    rejectedReasons += validation.reasonRu
                } else if (validation.requiresManualApproval) {
                    val proposedText = when (nextChangeState) {
                        DevelopmentChangeState.REGRESSION -> existing.priorContent ?: synthesizeBeliefText(domain, analysis.polarity, event.content)
                        DevelopmentChangeState.ABANDONMENT -> synthesizeBeliefText(domain, analysis.polarity, event.content)
                        else -> existing.content
                    }
                    queuedProposals += DevelopmentChangeProposal(
                        userId = state.userId,
                        characterId = state.characterId,
                        branchId = state.branchId,
                        entryId = event.entryId,
                        versionId = event.versionId,
                        eventKey = event.eventKey,
                        category = DevelopmentCategory.BELIEF,
                        changeState = nextChangeState,
                        significance = analysis.significance,
                        targetTopicKey = existing.topicKey,
                        targetTitle = domain.labelRu,
                        proposedContent = proposedText,
                        proposedDelta = validation.clampedDelta,
                        justification = analysis.reasoningRu,
                        sourceType = event.sourceType,
                        domainOrKind = domain.id,
                        createdAt = event.timestampMs
                    )
                } else {
                    val before = "${existing.content} (${existing.strength}%, ${existing.changeState.labelRu})"
                    val newStrength = (existing.strength + validation.clampedDelta).coerceIn(5, 100)

                    // Allow contradictory beliefs to coexist when opposing strong evidence arrives
                    val spawnContradictory = !matchesExisting &&
                        analysis.significance.level >= 3 &&
                        nextChangeState !in setOf(DevelopmentChangeState.ABANDONMENT, DevelopmentChangeState.REGRESSION) &&
                        existing.strength >= 40

                    val updatedExisting = when (nextChangeState) {
                        DevelopmentChangeState.REGRESSION -> existing.copy(
                            priorContent = existing.content,
                            content = existing.priorContent ?: synthesizeBeliefText(domain, analysis.polarity, event.content),
                            strength = (existing.strength + abs(validation.clampedDelta) / 2).coerceIn(30, 90),
                            changeState = DevelopmentChangeState.REGRESSION,
                            isContradictoryActive = false,
                            sourceEventKeys = (existing.sourceEventKeys + event.eventKey).distinct(),
                            updatedAt = event.timestampMs
                        )
                        DevelopmentChangeState.ABANDONMENT -> existing.copy(
                            strength = newStrength.coerceAtMost(20),
                            changeState = DevelopmentChangeState.ABANDONMENT,
                            isContradictoryActive = false,
                            sourceEventKeys = (existing.sourceEventKeys + event.eventKey).distinct(),
                            updatedAt = event.timestampMs
                        )
                        else -> existing.copy(
                            strength = newStrength,
                            confidence = (existing.confidence + if (matchesExisting) 0.05f else -0.04f).coerceIn(0.15f, 0.99f),
                            changeState = nextChangeState,
                            isContradictoryActive = existing.isContradictoryActive || spawnContradictory,
                            sourceEventKeys = (existing.sourceEventKeys + event.eventKey).distinct(),
                            updatedAt = event.timestampMs
                        )
                    }
                    beliefs[matchingIdx] = updatedExisting
                    overallState = nextChangeState
                    appliedHistory += CharacterDevelopmentHistory.record(
                        state, event, DevelopmentCategory.BELIEF, existing.id, domain.labelRu,
                        nextChangeState, analysis.significance.level,
                        before, "${updatedExisting.content} (${updatedExisting.strength}%, ${updatedExisting.changeState.labelRu})",
                        analysis.reasoningRu, event.sourceType, true
                    )

                    if (spawnContradictory) {
                        val altText = synthesizeBeliefText(domain, analysis.polarity, event.content)
                        val alreadyAlt = beliefs.any {
                            it.id != existing.id && it.domain == domain &&
                                CharacterDevelopmentAnalyzer.detectPolarity(it.content.lowercase()) == analysis.polarity
                        }
                        if (!alreadyAlt) {
                            val altBelief = CharacterBelief(
                                userId = state.userId,
                                characterId = state.characterId,
                                branchId = state.branchId,
                                domain = domain,
                                topicKey = "${existing.topicKey}:counter_${analysis.polarity}",
                                content = altText,
                                priorContent = existing.content,
                                strength = (28 + abs(validation.clampedDelta) / 2).coerceIn(20, 72),
                                confidence = (0.4f + analysis.reliability * 0.25f).coerceIn(0.2f, 0.85f),
                                source = event.sourceType,
                                changeState = DevelopmentChangeState.FORMING,
                                isContradictoryActive = true,
                                contradictoryWithId = existing.id.takeIf { it > 0L },
                                sourceEventKeys = listOf(event.eventKey),
                                createdAt = event.timestampMs,
                                updatedAt = event.timestampMs
                            )
                            beliefs += altBelief
                        }

                        // Record matching internal conflict so tension persists until resolved
                        val conflictKey = CharacterDevelopmentAnalyzer.canonicalTopicKey(DevelopmentCategory.CONFLICT, "${existing.topicKey}_vs_$altText")
                        if (conflicts.none { !it.isResolved && it.topicKey == conflictKey }) {
                            conflicts += CharacterInternalConflict(
                                userId = state.userId,
                                characterId = state.characterId,
                                branchId = state.branchId,
                                kind = ConflictKind.BELIEF_VS_BELIEF,
                                topicKey = conflictKey,
                                title = "Противоречивые убеждения (${domain.labelRu})",
                                sideA = existing.content.take(120),
                                sideB = altText.take(120),
                                tension = (45 + analysis.significance.level * 9).coerceIn(30, 95),
                                sourceEventKeys = listOf(event.eventKey),
                                createdAt = event.timestampMs,
                                updatedAt = event.timestampMs
                            )
                            appliedHistory += CharacterDevelopmentHistory.record(
                                state, event, DevelopmentCategory.CONFLICT, null,
                                "Противоречивые убеждения (${domain.labelRu})",
                                DevelopmentChangeState.DOUBT, analysis.significance.level,
                                "Единая позиция", "Открыт внутренний конфликт",
                                "Новый опыт противоречит прежнему убеждению: ${analysis.reasoningRu}",
                                event.sourceType, true
                            )
                        }
                    }
                }
            }
        }

        // 5. Value priority shift on major / turning-point events (protected by default in AUTO_PROTECTED)
        if (analysis.significance.level >= 4 && values.isNotEmpty() && analysis.polarity != 0) {
            val targetValIdx = values.indexOfFirst { !it.isLocked }
            if (targetValIdx >= 0) {
                val targetVal = values[targetValIdx]
                val delta = if (analysis.polarity > 0) 8 else -8
                val validation = CharacterDevelopmentValidator.validateMutation(
                    category = DevelopmentCategory.VALUE,
                    significance = analysis.significance,
                    changeState = DevelopmentChangeState.GRADUAL_CHANGE,
                    proposedDelta = delta,
                    isLocked = targetVal.isLocked,
                    isCoreTraitAttempt = false,
                    hasSkillEvidence = false,
                    automationMode = mode,
                    sourceType = event.sourceType,
                    core = state.core,
                    proposedText = event.content
                )
                if (validation.allowed && validation.requiresManualApproval) {
                    queuedProposals += DevelopmentChangeProposal(
                        userId = state.userId,
                        characterId = state.characterId,
                        branchId = state.branchId,
                        entryId = event.entryId,
                        versionId = event.versionId,
                        eventKey = event.eventKey,
                        category = DevelopmentCategory.VALUE,
                        changeState = DevelopmentChangeState.GRADUAL_CHANGE,
                        significance = analysis.significance,
                        targetTopicKey = targetVal.topicKey,
                        targetTitle = targetVal.title,
                        proposedContent = targetVal.title,
                        proposedDelta = validation.clampedDelta,
                        justification = analysis.reasoningRu,
                        sourceType = event.sourceType,
                        domainOrKind = targetVal.category.id,
                        createdAt = event.timestampMs
                    )
                } else if (validation.allowed) {
                    val newPriority = (targetVal.priority + validation.clampedDelta).coerceIn(10, 100)
                    values[targetValIdx] = targetVal.copy(
                        priority = newPriority,
                        conflictNote = event.content.take(120),
                        sourceEventKeys = (targetVal.sourceEventKeys + event.eventKey).distinct(),
                        updatedAt = event.timestampMs
                    )
                    overallState = DevelopmentChangeState.GRADUAL_CHANGE
                    appliedHistory += CharacterDevelopmentHistory.record(
                        state, event, DevelopmentCategory.VALUE, targetVal.id, targetVal.title,
                        DevelopmentChangeState.GRADUAL_CHANGE, analysis.significance.level,
                        "Приоритет ${targetVal.priority}%", "Приоритет $newPriority%",
                        analysis.reasoningRu, event.sourceType, true
                    )
                } else {
                    rejectedReasons += validation.reasonRu
                }
            }
        }

        val updatedState = state.copy(
            beliefs = beliefs,
            values = values,
            habits = habits,
            skills = skills,
            conflicts = conflicts,
            history = (appliedHistory + state.history).take(200),
            pendingProposals = (queuedProposals + state.pendingProposals).take(60),
            appliedEventKeys = state.appliedEventKeys + event.eventKey,
            updatedAt = event.timestampMs
        )

        return DevelopmentEvaluationResult(
            analysis = analysis,
            updatedState = updatedState,
            appliedHistory = appliedHistory,
            queuedProposals = queuedProposals,
            rejectedReasons = rejectedReasons,
            changeState = overallState
        )
    }

    /**
     * Applies a manually approved proposal to the state with full audit history.
     */
    fun applyApprovedProposal(
        state: CharacterDevelopmentState,
        proposal: DevelopmentChangeProposal,
        nowMs: Long = System.currentTimeMillis()
    ): CharacterDevelopmentState {
        var beliefs = state.beliefs.toMutableList()
        var values = state.values.toMutableList()
        var habits = state.habits.toMutableList()
        var skills = state.skills.toMutableList()
        val history = state.history.toMutableList()

        when (proposal.category) {
            DevelopmentCategory.BELIEF -> {
                val idx = beliefs.indexOfFirst { it.topicKey == proposal.targetTopicKey }
                if (idx >= 0) {
                    val b = beliefs[idx]
                    val nextStrength = (b.strength + proposal.proposedDelta).coerceIn(5, 100)
                    val updated = b.copy(
                        priorContent = if (proposal.proposedContent != b.content) b.content else b.priorContent,
                        content = proposal.proposedContent.ifBlank { b.content },
                        strength = nextStrength,
                        changeState = proposal.changeState,
                        sourceEventKeys = (b.sourceEventKeys + proposal.eventKey).distinct(),
                        updatedAt = nowMs
                    )
                    beliefs[idx] = updated
                    history.add(0, DevelopmentHistoryRecord(
                        userId = state.userId, characterId = state.characterId, branchId = state.branchId,
                        entryId = proposal.entryId, versionId = proposal.versionId, eventKey = proposal.eventKey,
                        category = DevelopmentCategory.BELIEF, elementId = b.id, elementLabel = b.domain.labelRu,
                        changeState = proposal.changeState, significanceLevel = proposal.significance.level,
                        beforeSummary = "${b.content} (${b.strength}%)", afterSummary = "${updated.content} (${updated.strength}%)",
                        reason = "Подтверждено пользователем: ${proposal.justification}",
                        sourceType = EventSourceType.MANUAL_USER, appliedAutomatically = false, timestampMs = nowMs
                    ))
                } else {
                    val created = CharacterBelief(
                        userId = state.userId, characterId = state.characterId, branchId = state.branchId,
                        domain = BeliefDomain.fromId(proposal.domainOrKind), topicKey = proposal.targetTopicKey,
                        content = proposal.proposedContent, strength = (30 + abs(proposal.proposedDelta)).coerceIn(15, 90),
                        confidence = 0.72f, source = proposal.sourceType, changeState = proposal.changeState,
                        sourceEventKeys = listOf(proposal.eventKey), createdAt = nowMs, updatedAt = nowMs
                    )
                    beliefs += created
                    history.add(0, DevelopmentHistoryRecord(
                        userId = state.userId, characterId = state.characterId, branchId = state.branchId,
                        entryId = proposal.entryId, versionId = proposal.versionId, eventKey = proposal.eventKey,
                        category = DevelopmentCategory.BELIEF, elementId = null, elementLabel = created.domain.labelRu,
                        changeState = proposal.changeState, significanceLevel = proposal.significance.level,
                        beforeSummary = "Отсутствовало", afterSummary = "${created.content} (${created.strength}%)",
                        reason = "Подтверждено пользователем: ${proposal.justification}",
                        sourceType = EventSourceType.MANUAL_USER, appliedAutomatically = false, timestampMs = nowMs
                    ))
                }
            }
            DevelopmentCategory.VALUE -> {
                val idx = values.indexOfFirst { it.topicKey == proposal.targetTopicKey }
                if (idx >= 0) {
                    val v = values[idx]
                    val nextP = (v.priority + proposal.proposedDelta).coerceIn(5, 100)
                    values[idx] = v.copy(priority = nextP, sourceEventKeys = (v.sourceEventKeys + proposal.eventKey).distinct(), updatedAt = nowMs)
                    history.add(0, DevelopmentHistoryRecord(
                        userId = state.userId, characterId = state.characterId, branchId = state.branchId,
                        entryId = proposal.entryId, versionId = proposal.versionId, eventKey = proposal.eventKey,
                        category = DevelopmentCategory.VALUE, elementId = v.id, elementLabel = v.title,
                        changeState = proposal.changeState, significanceLevel = proposal.significance.level,
                        beforeSummary = "${v.priority}%", afterSummary = "$nextP%",
                        reason = "Подтверждено пользователем: ${proposal.justification}",
                        sourceType = EventSourceType.MANUAL_USER, appliedAutomatically = false, timestampMs = nowMs
                    ))
                }
            }
            DevelopmentCategory.HABIT -> {
                val idx = habits.indexOfFirst { it.topicKey == proposal.targetTopicKey }
                if (idx >= 0) {
                    val h = habits[idx]
                    val nextS = (h.strength + proposal.proposedDelta).coerceIn(0, 100)
                    habits[idx] = h.copy(strength = nextS, status = if (nextS <= 10) HabitStatus.EXTINCT else HabitStatus.ACTIVE, updatedAt = nowMs)
                } else {
                    habits += CharacterHabit(
                        userId = state.userId, characterId = state.characterId, branchId = state.branchId,
                        kind = HabitKind.fromId(proposal.domainOrKind), topicKey = proposal.targetTopicKey,
                        description = proposal.proposedContent, strength = (25 + abs(proposal.proposedDelta)).coerceIn(10, 90),
                        status = HabitStatus.FORMING, sourceEventKeys = listOf(proposal.eventKey), createdAt = nowMs, updatedAt = nowMs
                    )
                }
            }
            DevelopmentCategory.SKILL -> {
                val idx = skills.indexOfFirst { it.topicKey == proposal.targetTopicKey }
                if (idx >= 0) {
                    val s = skills[idx]
                    skills[idx] = s.copy(proficiency = (s.proficiency + proposal.proposedDelta).coerceIn(0, 100), experienceCount = s.experienceCount + 1, updatedAt = nowMs)
                } else {
                    skills += CharacterSkill(
                        userId = state.userId, characterId = state.characterId, branchId = state.branchId,
                        domain = SkillDomain.fromId(proposal.domainOrKind), topicKey = proposal.targetTopicKey,
                        name = proposal.targetTitle, proficiency = (15 + abs(proposal.proposedDelta)).coerceIn(10, 85),
                        acquiredReason = proposal.justification, sourceEventKeys = listOf(proposal.eventKey), createdAt = nowMs, updatedAt = nowMs
                    )
                }
            }
            else -> Unit
        }

        val updatedProposals = state.pendingProposals.map {
            if (it.id == proposal.id && it.eventKey == proposal.eventKey) it.copy(status = ProposalStatus.APPROVED, decidedAt = nowMs) else it
        }
        return state.copy(
            beliefs = beliefs,
            values = values,
            habits = habits,
            skills = skills,
            history = history.take(200),
            pendingProposals = updatedProposals,
            updatedAt = nowMs
        )
    }

    private fun synthesizeBeliefText(domain: BeliefDomain, polarity: Int, rawEvent: String): String {
        val snippet = rawEvent.trim().take(80)
        return when (domain) {
            BeliefDomain.PEOPLE -> if (polarity < 0) "Доверие нужно заслужить делом, а не словами ($snippet)." else "Люди способны поддерживать и спасать в трудный момент ($snippet)."
            BeliefDomain.SELF -> if (polarity < 0) "Сомнения в собственных силах усилились ($snippet)." else "Появилась большая уверенность в своих решениях ($snippet)."
            BeliefDomain.JUSTICE -> if (polarity < 0) "Формальная справедливость не всегда защищает правых ($snippet)." else "Честность и ответственность имеют реальную цену ($snippet)."
            BeliefDomain.WORLD -> if (polarity < 0) "Мир опаснее и жёстче, чем казалось ранее ($snippet)." else "Даже в сложной ситуации можно найти опору ($snippet)."
            BeliefDomain.MORALITY -> if (polarity < 0) "Моральные границы становятся сложнее в реальной жизни ($snippet)." else "Соблюдение совести оправдывает риск ($snippet)."
            BeliefDomain.POLITICS_SOCIAL -> "Взгляды на общество скорректированы опытом ($snippet)."
        }
    }

    private fun maxOfByLevel(a: ExperienceSignificance, b: ExperienceSignificance): ExperienceSignificance =
        if (a.level >= b.level) a else b
}
