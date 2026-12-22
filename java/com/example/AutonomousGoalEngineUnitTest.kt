package com.example

import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.ai.AutonomousGoalEngine
import com.example.data.ai.CharacterConsistencyChecker
import com.example.data.ai.ConsistencyIssueType
import com.example.data.ai.ConsolidationDecision
import com.example.data.ai.ContextTag
import com.example.data.ai.GoalCodec
import com.example.data.ai.GoalConflictType
import com.example.data.ai.GoalEpistemicOrigin
import com.example.data.ai.GoalHorizon
import com.example.data.ai.GoalLayer
import com.example.data.ai.GoalMemoryBridge
import com.example.data.ai.GoalMemorySignal
import com.example.data.ai.GoalPromptFormatter
import com.example.data.ai.GoalSecrecyLevel
import com.example.data.ai.GoalStatus
import com.example.data.ai.GoalTurnSignal
import com.example.data.ai.GroupGoalCoordinator
import com.example.data.ai.GroupGoalRelationType
import com.example.data.ai.HybridAiRepository
import com.example.data.ai.LlmCallResponse
import com.example.data.ai.MemoryConsolidator
import com.example.data.ai.MemoryReliability
import com.example.data.ai.MemoryType2
import com.example.data.ai.PromptBuilder
import com.example.data.ai.RelationshipEngine
import com.example.data.ai.ScenePresenceTracker
import com.example.data.ai.UnifiedMessage
import com.example.data.ai.UnifiedSequenceExecutor
import com.example.data.backup.BackupEntityKeys
import com.example.data.backup.BackupSecretGuard
import com.example.data.backup.BackupValidationInput
import com.example.data.backup.UserBackupValidator
import com.example.data.local.AppDatabase
import com.example.data.local.CharacterEmotionEntity
import com.example.data.local.CharacterEntity
import com.example.data.local.CharacterGoalEntity
import com.example.data.local.CharacterRelationshipEntity
import com.example.data.local.MemoryEntity
import com.example.data.local.PersonaEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

/**
 * Pure-JVM behavioral tests for Stage 3: Autonomous Character Goals.
 * Covers all 24 required scenarios covering individualized goal formation,
 * wish vs goal distinction, multi-horizon planning, cognitive layers,
 * bounded lifecycle, multi-factor priority & conflict resolution, group secrecy/dynamics,
 * MemoryEngine2 & Relationship isolation, user-agency safety, Room migration 10->11,
 * v4 backup validation, cross-provider prompt parity, and stream-cancellation safety.
 */
class AutonomousGoalEngineUnitTest {

    private fun makeCharacter(
        id: Long,
        name: String,
        role: String? = null,
        personality: String? = null,
        backstory: String? = null,
        goals: String? = null,
        fearsAndSecrets: String? = null,
        keyTraits: String? = null
    ) = CharacterEntity(
        id = id,
        userId = 1L,
        name = name,
        role = role,
        personality = personality,
        backstory = backstory,
        goals = goals,
        fearsAndSecrets = fearsAndSecrets,
        keyTraits = keyTraits
    )

    private fun fakeLlmResponse(text: String) = LlmCallResponse(
        text = text,
        providerName = "TestProvider",
        modelName = "test-model",
        usedFallback = false,
        promptTokens = 100,
        completionTokens = 40,
        estimatedCostUsd = 0.0,
        durationMs = 20L
    )

    // 1. Two characters with identical role generate distinct individualized goals (zero role stereotyping)
    @Test
    fun scenario01_identicalRoleGeneratesDistinctGoalsWithoutRoleStereotype() {
        val guardA = makeCharacter(
            id = 1L,
            name = "Кассиан",
            role = "Рыцарь ордена",
            goals = "Найти пропавшую сестру в северных горах; Скрывать ранение от командира",
            fearsAndSecrets = "Скрывает тяжелое ранение"
        )
        val guardB = makeCharacter(
            id = 2L,
            name = "Ролан",
            role = "Рыцарь ордена",
            goals = "Доказать невиновность осужденного друга в суде",
            backstory = "Предан честности, никогда не отступает от фактов"
        )
        val bareGuardC = makeCharacter(
            id = 3L,
            name = "Марк",
            role = "Рыцарь ордена",
            goals = null,
            backstory = "Недавно заступил на пост"
        )

        val goalsA = AutonomousGoalEngine.generateInitialGoals(1L, guardA, nowMs = 1000L)
        val goalsB = AutonomousGoalEngine.generateInitialGoals(1L, guardB, nowMs = 1000L)
        val goalsC = AutonomousGoalEngine.generateInitialGoals(1L, bareGuardC, nowMs = 1000L)

        assertTrue(goalsA.isNotEmpty())
        assertTrue(goalsB.isNotEmpty())
        assertNotEquals(goalsA.map { it.title }, goalsB.map { it.title })
        assertTrue("Identical role without personal grounding must yield zero stereotyped goals", goalsC.isEmpty())
    }

    // 2. Explicit character core goals dominate over passive labels
    @Test
    fun scenario02_explicitCharacterGoalsGroundOriginAndMotivation() {
        val scholar = makeCharacter(
            id = 4L,
            name = "Лина",
            role = "Архивариус",
            personality = "осторожная, аналитическая, не доверяет первому слову",
            goals = "Расшифровать зашифрованный дневник отца"
        )
        val goals = AutonomousGoalEngine.generateInitialGoals(1L, scholar, nowMs = 2000L)
        assertEquals(1, goals.size)
        val g = goals.first()
        assertEquals(GoalEpistemicOrigin.USER_DEFINED.id, g.epistemicOrigin)
        assertTrue(g.title.contains("Расшифровать"))
        assertTrue(g.currentIntention.isNotBlank())
    }

    // 3. Passive wishes, dreams, and fears NEVER become ACTIVE goals
    @Test
    fun scenario03_passiveWishesDreamsAndFearsNeverBecomeActiveGoals() {
        val dreamer = makeCharacter(
            id = 5L,
            name = "Мира",
            goals = "Мечтаю однажды увидеть океан; Хотелось бы жить в тишине; Боюсь остаться одна"
        )
        assertTrue(AutonomousGoalEngine.isPassiveWishDreamOrFear("Мечтаю однажды увидеть океан"))
        assertTrue(AutonomousGoalEngine.isPassiveWishDreamOrFear("Хотелось бы жить в тишине"))
        assertTrue(AutonomousGoalEngine.isPassiveWishDreamOrFear("Боюсь остаться одна"))

        val generated = AutonomousGoalEngine.generateInitialGoals(1L, dreamer, nowMs = 3000L)
        assertTrue("Passive wishes/fears must not generate ACTIVE goals, got: $generated", generated.isEmpty())

        val dynamic = AutonomousGoalEngine.formGoalFromExperience(
            userId = 1L,
            character = dreamer,
            existingGoals = emptyList(),
            signal = GoalTurnSignal(
                eventKey = "chat:1:u",
                speakerName = dreamer.name,
                actorIsUser = false,
                messageText = "Мечтаю, чтобы когда-нибудь настала весна.",
                timestampMs = 3100L
            )
        )
        assertNull(dynamic)
    }

    // 4. Multi-horizon separation: SHORT_TERM vs MEDIUM_TERM vs LONG_TERM
    @Test
    fun scenario04_multiHorizonGoalsAreProperlySeparated() {
        val hero = makeCharacter(
            id = 6L,
            name = "Эрик",
            goals = "Срочно найти ключ от камеры сегодня; Убедить кузнеца починить компас; Восстановить честь семьи за годы"
        )
        val goals = AutonomousGoalEngine.generateInitialGoals(1L, hero, nowMs = 4000L)
        assertEquals(3, goals.size)
        val horizons = goals.map { GoalHorizon.fromId(it.timeHorizon) }.toSet()
        assertTrue(GoalHorizon.SHORT_TERM in horizons)
        assertTrue(GoalHorizon.MEDIUM_TERM in horizons)
        assertTrue(GoalHorizon.LONG_TERM in horizons)

        val shortGoal = goals.first { GoalHorizon.fromId(it.timeHorizon) == GoalHorizon.SHORT_TERM }
        val longGoal = goals.first { GoalHorizon.fromId(it.timeHorizon) == GoalHorizon.LONG_TERM }
        assertTrue(shortGoal.urgency > longGoal.urgency)
    }

    // 5. Character without active goals stays legitimately empty
    @Test
    fun scenario05_zeroActiveGoalsIsLegitimate() {
        val peaceful = makeCharacter(
            id = 7L,
            name = "Олег",
            role = "Пекарь",
            personality = "спокойный и доброжелательный",
            backstory = "Печет хлеб в тихом квартале"
        )
        val goals = AutonomousGoalEngine.generateInitialGoals(1L, peaceful, nowMs = 5000L)
        assertTrue(goals.isEmpty())

        val eval = AutonomousGoalEngine.GoalPriorityPlanner.evaluatePriorities(goals, peaceful)
        assertNull(eval.selectedFocus)

        val block = GoalPromptFormatter.buildPromptBlock(peaceful, goals, eval)
        assertEquals("", block)
    }

    // 6. Strict cognitive separation: GOAL vs INTENTION vs REALIZED_ACTION
    @Test
    fun scenario06_goalIntentionAndRealizedActionRemainDistinct() {
        val char = makeCharacter(id = 8L, name = "Алиса", goals = "Вернуть украденный артефакт")
        val goal = AutonomousGoalEngine.generateInitialGoals(1L, char, nowMs = 6000L).first().copy(id = 80L)

        val priority = AutonomousGoalEngine.GoalPriorityPlanner.evaluatePriorities(listOf(goal), char)
        assertNotNull(priority.selectedFocus)
        assertEquals(GoalLayer.INTENTION, priority.selectedFocus!!.layer)

        val promptBlock = GoalPromptFormatter.buildPromptBlock(char, listOf(goal), priority)
        assertTrue(promptBlock.contains("ЕЩЁ НЕ свершившийся факт"))
        assertTrue(promptBlock.contains("Намерение ≠ выполненное действие"))

        // Mere future intention statement must NEVER mark goal as COMPLETED
        val evalAfterIntent = AutonomousGoalEngine.evaluateTurnLifecycle(
            character = char,
            goals = listOf(goal),
            signal = GoalTurnSignal(
                eventKey = "chat:10:b",
                speakerName = char.name,
                actorIsUser = false,
                messageText = "Я планирую завтра вернуть украденный артефакт.",
                timestampMs = 6100L
            )
        )
        val after = evalAfterIntent.updatedGoals.first()
        assertEquals(GoalStatus.ACTIVE.id, after.status)
        assertEquals(0, after.progress)
    }

    // 7. Mentioning, wishing, or failing to act NEVER completes a goal; only realized completion does
    @Test
    fun scenario07_mentioningOrNegatingGoalNeverCompletesIt() {
        val char = makeCharacter(id = 9L, name = "Дарья")
        val goal = CharacterGoalEntity(
            id = 90L,
            userId = 1L,
            characterId = char.id,
            title = "Найти ключ от башни",
            description = "Найти ключ от башни и открыть проход",
            status = GoalStatus.ACTIVE.id,
            progress = 20
        )

        val falseCompletionPhrases = listOf(
            "Если бы я нашла ключ от башни...",
            "Я не нашла ключ от башни.",
            "Я хочу найти ключ от башни.",
            "Мы разговариваем про ключ от башни."
        )
        falseCompletionPhrases.forEachIndexed { idx, phrase ->
            val res = AutonomousGoalEngine.evaluateTurnLifecycle(
                character = char,
                goals = listOf(goal),
                signal = GoalTurnSignal("chat:mention:$idx", char.name, false, phrase, 7000L + idx)
            )
            assertNotEquals(
                "Phrase '$phrase' must NOT complete goal",
                GoalStatus.COMPLETED.id,
                res.updatedGoals.first().status
            )
        }

        val realOutcome = AutonomousGoalEngine.evaluateTurnLifecycle(
            character = char,
            goals = listOf(goal),
            signal = GoalTurnSignal(
                eventKey = "chat:real:1",
                speakerName = char.name,
                actorIsUser = false,
                messageText = "Наконец нашла ключ от башни и передала его в руки хранителя!",
                timestampMs = 7500L
            )
        )
        val completed = realOutcome.updatedGoals.first()
        assertEquals(GoalStatus.COMPLETED.id, completed.status)
        assertEquals(100, completed.progress)
    }

    // 8. Pause preserves progress and prevents auto-execution or focus selection
    @Test
    fun scenario08_pausePreservesProgressAndDisablesAutoExecution() {
        val char = makeCharacter(id = 10L, name = "Борис")
        val activeGoal = CharacterGoalEntity(
            id = 100L,
            userId = 1L,
            characterId = char.id,
            title = "Собрать доказательства",
            description = "Собрать доказательства вины советника",
            importance = 9,
            urgency = 8,
            progress = 45,
            status = GoalStatus.ACTIVE.id
        )

        val paused = AutonomousGoalEngine.applyManualAction(
            goal = activeGoal,
            newStatus = GoalStatus.PAUSED,
            reason = "Пауза пользователем",
            nowMs = 8000L
        )
        assertEquals(GoalStatus.PAUSED.id, paused.status)
        assertEquals(45, paused.progress)
        assertTrue(paused.isManualOverride)

        val priority = AutonomousGoalEngine.GoalPriorityPlanner.evaluatePriorities(listOf(paused), char)
        assertNull("Paused goal must never be selected for execution", priority.selectedFocus)

        val afterTurn = AutonomousGoalEngine.evaluateTurnLifecycle(
            character = char,
            goals = listOf(paused),
            signal = GoalTurnSignal(
                eventKey = "chat:paused:1",
                speakerName = char.name,
                actorIsUser = false,
                messageText = "Наконец собрал доказательства полностью и завершил дело!",
                timestampMs = 8100L
            )
        )
        assertEquals(GoalStatus.PAUSED.id, afterTurn.updatedGoals.first().status)
        assertEquals(45, afterTurn.updatedGoals.first().progress)
        assertTrue(afterTurn.changedGoalIds.isEmpty())
    }

    // 9. Obstacles block goal, and resolved obstacle unblocks goal cleanly
    @Test
    fun scenario09_obstaclesBlockAndResolutionUnblocksGoal() {
        val char = makeCharacter(id = 11L, name = "София")
        val goal = CharacterGoalEntity(
            id = 110L,
            userId = 1L,
            characterId = char.id,
            title = "Открыть дверь архива",
            description = "Проникнуть в архив и забрать список",
            status = GoalStatus.ACTIVE.id,
            progress = 10
        )

        val blockedRes = AutonomousGoalEngine.evaluateTurnLifecycle(
            character = char,
            goals = listOf(goal),
            signal = GoalTurnSignal(
                eventKey = "chat:obs:1",
                speakerName = char.name,
                actorIsUser = false,
                messageText = "Дверь архива заперта, нет ключа и стража перекрыла вход.",
                timestampMs = 9000L
            )
        )
        val blockedGoal = blockedRes.updatedGoals.first()
        assertEquals(GoalStatus.BLOCKED.id, blockedGoal.status)
        val obstacles = GoalCodec.decodeObstacles(blockedGoal.obstaclesJson)
        assertTrue(obstacles.any { !it.resolved })

        val unblockedRes = AutonomousGoalEngine.evaluateTurnLifecycle(
            character = char,
            goals = listOf(blockedGoal),
            signal = GoalTurnSignal(
                eventKey = "chat:obs:2",
                speakerName = char.name,
                actorIsUser = false,
                messageText = "Нашла ключ от архива и открыла дверь без шума.",
                timestampMs = 9200L
            )
        )
        val unblocked = unblockedRes.updatedGoals.first()
        assertEquals(GoalStatus.ACTIVE.id, unblocked.status)
        assertTrue(unblocked.progress > blockedGoal.progress)
        assertTrue(GoalCodec.decodeObstacles(unblocked.obstaclesJson).all { it.resolved })
    }

    // 10. Conflict between two active goals of the same character is detected
    @Test
    fun scenario10_intraGoalConflictBetweenTwoOwnGoalsDetected() {
        val char = makeCharacter(id = 12L, name = "Егор")
        val flee = CharacterGoalEntity(
            id = 121L,
            userId = 1L,
            characterId = char.id,
            title = "Сбежать из города ночью",
            description = "Уехать и скрыться как можно скорее",
            importance = 8,
            urgency = 7,
            status = GoalStatus.ACTIVE.id
        )
        val protect = CharacterGoalEntity(
            id = 122L,
            userId = 1L,
            characterId = char.id,
            title = "Остаться и защитить сестру",
            description = "Остаться рядом и не бросать семью",
            importance = 8,
            urgency = 7,
            status = GoalStatus.ACTIVE.id
        )

        val conflicts = AutonomousGoalEngine.GoalConflictResolver.detectAllConflicts(listOf(flee, protect), char)
        assertTrue(conflicts.any { it.type == GoalConflictType.INTRA_GOAL })

        val eval = AutonomousGoalEngine.GoalPriorityPlanner.evaluatePriorities(listOf(flee, protect), char)
        assertTrue(eval.activeConflicts.any { it.type == GoalConflictType.INTRA_GOAL })
    }

    // 11. Conflict with personal values/limits, obligations, and hostile relationships delays pursuit
    @Test
    fun scenario11_valueObligationAndRelationshipConflictsDetectedAndModulateScore() {
        val principled = makeCharacter(
            id = 13L,
            name = "Антон",
            personality = "честный, никогда не обманет друга, принципиальный",
            backstory = "Дал клятву защитить архив ценой жизни",
            keyTraits = "принцип: не обманывать союзников"
        )
        val hostileRel = RelationshipEngine.createBaseline(
            userId = 1L,
            characterId = principled.id,
            relationshipType = "враг",
            strength = 7,
            isManualOverride = false
        ).copy(trust = 12, resentment = 68)

        val shadyGoal = CharacterGoalEntity(
            id = 130L,
            userId = 1L,
            characterId = principled.id,
            title = "Договориться и нарушить клятву, обмануть союзников",
            description = "Обмануть союзников и договориться с врагом",
            importance = 8,
            urgency = 6,
            status = GoalStatus.ACTIVE.id
        )

        val eval = AutonomousGoalEngine.GoalPriorityPlanner.evaluatePriorities(
            goals = listOf(shadyGoal),
            character = principled,
            relationships = listOf(hostileRel)
        )
        assertTrue(eval.activeConflicts.any {
            it.type == GoalConflictType.VALUE_CONFLICT ||
                it.type == GoalConflictType.OBLIGATION_CONFLICT ||
                it.type == GoalConflictType.INTER_CHARACTER
        })
        assertTrue(eval.selectedFocus?.delayedDueToConflictOrRisk == true)
    }

    // 12. Emotional fear/risk & dependencies reorder priority instead of blindly picking max numeric importance
    @Test
    fun scenario12_fearRiskAndDependenciesOverrideRawNumericMaxImportance() {
        val cautious = makeCharacter(
            id = 14L,
            name = "Вера",
            personality = "осторожная и рассудительная"
        )
        val terrifiedEmotion = CharacterEmotionEntity(
            userId = 1L,
            characterId = cautious.id,
            fear = 88,
            fatigue = 20
        )

        val riskySecretGoal = CharacterGoalEntity(
            id = 141L,
            userId = 1L,
            characterId = cautious.id,
            title = "Тайно выкрасть печать из штаба",
            description = "Рискованная кража",
            importance = 9,
            urgency = 7,
            secrecyLevel = GoalSecrecyLevel.SECRET.id,
            risksJson = GoalCodec.encodeStringList(listOf("Высокий риск ареста")),
            status = GoalStatus.ACTIVE.id
        )
        val safeMediumGoal = CharacterGoalEntity(
            id = 142L,
            userId = 1L,
            characterId = cautious.id,
            title = "Проверить безопасный запас медикаментов",
            description = "Надёжный шаг поддержки",
            importance = 6,
            urgency = 8,
            secrecyLevel = GoalSecrecyLevel.PUBLIC.id,
            status = GoalStatus.ACTIVE.id
        )

        val eval = AutonomousGoalEngine.GoalPriorityPlanner.evaluatePriorities(
            goals = listOf(riskySecretGoal, safeMediumGoal),
            character = cautious,
            emotion = terrifiedEmotion
        )
        assertEquals(
            "High fear + risky secret must delay risky goal so safe practical goal takes immediate focus",
            safeMediumGoal.id,
            eval.selectedFocus?.goalId
        )
        val riskyPlan = eval.rankedPlans.first { it.goalId == riskySecretGoal.id }
        assertTrue(riskyPlan.delayedDueToConflictOrRisk)

        // Dependency test: dependent goal waits on incomplete prerequisite
        val depGoal = safeMediumGoal.copy(
            id = 143L,
            importance = 10,
            urgency = 10,
            dependencyGoalIdsCsv = "${riskySecretGoal.id}"
        )
        val depEval = AutonomousGoalEngine.GoalPriorityPlanner.evaluatePriorities(
            goals = listOf(riskySecretGoal, depGoal),
            character = cautious,
            emotion = null
        )
        val depPlan = depEval.rankedPlans.first { it.goalId == depGoal.id }
        assertEquals(riskySecretGoal.id, depPlan.waitingOnGoalId)
        assertTrue(depPlan.delayedDueToConflictOrRisk)
    }

    // 13. Group isolation: speaker B NEVER sees character A's SECRET goal
    @Test
    fun scenario13_groupIsolationNeverLeaksSecretGoalsToOtherSpeakers() {
        val alice = makeCharacter(id = 15L, name = "Алиса")
        val boris = makeCharacter(id = 16L, name = "Борис")
        val persona = PersonaEntity(id = 1L, userId = 1L, name = "Алекс")

        val aliceSecret = CharacterGoalEntity(
            id = 150L,
            userId = 1L,
            characterId = alice.id,
            title = "Тайно отравить вино советника",
            internalMotivation = "Месть за старое предательство",
            secrecyLevel = GoalSecrecyLevel.SECRET.id,
            status = GoalStatus.ACTIVE.id
        )
        val aliceSharedWithBoris = CharacterGoalEntity(
            id = 151L,
            userId = 1L,
            characterId = alice.id,
            title = "Найти запасной выход",
            secrecyLevel = GoalSecrecyLevel.PRIVATE_SHARED.id,
            knownByParticipantsCsv = "Борис",
            status = GoalStatus.ACTIVE.id
        )
        val aliceSuspected = CharacterGoalEntity(
            id = 152L,
            userId = 1L,
            characterId = alice.id,
            title = "Забрать карту архива",
            internalMotivation = "Секретный заказ гильдии",
            secrecyLevel = GoalSecrecyLevel.SECRET.id,
            suspectedByParticipantsCsv = "Борис",
            status = GoalStatus.ACTIVE.id
        )

        val visibleToBoris = GroupGoalCoordinator.filterVisibleForObserver(
            goalsOfTarget = listOf(aliceSecret, aliceSharedWithBoris, aliceSuspected),
            targetName = alice.name,
            observerName = boris.name,
            isOwner = false
        )
        assertFalse(visibleToBoris.any { it.contains("отравить") })
        assertTrue(visibleToBoris.any { it.contains("Найти запасной выход") })
        assertTrue(visibleToBoris.any { it.contains("[подозрение, не подтверждено]") })
        assertFalse("Suspicion must NEVER leak secret internal motivation", visibleToBoris.any { it.contains("заказ гильдии") })

        val promptForBoris = PromptBuilder.buildRoomSystemPrompt(
            character = boris,
            persona = persona,
            roomName = "Зал",
            roomDescription = "Переговоры",
            otherCharacters = listOf(alice),
            characterRelationsSummary = emptyList(),
            memories = emptyList(),
            roomSharedMemories = emptyList(),
            loreHints = emptyList(),
            allowNsfw = false,
            worldContext = null,
            emotionState = null,
            goalPromptContext = GoalPromptFormatter.buildPromptBlock(
                character = boris,
                goals = emptyList(),
                evaluation = AutonomousGoalEngine.GoalPriorityPlanner.evaluatePriorities(emptyList(), boris),
                groupVisibleOtherGoals = visibleToBoris
            )
        )
        assertFalse("Room system prompt for Boris must NEVER contain Alice's secret goal", promptForBoris.contains("отравить"))
    }

    // 14. Group cooperation with shared goal and different inner motives
    @Test
    fun scenario14_groupCooperationDistinguishesSameVsDifferentMotives() {
        val alice = makeCharacter(id = 17L, name = "Алиса")
        val boris = makeCharacter(id = 18L, name = "Борис")

        val gAlice = CharacterGoalEntity(
            id = 170L, userId = 1L, characterId = alice.id,
            title = "Открыть ворота крепости",
            internalMotivation = "Спасти пленного брата из темницы",
            secrecyLevel = GoalSecrecyLevel.PUBLIC.id,
            status = GoalStatus.ACTIVE.id
        )
        val gBorisDifferent = CharacterGoalEntity(
            id = 180L, userId = 1L, characterId = boris.id,
            title = "Открыть ворота крепости",
            internalMotivation = "Украсть золотой сундук в суматохе",
            secrecyLevel = GoalSecrecyLevel.PUBLIC.id,
            status = GoalStatus.ACTIVE.id
        )
        val gBorisSame = gBorisDifferent.copy(internalMotivation = "Спасти пленного брата из темницы")

        val diffDynamics = GroupGoalCoordinator.analyzeGroupDynamics(
            speaker = alice,
            speakerGoals = listOf(gAlice),
            otherParticipantsGoals = mapOf(boris to listOf(gBorisDifferent))
        )
        assertEquals(1, diffDynamics.size)
        assertEquals(GroupGoalRelationType.COOPERATION_DIFFERENT_MOTIVES, diffDynamics.first().relationType)

        val sameDynamics = GroupGoalCoordinator.analyzeGroupDynamics(
            speaker = alice,
            speakerGoals = listOf(gAlice),
            otherParticipantsGoals = mapOf(boris to listOf(gBorisSame))
        )
        assertEquals(1, sameDynamics.size)
        assertEquals(GroupGoalRelationType.COOPERATION_SHARED_MOTIVE, sameDynamics.first().relationType)
    }

    // 15. Group competition / opposing goals detected cleanly
    @Test
    fun scenario15_groupCompetitionBetweenConflictingCharactersDetected() {
        val alice = makeCharacter(id = 19L, name = "Алиса")
        val victor = makeCharacter(id = 20L, name = "Виктор")

        val gProtect = CharacterGoalEntity(
            id = 190L, userId = 1L, characterId = alice.id,
            title = "Защитить свидетеля от стражи",
            secrecyLevel = GoalSecrecyLevel.PUBLIC.id,
            status = GoalStatus.ACTIVE.id
        )
        val gExpose = CharacterGoalEntity(
            id = 200L, userId = 1L, characterId = victor.id,
            title = "Разоблачить и выдать свидетеля совету",
            secrecyLevel = GoalSecrecyLevel.KNOWN_IN_GROUP.id,
            status = GoalStatus.ACTIVE.id
        )

        val dynamics = GroupGoalCoordinator.analyzeGroupDynamics(
            speaker = alice,
            speakerGoals = listOf(gProtect),
            otherParticipantsGoals = mapOf(victor to listOf(gExpose))
        )
        assertTrue(dynamics.any { it.relationType == GroupGoalRelationType.COMPETITION_OR_CONFLICT })
    }

    // 16. Closed or unwitnessed scene NEVER mutates absent character's goals or secrecy
    @Test
    fun scenario16_closedAndUnwitnessedSceneEventsDoNotMutateGoals() {
        val absentChar = makeCharacter(id = 21L, name = "Кэрол")
        val goal = CharacterGoalEntity(
            id = 210L, userId = 1L, characterId = absentChar.id,
            title = "Скрывать дневник",
            secrecyLevel = GoalSecrecyLevel.SECRET.id,
            status = GoalStatus.ACTIVE.id,
            progress = 10
        )

        var sceneState = ScenePresenceTracker.startScene(roomId = 50L, nowMs = 10_000L)
        sceneState = ScenePresenceTracker.recordEnter(sceneState, "Алиса", 1L, 10_010L)
        // Close scene 1 and start scene 2 at 10_500L; Carol is NOT present
        sceneState = ScenePresenceTracker.endScene(sceneState, 10_400L, startNextScene = true)
        val present = ScenePresenceTracker.activeParticipants(sceneState, 10_600L)

        // Attempt with timestamp from closed scene OR absent character
        val closedSceneRes = AutonomousGoalEngine.evaluateTurnLifecycle(
            character = absentChar,
            goals = listOf(goal),
            signal = GoalTurnSignal(
                eventKey = "room:old:1",
                speakerName = "Алиса",
                actorIsUser = false,
                messageText = "Нашла дневник и полностью закрыла вопрос!",
                timestampMs = 10_200L,
                confirmedPresentNames = present,
                sceneStartedAtMs = sceneState.currentScene.startedAtMs
            )
        )
        assertTrue(closedSceneRes.changedGoalIds.isEmpty())
        assertEquals(GoalStatus.ACTIVE.id, closedSceneRes.updatedGoals.first().status)
        assertEquals(10, closedSceneRes.updatedGoals.first().progress)

        val absentRes = AutonomousGoalEngine.evaluateTurnLifecycle(
            character = absentChar,
            goals = listOf(goal),
            signal = GoalTurnSignal(
                eventKey = "room:new:1",
                speakerName = "Алиса",
                actorIsUser = false,
                messageText = "Уничтожила дневник — всё провалено!",
                timestampMs = 10_700L,
                confirmedPresentNames = present,
                sceneStartedAtMs = sceneState.currentScene.startedAtMs
            )
        )
        assertTrue(absentRes.changedGoalIds.isEmpty())
        assertEquals(GoalStatus.ACTIVE.id, absentRes.updatedGoals.first().status)
    }

    // 17. MemoryEngine2 integration keeps INTENTION as PROSPECTIVE/INFERRED and REALIZED_ACTION as EPISODIC/CONFIRMED
    @Test
    fun scenario17_memoryEngine2SeparatesIntentionFromConfirmedAction() {
        val alice = makeCharacter(id = 22L, name = "Алиса")
        val intentionSignal = GoalMemorySignal(
            goalId = 220L,
            eventType = "INTENTION_PLANNED",
            content = "Алиса планирует осмотреть библиотеку в поисках ключа",
            memoryType = MemoryType2.EPISODIC,
            reliability = MemoryReliability.EXPLICIT,
            contextTags = setOf(ContextTag.UNFINISHED_EVENT),
            importance = 0.65f,
            isPermanent = false,
            layer = GoalLayer.INTENTION
        )
        val realizedSignal = GoalMemorySignal(
            goalId = 220L,
            eventType = "GOAL_COMPLETED",
            content = "Цель «Найти ключ» выполнена: Алиса нашла ключ в архиве",
            memoryType = MemoryType2.EPISODIC,
            reliability = MemoryReliability.CONFIRMED,
            contextTags = setOf(ContextTag.SHARED_EXPERIENCE),
            importance = 0.82f,
            isPermanent = true,
            layer = GoalLayer.REALIZED_ACTION
        )

        val intentCand = GoalMemoryBridge.toMemoryCandidate(intentionSignal, alice, "Алекс", 11_000L)
        assertEquals(MemoryType2.PROSPECTIVE, intentCand.memoryType)
        assertEquals(MemoryReliability.INFERRED, intentCand.reliability)
        assertEquals("inferred", intentCand.perspective.sourceType)

        val factCand = GoalMemoryBridge.toMemoryCandidate(realizedSignal, alice, "Алекс", 11_500L)
        assertEquals(MemoryType2.EPISODIC, factCand.memoryType)
        assertEquals(MemoryReliability.CONFIRMED, factCand.reliability)
        assertEquals("character_experience", factCand.perspective.sourceType)

        val decision = MemoryConsolidator.decide(factCand, emptyList(), alice.id)
        assertEquals(ConsolidationDecision.Action.INSERT_NEW, decision.action)
    }

    // 18. Goals NEVER directly mutate RelationshipEngine metrics
    @Test
    fun scenario18_goalsNeverDirectlyMutateRelationshipMetrics() {
        val alice = makeCharacter(id = 23L, name = "Алиса")
        val persona = PersonaEntity(id = 1L, userId = 1L, name = "Алекс")
        val relBefore = RelationshipEngine.createBaseline(
            userId = 1L,
            characterId = alice.id,
            targetType = RelationshipEngine.TARGET_PERSONA,
            targetPersonaId = persona.id,
            relationshipType = "знакомые",
            strength = 4,
            isManualOverride = false
        )
        val trustBefore = relBefore.trust
        val relSnapshot = relBefore.copy()
        val goal = CharacterGoalEntity(
            id = 230L, userId = 1L, characterId = alice.id,
            title = "Завоевать доверие Алекс",
            status = GoalStatus.ACTIVE.id
        )

        // Running goal formation, priority planning, and lifecycle completion must NEVER touch relBefore
        val eval = AutonomousGoalEngine.evaluateTurnLifecycle(
            character = alice,
            goals = listOf(goal),
            signal = GoalTurnSignal("chat:50:b", alice.name, false, "Достигла цели — завоевала доверие Алекс!", 12_000L),
            relationships = listOf(relBefore)
        )
        assertEquals(GoalStatus.COMPLETED.id, eval.updatedGoals.first().status)
        assertEquals(trustBefore, relBefore.trust) // untouched baseline!
        assertEquals(relSnapshot, relBefore)

        // Structural contract verification: AutonomousGoalEngine source must not mutate relationships
        val engineFile = File("app/src/main/java/com/example/data/ai/AutonomousGoalEngine.kt").let {
            if (it.exists()) it else File("src/main/java/com/example/data/ai/AutonomousGoalEngine.kt")
        }
        assertTrue(engineFile.exists())
        val src = engineFile.readText()
        assertFalse("Goals engine must never invoke RelationshipUpdater", src.contains("RelationshipUpdater"))
        assertFalse("Goals engine must never call relationshipDao", src.contains("relationshipDao"))
    }

    // 19. User agency hijack and unperformed user actions are blocked cleanly
    @Test
    fun scenario19_userAgencyProtectedAgainstUnperformedActions() {
        val npc = makeCharacter(id = 24L, name = "Виктор", goals = "Получить ключ от игрока")
        val hijackReport = CharacterConsistencyChecker.evaluate(
            candidate = "*Ты уже согласился и передал мне ключ.* \"Спасибо!\"",
            character = npc
        )
        assertTrue(
            "CharacterConsistencyChecker must catch unperformed user consent/handover claim",
            hijackReport.issues.any { it.type == ConsistencyIssueType.USER_AGENCY_HIJACK }
        )

        // Goal cannot complete from user's conditional wish or unrelated user turn
        val goal = CharacterGoalEntity(
            id = 240L, userId = 1L, characterId = npc.id,
            title = "Получить ключ от игрока",
            description = "Забрать ключ у собеседника",
            affectedParticipantsJson = GoalCodec.encodeStringList(listOf("Алекс")),
            status = GoalStatus.ACTIVE.id
        )
        val userConditional = AutonomousGoalEngine.evaluateTurnLifecycle(
            character = npc,
            goals = listOf(goal),
            signal = GoalTurnSignal("chat:user:1", "Алекс", true, "Я подумаю, может быть передал бы тебе ключ.", 13_000L)
        )
        assertEquals(GoalStatus.ACTIVE.id, userConditional.updatedGoals.first().status)
    }

    // 20. Manual override priority prevents automatic lifecycle overwrite
    @Test
    fun scenario20_manualOverrideProtectsGoalFromAutomaticLifecycleOverwrite() {
        val char = makeCharacter(id = 25L, name = "Елена")
        val goal = CharacterGoalEntity(
            id = 250L, userId = 1L, characterId = char.id,
            title = "Найти архив",
            importance = 9,
            progress = 30,
            status = GoalStatus.ACTIVE.id
        )
        val manualTuned = AutonomousGoalEngine.applyManualAction(
            goal = goal,
            newImportance = 10,
            manualOverride = true,
            reason = "Приоритет закреплён пользователем",
            nowMs = 14_000L
        )
        assertTrue(manualTuned.isManualOverride)
        assertEquals(10, manualTuned.importance)

        val autoEval = AutonomousGoalEngine.evaluateTurnLifecycle(
            character = char,
            goals = listOf(manualTuned),
            signal = GoalTurnSignal(
                eventKey = "chat:auto:99",
                speakerName = char.name,
                actorIsUser = false,
                messageText = "Провалила поиски архива, всё уничтожено!",
                timestampMs = 14_100L
            )
        )
        assertEquals(GoalStatus.ACTIVE.id, autoEval.updatedGoals.first().status)
        assertEquals(10, autoEval.updatedGoals.first().importance)
        assertEquals(30, autoEval.updatedGoals.first().progress)
        assertTrue(autoEval.changedGoalIds.isEmpty())
    }

    // 21. Room migration 10 -> 11 creates character_goals table & indices without altering legacy tables
    @Test
    fun scenario21_roomMigration10To11ExecutesCleanlyAndPreservesExistingSchema() {
        val sqlStatements = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            when (method.name) {
                "execSQL" -> {
                    (args?.firstOrNull() as? String)?.let { sqlStatements += it }
                    null
                }
                "isOpen" -> true
                else -> null
            }
        } as SupportSQLiteDatabase

        AppDatabase.MIGRATION_10_11.migrate(dbProxy)

        assertTrue(sqlStatements.any { it.contains("CREATE TABLE IF NOT EXISTS `character_goals`") })
        assertTrue(sqlStatements.any { it.contains("`isManualOverride` INTEGER NOT NULL") })
        assertTrue(sqlStatements.any { it.contains("CREATE INDEX IF NOT EXISTS `index_character_goals_userId_characterId`") })
        assertTrue(sqlStatements.any { it.contains("CREATE INDEX IF NOT EXISTS `index_character_goals_userId_characterId_status`") })
        assertFalse(sqlStatements.any { it.contains("DROP TABLE") })
    }

    // 22. Backup v4 validation supports goals, dependency refs, metric bounds, and v1..v3 backward compatibility
    @Test
    fun scenario22_backupV4SupportsGoalsValidationAndLegacyCompatibility() {
        assertTrue(BackupSecretGuard.FORMAT_VERSION >= 4)
        val baseInput = BackupValidationInput(
            format = BackupSecretGuard.FORMAT_NAME,
            version = 4,
            allFieldNames = listOf("format", "version", "ownerHintHash", "characters", "characterGoals"),
            ownerHintHash = BackupSecretGuard.computeOwnerHintHash("tester"),
            targetUsername = "tester",
            characterIds = listOf(100L),
            goalIds = listOf(700L, 701L),
            goalCharRefs = listOf(100L, 100L),
            goalDependencyRefs = listOf(700L),
            goalMetricBoundsValid = true
        )
        val valid = UserBackupValidator.validate(baseInput)
        assertTrue("Expected valid v4 backup, got: ${valid.errors}", valid.isValid)

        // Legacy v3 backup without characterGoals remains valid
        val legacyV3 = UserBackupValidator.validate(
            baseInput.copy(version = 3, goalIds = emptyList(), goalCharRefs = emptyList(), goalDependencyRefs = emptyList())
        )
        assertTrue(legacyV3.isValid)

        // Broken goal -> character ref & broken dependency & out-of-range metrics rejected pre-write
        val badCharRef = UserBackupValidator.validate(baseInput.copy(goalCharRefs = listOf(999L)))
        assertFalse(badCharRef.isValid)
        assertTrue(badCharRef.errors.any { it.contains("characterGoals -> characters") })

        val badDepRef = UserBackupValidator.validate(baseInput.copy(goalDependencyRefs = listOf(999L)))
        assertFalse(badDepRef.isValid)
        assertTrue(badDepRef.errors.any { it.contains("dependencyGoalIdsCsv") })

        val badBounds = UserBackupValidator.validate(baseInput.copy(goalMetricBoundsValid = false))
        assertFalse(badBounds.isValid)

        assertNotEquals(
            BackupEntityKeys.goal(100L, "Найти ключ", 1000L),
            BackupEntityKeys.goal(101L, "Найти ключ", 1000L)
        )
    }

    // 23. Cross-provider parity: Cloud and Local prompts both carry goalPromptContext cleanly
    @Test
    fun scenario23_crossProviderParityDeliversGoalsInCloudAndLocalModes() = runBlocking {
        val repo = HybridAiRepository()
        val alice = makeCharacter(id = 26L, name = "Алиса", goals = "Вернуть украденный документ")
        val boris = makeCharacter(id = 27L, name = "Борис")
        val persona = PersonaEntity(id = 1L, userId = 1L, name = "Алекс")
        val goal = AutonomousGoalEngine.generateInitialGoals(1L, alice, nowMs = 15_000L).first().copy(id = 260L)
        val eval = AutonomousGoalEngine.GoalPriorityPlanner.evaluatePriorities(listOf(goal), alice)

        val cloudBlock = GoalPromptFormatter.buildPromptBlock(alice, listOf(goal), eval, compactForLocal = false)
        val localBlock = GoalPromptFormatter.buildPromptBlock(alice, listOf(goal), eval, compactForLocal = true)

        val capturedPrompts = mutableListOf<String>()
        val exec: UnifiedSequenceExecutor = { _, messages, _, _, _ ->
            capturedPrompts += messages.first { it.role == "system" }.content
            fakeLlmResponse("*Алиса кивнула.* \"Давайте обсудим детали.\"")
        }

        // 1:1 Cloud chat
        repo.executeChatReplySequence(
            character = alice, persona = persona, history = emptyList(),
            memories = emptyList(), loreHints = emptyList(), userMessage = "Привет.",
            mode = "roleplay", temperature = 0.7f, maxTokens = 200,
            compactNarrativeForLocal = false,
            goalPromptContext = cloudBlock,
            executor = exec
        )
        // 1:1 Local chat
        repo.executeChatReplySequence(
            character = alice, persona = persona, history = emptyList(),
            memories = emptyList(), loreHints = emptyList(), userMessage = "Привет.",
            mode = "roleplay", temperature = 0.7f, maxTokens = 200,
            compactNarrativeForLocal = true,
            goalPromptContext = localBlock,
            executor = exec
        )
        // Group Room chat
        repo.executeRoomReplySequence(
            character = alice, persona = persona, roomName = "Зал", roomDescription = "Встреча",
            recentMessages = emptyList(), memories = emptyList(), otherCharacters = listOf(boris),
            userMessage = "Что скажешь?", compactNarrativeForLocal = true,
            goalPromptContext = localBlock, executor = exec
        )

        assertEquals(3, capturedPrompts.size)
        capturedPrompts.forEach { sys ->
            assertTrue("System prompt must carry character goal title", sys.contains("Вернуть украденный документ"))
            assertTrue("System prompt must preserve intention vs realized boundary", sys.contains("ЕЩЁ НЕ свершившийся факт"))
            assertTrue("System prompt must guard user agency", sys.contains("ЗАПРЕЩЕНО приписывать пользователю"))
        }
    }

    // 24. Streaming cancellation and partial stream exceptions NEVER mutate goal lifecycle
    @Test
    fun scenario24_cancellationAndPartialStreamNeverMutateGoals() = runBlocking {
        val repo = HybridAiRepository()
        val char = makeCharacter(id = 28L, name = "Кира", goals = "Найти ключ")
        val persona = PersonaEntity(id = 1L, userId = 1L, name = "Алекс")
        try {
            repo.executeChatReplySequence(
                character = char, persona = persona, history = emptyList(),
                memories = emptyList(), loreHints = emptyList(), userMessage = "Где ключ?",
                mode = "roleplay", temperature = 0.7f, maxTokens = 200,
                executor = { _, _, _, _, _ -> throw CancellationException("stream cancelled") }
            )
            fail("Expected CancellationException to propagate cleanly")
        } catch (_: CancellationException) {
            // Expected propagation
        }

        val repoFile = File("app/src/main/java/com/example/data/repository/HygRepository.kt").let {
            if (it.exists()) it else File("src/main/java/com/example/data/repository/HygRepository.kt")
        }
        assertTrue(repoFile.exists())
        val src = repoFile.readText()
        val sendIdx = src.indexOf("suspend fun sendChatMessage(")
        val partialCatchIdx = src.indexOf("} catch (e: PartialStreamException)", sendIdx)
        val nextCatchIdx = src.indexOf("} catch (e: Exception)", partialCatchIdx)
        val goalApplyIdx = src.indexOf("applyChatGoalLifecycle(", sendIdx)
        assertTrue(sendIdx > 0 && partialCatchIdx > sendIdx && goalApplyIdx > nextCatchIdx)
        val partialBlock = src.substring(partialCatchIdx, nextCatchIdx)
        assertFalse("Partial stream handler must never advance goal lifecycle", partialBlock.contains("applyChatGoalLifecycle"))
        assertTrue(partialBlock.contains("return ChatTurnOutcome("))
    }
}
