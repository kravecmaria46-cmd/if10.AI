package com.example

import com.example.data.ai.*
import com.example.data.backup.BackupSecretGuard
import com.example.data.backup.BackupValidationInput
import com.example.data.backup.UserBackupValidator
import com.example.data.local.CharacterEntity
import org.junit.Assert.*
import org.junit.Test

/**
 * Pure-Kotlin JVM unit tests covering Character Development scenarios 1–17 and 21–23,
 * plus consistency checks and backup v5 validator contracts.
 * Room persistence, MIGRATION_12_13, and full JSON export/restore round-trip are tested
 * in [CharacterDevelopmentRobolectricTest].
 */
class CharacterDevelopmentUnitTest {

    private fun sampleCharacter(
        id: Long = 10L,
        userId: Long = 1L,
        name: String = "Артём",
        personality: String = "Сдержанный, недоверчивый, ценит честь и долг",
        temperament: String = "флегматик",
        keyTraits: String = "осторожность, верность принципам, закрытость",
        backstory: String = "Вырос среди наёмников, привык проверять факты сам",
        fearsAndSecrets: String = "Боится предательства близких"
    ) = CharacterEntity(
        id = id,
        userId = userId,
        name = name,
        personality = personality,
        temperament = temperament,
        keyTraits = keyTraits,
        backstory = backstory,
        fearsAndSecrets = fearsAndSecrets
    )

    private fun fullyAutoState(
        character: CharacterEntity = sampleCharacter(),
        branchId: Long = 0L
    ): CharacterDevelopmentState {
        val seeded = CharacterDevelopmentEngine.seedInitialState(
            userId = character.userId,
            character = character,
            branchId = branchId,
            nowMs = 1_000L
        )
        return seeded.copy(
            settings = seeded.settings.copy(
                automationMode = DevelopmentAutomationMode.FULLY_AUTO,
                eventSensitivity = 0.70f,
                consolidationSpeed = 0.65f
            )
        )
    }

    // 1. Initial profile creation
    @Test
    fun scenario01_initialProfileCreationFromCharacterCard() {
        val ch = sampleCharacter()
        val state = CharacterDevelopmentEngine.seedInitialState(ch.userId, ch, nowMs = 100L)

        assertEquals(ch.name, state.core.name)
        assertTrue(state.core.stableTraits.isNotEmpty())
        assertTrue("Expected distrust baseline belief", state.beliefs.any { it.domain == BeliefDomain.PEOPLE && it.isBaseline })
        assertTrue("Expected honor/duty baseline value", state.values.any { it.category == ValueCategory.MORAL_PRINCIPLE && it.isBaseline })
        assertTrue("Must never invent fake skills on seed", state.skills.isEmpty())
        assertTrue("Must never invent fake habits on seed", state.habits.isEmpty())
        assertEquals(1, state.history.size)
        assertEquals(DevelopmentCategory.CORE, state.history.first().category)
    }

    // 2. Preservation of core traits
    @Test
    fun scenario02_coreTraitsRemainProtectedFromMutation() {
        val state = fullyAutoState()
        val coreBefore = state.core.copy()

        val blocked = CharacterDevelopmentValidator.validateMutation(
            category = DevelopmentCategory.CORE,
            significance = ExperienceSignificance.TURNING_POINT,
            changeState = DevelopmentChangeState.ABANDONMENT,
            proposedDelta = -25,
            isLocked = false,
            isCoreTraitAttempt = true,
            hasSkillEvidence = false,
            automationMode = DevelopmentAutomationMode.FULLY_AUTO,
            sourceType = EventSourceType.DIRECT_EXPERIENCE,
            core = state.core,
            proposedText = "полностью забыть темперамент"
        )
        assertFalse(blocked.allowed)

        val result = CharacterDevelopmentEngine.processEvent(
            state,
            DevelopmentEventInput(
                userId = state.userId,
                characterId = state.characterId,
                eventKey = "ev_major_betrayal",
                content = "Он предал меня и разрушил наш план, украв важные данные",
                sourceType = EventSourceType.DIRECT_EXPERIENCE,
                relationshipDeltaAbs = 30,
                emotionalIntensity = 0.9f
            )
        )
        assertEquals(coreBefore, result.updatedState.core)
    }

    // 3. New belief formation
    @Test
    fun scenario03_newBeliefFormationFromMeaningfulExperience() {
        val neutralChar = sampleCharacter(
            personality = "Спокойный наблюдатель",
            keyTraits = "любознательность",
            fearsAndSecrets = ""
        )
        val state = fullyAutoState(neutralChar)
        assertTrue(state.beliefs.isEmpty())

        val result = CharacterDevelopmentEngine.processEvent(
            state,
            DevelopmentEventInput(
                userId = state.userId,
                characterId = state.characterId,
                eventKey = "ev_justice_1",
                content = "Закон и справедливость оказались важнее личной выгоды: он признал правду перед всеми",
                sourceType = EventSourceType.DIRECT_EXPERIENCE,
                relationshipDeltaAbs = 18,
                emotionalIntensity = 0.7f
            )
        )
        assertTrue("Expected newly formed belief", result.updatedState.beliefs.isNotEmpty())
        assertTrue(result.appliedHistory.any { it.category == DevelopmentCategory.BELIEF && it.changeState == DevelopmentChangeState.FORMING })
    }

    // 4. Gradual belief change (velocity capped, non-instantaneous)
    @Test
    fun scenario04_gradualBeliefChangeRespectsStepCap() {
        val state = fullyAutoState()
        val initialBelief = state.beliefs.first { it.domain == BeliefDomain.PEOPLE }
        val startStrength = initialBelief.strength

        val result = CharacterDevelopmentEngine.processEvent(
            state,
            DevelopmentEventInput(
                userId = state.userId,
                characterId = state.characterId,
                eventKey = "ev_help_1",
                content = "Новый союзник помог и защитил меня в опасный момент, проявив честность",
                sourceType = EventSourceType.DIRECT_EXPERIENCE,
                relationshipDeltaAbs = 15,
                emotionalIntensity = 0.6f
            )
        )
        val updated = result.updatedState.beliefs.first { it.topicKey == initialBelief.topicKey }
        val delta = kotlin.math.abs(updated.strength - startStrength)
        assertTrue("Belief should change gradually, not stay frozen or jump to 0/100 (delta=$delta)", delta in 1..32)
        assertNotEquals(0, updated.strength)
        assertNotEquals(100, updated.strength)
    }

    // 5. Belief consolidation
    @Test
    fun scenario05_beliefConsolidationOnConfirmingExperience() {
        val state = fullyAutoState()
        val initial = state.beliefs.first { it.domain == BeliefDomain.PEOPLE }
        val result = CharacterDevelopmentEngine.processEvent(
            state,
            DevelopmentEventInput(
                userId = state.userId,
                characterId = state.characterId,
                eventKey = "ev_confirm_distrust",
                content = "Человек снова солгал и обманул, подтвердив моё недоверие к людям",
                sourceType = EventSourceType.DIRECT_EXPERIENCE,
                relationshipDeltaAbs = 18,
                emotionalIntensity = 0.7f
            )
        )
        val updated = result.updatedState.beliefs.first { it.topicKey == initial.topicKey }
        assertTrue("Strength should increase on confirming evidence", updated.strength > initial.strength)
        assertEquals(DevelopmentChangeState.CONSOLIDATION, updated.changeState)
    }

    // 6. Regression back to old belief
    @Test
    fun scenario06_regressionToPriorBelief() {
        val base = fullyAutoState()
        val modifiedBelief = base.beliefs.first { it.domain == BeliefDomain.PEOPLE }.copy(
            content = "Людям можно доверять, они способны быть верными друзьями.",
            priorContent = "Людям нельзя доверять безоговорочно — сначала нужны поступки.",
            strength = 54,
            changeState = DevelopmentChangeState.GRADUAL_CHANGE
        )
        val state = base.copy(beliefs = listOf(modifiedBelief))

        val result = CharacterDevelopmentEngine.processEvent(
            state,
            DevelopmentEventInput(
                userId = state.userId,
                characterId = state.characterId,
                eventKey = "ev_regression_betrayal",
                content = "Мой близкий друг предал меня и солгал прямо в лицо",
                sourceType = EventSourceType.DIRECT_EXPERIENCE,
                relationshipDeltaAbs = 32,
                emotionalIntensity = 0.9f
            )
        )
        val updated = result.updatedState.beliefs.first { it.topicKey == modifiedBelief.topicKey }
        assertEquals(DevelopmentChangeState.REGRESSION, updated.changeState)
        assertTrue(updated.content.contains("нельзя доверять", ignoreCase = true))
    }

    // 7. Coexisting contradictory beliefs
    @Test
    fun scenario07_contradictoryBeliefsCanCoexist() {
        val state = fullyAutoState()
        val result = CharacterDevelopmentEngine.processEvent(
            state,
            DevelopmentEventInput(
                userId = state.userId,
                characterId = state.characterId,
                eventKey = "ev_contradict_trust",
                content = "Этот человек спас меня и рискнул жизнью, доказав искреннюю верность людям",
                sourceType = EventSourceType.DIRECT_EXPERIENCE,
                relationshipDeltaAbs = 30,
                emotionalIntensity = 0.9f
            )
        )
        val peopleBeliefs = result.updatedState.beliefs.filter { it.domain == BeliefDomain.PEOPLE }
        assertTrue("Expected both old and counter belief to coexist", peopleBeliefs.size >= 2)
        assertTrue(peopleBeliefs.any { it.isContradictoryActive })
    }

    // 8. Habit formation
    @Test
    fun scenario08_habitFormationFromRepeatedCue() {
        val state = fullyAutoState()
        val result = CharacterDevelopmentEngine.processEvent(
            state,
            DevelopmentEventInput(
                userId = state.userId,
                characterId = state.characterId,
                eventKey = "ev_habit_1",
                content = "Я привык каждый вечер проверять замки и пить чёрный чай перед сном",
                sourceType = EventSourceType.DIRECT_EXPERIENCE
            )
        )
        assertTrue("Expected formed habit", result.updatedState.habits.isNotEmpty())
        assertEquals(HabitStatus.FORMING, result.updatedState.habits.first().status)
        assertEquals(HabitKind.DAILY, result.updatedState.habits.first().kind)
    }

    // 9. Habit modification / weakening
    @Test
    fun scenario09_habitModificationAndReinforcement() {
        val state0 = fullyAutoState()
        val r1 = CharacterDevelopmentEngine.processEvent(
            state0,
            DevelopmentEventInput(
                userId = state0.userId,
                characterId = state0.characterId,
                eventKey = "ev_habit_mod_1",
                content = "Привык каждый вечер проверять замки и окна перед сном",
                sourceType = EventSourceType.DIRECT_EXPERIENCE
            )
        )
        val h1 = r1.updatedState.habits.first()

        val r2 = CharacterDevelopmentEngine.processEvent(
            r1.updatedState,
            DevelopmentEventInput(
                userId = state0.userId,
                characterId = state0.characterId,
                eventKey = "ev_habit_mod_2",
                content = "По привычке снова каждый вечер проверил замки и окна перед сном",
                sourceType = EventSourceType.DIRECT_EXPERIENCE
            )
        )
        val h2 = r2.updatedState.habits.first()
        assertTrue("Reinforced habit should grow stronger", h2.strength > h1.strength)
        assertTrue(h2.reinforcementCount >= 2)

        val r3 = CharacterDevelopmentEngine.processEvent(
            r2.updatedState,
            DevelopmentEventInput(
                userId = state0.userId,
                characterId = state0.characterId,
                eventKey = "ev_habit_mod_3",
                content = "Перестал проверять замки и окна перед сном, больше не делаю этого",
                sourceType = EventSourceType.DIRECT_EXPERIENCE
            )
        )
        val h3 = r3.updatedState.habits.first()
        assertTrue("Extinction cue should weaken habit", h3.strength < h2.strength)
        assertEquals(HabitStatus.WEAKENING, h3.status)
    }

    // 10. Skill acquisition with explicit practice
    @Test
    fun scenario10_skillAcquisitionRequiresExperienceOrPractice() {
        val state = fullyAutoState()
        val result = CharacterDevelopmentEngine.processEvent(
            state,
            DevelopmentEventInput(
                userId = state.userId,
                characterId = state.characterId,
                eventKey = "ev_skill_1",
                content = "Весь день тренировал первую помощь и успешно перевязал раненого товарища",
                sourceType = EventSourceType.DIRECT_EXPERIENCE,
                hasExplicitTrainingOrPractice = true
            )
        )
        assertTrue(result.updatedState.skills.isNotEmpty())
        assertEquals("Первая помощь", result.updatedState.skills.first().name)
        assertEquals(1, result.updatedState.skills.first().experienceCount)
    }

    // 11. No skill gain without experience
    @Test
    fun scenario11_noSkillGainWithoutExperienceEvidence() {
        val state = fullyAutoState()
        val result = CharacterDevelopmentEngine.processEvent(
            state,
            DevelopmentEventInput(
                userId = state.userId,
                characterId = state.characterId,
                eventKey = "ev_no_skill",
                content = "Мы просто обсудили погоду и упомянули, что медицина — интересная штука",
                sourceType = EventSourceType.DIALOGUE,
                hasExplicitTrainingOrPractice = false
            )
        )
        assertTrue("Must not gain skills without practice/experience", result.updatedState.skills.isEmpty())

        val guard = CharacterDevelopmentValidator.validateMutation(
            category = DevelopmentCategory.SKILL,
            significance = ExperienceSignificance.MAJOR,
            changeState = DevelopmentChangeState.FORMING,
            proposedDelta = 15,
            isLocked = false,
            isCoreTraitAttempt = false,
            hasSkillEvidence = false,
            automationMode = DevelopmentAutomationMode.FULLY_AUTO,
            sourceType = EventSourceType.DIALOGUE,
            core = state.core,
            proposedText = "Хирургия"
        )
        assertFalse(guard.allowed)
    }

    // 12. Internal conflict formation
    @Test
    fun scenario12_internalConflictFormationOnContradictoryEvidenceOrRefusal() {
        val state = fullyAutoState()
        val result = CharacterDevelopmentEngine.processEvent(
            state,
            DevelopmentEventInput(
                userId = state.userId,
                characterId = state.characterId,
                eventKey = "ev_conflict_1",
                content = "Он спас меня и рискнул жизнью, но я всё равно не верю и отказываюсь принять это о людях",
                sourceType = EventSourceType.DIRECT_EXPERIENCE,
                relationshipDeltaAbs = 28,
                emotionalIntensity = 0.85f
            )
        )
        assertTrue("Expected internal conflict record", result.updatedState.conflicts.isNotEmpty())
        assertTrue(result.updatedState.conflicts.any { !it.isResolved && it.tension >= 40 })
    }

    // 13. No change from insignificant events
    @Test
    fun scenario13_insignificantEventsCauseNoPersonalityDrift() {
        val state = fullyAutoState()
        val result = CharacterDevelopmentEngine.processEvent(
            state,
            DevelopmentEventInput(
                userId = state.userId,
                characterId = state.characterId,
                eventKey = "ev_trivial_hi",
                content = "Привет!",
                userMessage = "Привет!",
                sourceType = EventSourceType.DIALOGUE,
                emotionalIntensity = 0.1f
            )
        )
        assertEquals(ExperienceSignificance.TRIVIAL, result.analysis.significance)
        assertEquals(DevelopmentChangeState.NO_CHANGE, result.changeState)
        assertEquals(state.beliefs, result.updatedState.beliefs)
        assertEquals(state.values, result.updatedState.values)
        assertEquals(state.habits, result.updatedState.habits)
        assertEquals(state.skills, result.updatedState.skills)
        assertTrue(result.appliedHistory.isEmpty())
    }

    // 14. Duplicate event protection
    @Test
    fun scenario14_duplicateEventIsIgnored() {
        val state = fullyAutoState()
        val event = DevelopmentEventInput(
            userId = state.userId,
            characterId = state.characterId,
            eventKey = "ev_dup_001",
            content = "Он предал меня и украл важные данные",
            sourceType = EventSourceType.DIRECT_EXPERIENCE,
            relationshipDeltaAbs = 25,
            emotionalIntensity = 0.8f
        )
        val first = CharacterDevelopmentEngine.processEvent(state, event)
        assertTrue(first.appliedHistory.isNotEmpty())

        val second = CharacterDevelopmentEngine.processEvent(first.updatedState, event)
        assertTrue(second.analysis.isDuplicate)
        assertTrue(second.appliedHistory.isEmpty())
        assertEquals(first.updatedState.beliefs, second.updatedState.beliefs)
    }

    // 15. Character isolation
    @Test
    fun scenario15_characterIsolationRejectsMismatchedCharacterEvent() {
        val stateA = fullyAutoState(sampleCharacter(id = 10L, name = "Артём"))
        val stateB = fullyAutoState(sampleCharacter(id = 20L, name = "Елена"))

        val evForA = DevelopmentEventInput(
            userId = 1L,
            characterId = 10L,
            eventKey = "ev_iso_char",
            content = "Предал меня и солгал перед всеми",
            sourceType = EventSourceType.DIRECT_EXPERIENCE,
            relationshipDeltaAbs = 26
        )
        val resB = CharacterDevelopmentEngine.processEvent(stateB, evForA)
        assertEquals(DevelopmentChangeState.NO_CHANGE, resB.changeState)
        assertEquals(stateB.beliefs, resB.updatedState.beliefs)
        assertTrue(resB.rejectedReasons.isNotEmpty())

        val resA = CharacterDevelopmentEngine.processEvent(stateA, evForA)
        assertNotEquals(DevelopmentChangeState.NO_CHANGE, resA.changeState)
    }

    // 16. Dialogue branch isolation
    @Test
    fun scenario16_branchIsolationRejectsMismatchedBranchEvent() {
        val mainBranch = fullyAutoState(branchId = 0L)
        val altBranch = fullyAutoState(branchId = 42L)

        val evBranch42 = DevelopmentEventInput(
            userId = 1L,
            characterId = 10L,
            branchId = 42L,
            eventKey = "ev_branch_42",
            content = "Спас меня и рискнул жизнью ради чести и людей",
            sourceType = EventSourceType.DIRECT_EXPERIENCE,
            relationshipDeltaAbs = 30
        )
        val mainRes = CharacterDevelopmentEngine.processEvent(mainBranch, evBranch42)
        assertEquals(DevelopmentChangeState.NO_CHANGE, mainRes.changeState)
        assertEquals(mainBranch.beliefs, mainRes.updatedState.beliefs)

        val altRes = CharacterDevelopmentEngine.processEvent(altBranch, evBranch42)
        assertNotEquals(DevelopmentChangeState.NO_CHANGE, altRes.changeState)
    }

    // 17. Cancellation of unconfirmed changes
    @Test
    fun scenario17_unconfirmedOrCancelledEventsNeverMutateState() {
        val state = fullyAutoState()
        val unconfirmed = DevelopmentEventInput(
            userId = state.userId,
            characterId = state.characterId,
            eventKey = "ev_unconfirmed",
            content = "Он предал меня и всё разрушил",
            sourceType = EventSourceType.DIRECT_EXPERIENCE,
            isConfirmed = false,
            relationshipDeltaAbs = 35
        )
        val cancelled = unconfirmed.copy(
            eventKey = "ev_cancelled",
            isConfirmed = true,
            isCancelledOrRejected = true
        )
        val r1 = CharacterDevelopmentEngine.processEvent(state, unconfirmed)
        val r2 = CharacterDevelopmentEngine.processEvent(state, cancelled)
        assertEquals(DevelopmentChangeState.NO_CHANGE, r1.changeState)
        assertEquals(DevelopmentChangeState.NO_CHANGE, r2.changeState)
        assertEquals(state.beliefs, r1.updatedState.beliefs)
        assertEquals(state.beliefs, r2.updatedState.beliefs)
        assertTrue(r1.updatedState.appliedEventKeys.isEmpty())
        assertTrue(r2.updatedState.appliedEventKeys.isEmpty())
    }

    // 20 (pure validator slice). Backup v5 validation and v1..v4 compatibility
    @Test
    fun scenario20_backupValidatorV5AndLegacyCompatibility() {
        assertEquals(5, BackupSecretGuard.FORMAT_VERSION)
        val validV5 = BackupValidationInput(
            format = BackupSecretGuard.FORMAT_NAME,
            version = 5,
            allFieldNames = listOf("format", "version", "characters", "characterDevelopmentProfiles", "characterBeliefs"),
            characterIds = listOf(10L),
            branchIds = listOf(7L),
            chatIds = listOf(100L),
            devProfileCharRefs = listOf(10L),
            devBeliefCharRefs = listOf(10L),
            devBeliefBranchRefs = listOf(7L),
            devEventCharRefs = listOf(10L),
            devEventBranchRefs = listOf(0L),
            devEventEntryRefs = listOf(100L),
            devMetricBoundsValid = true
        )
        assertTrue(UserBackupValidator.validate(validV5).isValid)

        // Broken ref and out-of-bounds rejected before transaction
        assertFalse(UserBackupValidator.validate(validV5.copy(devBeliefCharRefs = listOf(999L))).isValid)
        assertFalse(UserBackupValidator.validate(validV5.copy(devBeliefBranchRefs = listOf(999L))).isValid)
        assertFalse(UserBackupValidator.validate(validV5.copy(devEventEntryRefs = listOf(999L))).isValid)
        assertFalse(UserBackupValidator.validate(validV5.copy(devMetricBoundsValid = false)).isValid)

        // Legacy v4 backup without Character Development arrays still passes
        val legacyV4 = validV5.copy(
            version = 4,
            devProfileCharRefs = emptyList(),
            devBeliefCharRefs = emptyList(),
            devBeliefBranchRefs = emptyList(),
            devEventCharRefs = emptyList(),
            devEventBranchRefs = emptyList(),
            devEventEntryRefs = emptyList()
        )
        assertTrue(UserBackupValidator.validate(legacyV4).isValid)
    }

    // 21. Personality development passed into Context Manager 2.0
    @Test
    fun scenario21_developmentStatePassedIntoContextManager2() {
        val ch = sampleCharacter()
        val dev = fullyAutoState(ch).copy(
            skills = listOf(
                CharacterSkill(
                    userId = 1L, characterId = ch.id, domain = SkillDomain.PROFESSIONAL,
                    topicKey = "skill:first_aid", name = "Первая помощь", proficiency = 55
                )
            ),
            habits = listOf(
                CharacterHabit(
                    userId = 1L, characterId = ch.id, kind = HabitKind.DAILY,
                    topicKey = "habit:locks", description = "Проверяет замки перед сном", strength = 68, status = HabitStatus.ACTIVE
                )
            )
        )
        val assembled = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L,
                speaker = ch,
                currentUserMessage = "Как ты себя чувствуешь сегодня?",
                developmentState = dev,
                budgetProfile = ModelBudgetProfile.resolve(isLocal = false)
            )
        )
        assertTrue(assembled.systemPrompt.contains("ДОЛГОСРОЧНОЕ РАЗВИТИЕ ЛИЧНОСТИ"))
        assertTrue(assembled.systemPrompt.contains("Первая помощь"))
        assertTrue(assembled.systemPrompt.contains("Проверяет замки перед сном"))
    }

    // 22. Cloud model compatibility (full development block + anti-hallucination guardrail)
    @Test
    fun scenario22_cloudModelReceivesFullDevelopmentPrompt() {
        val state = fullyAutoState().copy(
            skills = listOf(
                CharacterSkill(
                    userId = 1L, characterId = 10L, domain = SkillDomain.SOCIAL,
                    topicKey = "skill:neg", name = "Переговоры", proficiency = 62
                )
            )
        )
        val full = CharacterDevelopmentPrompt.buildPromptBlock(state, compactForLocal = false)
        assertTrue(full.contains("ДОЛГОСРОЧНОЕ РАЗВИТИЕ ЛИЧНОСТИ"))
        assertTrue(full.contains("Исходное личностное ядро"))
        assertTrue(full.contains("Переговоры"))
        assertTrue(full.contains("НЕ объявляй мгновенную перемену характера"))

        val assembled = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L,
                speaker = sampleCharacter(),
                currentUserMessage = "Расскажи о себе.",
                developmentState = state,
                compactNarrativeForLocal = false,
                budgetProfile = ModelBudgetProfile.resolve(isLocal = false)
            )
        )
        assertTrue(assembled.systemPrompt.contains("ДОЛГОСРОЧНОЕ РАЗВИТИЕ ЛИЧНОСТИ"))
    }

    // 23. Local model compatibility (compact prompt budget, strictly smaller than cloud)
    @Test
    fun scenario23_localModelReceivesCompactDevelopmentPrompt() {
        val state = fullyAutoState().copy(
            skills = listOf(
                CharacterSkill(
                    userId = 1L, characterId = 10L, domain = SkillDomain.SOCIAL,
                    topicKey = "skill:neg", name = "Переговоры", proficiency = 62
                )
            ),
            conflicts = listOf(
                CharacterInternalConflict(
                    userId = 1L, characterId = 10L, kind = ConflictKind.VALUE_VS_VALUE,
                    topicKey = "conflict:duty", title = "Долг vs Свобода",
                    sideA = "Честь", sideB = "Свобода", tension = 70
                )
            )
        )
        val cloudPrompt = CharacterDevelopmentPrompt.buildPromptBlock(state, compactForLocal = false)
        val localPrompt = CharacterDevelopmentPrompt.buildPromptBlock(state, compactForLocal = true)

        assertTrue(localPrompt.contains("РАЗВИТИЕ ЛИЧНОСТИ (актуально):"))
        assertTrue(localPrompt.contains("Переговоры"))
        assertTrue(
            "Local prompt (${localPrompt.length}) should be shorter than cloud (${cloudPrompt.length})",
            localPrompt.length < cloudPrompt.length
        )

        val assembledLocal = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L,
                speaker = sampleCharacter(),
                currentUserMessage = "Привет.",
                developmentState = state,
                compactNarrativeForLocal = true,
                budgetProfile = ModelBudgetProfile.resolve(isLocal = true)
            )
        )
        assertTrue(assembledLocal.systemPrompt.contains("РАЗВИТИЕ ЛИЧНОСТИ (актуально):"))
    }

    // Bonus: Consistency validator catches unbacked skill mastery & locked belief drift
    @Test
    fun bonus_consistencyValidatorChecksDevelopmentState() {
        val ch = sampleCharacter(backstory = "Работал курьером")
        val state = fullyAutoState(ch).copy(
            beliefs = listOf(
                CharacterBelief(
                    userId = 1L, characterId = ch.id, domain = BeliefDomain.PEOPLE,
                    topicKey = "belief:people_trust", content = "Людям нельзя доверять.",
                    strength = 80, isLocked = true, changeState = DevelopmentChangeState.CONSOLIDATION
                )
            )
        )
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                character = ch,
                candidateResponse = "Я мастерски взломал банковский сейф и больше не верю в старые правила, теперь я совсем другой человек.",
                developmentState = state
            )
        )
        assertTrue(report.findings.any { it.code == "development_unbacked_skill" })
        assertTrue(report.findings.any { it.code == "development_locked_belief_drift" })
    }
}
