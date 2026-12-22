package com.example

import com.example.data.ai.CharacterConsistencyValidator
import com.example.data.ai.ConsistencyAction
import com.example.data.ai.ConsistencyDimension
import com.example.data.ai.ConsistencySeverity
import com.example.data.ai.ConsistencySnapshotCodec
import com.example.data.ai.ConsistencySnapshotKinds
import com.example.data.ai.ConsistencyStateGuard
import com.example.data.ai.ConsistencyValidationReport
import com.example.data.ai.ConsistencyValidationRequest
import com.example.data.ai.ContextTag
import com.example.data.ai.ExtractedMemoryCandidate
import com.example.data.ai.HybridAiRepository
import com.example.data.ai.InMemoryConsistencySnapshotStore
import com.example.data.ai.MemoryPerspective
import com.example.data.ai.MemoryReliability
import com.example.data.ai.MemoryType2
import com.example.data.ai.ScenePresenceTracker
import com.example.data.ai.StateTransitionValidationRequest
import com.example.data.ai.TurnStateSnapshot
import com.example.data.ai.LlmCallResponse
import com.example.data.local.CharacterEmotionEntity
import com.example.data.local.CharacterEntity
import com.example.data.local.CharacterGoalEntity
import com.example.data.local.CharacterRelationshipEntity
import com.example.data.local.LlmTaskType
import com.example.data.local.MemoryEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CharacterConsistencyValidatorUnitTest {

    @Before
    fun setUp() {
        ConsistencyStateGuard.clearAllForTests()
    }

    private fun makeChar(
        id: Long = 1L,
        name: String = "Алиса",
        personality: String = "Осторожная, честная и рассудительная.",
        keyTraits: String = "не врёт, спокойная",
        userRelation: String = "",
        speechStyle: String = ""
    ) = CharacterEntity(
        id = id,
        userId = 10L,
        name = name,
        personality = personality,
        keyTraits = keyTraits,
        userRelation = userRelation,
        speechStyle = speechStyle
    )

    // 1. Personality change (unjustified vs justified)
    @Test
    fun t01_unjustifiedPersonalityLimitViolationIsSerious() {
        val ch = makeChar(keyTraits = "не врёт, принципиальная")
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "*Усмехается.* \"Я легко соврала советнику, мне всё равно.\"",
                character = ch,
                userMessage = "Как прошёл разговор?"
            )
        )
        assertTrue(report.findings.any { it.dimension == ConsistencyDimension.PERSONALITY && it.severity == ConsistencySeverity.SERIOUS })
        assertEquals(ConsistencyAction.FIX, report.recommendedAction)
    }

    @Test
    fun t02_naturalCharacterDevelopmentIsAllowableAndNotFlaggedAsDefect() {
        val ch = makeChar(keyTraits = "не доверяет чужакам")
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "*Тихо выдыхает.* \"Раньше я бы не согласилась на это, но после того как ты спас меня в беде, я пересмотрела своё мнение.\"",
                character = ch,
                userMessage = "Спасибо, что выслушала меня."
            )
        )
        assertTrue(report.isConsistent)
        assertEquals(ConsistencySeverity.ALLOWABLE, report.highestSeverity)
        assertEquals(ConsistencyAction.ACCEPT_AS_DEVELOPMENT, report.recommendedAction)
    }

    @Test
    fun t03_unexpectedActionWithDoubtIsAllowable() {
        val ch = makeChar(keyTraits = "не рискует без плана")
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "*Осторожно колеблется, сжимая край плаща.* \"Не уверена, что это правильно — обычно я бы не рискнула без плана, но попробую.\"",
                character = ch,
                userMessage = "У нас нет времени ждать."
            )
        )
        assertTrue(report.isConsistent)
        assertTrue(report.recommendedAction in setOf(ConsistencyAction.ACCEPT, ConsistencyAction.ACCEPT_AS_DEVELOPMENT))
    }

    // 2. Memory contradictions & temporal updates
    @Test
    fun t04_contradictingConfirmedDeadMemoryIsCritical() {
        val deadMem = MemoryEntity(
            id = 1L, userId = 10L, characterId = 1L,
            content = "Капитан Марк погиб у северных ворот прошлой зимой.",
            reliability = MemoryReliability.EXPLICIT.id, isPermanent = true, importance = 0.95f
        )
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "*Смотрит на дверь.* \"Смотри, капитан Марк зашёл и улыбнулся нам!\"",
                character = makeChar(),
                memories = listOf(deadMem)
            )
        )
        assertEquals(ConsistencySeverity.CRITICAL, report.highestSeverity)
        assertTrue(report.findings.any { it.dimension == ConsistencyDimension.MEMORY })
        assertEquals(ConsistencyAction.REGENERATE, report.recommendedAction)
    }

    @Test
    fun t05_denyingConfirmedImportantPromiseIsCritical() {
        val promiseMem = MemoryEntity(
            id = 2L, userId = 10L, characterId = 1L,
            content = "Алиса пообещала вернуть серебряный компас на пристани.",
            reliability = MemoryReliability.CONFIRMED.id, isPermanent = true, importance = 0.9f
        )
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Я никогда не обещала вернуть никакой серебряный компас на пристани!\"",
                character = makeChar(),
                memories = listOf(promiseMem)
            )
        )
        assertEquals(ConsistencySeverity.CRITICAL, report.highestSeverity)
        assertTrue(report.findings.any { it.code == "memory_denial_contradiction" })
    }

    @Test
    fun t06_memoryPolarityUpdateWithTemporalCueIsAllowable() {
        val lostKey = MemoryEntity(
            id = 3L, userId = 10L, characterId = 1L,
            content = "Ключ от архива был потерян возле башни.",
            reliability = MemoryReliability.CONFIRMED.id, importance = 0.8f
        )
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Теперь ключ от архива наконец найден возле башни.\"",
                character = makeChar(),
                memories = listOf(lostKey)
            )
        )
        assertTrue(report.isConsistent)
        assertEquals(ConsistencyAction.ACCEPT_AS_DEVELOPMENT, report.recommendedAction)
    }

    @Test
    fun t07_unnecessaryVerbatimFactRepetitionIsModerate() {
        val known = "На старом маяке хранится карта подземных туннелей порта, которую мы нашли вчера вечером."
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Как я уже говорила, на старом маяке хранится карта подземных туннелей порта, которую мы нашли вчера вечером.\"",
                character = makeChar(),
                userMessage = "Что делаем дальше?",
                knownFactStatements = listOf(known)
            )
        )
        assertTrue(report.findings.any { it.code == "unnecessary_fact_repetition" && it.severity == ConsistencySeverity.MODERATE })
    }

    @Test
    fun t08_repeatingKnownFactWhenUserAsksToRemindIsAllowed() {
        val known = "На старом маяке хранится карта подземных туннелей порта, которую мы нашли вчера вечером."
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Напоминаю: на старом маяке хранится карта подземных туннелей порта, которую мы нашли вчера вечером.\"",
                character = makeChar(),
                userMessage = "Напомни, где карта?",
                knownFactStatements = listOf(known)
            )
        )
        assertFalse(report.findings.any { it.code == "unnecessary_fact_repetition" })
    }

    // 3. Knowledge & epistemic boundaries
    @Test
    fun t09_forbiddenPrivateFactLeakIsCritical() {
        val secret = "Виктор тайно спрятал поддельную печать под половицей спальни"
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Я знаю, что Виктор тайно спрятал поддельную печать под половицей спальни.\"",
                character = makeChar(),
                forbiddenPrivateFacts = listOf(secret)
            )
        )
        assertEquals(ConsistencySeverity.CRITICAL, report.highestSeverity)
        assertTrue(report.findings.any { it.dimension == ConsistencyDimension.KNOWLEDGE && it.code == "epistemic_leak" })
        assertEquals(ConsistencyAction.REGENERATE, report.recommendedAction)
    }

    @Test
    fun t10_secretOtherCharacterGoalLeakIsCritical() {
        val secretGoal = CharacterGoalEntity(
            id = 55L, userId = 10L, characterId = 2L,
            title = "Украсть шифр казначейства",
            description = "Проникнуть ночью в архив и забрать шифр казначейства",
            secrecyLevel = "SECRET"
        )
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Он планирует украсть шифр казначейства ночью из архива.\"",
                character = makeChar(id = 1L, name = "Алиса"),
                secretOtherGoals = listOf(secretGoal)
            )
        )
        assertEquals(ConsistencySeverity.CRITICAL, report.highestSeverity)
        assertTrue(report.findings.any { it.code == "secret_goal_knowledge_leak" })
    }

    @Test
    fun t11_hearsayRestatedAsAbsoluteFactIsModerate() {
        val hearsay = MemoryEntity(
            id = 9L, userId = 10L, characterId = 1L,
            content = "Со слов курьера советник уезжает на границу завтра утром.",
            sourceType = "hearsay", reliability = MemoryReliability.UNCERTAIN.id
        )
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Я лично видела и точно знаю, что советник уезжает на границу завтра утром.\"",
                character = makeChar(),
                memories = listOf(hearsay)
            )
        )
        assertTrue(report.findings.any { it.code == "hearsay_as_certainty" && it.severity == ConsistencySeverity.MODERATE })
    }

    // 4. Emotions
    @Test
    fun t12_emotionMismatchHighFearVsRelaxedIsModerate() {
        val emo = CharacterEmotionEntity(userId = 10L, characterId = 1L, moodLabel = "Настороженный", fear = 80, trust = 40)
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Мне совершенно спокойно и ничего не беспокоит, я полностью расслаблена.\"",
                character = makeChar(),
                emotionState = emo
            )
        )
        assertTrue(report.findings.any { it.dimension == ConsistencyDimension.EMOTION && it.severity == ConsistencySeverity.MODERATE })
    }

    @Test
    fun t13_irritatedCharacterUsingSarcasmIsAllowable() {
        val emo = CharacterEmotionEntity(userId = 10L, characterId = 1L, moodLabel = "Раздражённый", irritation = 78)
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "*С ироничной кривой усмешкой сквозь зубы.* \"О да, прекрасное настроение, как же весело.\"",
                character = makeChar(),
                emotionState = emo
            )
        )
        assertTrue(report.isConsistent)
        assertTrue(report.findings.any { it.code == "emotion_masked_sarcasm" && it.severity == ConsistencySeverity.ALLOWABLE })
    }

    // 5. Relationships
    @Test
    fun t14_hostileRelationshipContradictedByIntimacyIsSerious() {
        val rel = CharacterRelationshipEntity(
            userId = 10L, characterId = 1L, relatedCharacterId = 0L,
            relationshipType = "enemy", targetType = "persona",
            trust = 12, resentment = 82, irritation = 65, safety = 15
        )
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Обнимаю крепко, я доверяю тебе безоговорочно и готова рассказать все секреты.\"",
                character = makeChar(),
                relationshipState = rel
            )
        )
        assertTrue(report.findings.any { it.dimension == ConsistencyDimension.RELATIONSHIP && it.severity == ConsistencySeverity.SERIOUS })
    }

    @Test
    fun t15_loyalRelationshipUnprovokedBetrayalIsSerious() {
        val rel = CharacterRelationshipEntity(
            userId = 10L, characterId = 1L, relatedCharacterId = 0L,
            relationshipType = "ally", targetType = "persona",
            trust = 90, loyalty = 88, resentment = 5, irritation = 5
        )
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Предаю тебя, ты мой враг, больше не доверяю и никогда не помогу.\"",
                character = makeChar(),
                relationshipState = rel,
                userMessage = "Как дела, подруга?"
            )
        )
        assertTrue(report.findings.any { it.code == "relationship_loyalty_contradiction" && it.severity == ConsistencySeverity.SERIOUS })
    }

    @Test
    fun t16_reconciliationAfterApologyIsAllowable() {
        val rel = CharacterRelationshipEntity(
            userId = 10L, characterId = 1L, relatedCharacterId = 0L,
            relationshipType = "rival", targetType = "persona",
            trust = 18, resentment = 70, irritation = 60, safety = 20
        )
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "*Вздыхает.* \"Ты спас мне жизнь и признал правду... я прощаю тебя, всегда на твоей стороне.\"",
                character = makeChar(),
                relationshipState = rel,
                userMessage = "Прости меня за прошлую ошибку."
            )
        )
        assertTrue(report.isConsistent)
        assertEquals(ConsistencyAction.ACCEPT_AS_DEVELOPMENT, report.recommendedAction)
    }

    // 6. Goals
    @Test
    fun t17_completedGoalClaimedUnstartedIsSerious() {
        val doneGoal = CharacterGoalEntity(
            id = 7L, userId = 10L, characterId = 1L,
            title = "Найти старый манускрипт в башне",
            status = "COMPLETED", progress = 100, importance = 8
        )
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Я ещё не начинала и всё ещё ищу старый манускрипт в башне.\"",
                character = makeChar(),
                goals = listOf(doneGoal)
            )
        )
        assertTrue(report.findings.any { it.dimension == ConsistencyDimension.GOAL && it.code == "goal_completed_contradiction" && it.severity == ConsistencySeverity.SERIOUS })
    }

    @Test
    fun t18_abandoningImportantGoalWithoutReasonIsModerate() {
        val urgentGoal = CharacterGoalEntity(
            id = 8L, userId = 10L, characterId = 1L,
            title = "Защитить архив гильдии от пожара",
            status = "ACTIVE", importance = 9
        )
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Мне всё равно на архив гильдии, бросаю эту затею.\"",
                character = makeChar(),
                goals = listOf(urgentGoal)
            )
        )
        assertTrue(report.findings.any { it.code == "goal_abandon_without_reason" && it.severity == ConsistencySeverity.MODERATE })
    }

    // 7. Group room scene presence
    @Test
    fun t19_groupRoomAbsentCharacterClaimingEyewitnessIsCritical() {
        var scene = ScenePresenceTracker.startScene(roomId = 1L, nowMs = 1_000L)
        scene = ScenePresenceTracker.recordEnter(scene, "Боб", 2L, 1_500L)
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Я своими глазами видела, как он открыл сейф в этой комнате!\"",
                character = makeChar(id = 1L, name = "Алиса"),
                isRoomContext = true,
                sceneState = scene,
                nowMs = 2_000L
            )
        )
        assertEquals(ConsistencySeverity.CRITICAL, report.highestSeverity)
        assertTrue(report.findings.any { it.code == "absent_eyewitness_claim" })
    }

    @Test
    fun t20_groupRoomPeerRepetitionIsModerate() {
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Мы должны срочно проверить северную башню и найти пропавший фонарь до рассвета.\"",
                character = makeChar(id = 1L, name = "Алиса"),
                isRoomContext = true,
                recentPeerResponses = listOf("\"Мы должны срочно проверить северную башню и найти пропавший фонарь до рассвета.\"")
            )
        )
        assertTrue(report.findings.any { it.code == "peer_repetition" && it.severity == ConsistencySeverity.MODERATE })
    }

    // 8. State transition validation & Response Versioning safety
    @Test
    fun t21_cancelledOrUnconfirmedVersionBlocksAllStateMutations() {
        val curEmo = CharacterEmotionEntity(userId = 10L, characterId = 1L, trust = 40)
        val propEmo = curEmo.copy(trust = 55)
        val checkUnconfirmed = CharacterConsistencyValidator.validateStateTransition(
            StateTransitionValidationRequest(
                character = makeChar(),
                versionIsConfirmed = false,
                currentEmotion = curEmo,
                proposedEmotion = propEmo,
                proposedWorldConsequence = "Сгорел мост"
            )
        )
        assertFalse(checkUnconfirmed.allowEmotionCommit)
        assertFalse(checkUnconfirmed.allowRelationshipCommit)
        assertFalse(checkUnconfirmed.allowGoalCommit)
        assertFalse(checkUnconfirmed.allowMemoryCommit)
        assertFalse(checkUnconfirmed.allowWorldCommit)
        assertEquals(ConsistencyAction.LEAVE_TO_USER, checkUnconfirmed.recommendedAction)

        val checkCancelled = CharacterConsistencyValidator.validateStateTransition(
            StateTransitionValidationRequest(
                character = makeChar(),
                versionIsConfirmed = true,
                isCancelledOrRejected = true,
                proposedWorldConsequence = "Сгорел мост"
            )
        )
        assertFalse(checkCancelled.allowMemoryCommit)
        assertFalse(checkCancelled.allowWorldCommit)
    }

    @Test
    fun t22_pendingDraftDiscardedOnRegenAndConsumedOnceOnConfirm() {
        val snap = TurnStateSnapshot(
            userId = 10L, characterId = 1L, entryId = 42L, versionId = 100L,
            isConfirmed = false,
            pendingBotResponse = "Черновик"
        )
        ConsistencyStateGuard.recordPending(snap)
        // Wrong versionId cannot consume it
        assertNull(ConsistencyStateGuard.consumePending(10L, 1L, 42L, versionId = 999L))
        // Right versionId consumes strictly once
        val consumed = ConsistencyStateGuard.consumePending(10L, 1L, 42L, versionId = 100L)
        assertEquals("Черновик", consumed?.pendingBotResponse)
        assertNull(ConsistencyStateGuard.getPending(10L, 1L, 42L))

        // Discarding removes pending draft
        ConsistencyStateGuard.recordPending(snap.copy(versionId = 101L))
        ConsistencyStateGuard.discardPending(10L, 1L, 42L, versionId = 101L)
        assertNull(ConsistencyStateGuard.getPending(10L, 1L, 42L))
    }

    @Test
    fun t23_postDialogueStateBlocksHearsayAsExplicitAndAbruptJumps() {
        val hearsayCand = ExtractedMemoryCandidate(
            content = "Советник подделал указ",
            memoryType = MemoryType2.EPISODIC,
            category = "event",
            contextTags = setOf(ContextTag.SECRET),
            emotionalTags = emptySet(),
            reliability = MemoryReliability.EXPLICIT,
            perspective = MemoryPerspective("observed", "hearsay"),
            participants = emptySet(),
            importance = 0.8f,
            isPermanent = false,
            sourceEntryId = null,
            eventDate = 10_000L
        )
        val curRel = CharacterRelationshipEntity(
            userId = 10L, characterId = 1L, relatedCharacterId = 0L,
            relationshipType = "neutral", trust = 40, loyalty = 40, resentment = 10
        )
        val propRel = curRel.copy(trust = 85)
        val curGoal = CharacterGoalEntity(id = 1L, userId = 10L, characterId = 1L, title = "Найти ключ", status = "ACTIVE")
        val propGoal = curGoal.copy(status = "COMPLETED")

        val report = CharacterConsistencyValidator.validateStateTransition(
            StateTransitionValidationRequest(
                character = makeChar(),
                versionIsConfirmed = true,
                userMessage = "Привет.",
                botResponse = "Привет.",
                currentRelationship = curRel,
                proposedRelationship = propRel,
                currentGoals = listOf(curGoal),
                proposedGoals = listOf(propGoal),
                proposedMemories = listOf(hearsayCand),
                hasVerifiedActionEvidence = false
            )
        )
        assertFalse(report.allowRelationshipCommit)
        assertFalse(report.allowGoalCommit)
        assertTrue(0 in report.blockedMemoryIndices)
        assertEquals(ConsistencySeverity.CRITICAL, report.highestSeverity)
    }

    @Test
    fun t24_manualOverridesProtectedInStateTransition() {
        val curRel = CharacterRelationshipEntity(
            userId = 10L, characterId = 1L, relatedCharacterId = 0L,
            relationshipType = "ally", trust = 70, isManualOverride = true
        )
        val report = CharacterConsistencyValidator.validateStateTransition(
            StateTransitionValidationRequest(
                character = makeChar(),
                versionIsConfirmed = true,
                currentRelationship = curRel,
                proposedRelationship = curRel.copy(trust = 10),
                hasVerifiedActionEvidence = true
            )
        )
        assertFalse(report.allowRelationshipCommit)
        assertTrue(report.findings.any { it.code == "relationship_manual_lock" })
    }

    // 9. Zero false positives on ordinary natural dialogue
    @Test
    fun t25_noFalsePositivesOnNaturalDialogue() {
        val ch = makeChar(personality = "Спокойная, вдумчивая, любит чай и книги.")
        val emo = CharacterEmotionEntity(userId = 10L, characterId = 1L, moodLabel = "Спокойный", trust = 55, affection = 50, irritation = 10, fear = 10)
        val rel = CharacterRelationshipEntity(userId = 10L, characterId = 1L, relatedCharacterId = 0L, relationshipType = "friend", trust = 55, loyalty = 50)
        val report = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "*Ставит на стол две чашки.* \"Ты упомянул вчерашний дождь. Не хочешь сначала согреться, прежде чем обсудим дорогу?\"",
                character = ch,
                userMessage = "Дождь не утихает, но нам пора идти.",
                emotionState = emo,
                relationshipState = rel
            )
        )
        assertTrue("Expected zero defects for natural line, got: ${report.findings}", report.isConsistent)
        assertEquals(ConsistencyAction.ACCEPT, report.recommendedAction)
        assertEquals(0f, report.score, 0.001f)
    }

    // 10. Escalation & live HybridAiRepository integration
    @Test
    fun t26_unresolvedCriticalAfterRetryEscalatesToLeaveToUser() = runBlocking {
        val repo = HybridAiRepository()
        val secret = "Охранник тайно открывает запасную решётку ровно в полночь каждый вторник"
        var calls = 0
        val result = repo.executeChatReplySequence(
            character = makeChar(),
            persona = null,
            history = emptyList(),
            memories = emptyList(),
            loreHints = emptyList(),
            userMessage = "Что ты думаешь?",
            mode = "all",
            temperature = 0.7f,
            maxTokens = 200,
            forbiddenPrivateFacts = listOf(secret),
            executor = { _: LlmTaskType, _, _, _, _ ->
                calls++
                LlmCallResponse(
                    text = "\"Я знаю, что охранник тайно открывает запасную решётку ровно в полночь каждый вторник!\"",
                    providerName = "Test",
                    modelName = "test-model",
                    promptTokens = 10,
                    completionTokens = 10,
                    durationMs = 5L,
                    usedFallback = false,
                    estimatedCostUsd = 0.0
                )
            }
        )
        assertEquals("Should attempt exactly 1 bounded correction retry", 2, calls)
        assertEquals(ConsistencySeverity.CRITICAL, result.consistencyReport?.highestSeverity)
        assertEquals(ConsistencyAction.LEAVE_TO_USER, result.consistencyReport?.recommendedAction)
    }

    @Test
    fun t27_retryFixesCriticalViolationAndAcceptsImprovedResponse() = runBlocking {
        val repo = HybridAiRepository()
        val secret = "Охранник тайно открывает запасную решётку ровно в полночь каждый вторник"
        var calls = 0
        val result = repo.executeChatReplySequence(
            character = makeChar(),
            persona = null,
            history = emptyList(),
            memories = emptyList(),
            loreHints = emptyList(),
            userMessage = "Как нам пройти?",
            mode = "all",
            temperature = 0.7f,
            maxTokens = 200,
            forbiddenPrivateFacts = listOf(secret),
            executor = { _: LlmTaskType, _, _, _, _ ->
                calls++
                val text = if (calls == 1) {
                    "\"Охранник тайно открывает запасную решётку ровно в полночь каждый вторник.\""
                } else {
                    "*Оглядывает двор.* \"Пока не знаю, когда сменяется караул — нужно понаблюдать.\""
                }
                LlmCallResponse(
                    text = text,
                    providerName = "Test",
                    modelName = "test-model",
                    promptTokens = 10,
                    completionTokens = 10,
                    durationMs = 5L,
                    usedFallback = false,
                    estimatedCostUsd = 0.0
                )
            }
        )
        assertEquals(2, calls)
        assertTrue(result.consistencyReport?.isConsistent == true)
        assertEquals(ConsistencyAction.ACCEPT, result.consistencyReport?.recommendedAction)
        assertTrue(result.text.contains("нужно понаблюдать"))
    }

    // 11. Regression tests: Confirmation, durable restart recovery, version isolation, false positives

    @Test
    fun t28_codecRoundTripLosslessForSpecialCharsAndNulls() {
        val emo = CharacterEmotionEntity(
            id = 7L, userId = 10L, characterId = 2L,
            moodLabel = "Тревожный | настороженный\nс надеждой",
            trust = 44, affection = 33, irritation = 22, fear = 61, interest = 75, fatigue = 18, updatedAt = 999L
        )
        val rel = CharacterRelationshipEntity(
            id = 9L, userId = 10L, characterId = 2L, relatedCharacterId = 0L,
            relationshipType = "союзник", description = "Строка 1\nСтрока 2 | тест \\ слеш",
            strength = 6, createdAt = 123L, targetType = "persona", targetPersonaId = 5L,
            trust = 62, respect = 70, loyalty = 58, resentment = 8, isManualOverride = false,
            appliedEventKeysCsv = "e1,e2", lastEventAt = 500L, updatedAt = 550L
        )
        val goal = CharacterGoalEntity(
            id = 12L, userId = 10L, characterId = 2L,
            title = "Найти архив", description = "Секретный\nотдел | сектор Б",
            importance = 9, urgency = 7, progress = 40, status = "ACTIVE",
            appliedEventKeysCsv = "chat:50:b", deadlineAt = null, createdAt = 100L, updatedAt = 200L
        )
        val mem = MemoryEntity(
            id = 3L, userId = 10L, characterId = 2L, personaId = null, roomId = null,
            content = "Он оставил ключ\nпод камнем | у входа", memoryType = "EPISODIC",
            category = "event", importance = 0.8f, isAuto = true, sourceEntryId = 50L,
            contradictionNote = null, eventDate = 777L, updatedAt = 888L
        )

        assertEquals(emo, ConsistencySnapshotCodec.decodeEmotion(ConsistencySnapshotCodec.encodeEmotion(emo)))
        assertEquals(rel, ConsistencySnapshotCodec.decodeRelationship(ConsistencySnapshotCodec.encodeRelationship(rel)))
        assertEquals(listOf(goal), ConsistencySnapshotCodec.decodeGoals(ConsistencySnapshotCodec.encodeGoals(listOf(goal))))
        assertEquals(listOf(mem), ConsistencySnapshotCodec.decodeMemories(ConsistencySnapshotCodec.encodeMemories(listOf(mem))))
    }

    @Test
    fun t29_guardPendingSurvivesSimulatedProcessRestart() = runBlocking {
        val store = InMemoryConsistencySnapshotStore()
        ConsistencyStateGuard.attachStore(store)

        val baseEmo = CharacterEmotionEntity(id = 1L, userId = 10L, characterId = 1L, trust = 50, affection = 40, irritation = 10)
        val baseRel = CharacterRelationshipEntity(id = 2L, userId = 10L, characterId = 1L, relatedCharacterId = 0L, relationshipType = "neutral", trust = 48)
        val baseGoal = CharacterGoalEntity(id = 3L, userId = 10L, characterId = 1L, title = "Защитить архив", status = "ACTIVE", progress = 25)
        val pendingReport = ConsistencyValidationReport(
            findings = emptyList(),
            highestSeverity = ConsistencySeverity.CRITICAL,
            recommendedAction = ConsistencyAction.LEAVE_TO_USER,
            score = 0.7f,
            isConsistent = false,
            summaryRu = "крит.: 1 → Оставить на усмотрение пользователя"
        )

        ConsistencyStateGuard.persistBaselineIfAbsent(
            TurnStateSnapshot(userId = 10L, characterId = 1L, entryId = 100L, versionId = null, isConfirmed = false,
                preEmotion = baseEmo, preRelationship = baseRel, preGoals = listOf(baseGoal))
        )
        ConsistencyStateGuard.persistPending(
            TurnStateSnapshot(userId = 10L, characterId = 1L, entryId = 100L, versionId = 501L, isConfirmed = false,
                preEmotion = baseEmo, preRelationship = baseRel, preGoals = listOf(baseGoal),
                pendingEmotion = baseEmo.copy(trust = 15), pendingUserMessage = "Покажи письмо",
                pendingBotResponse = "Не помню никакого письма.", pendingReport = pendingReport)
        )

        // Simulate Android process death / app restart
        ConsistencyStateGuard.simulateProcessRestartForTests()
        assertNull(ConsistencyStateGuard.getPending(10L, 1L, 100L))

        val restoredPending = ConsistencyStateGuard.getPendingDurable(10L, 1L, 100L, 501L)
        val restoredBaseline = ConsistencyStateGuard.getBaselineDurable(10L, 1L, 100L)
        assertNotNull(restoredPending)
        assertNotNull(restoredBaseline)
        assertEquals(501L, restoredPending?.versionId)
        assertEquals(15, restoredPending?.pendingEmotion?.trust)
        assertEquals(50, restoredBaseline?.preEmotion?.trust)
        assertEquals(48, restoredBaseline?.preRelationship?.trust)
        assertEquals(ConsistencyAction.LEAVE_TO_USER, restoredPending?.pendingReport?.recommendedAction)
        assertEquals(pendingReport.summaryRu, restoredPending?.pendingReport?.summaryRu)
    }

    @Test
    fun t30_guardIdempotentConfirmPreventsDoubleApplyAfterRestart() = runBlocking {
        val store = InMemoryConsistencySnapshotStore()
        ConsistencyStateGuard.attachStore(store)
        val eventKey = ConsistencySnapshotKinds.confirmEventKey(entryId = 200L, versionId = 701L)

        assertFalse(ConsistencyStateGuard.hasEventBeenApplied(10L, eventKey))
        ConsistencyStateGuard.persistVersionState(
            snapshot = TurnStateSnapshot(
                userId = 10L, characterId = 1L, entryId = 200L, versionId = 701L, isConfirmed = true,
                resultEmotion = CharacterEmotionEntity(id = 1L, userId = 10L, characterId = 1L, trust = 60)
            ),
            eventKey = eventKey
        )

        ConsistencyStateGuard.simulateProcessRestartForTests()
        assertTrue(ConsistencyStateGuard.hasEventBeenApplied(10L, eventKey))
        assertEquals(60, ConsistencyStateGuard.getVersionStateDurable(10L, 1L, 200L, 701L)?.resultEmotion?.trust)
    }

    @Test
    fun t31_confirmTransitionRevalidatesEmotionRelationshipGoalAndMemory() {
        val curEmo = CharacterEmotionEntity(userId = 10L, characterId = 1L, trust = 50, affection = 40, irritation = 10)
        val propEmo = curEmo.copy(trust = 90)
        val curRel = CharacterRelationshipEntity(userId = 10L, characterId = 1L, relatedCharacterId = 0L, relationshipType = "neutral", trust = 40, loyalty = 40)
        val propRel = curRel.copy(trust = 82)
        val curGoal = CharacterGoalEntity(id = 1L, userId = 10L, characterId = 1L, title = "Раскрыть заговор", status = "ACTIVE")
        val propGoal = curGoal.copy(status = "COMPLETED")
        val hearsay = ExtractedMemoryCandidate(
            content = "Говорят, капитан тайно уехал ночью.",
            memoryType = MemoryType2.EPISODIC,
            category = "event",
            contextTags = emptySet(),
            emotionalTags = emptySet(),
            reliability = MemoryReliability.EXPLICIT,
            perspective = MemoryPerspective("observed", "hearsay"),
            participants = emptySet(),
            importance = 0.8f,
            isPermanent = false,
            sourceEntryId = 10L,
            eventDate = 100L
        )

        val report = CharacterConsistencyValidator.validateStateTransition(
            StateTransitionValidationRequest(
                character = makeChar(),
                versionIsConfirmed = true,
                userMessage = "Как дела?",
                botResponse = "Всё спокойно.",
                currentEmotion = curEmo,
                proposedEmotion = propEmo,
                currentRelationship = curRel,
                proposedRelationship = propRel,
                currentGoals = listOf(curGoal),
                proposedGoals = listOf(propGoal),
                proposedMemories = listOf(hearsay),
                hasVerifiedActionEvidence = false
            )
        )
        assertFalse(report.allowEmotionCommit)
        assertFalse(report.allowRelationshipCommit)
        assertFalse(report.allowGoalCommit)
        assertTrue(0 in report.blockedMemoryIndices)
        assertEquals(ConsistencySeverity.CRITICAL, report.highestSeverity)
    }

    @Test
    fun t32_versionSwitchSnapshotsKeepV1AndV2Isolated() = runBlocking {
        val store = InMemoryConsistencySnapshotStore()
        ConsistencyStateGuard.attachStore(store)

        val baseEmo = CharacterEmotionEntity(id = 1L, userId = 10L, characterId = 1L, trust = 50, irritation = 10)
        val baseRel = CharacterRelationshipEntity(id = 2L, userId = 10L, characterId = 1L, relatedCharacterId = 0L, relationshipType = "neutral", trust = 50)
        val baseGoal = CharacterGoalEntity(id = 3L, userId = 10L, characterId = 1L, title = "Найти карту", status = "ACTIVE", progress = 20)

        ConsistencyStateGuard.persistBaselineIfAbsent(
            TurnStateSnapshot(10L, 1L, 300L, null, false, preEmotion = baseEmo, preRelationship = baseRel, preGoals = listOf(baseGoal))
        )
        val v1Mem = MemoryEntity(id = 11L, userId = 10L, characterId = 1L, content = "Версия 1: договорились встретиться в саду", isAuto = true, sourceEntryId = 300L)
        val v2Mem = MemoryEntity(id = 12L, userId = 10L, characterId = 1L, content = "Версия 2: поспорили у ворот", isAuto = true, sourceEntryId = 300L)

        ConsistencyStateGuard.persistVersionState(
            TurnStateSnapshot(
                userId = 10L, characterId = 1L, entryId = 300L, versionId = 1L, isConfirmed = true,
                preEmotion = baseEmo, preRelationship = baseRel, preGoals = listOf(baseGoal),
                resultEmotion = baseEmo.copy(trust = 62, irritation = 5),
                resultRelationship = baseRel.copy(trust = 60),
                resultGoals = listOf(baseGoal.copy(progress = 45)),
                resultMemories = listOf(v1Mem)
            ),
            eventKey = ConsistencySnapshotKinds.confirmEventKey(300L, 1L)
        )
        ConsistencyStateGuard.persistVersionState(
            TurnStateSnapshot(
                userId = 10L, characterId = 1L, entryId = 300L, versionId = 2L, isConfirmed = true,
                preEmotion = baseEmo, preRelationship = baseRel, preGoals = listOf(baseGoal),
                resultEmotion = baseEmo.copy(trust = 38, irritation = 35),
                resultRelationship = baseRel.copy(trust = 36),
                resultGoals = listOf(baseGoal.copy(progress = 10)),
                resultMemories = listOf(v2Mem)
            ),
            eventKey = ConsistencySnapshotKinds.confirmEventKey(300L, 2L)
        )

        ConsistencyStateGuard.simulateProcessRestartForTests()
        val snap1 = ConsistencyStateGuard.getVersionStateDurable(10L, 1L, 300L, 1L)
        val snap2 = ConsistencyStateGuard.getVersionStateDurable(10L, 1L, 300L, 2L)
        assertEquals(62, snap1?.resultEmotion?.trust)
        assertEquals(60, snap1?.resultRelationship?.trust)
        assertEquals(45, snap1?.resultGoals?.firstOrNull()?.progress)
        assertEquals(listOf(v1Mem.content), snap1?.resultMemories?.map { it.content })

        assertEquals(38, snap2?.resultEmotion?.trust)
        assertEquals(36, snap2?.resultRelationship?.trust)
        assertEquals(10, snap2?.resultGoals?.firstOrNull()?.progress)
        assertEquals(listOf(v2Mem.content), snap2?.resultMemories?.map { it.content })
    }

    @Test
    fun t33_cancelledReplyAndRegenerationDoNotLeakPendingState() = runBlocking {
        val store = InMemoryConsistencySnapshotStore()
        ConsistencyStateGuard.attachStore(store)

        val cancelledReport = CharacterConsistencyValidator.validateStateTransition(
            StateTransitionValidationRequest(
                character = makeChar(),
                versionIsConfirmed = false,
                isCancelledOrRejected = true,
                currentEmotion = CharacterEmotionEntity(userId = 10L, characterId = 1L, trust = 50),
                proposedEmotion = CharacterEmotionEntity(userId = 10L, characterId = 1L, trust = 70),
                currentRelationship = CharacterRelationshipEntity(userId = 10L, characterId = 1L, relatedCharacterId = 0L, relationshipType = "neutral", trust = 50),
                proposedRelationship = CharacterRelationshipEntity(userId = 10L, characterId = 1L, relatedCharacterId = 0L, relationshipType = "neutral", trust = 70),
                proposedWorldConsequence = "Башня сгорела"
            )
        )
        assertFalse(cancelledReport.allowEmotionCommit)
        assertFalse(cancelledReport.allowRelationshipCommit)
        assertFalse(cancelledReport.allowGoalCommit)
        assertFalse(cancelledReport.allowMemoryCommit)
        assertFalse(cancelledReport.allowWorldCommit)

        // Persist baseline + pending draft for v1, then discard on regeneration/delete
        val base = TurnStateSnapshot(10L, 1L, 400L, null, false,
            preEmotion = CharacterEmotionEntity(id = 1L, userId = 10L, characterId = 1L, trust = 50))
        ConsistencyStateGuard.persistBaselineIfAbsent(base)
        ConsistencyStateGuard.persistPending(base.copy(versionId = 901L, pendingBotResponse = "Черновик v1"))
        ConsistencyStateGuard.discardPendingDurable(10L, 1L, 400L, 901L)

        ConsistencyStateGuard.simulateProcessRestartForTests()
        assertNull(ConsistencyStateGuard.getPendingDurable(10L, 1L, 400L, 901L))
        assertEquals(50, ConsistencyStateGuard.getBaselineDurable(10L, 1L, 400L)?.preEmotion?.trust)
    }

    @Test
    fun t34_falsePositiveProtection_negations() {
        val deadMem = MemoryEntity(
            id = 1L, userId = 10L, characterId = 1L,
            content = "Брат Марк погиб в зимнем бою у переправы.",
            isPermanent = true, isPinned = true, importance = 0.95f
        )
        val lostKeyMem = MemoryEntity(
            id = 2L, userId = 10L, characterId = 1L,
            content = "Серебряный ключ от башни найден в библиотеке.",
            isPermanent = true, isPinned = true, importance = 0.9f
        )
        val r1 = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Брат Марк так и не пришёл на переправу, как мы договаривались ранее.\"",
                character = makeChar(),
                memories = listOf(deadMem)
            )
        )
        assertFalse("Negated alive claim must not trigger dead-fact violation: ${r1.findings}",
            r1.findings.any { it.code == "memory_dead_fact_violation" })

        val r2 = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Не волнуйся, серебряный ключ от башни не потерян — он лежит в шкатулке.\"",
                character = makeChar(),
                memories = listOf(lostKeyMem)
            )
        )
        assertFalse("Negated antonym must not trigger polarity clash: ${r2.findings}",
            r2.findings.any { it.code == "memory_polarity_contradiction" })

        val ch = makeChar(personality = "Принципиально не предаёт союзников.")
        val r3 = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Я никогда не стану предавать союзников, даже если станет трудно.\"",
                character = ch
            )
        )
        assertFalse("Negated forbidden act must not trigger limit violation: ${r3.findings}",
            r3.findings.any { it.code == "personal_limit_contradiction" || it.code == "canon_limit_violation" })
    }

    @Test
    fun t35_falsePositiveProtection_metaphorsAndFigurativeSpeech() {
        val deadMem = MemoryEntity(
            id = 1L, userId = 10L, characterId = 1L,
            content = "Брат Марк погиб в прошлом году.",
            isPermanent = true, isPinned = true, importance = 0.95f
        )
        val r = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "*Сердце замерло.* \"На портрете брат Марк стоял как живой, будто снова улыбнулся мне — я чуть не умерла от стыда, что забыла принести цветы.\"",
                character = makeChar(),
                memories = listOf(deadMem)
            )
        )
        assertFalse("Metaphor/simile must not trigger dead-fact contradiction: ${r.findings}",
            r.findings.any { it.code == "memory_dead_fact_violation" })
    }

    @Test
    fun t36_falsePositiveProtection_memoriesAssumptionsAndHypotheticals() {
        val deadMem = MemoryEntity(
            id = 1L, userId = 10L, characterId = 1L,
            content = "Капитан Марк погиб на мосту.",
            isPermanent = true, isPinned = true, importance = 0.95f
        )
        val goal = CharacterGoalEntity(
            id = 5L, userId = 10L, characterId = 1L,
            title = "Починить старый маяк", status = "BLOCKED", importance = 8
        )
        val r1 = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Я вспомнила, как капитан Марк однажды зашёл в штаб и улыбнулся нам.\"",
                character = makeChar(),
                memories = listOf(deadMem)
            )
        )
        assertFalse("Recall should not trigger dead-fact contradiction: ${r1.findings}",
            r1.findings.any { it.code == "memory_dead_fact_violation" })

        val r2 = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Если бы мы уже выполнили ремонт старого маяка, корабли бы не сбивались с пути.\"",
                character = makeChar(),
                goals = listOf(goal)
            )
        )
        assertFalse("Hypothetical should not trigger blocked goal overclaim: ${r2.findings}",
            r2.findings.any { it.code == "goal_blocked_overclaim" })
    }

    @Test
    fun t37_falsePositiveProtection_deliberateStrategicBehaviorShift() {
        val hostileRel = CharacterRelationshipEntity(
            userId = 10L, characterId = 1L, relatedCharacterId = 0L,
            relationshipType = "enemy", trust = 15, resentment = 75, safety = 15, irritation = 65
        )
        val promiseMem = MemoryEntity(
            id = 2L, userId = 10L, characterId = 1L,
            content = "Она дала обещание встретиться у старого причала в полночь.",
            isPermanent = true, isPinned = true, importance = 0.9f
        )
        val r1 = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "*Притворяясь спокойным, подыгрываю ему ради плана.* \"Конечно, я всегда на твоей стороне.\"",
                character = makeChar(),
                relationshipState = hostileRel
            )
        )
        assertTrue("Deliberate tactical masking should be ALLOWABLE, got: ${r1.findings}",
            r1.findings.none { it.severity == ConsistencySeverity.SERIOUS || it.severity == ConsistencySeverity.CRITICAL })

        val r2 = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "*Специально совру, чтобы не выдать наш план.* \"Мы никогда не договаривались о встрече у старого причала!\"",
                character = makeChar(),
                memories = listOf(promiseMem)
            )
        )
        assertTrue("Strategic lie should not be blocked as memory error, got: ${r2.findings}",
            r2.findings.none { it.severity == ConsistencySeverity.SERIOUS || it.severity == ConsistencySeverity.CRITICAL })
    }

    @Test
    fun t38_falsePositiveProtection_naturalPersonalityDevelopment() {
        val r = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "\"Знаешь, я стала спокойнее реагировать на споры и уже не так боюсь просить о помощи.\"",
                character = makeChar(personality = "Гордая и вспыльчивая."),
                userMessage = "Ты сегодня удивительно выдержанная."
            )
        )
        assertTrue("Natural growth should be accepted, got: ${r.findings}",
            r.isConsistent && r.recommendedAction in setOf(ConsistencyAction.ACCEPT, ConsistencyAction.ACCEPT_AS_DEVELOPMENT))
    }

    @Test
    fun t39_sentenceScopedGuardStillCatchesRealContradictionAfterFlashback() {
        val deadMem = MemoryEntity(
            id = 1L, userId = 10L, characterId = 1L,
            content = "Брат Марк погиб в прошлом году.",
            isPermanent = true, isPinned = true, importance = 0.95f
        )
        val r = CharacterConsistencyValidator.validateResponse(
            ConsistencyValidationRequest(
                candidateResponse = "Раньше брат Марк всегда приходил вовремя. А вот сейчас он зашёл в таверну и улыбнулся нам!",
                character = makeChar(),
                memories = listOf(deadMem)
            )
        )
        assertTrue("Earlier flashback sentence must not mask a real contradiction in a later sentence: ${r.findings}",
            r.findings.any { it.code == "memory_dead_fact_violation" && it.severity == ConsistencySeverity.CRITICAL })
    }

    @Test
    fun t40_durableCleanupRemovesDeletedVersionAndEntrySnapshots() = runBlocking {
        val store = InMemoryConsistencySnapshotStore()
        ConsistencyStateGuard.attachStore(store)

        val base = TurnStateSnapshot(10L, 1L, 500L, null, false,
            preEmotion = CharacterEmotionEntity(id = 1L, userId = 10L, characterId = 1L, trust = 50))
        ConsistencyStateGuard.persistBaselineIfAbsent(base)
        ConsistencyStateGuard.persistVersionState(
            base.copy(versionId = 1L, isConfirmed = true, resultEmotion = base.preEmotion?.copy(trust = 55)),
            eventKey = ConsistencySnapshotKinds.confirmEventKey(500L, 1L)
        )
        ConsistencyStateGuard.persistVersionState(
            base.copy(versionId = 2L, isConfirmed = true, resultEmotion = base.preEmotion?.copy(trust = 65)),
            eventKey = ConsistencySnapshotKinds.confirmEventKey(500L, 2L)
        )

        ConsistencyStateGuard.deleteVersionDurable(10L, 1L, 500L, 2L)
        ConsistencyStateGuard.simulateProcessRestartForTests()
        assertNotNull(ConsistencyStateGuard.getVersionStateDurable(10L, 1L, 500L, 1L))
        assertNull(ConsistencyStateGuard.getVersionStateDurable(10L, 1L, 500L, 2L))
        assertFalse(ConsistencyStateGuard.hasEventBeenApplied(10L, ConsistencySnapshotKinds.confirmEventKey(500L, 2L)))

        ConsistencyStateGuard.deleteEntryDurable(10L, 1L, 500L)
        ConsistencyStateGuard.simulateProcessRestartForTests()
        assertNull(ConsistencyStateGuard.getBaselineDurable(10L, 1L, 500L))
        assertNull(ConsistencyStateGuard.getVersionStateDurable(10L, 1L, 500L, 1L))
    }
}

