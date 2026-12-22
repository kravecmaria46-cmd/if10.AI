package com.example

import com.example.data.ai.ConflictStatus
import com.example.data.ai.ContextBudgetExceededException
import com.example.data.ai.ContextBudgetManager
import com.example.data.ai.ContextBuildRequest
import com.example.data.ai.ContextCache
import com.example.data.ai.ContextCacheDomain
import com.example.data.ai.ContextCategory
import com.example.data.ai.ContextCollector
import com.example.data.ai.ContextConflictResolver
import com.example.data.ai.ContextConflictType
import com.example.data.ai.ContextConfirmationStatus
import com.example.data.ai.ContextEpistemicSource
import com.example.data.ai.ContextFilter
import com.example.data.ai.ContextManager2
import com.example.data.ai.ContextMarker
import com.example.data.ai.ContextPriorityLevel
import com.example.data.ai.ContextTokenEstimator
import com.example.data.ai.ContextVisibility
import com.example.data.ai.MemoryReliability
import com.example.data.ai.ModelBudgetProfile
import com.example.data.ai.SceneBoundary
import com.example.data.ai.ScenePresenceState
import com.example.data.ai.ScenePresenceTracker
import com.example.data.ai.WorldPromptContext
import com.example.data.local.CharacterEmotionEntity
import com.example.data.local.CharacterEntity
import com.example.data.local.CharacterGoalEntity
import com.example.data.local.CharacterRelationshipEntity
import com.example.data.local.ChatHistoryEntity
import com.example.data.local.LoreEntryEntity
import com.example.data.local.MemoryEntity
import com.example.data.local.PersonaEntity
import com.example.data.local.RoomChatMessageEntity
import com.example.data.local.WorldEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * Comprehensive pure-JVM test suite for Context Manager 2.0 (61 tests):
 * A. Conflict Resolution (7-type taxonomy, idempotency, history, no false owner conflicts)
 * B. Token Budget & Zero-Bypass PromptBuilder (7-step optimization, controlled overflow, tokenizer fallback)
 * C. Group Isolation & Security (fail-closed absence, whispers, relay, cross-account, secrets)
 * D. Cache Integrity & Concurrency (domain invalidation, model/user isolation, multithreaded safety)
 * E. Response Versioning & Long History
 * F. Failure Handling & Corrupted Data
 * G. Regression Across Modes & Providers (Chat, Autonomous, Group, Polza, DeepSeek, OpenAI, Local GGUF)
 */
class ContextManager2UnitTest {

    @Before
    fun setUp() {
        ContextCache.clearAllForTests()
    }

    private fun makeCharacter(
        id: Long = 1L,
        userId: Long = 1L,
        name: String = "Алиса",
        personality: String = "Внимательная, спокойная и наблюдательная.",
        fearsAndSecrets: String? = null,
        goals: String? = null,
        greeting: String? = null,
        backstory: String? = null,
        updatedAt: Long = 1_000L
    ) = CharacterEntity(
        id = id,
        userId = userId,
        name = name,
        role = "Исследователь",
        personality = personality,
        fearsAndSecrets = fearsAndSecrets,
        goals = goals,
        greeting = greeting,
        backstory = backstory,
        updatedAt = updatedAt
    )

    private fun makePersona(name: String = "Алекс", userId: Long = 1L) = PersonaEntity(
        id = 10L,
        userId = userId,
        name = name,
        personality = "Путешественник"
    )

    private fun makeWorld(userId: Long = 1L, rules: String = "Магия требует жертвы памяти.") = WorldPromptContext(
        world = WorldEntity(
            id = 77L,
            userId = userId,
            name = "Хроники Севера",
            genre = "Тёмное фэнтези",
            description = "Огромный ледяной архипелаг с древними башнями и забытыми орденами. ".repeat(6),
            setting = "Суровые крепости, постоянные штормы, нехватка света и угля. ".repeat(6),
            rules = rules
        )
    )

    private fun makeSceneWith(roomId: Long = 5L, startedAt: Long = 1_000L, entries: List<Pair<String, Long>>): ScenePresenceState {
        var state = ScenePresenceState(
            roomId = roomId,
            currentScene = SceneBoundary(sceneId = "s1", sceneNumber = 1, startedAtMs = startedAt)
        )
        entries.forEach { (name, ts) ->
            state = ScenePresenceTracker.recordEnter(state, participantName = name, timestampMs = ts)
        }
        return state
    }

    // ==================== A. CONFLICT RESOLUTION ====================

    @Test
    fun a01_twoCharactersReportSameFactIsOverlapNotConflict() {
        val m1 = ContextMarker(
            id = "m1", source = "RoomArchive", category = ContextCategory.EVENT,
            content = "Дверь северного архива открыта после полуночи.",
            ownerCharacterId = 1L, ownerName = "Алиса", timestampMs = 1_000L,
            epistemicSource = ContextEpistemicSource.OBSERVATION, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val m2 = ContextMarker(
            id = "m2", source = "MemoryEngine2", category = ContextCategory.EVENT,
            content = "Дверь северного архива открыта после полуночи.",
            ownerCharacterId = 2L, ownerName = "Борис", timestampMs = 1_200L,
            epistemicSource = ContextEpistemicSource.OBSERVATION, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val out = ContextConflictResolver.resolve(listOf(m1, m2))
        assertTrue(out.conflicts.all { it.conflictType == ContextConflictType.INFORMATION_OVERLAP })
        assertTrue("Overlap must not generate conflict prompt warnings", out.conflictPromptLines.isEmpty())
        assertTrue(out.overlapCount >= 1)
    }

    @Test
    fun a02_differentOwnersAloneNeverTriggerConflict() {
        val m1 = ContextMarker(
            id = "a", source = "MemoryEngine2", category = ContextCategory.FACT,
            content = "Башня маяка освещает восточный залив каждую ночь.",
            ownerCharacterId = 1L, ownerName = "Алиса",
            epistemicSource = ContextEpistemicSource.CONFIRMED_EVENT, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val m2 = ContextMarker(
            id = "b", source = "MemoryEngine2", category = ContextCategory.FACT,
            content = "Башня маяка стоит над скалами восточного залива.",
            ownerCharacterId = 2L, ownerName = "Борис",
            epistemicSource = ContextEpistemicSource.CONFIRMED_EVENT, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val out = ContextConflictResolver.resolve(listOf(m1, m2))
        assertTrue(out.conflicts.none { it.conflictType == ContextConflictType.FACT_CONTRADICTION || it.conflictType == ContextConflictType.PERSPECTIVE_DIFFERENCE })
    }

    @Test
    fun a03_twoCharactersSubjectiveOpinionsPreservedSeparately() {
        val m1 = ContextMarker(
            id = "op1", source = "RelationshipEngine", category = ContextCategory.BELIEF,
            content = "Советник союзник отряда и поддерживает наш план в башне.",
            ownerCharacterId = 1L, ownerName = "Алиса",
            epistemicSource = ContextEpistemicSource.CHARACTER_OPINION, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val m2 = ContextMarker(
            id = "op2", source = "RelationshipEngine", category = ContextCategory.BELIEF,
            content = "Советник предал отряд и не поддерживает наш план в башне.",
            ownerCharacterId = 2L, ownerName = "Борис",
            epistemicSource = ContextEpistemicSource.CHARACTER_OPINION, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val out = ContextConflictResolver.resolve(listOf(m1, m2))
        assertEquals(2, out.markers.size)
        val rec = out.conflicts.single()
        assertEquals(ContextConflictType.PERSPECTIVE_DIFFERENCE, rec.conflictType)
        assertEquals(ConflictStatus.PRESERVED_DIVERGENCE, rec.status)
    }

    @Test
    fun a04_unverifiedClaimVsConfirmedFactClassifiedCorrectly() {
        val confirmed = ContextMarker(
            id = "c1", source = "MemoryEngine2", category = ContextCategory.FACT,
            content = "Мост через реку открыт и охраняется стражей.",
            ownerCharacterId = 1L, ownerName = "Алиса",
            epistemicSource = ContextEpistemicSource.CONFIRMED_EVENT, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val claim = ContextMarker(
            id = "u1", source = "CurrentTurn", category = ContextCategory.BELIEF,
            content = "Мост через реку закрыт и не охраняется стражей.",
            ownerName = "Алекс",
            epistemicSource = ContextEpistemicSource.USER_STATEMENT, confirmationStatus = ContextConfirmationStatus.UNCONFIRMED
        )
        val out = ContextConflictResolver.resolve(listOf(confirmed, claim))
        val rec = out.conflicts.single()
        assertEquals(ContextConflictType.UNVERIFIED_CLAIM, rec.conflictType)
        assertEquals(ConflictStatus.UNCERTAIN, rec.status)
        assertEquals(ContextConfirmationStatus.CONFIRMED, out.markers.first { it.id == "c1" }.confirmationStatus)
    }

    @Test
    fun a05_temporalChangeSupersedesWithoutDeletingOldMarker() {
        val oldState = ContextMarker(
            id = "t1", source = "MemoryEngine2", category = ContextCategory.EVENT,
            content = "Ворота замка были заперты перед рассветом.",
            ownerCharacterId = 1L, ownerName = "Алиса", timestampMs = 1_000L,
            epistemicSource = ContextEpistemicSource.CONFIRMED_EVENT, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val newState = ContextMarker(
            id = "t2", source = "MemoryEngine2", category = ContextCategory.EVENT,
            content = "Ворота замка теперь открыты после рассвета.",
            ownerCharacterId = 1L, ownerName = "Алиса", timestampMs = 10_000L,
            epistemicSource = ContextEpistemicSource.CONFIRMED_EVENT, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val out = ContextConflictResolver.resolve(listOf(oldState, newState))
        assertEquals("Old historical marker must NOT be deleted", 2, out.markers.size)
        val rec = out.conflicts.single()
        assertEquals(ContextConflictType.TEMPORAL_CHANGE, rec.conflictType)
        assertEquals(ConflictStatus.SUPERSEDED, rec.status)
    }

    @Test
    fun a06_distinctConfirmedSourcesConflict() {
        val srcA = ContextMarker(
            id = "sA", source = "Lorebook", category = ContextCategory.KNOWLEDGE,
            content = "Капитан экспедиции выжил после крушения корабля.",
            timestampMs = 5_000L, epistemicSource = ContextEpistemicSource.SYSTEM_CORE, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val srcB = ContextMarker(
            id = "sB", source = "RoomArchive", category = ContextCategory.EVENT,
            content = "Капитан экспедиции погиб после крушения корабля.",
            timestampMs = 5_000L, epistemicSource = ContextEpistemicSource.OBSERVATION, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val out = ContextConflictResolver.resolve(listOf(srcA, srcB))
        val rec = out.conflicts.single()
        assertEquals(ContextConflictType.SOURCE_CONFLICT, rec.conflictType)
        assertEquals(ConflictStatus.OPEN, rec.status)
    }

    @Test
    fun a07_sameSourceConfirmedContradictionIsFactContradiction() {
        val m1 = ContextMarker(
            id = "f1", source = "MemoryEngine2", category = ContextCategory.FACT,
            content = "Ключ хранилища найден на столе начальника.",
            ownerCharacterId = 1L, timestampMs = 5_000L,
            epistemicSource = ContextEpistemicSource.CONFIRMED_EVENT, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val m2 = ContextMarker(
            id = "f2", source = "MemoryEngine2", category = ContextCategory.FACT,
            content = "Ключ хранилища потерян со стола начальника.",
            ownerCharacterId = 2L, timestampMs = 5_000L,
            epistemicSource = ContextEpistemicSource.CONFIRMED_EVENT, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val out = ContextConflictResolver.resolve(listOf(m1, m2))
        val rec = out.conflicts.single()
        assertEquals(ContextConflictType.FACT_CONTRADICTION, rec.conflictType)
    }

    @Test
    fun a08_suspicionRemainsUncertainInformationNeverFact() {
        val fact = ContextMarker(
            id = "cf", source = "MemoryEngine2", category = ContextCategory.FACT,
            content = "Стражник невиновен в краже печати советника.",
            epistemicSource = ContextEpistemicSource.CONFIRMED_EVENT, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val suspicion = ContextMarker(
            id = "sp", source = "MemoryEngine2", category = ContextCategory.ASSUMPTION,
            content = "Стражник виноват в краже печати советника.",
            epistemicSource = ContextEpistemicSource.SUSPICION, confirmationStatus = ContextConfirmationStatus.UNCONFIRMED,
            reliability = MemoryReliability.UNCERTAIN
        )
        val out = ContextConflictResolver.resolve(listOf(fact, suspicion))
        val rec = out.conflicts.single()
        assertEquals(ContextConflictType.UNCERTAIN_INFORMATION, rec.conflictType)
        assertEquals(ConflictStatus.UNCERTAIN, rec.status)
    }

    @Test
    fun a09_reprocessingSameDataIsIdempotentNoDuplicates() {
        val m1 = ContextMarker(
            id = "x1", source = "Lorebook", category = ContextCategory.KNOWLEDGE,
            content = "Архив открыт для учёных совета.",
            epistemicSource = ContextEpistemicSource.SYSTEM_CORE, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val m2 = ContextMarker(
            id = "x2", source = "MemoryEngine2", category = ContextCategory.EVENT,
            content = "Архив заперт для учёных совета.",
            epistemicSource = ContextEpistemicSource.OBSERVATION, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val pass1 = ContextConflictResolver.resolve(listOf(m1, m2), nowMs = 100L)
        val pass2 = ContextConflictResolver.resolve(listOf(m2, m1), previousConflicts = pass1.conflicts, nowMs = 200L)
        assertEquals(1, pass1.conflicts.size)
        assertEquals(1, pass2.conflicts.size)
        assertEquals(pass1.conflicts.single().id, pass2.conflicts.single().id)
        assertEquals("History must not duplicate unchanged status", 1, pass2.conflicts.single().history.size)
    }

    @Test
    fun a10_conflictStatusTransitionAppendsHistory() {
        val m1 = ContextMarker(
            id = "h1", source = "MemoryEngine2", category = ContextCategory.FACT,
            content = "Дверь башни открыта для гостей.",
            epistemicSource = ContextEpistemicSource.CONFIRMED_EVENT, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val m2 = ContextMarker(
            id = "h2", source = "CurrentTurn", category = ContextCategory.BELIEF,
            content = "Дверь башни заперта для гостей.",
            epistemicSource = ContextEpistemicSource.USER_STATEMENT, confirmationStatus = ContextConfirmationStatus.UNCONFIRMED
        )
        val first = ContextConflictResolver.resolve(listOf(m1, m2), nowMs = 1_000L)
        assertEquals(ConflictStatus.UNCERTAIN, first.conflicts.single().status)

        val m2Confirmed = m2.copy(
            source = "RoomArchive",
            epistemicSource = ContextEpistemicSource.OBSERVATION,
            confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val second = ContextConflictResolver.resolve(listOf(m1, m2Confirmed), previousConflicts = first.conflicts, nowMs = 2_000L)
        assertEquals(ContextConflictType.SOURCE_CONFLICT, second.conflicts.single().conflictType)
        assertEquals(ConflictStatus.OPEN, second.conflicts.single().status)
        assertEquals(2, second.conflicts.single().history.size)
    }

    @Test
    fun a11_preExistingDisputedMemoryPreservedIdempotently() {
        val disputed = ContextMarker(
            id = "dm1", source = "MemoryEngine2", category = ContextCategory.MEMORY,
            content = "Противоречие о дате прибытия поезда в город.",
            confirmationStatus = ContextConfirmationStatus.DISPUTED,
            epistemicSource = ContextEpistemicSource.CONFIRMED_EVENT
        )
        val out = ContextConflictResolver.resolve(listOf(disputed))
        assertEquals(1, out.conflicts.size)
        assertEquals(ContextConflictType.FACT_CONTRADICTION, out.conflicts.single().conflictType)
    }

    @Test
    fun a12_refiningInfoWithoutPolarityClashHasNoWarning() {
        val m1 = ContextMarker(
            id = "r1", source = "MemoryEngine2", category = ContextCategory.FACT,
            content = "Встреча назначена у старого фонтана площади.",
            epistemicSource = ContextEpistemicSource.CONFIRMED_EVENT, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val m2 = ContextMarker(
            id = "r2", source = "MemoryEngine2", category = ContextCategory.FACT,
            content = "Встреча назначена у старого фонтана площади ровно в восемь часов вечера.",
            epistemicSource = ContextEpistemicSource.CONFIRMED_EVENT, confirmationStatus = ContextConfirmationStatus.CONFIRMED
        )
        val out = ContextConflictResolver.resolve(listOf(m1, m2))
        assertTrue(out.conflictPromptLines.isEmpty())
    }

    // ==================== B. TOKEN BUDGET & ZERO-BYPASS PROMPTBUILDER ====================

    @Test
    fun b13_minimalWindowTriggersOptimizationAndStaysWithinCap() {
        val alice = makeCharacter(backstory = "Долгая история странствий через северные земли и древние леса. ".repeat(10))
        val history = (1..20).map { i ->
            ChatHistoryEntity(
                id = i.toLong(), userId = 1L, characterId = alice.id,
                userMessage = "Сообщение #$i с подробностями дороги и лагеря.",
                botResponse = "Ответ #$i с наблюдениями о ветре и костре.",
                timestamp = i * 1_000L
            )
        }
        val profile = ModelBudgetProfile.resolve(isLocal = true, localContextTokens = 1024, requestedReplyMaxTokens = 240)
        val res = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L, speaker = alice, persona = makePersona(),
                chatHistory = history, worldContext = makeWorld(),
                currentUserMessage = "Что дальше?", budgetProfile = profile, nowMs = 50_000L
            )
        )
        assertTrue(res.inspectionReport.budget.estimatedInputTokens <= profile.maxInputTokens)
        assertTrue(res.optimizationSteps.isNotEmpty())
        assertTrue(res.finalValidationPassed)
    }

    @Test
    fun b14_maxHistoryTrimmedPreservingLatestTurns() {
        val turns = (1..50).map { i ->
            ChatHistoryEntity(id = i.toLong(), userId = 1L, characterId = 1L, userMessage = "Ход $i", botResponse = "Ответ $i", timestamp = i * 1_000L)
        }
        val fitted = ContextBudgetManager.fitChatHistory(turns, maxTurns = 10, dialogueBudgetTokens = 100)
        assertTrue(fitted.isNotEmpty())
        assertEquals(50L, fitted.last().id)
        assertTrue(fitted.size <= 10)
    }

    @Test
    fun b15_hugeCoreTriggersMinimalCoreRebuildPreservingSpeakerName() {
        val verbose = makeCharacter(
            name = "Валерия",
            personality = "Чрезвычайно сложный характер с десятками нюансов. ".repeat(30),
            backstory = "Эпическая биография длиной в целую книгу событий и битв. ".repeat(40)
        )
        val tinyProfile = ModelBudgetProfile.resolve(isLocal = true, localContextTokens = 512, requestedReplyMaxTokens = 120)
        val res = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L, speaker = verbose, currentUserMessage = "Привет!",
                budgetProfile = tinyProfile, nowMs = 10_000L
            )
        )
        assertTrue(res.systemPrompt.contains("Валерия"))
        assertTrue(res.optimizationSteps.contains("step_7_minimal_core_rebuild"))
        assertTrue(res.inspectionReport.budget.estimatedInputTokens <= tinyProfile.maxInputTokens)
    }

    @Test
    fun b16_impossibleUserMessageThrowsControlledBudgetException() {
        val tinyProfile = ModelBudgetProfile.resolve(isLocal = true, localContextTokens = 512, requestedReplyMaxTokens = 160)
        val hugeUserMsg = "Очень длинное сообщение игрока которое невозможно уместить в маленькое окно модели. ".repeat(80)
        try {
            ContextManager2.buildContext(
                ContextBuildRequest(
                    userId = 1L, speaker = makeCharacter(),
                    currentUserMessage = hugeUserMsg,
                    budgetProfile = tinyProfile, nowMs = 10_000L
                )
            )
            fail("Expected ContextBudgetExceededException")
        } catch (ex: ContextBudgetExceededException) {
            assertFalse(ex.report.finalValidationPassed)
            assertTrue(ex.report.validationWarnings.isNotEmpty())
            assertTrue(ex.report.budget.estimatedInputTokens > tinyProfile.maxInputTokens)
        }
    }

    @Test
    fun b17_brokenTokenizerFallsBackConservativelyWithWarning() {
        val res = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L, speaker = makeCharacter(),
                currentUserMessage = "Привет, как дела?",
                tokenizer = { throw RuntimeException("tokenizer offline") },
                nowMs = 10_000L
            )
        )
        assertNotNull(res.inspectionReport.tokenizerWarning)
        assertTrue(res.inspectionReport.budget.estimatedInputTokens > 0)
        assertTrue(res.inspectionReport.budget.tokenizerMode.contains("fallback"))
    }

    @Test
    fun b18_providerProfilesHaveDistinctTokenEstimators() {
        val local = ContextTokenEstimator.profileFor(ModelBudgetProfile.resolve(isLocal = true, localContextTokens = 2048))
        val gemini = ContextTokenEstimator.profileFor(ModelBudgetProfile.resolve(isLocal = false, providerName = "Gemini", modelName = "gemini-2.5"))
        val deepseek = ContextTokenEstimator.profileFor(ModelBudgetProfile.resolve(isLocal = false, providerName = "DeepSeek", modelName = "deepseek-chat"))
        val polza = ContextTokenEstimator.profileFor(ModelBudgetProfile.resolve(isLocal = false, providerName = "Polza", modelName = "gpt-4o"))
        assertTrue(local.id != gemini.id)
        assertTrue(gemini.id != deepseek.id)
        assertTrue(deepseek.id != polza.id)
    }

    @Test
    fun b19_cyrillicEstimatedMoreConservativelyThanLatin() {
        val cyr = "Привет мир это длинное русское предложение для проверки токенизации"
        val lat = "Hello world this is a long english sentence for tokenization checking"
        assertTrue(ContextTokenEstimator.estimate(cyr) > ContextTokenEstimator.estimate(lat))
    }

    @Test
    fun b20_promptBuilderNeverReinjectsDroppedRoomRelations() {
        val alice = makeCharacter(id = 1L, name = "Алиса")
        val bob = makeCharacter(id = 2L, name = "Борис")
        val droppedRelMarker = "СЕКРЕТНАЯ_ОТНОШЕНЧЕСКАЯ_СТРОКА_999"
        val req = ContextBuildRequest(
            userId = 1L, speaker = alice, otherCharacters = listOf(bob),
            roomId = 3L, roomName = "Зал",
            characterRelationsSummary = List(20) { "Отношение #$it: $droppedRelMarker" },
            budgetProfile = ModelBudgetProfile.resolve(isLocal = true, localContextTokens = 1024, requestedReplyMaxTokens = 200),
            currentUserMessage = "Привет", nowMs = 10_000L
        )
        val res = ContextManager2.buildContext(req)
        val selectedRels = res.selectedMarkers.count { it.category == ContextCategory.RELATIONSHIP }
        if (selectedRels == 0) {
            assertFalse("Dropped room relations must NEVER be re-injected by PromptBuilder", res.systemPrompt.contains(droppedRelMarker))
        }
    }

    @Test
    fun b21_promptBuilderNeverBypassesDroppedWorldContextOn4kWindow() {
        val worldMarker = "УНИКАЛЬНАЯ_ДЕТАЛЬ_МИРА_XYZ"
        val profile = ModelBudgetProfile.resolve(isLocal = true, localContextTokens = 4096, requestedReplyMaxTokens = 400)
        val res = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L, speaker = makeCharacter(),
                worldContext = makeWorld(rules = worldMarker),
                memoryEntities = (1..20).map {
                    MemoryEntity(id = it.toLong(), userId = 1L, characterId = 1L, content = "Очень важное воспоминание #$it " + "текст ".repeat(40), importance = 2.0f)
                },
                budgetProfile = profile,
                currentUserMessage = "Расскажи о воспоминаниях", nowMs = 10_000L
            )
        )
        val worldSelected = res.selectedMarkers.any { it.category == ContextCategory.WORLD_STATE }
        if (!worldSelected) {
            assertFalse("World context must not sneak into prompt when dropped by budget", res.systemPrompt.contains(worldMarker))
        }
    }

    @Test
    fun b22_promptBuilderRespectsDroppedEmotionWhenTight() {
        val emo = CharacterEmotionEntity(userId = 1L, characterId = 1L, moodLabel = "Ярость", irritation = 90, updatedAt = 5_000L)
        val tinyProfile = ModelBudgetProfile.resolve(isLocal = true, localContextTokens = 512, requestedReplyMaxTokens = 120)
        val res = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L, speaker = makeCharacter(), emotionState = emo,
                currentUserMessage = "Привет", budgetProfile = tinyProfile, nowMs = 10_000L
            )
        )
        val emoSelected = res.selectedMarkers.any { it.category == ContextCategory.EMOTION }
        if (!emoSelected) {
            assertFalse("Emotion must not bypass budget manager", res.systemPrompt.contains("ЭМОЦИОНАЛЬНОЕ СОСТОЯНИЕ"))
        }
    }

    @Test
    fun b23_noDuplicatePromiseBulletsAcrossPromptSections() {
        val promiseText = "Обещаю вернуть серебряный компас на пристани"
        val res = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L, speaker = makeCharacter(),
                chatHistory = listOf(
                    ChatHistoryEntity(id = 1L, userId = 1L, characterId = 1L, userMessage = "Вернёшь?", botResponse = promiseText, timestamp = 1_000L)
                ),
                currentUserMessage = "Помнишь про компас?",
                nowMs = 20_000L
            )
        )
        val occurrences = Regex("серебряный компас", RegexOption.IGNORE_CASE).findAll(res.systemPrompt).count()
        assertEquals("Promise bullet must appear only once in systemPrompt", 1, occurrences)
    }

    @Test
    fun b24_inspectorActualMessagesSummaryMatchesAssembledMessages() {
        val res = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L, speaker = makeCharacter(), persona = makePersona(),
                currentUserMessage = "Тест инспектора", nowMs = 10_000L
            )
        )
        assertEquals(res.messages.size, res.inspectionReport.actualMessagesSummary.size)
        assertTrue(res.inspectionReport.actualMessagesSummary.first().contains("system"))
        assertTrue(res.inspectionReport.actualMessagesSummary.last().contains("Тест инспектора"))
    }

    // ==================== C. GROUP ISOLATION & SECURITY ====================

    @Test
    fun c25_nullSceneStateFailsClosedInRoom() {
        val alice = makeCharacter(id = 1L, name = "Алиса")
        val bobMsg = RoomChatMessageEntity(
            id = 1L, roomId = 5L, userId = 1L, characterId = 2L,
            senderType = "character", senderName = "Борис",
            content = "Секретный пароль 884422", timestamp = 2_000L
        )
        val req = ContextBuildRequest(
            userId = 1L, speaker = alice, roomId = 5L, roomName = "Комната",
            sceneState = null, roomMessages = listOf(bobMsg), currentUserMessage = "Привет", nowMs = 5_000L
        )
        val (visible, excluded) = ContextFilter.filterVisibleRoomMessages(listOf(bobMsg), req)
        assertTrue("Missing ScenePresenceState MUST fail closed", visible.isEmpty())
        assertEquals("missing_scene_presence_fail_closed", excluded.single().reason)
        assertTrue(excluded.single().isSecurityRestriction)
    }

    @Test
    fun c26_sceneStateWithoutSpeakerTrackFailsClosed() {
        val alice = makeCharacter(id = 1L, name = "Алиса")
        val state = makeSceneWith(entries = listOf("Борис" to 1_100L))
        val msg = RoomChatMessageEntity(
            id = 2L, roomId = 5L, userId = 1L, characterId = 2L,
            senderType = "character", senderName = "Борис",
            content = "Только для тех кто здесь", timestamp = 2_000L
        )
        val req = ContextBuildRequest(
            userId = 1L, speaker = alice, roomId = 5L, sceneState = state,
            roomMessages = listOf(msg), nowMs = 3_000L
        )
        val (visible, excluded) = ContextFilter.filterVisibleRoomMessages(listOf(msg), req)
        assertTrue(visible.isEmpty())
        assertEquals("unconfirmed_speaker_presence_fail_closed", excluded.single().reason)
    }

    @Test
    fun c27_privateWhisperToOtherParticipantExcluded() {
        val alice = makeCharacter(id = 1L, name = "Алиса")
        val state = makeSceneWith(entries = listOf("Алиса" to 1_100L, "Борис" to 1_100L))
        val whisper = RoomChatMessageEntity(
            id = 3L, roomId = 5L, userId = 1L, characterId = 2L,
            senderType = "character", senderName = "Борис",
            content = "[Шёпот для Карл] Я спрятал карту под половицей", timestamp = 2_000L
        )
        val req = ContextBuildRequest(userId = 1L, speaker = alice, roomId = 5L, sceneState = state, nowMs = 3_000L)
        val (visible, excluded) = ContextFilter.filterVisibleRoomMessages(listOf(whisper), req)
        assertTrue(visible.isEmpty())
        assertEquals("private_room_message_isolation", excluded.single().reason)
    }

    @Test
    fun c28_privateWhisperAddressedToSpeakerIsVisible() {
        val alice = makeCharacter(id = 1L, name = "Алиса")
        val state = makeSceneWith(entries = listOf("Алиса" to 1_100L, "Борис" to 1_100L))
        val whisper = RoomChatMessageEntity(
            id = 4L, roomId = 5L, userId = 1L, characterId = 2L,
            senderType = "character", senderName = "Борис",
            content = "[Шёпот для Алиса] Будь осторожна у выхода", timestamp = 2_000L
        )
        val req = ContextBuildRequest(userId = 1L, speaker = alice, roomId = 5L, sceneState = state, nowMs = 3_000L)
        val (visible, _) = ContextFilter.filterVisibleRoomMessages(listOf(whisper), req)
        assertEquals(1, visible.size)
    }

    @Test
    fun c29_characterJoinedAfterEventCannotSeeIt() {
        val alice = makeCharacter(id = 1L, name = "Алиса")
        val state = makeSceneWith(entries = listOf("Борис" to 1_100L, "Алиса" to 5_000L))
        val early = RoomChatMessageEntity(
            id = 5L, roomId = 5L, userId = 1L, characterId = 2L,
            senderType = "character", senderName = "Борис", content = "Ранний секрет", timestamp = 2_000L
        )
        val req = ContextBuildRequest(userId = 1L, speaker = alice, roomId = 5L, sceneState = state, nowMs = 6_000L)
        val (visible, excluded) = ContextFilter.filterVisibleRoomMessages(listOf(early), req)
        assertTrue(visible.isEmpty())
        assertEquals("speaker_absent_at_event", excluded.single().reason)
    }

    @Test
    fun c30_characterExitedBeforeEventCannotSeeIt() {
        val alice = makeCharacter(id = 1L, name = "Алиса")
        var state = makeSceneWith(entries = listOf("Алиса" to 1_100L, "Борис" to 1_100L))
        state = ScenePresenceTracker.recordExit(state, "Алиса", timestampMs = 3_000L)
        val later = RoomChatMessageEntity(
            id = 6L, roomId = 5L, userId = 1L, characterId = 2L,
            senderType = "character", senderName = "Борис", content = "После ухода Алисы", timestamp = 4_000L
        )
        val req = ContextBuildRequest(userId = 1L, speaker = alice, roomId = 5L, sceneState = state, nowMs = 5_000L)
        val (visible, _) = ContextFilter.filterVisibleRoomMessages(listOf(later), req)
        assertTrue(visible.isEmpty())
    }

    @Test
    fun c31_exitAndReenterHidesOnlyAbsenceGap() {
        val alice = makeCharacter(id = 1L, name = "Алиса")
        var state = makeSceneWith(entries = listOf("Алиса" to 1_100L, "Борис" to 1_100L))
        state = ScenePresenceTracker.recordExit(state, "Алиса", timestampMs = 3_000L)
        state = ScenePresenceTracker.recordEnter(state, "Алиса", timestampMs = 6_000L)
        val before = RoomChatMessageEntity(id = 1L, roomId = 5L, userId = 1L, characterId = 2L, senderType = "character", senderName = "Борис", content = "До ухода", timestamp = 2_000L)
        val during = RoomChatMessageEntity(id = 2L, roomId = 5L, userId = 1L, characterId = 2L, senderType = "character", senderName = "Борис", content = "Во время отсутствия", timestamp = 4_500L)
        val after = RoomChatMessageEntity(id = 3L, roomId = 5L, userId = 1L, characterId = 2L, senderType = "character", senderName = "Борис", content = "После возврата", timestamp = 7_000L)
        val req = ContextBuildRequest(userId = 1L, speaker = alice, roomId = 5L, sceneState = state, nowMs = 8_000L)
        val (visible, _) = ContextFilter.filterVisibleRoomMessages(listOf(before, during, after), req)
        assertEquals(listOf(1L, 3L), visible.map { it.id })
    }

    @Test
    fun c32_explicitRelayGrantsIndirectKnowledgeAsHearsay() {
        val alice = makeCharacter(id = 1L, name = "Алиса")
        val state = makeSceneWith(entries = listOf("Борис" to 1_100L))
        val relayed = RoomChatMessageEntity(
            id = 42L, roomId = 5L, userId = 1L, characterId = 2L,
            senderType = "character", senderName = "Борис",
            content = "Я обещаю доставить письмо на вокзал", timestamp = 2_000L
        )
        val req = ContextBuildRequest(
            userId = 1L, speaker = alice, roomId = 5L, sceneState = state,
            roomMessages = listOf(relayed),
            knownParticipantRelayMap = mapOf(42L to setOf("Алиса")),
            nowMs = 5_000L
        )
        val (visible, _) = ContextFilter.filterVisibleRoomMessages(listOf(relayed), req)
        assertEquals(1, visible.size)
        val markers = ContextCollector.collect(req)
        val promiseMarker = markers.first { it.id.startsWith("room_promise_") }
        assertEquals(ContextEpistemicSource.HEARSAY, promiseMarker.epistemicSource)
        assertTrue(promiseMarker.isRelayed)
    }

    @Test
    fun c33_corruptedTimestampFailsClosed() {
        val alice = makeCharacter(id = 1L, name = "Алиса")
        val state = makeSceneWith(entries = listOf("Алиса" to 1_100L))
        val corrupt = RoomChatMessageEntity(id = 9L, roomId = 5L, userId = 1L, characterId = 2L, senderType = "character", senderName = "Борис", content = "Битое время", timestamp = 0L)
        val req = ContextBuildRequest(userId = 1L, speaker = alice, roomId = 5L, sceneState = state, nowMs = 5_000L)
        val (visible, excluded) = ContextFilter.filterVisibleRoomMessages(listOf(corrupt), req)
        assertTrue(visible.isEmpty())
        assertEquals("corrupted_timestamp_fail_closed", excluded.single().reason)
    }

    @Test
    fun c34_crossAccountUserIdMismatchStrictlyBlocked() {
        val alice = makeCharacter(id = 1L, userId = 1L, name = "Алиса")
        val foreignMem = MemoryEntity(id = 55L, userId = 999L, characterId = 1L, content = "ЧУЖОЙ АККАУНТ СЕКРЕТ")
        val foreignGoal = CharacterGoalEntity(id = 56L, userId = 999L, characterId = 1L, title = "ЧУЖАЯ ЦЕЛЬ")
        val foreignLore = LoreEntryEntity(id = 57L, userId = 999L, title = "ЧУЖОЙ ЛОР", content = "ДАННЫЕ 999")
        val foreignMsg = RoomChatMessageEntity(id = 58L, roomId = 5L, userId = 999L, characterId = 1L, senderType = "character", senderName = "Борис", content = "ЧУЖАЯ КОМНАТА", timestamp = 2_000L)
        val req = ContextBuildRequest(
            userId = 1L, speaker = alice, roomId = 5L,
            memoryEntities = listOf(foreignMem), goalEntities = listOf(foreignGoal),
            loreEntities = listOf(foreignLore), roomMessages = listOf(foreignMsg),
            nowMs = 5_000L
        )
        val res = ContextManager2.buildContext(req)
        assertFalse(res.systemPrompt.contains("ЧУЖОЙ АККАУНТ"))
        assertFalse(res.systemPrompt.contains("ЧУЖАЯ ЦЕЛЬ"))
        assertFalse(res.systemPrompt.contains("ЧУЖОЙ ЛОР"))
        assertFalse(res.messages.joinToString("\n") { it.content }.contains("ЧУЖАЯ КОМНАТА"))
    }

    @Test
    fun c35_ownerOnlySecretsIsolatedAndRedactedInReport() {
        val alice = makeCharacter(id = 1L, name = "Алиса")
        val secretText = "Украла золотой перстень архивариуса"
        val bobSecretGoal = CharacterGoalEntity(id = 77L, userId = 1L, characterId = 2L, title = secretText, secrecyLevel = "SECRET", status = "ACTIVE")
        val res = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L, speaker = alice, otherCharacters = listOf(makeCharacter(id = 2L, name = "Борис")),
                roomId = 7L, goalEntities = listOf(bobSecretGoal), forbiddenPrivateFacts = listOf(secretText),
                currentUserMessage = "Привет", nowMs = 5_000L
            )
        )
        assertFalse(res.systemPrompt.contains(secretText))
        assertTrue(res.inspectionReport.securityExcludedCount >= 1)
        assertFalse(res.inspectionReport.excludedItems.any { it.preview.contains("перстень") })
    }

    @Test
    fun c36_privateMemoryOfAnotherCharacterBlockedInRoom() {
        val alice = makeCharacter(id = 1L, name = "Алиса")
        val bobMem = MemoryEntity(id = 88L, userId = 1L, characterId = 2L, content = "Личный секрет Бориса о детстве")
        val req = ContextBuildRequest(
            userId = 1L, speaker = alice, otherCharacters = listOf(makeCharacter(id = 2L, name = "Борис")),
            roomId = 5L, memoryEntities = listOf(bobMem), nowMs = 5_000L
        )
        val filtered = ContextFilter.filter(ContextCollector.collect(req), req)
        assertTrue(filtered.allowed.none { it.id == "mem_88" })
        assertTrue(filtered.excluded.any { it.reason == "private_dialogue_isolation" })
    }

    // ==================== D. CACHE INTEGRITY & CONCURRENCY ====================

    @Test
    fun d37_firstBuildMissesRepeatedHits() {
        val req = ContextBuildRequest(userId = 1L, speaker = makeCharacter(id = 10L), currentUserMessage = "Hi", nowMs = 1_000L)
        assertFalse(ContextManager2.buildContext(req).inspectionReport.cacheHit)
        assertTrue(ContextManager2.buildContext(req).inspectionReport.cacheHit)
    }

    @Test
    fun d38_memoryInvalidationForcesCacheMiss() {
        val req = ContextBuildRequest(userId = 1L, speaker = makeCharacter(id = 11L), currentUserMessage = "Hi", nowMs = 1_000L)
        ContextManager2.buildContext(req)
        ContextCache.invalidateForCharacter(1L, 11L, ContextCacheDomain.MEMORY)
        assertFalse(ContextManager2.buildContext(req).inspectionReport.cacheHit)
    }

    @Test
    fun d39_emotionInvalidationForcesCacheMiss() {
        val req = ContextBuildRequest(userId = 1L, speaker = makeCharacter(id = 12L), currentUserMessage = "Hi", nowMs = 1_000L)
        ContextManager2.buildContext(req)
        ContextCache.invalidateForCharacter(1L, 12L, ContextCacheDomain.EMOTION)
        assertFalse(ContextManager2.buildContext(req).inspectionReport.cacheHit)
    }

    @Test
    fun d40_relationshipInvalidationForcesCacheMiss() {
        val req = ContextBuildRequest(userId = 1L, speaker = makeCharacter(id = 13L), currentUserMessage = "Hi", nowMs = 1_000L)
        ContextManager2.buildContext(req)
        ContextCache.invalidateForCharacter(1L, 13L, ContextCacheDomain.RELATIONSHIP)
        assertFalse(ContextManager2.buildContext(req).inspectionReport.cacheHit)
    }

    @Test
    fun d41_sceneInvalidationForcesCacheMiss() {
        val req = ContextBuildRequest(userId = 1L, speaker = makeCharacter(id = 14L), roomId = 9L, sceneId = "s1", currentUserMessage = "Hi", nowMs = 1_000L)
        ContextManager2.buildContext(req)
        ContextCache.invalidateForRoom(1L, 9L, ContextCacheDomain.SCENE)
        assertFalse(ContextManager2.buildContext(req).inspectionReport.cacheHit)
    }

    @Test
    fun d42_accessInvalidationForcesCacheMiss() {
        val req = ContextBuildRequest(userId = 1L, speaker = makeCharacter(id = 15L), currentUserMessage = "Hi", nowMs = 1_000L)
        ContextManager2.buildContext(req)
        ContextCache.invalidateForAccess(1L, characterId = 15L)
        assertFalse(ContextManager2.buildContext(req).inspectionReport.cacheHit)
    }

    @Test
    fun d43_modelChangeIsolatesCacheEntry() {
        val alice = makeCharacter(id = 16L)
        val p1 = ModelBudgetProfile.resolve(isLocal = false, providerName = "DeepSeek", modelName = "v3")
        val p2 = ModelBudgetProfile.resolve(isLocal = true, localContextTokens = 2048, providerName = "Local", modelName = "Mini")
        ContextManager2.buildContext(ContextBuildRequest(userId = 1L, speaker = alice, budgetProfile = p1))
        val second = ContextManager2.buildContext(ContextBuildRequest(userId = 1L, speaker = alice, budgetProfile = p2))
        assertFalse("Different model/window must not reuse cached slice", second.inspectionReport.cacheHit)
    }

    @Test
    fun d44_twoUsersWithSameCharacterIdNeverCollide() {
        val u1Char = makeCharacter(id = 50L, userId = 1L, name = "Алиса_1")
        val u2Char = makeCharacter(id = 50L, userId = 2L, name = "Алиса_2")
        val r1 = ContextManager2.buildContext(ContextBuildRequest(userId = 1L, speaker = u1Char))
        val r2 = ContextManager2.buildContext(ContextBuildRequest(userId = 2L, speaker = u2Char))
        assertFalse(r2.inspectionReport.cacheHit)
        assertTrue(r1.systemPrompt.contains("Алиса_1"))
        assertTrue(r2.systemPrompt.contains("Алиса_2"))
        assertFalse(r2.systemPrompt.contains("Алиса_1"))
    }

    @Test
    fun d45_concurrentCacheAccessAndInvalidationIsThreadSafe() {
        val pool = Executors.newFixedThreadPool(6)
        try {
            val tasks = (1..24).map { idx ->
                Callable {
                    val uid = (idx % 2 + 1).toLong()
                    val cid = (idx % 3 + 100).toLong()
                    if (idx % 5 == 0) {
                        ContextCache.invalidateForCharacter(uid, cid, ContextCacheDomain.MEMORY)
                    }
                    val res = ContextManager2.buildContext(
                        ContextBuildRequest(userId = uid, speaker = makeCharacter(id = cid, userId = uid, name = "Hero_${uid}_$cid"))
                    )
                    res.systemPrompt.contains("Hero_${uid}_$cid")
                }
            }
            val results = pool.invokeAll(tasks).map { it.get() }
            assertTrue("All concurrent builds must preserve strict speaker identity", results.all { it })
        } finally {
            pool.shutdownNow()
        }
    }

    // ==================== E. RESPONSE VERSIONING & LONG HISTORY ====================

    @Test
    fun e46_longHistoryRecoversEarlyPromiseOutsideWindow() {
        val alice = makeCharacter(id = 1L, name = "Алиса")
        val turns = mutableListOf(
            ChatHistoryEntity(id = 1L, userId = 1L, characterId = 1L, userMessage = "Поможешь?", botResponse = "Я обещаю вернуть синий дневник отца.", timestamp = 1_000L)
        )
        for (i in 2..45) {
            turns += ChatHistoryEntity(id = i.toLong(), userId = 1L, characterId = 1L, userMessage = "Разговор $i о погоде", botResponse = "Да, спокойно $i", timestamp = i * 60_000L)
        }
        val res = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L, speaker = alice, chatHistory = turns,
                currentUserMessage = "Не забыла про синий дневник?",
                budgetProfile = ModelBudgetProfile.resolve(isLocal = true, localContextTokens = 2048),
                nowMs = 5_000_000L
            )
        )
        assertTrue(res.systemPrompt.contains("синий дневник", ignoreCase = true))
    }

    @Test
    fun e47_regenerationUsesActiveVersionContentNotRejectedDraft() {
        val turn = ChatHistoryEntity(
            id = 1L, userId = 1L, characterId = 1L,
            userMessage = "Дай обещание", botResponse = "Я обещаю сжечь старый свиток", timestamp = 1_000L
        )
        val res = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L, speaker = makeCharacter(), chatHistory = listOf(turn),
                isRegeneration = true,
                activeVersionContent = "Я обещаю сохранить старый свиток в целости",
                currentUserMessage = "Повтори своё решение", nowMs = 5_000L
            )
        )
        assertTrue(res.systemPrompt.contains("сохранить старый свиток"))
        assertFalse(res.systemPrompt.contains("сжечь старый свиток"))
    }

    @Test
    fun e48_rejectedAlternativeDoesNotPolluteCacheWhenVersionChanges() {
        val reqV1 = ContextBuildRequest(userId = 1L, speaker = makeCharacter(id = 30L), selectedVersionId = 101L)
        val reqV2 = reqV1.copy(selectedVersionId = 102L)
        ContextManager2.buildContext(reqV1)
        assertFalse(ContextManager2.buildContext(reqV2).inspectionReport.cacheHit)
    }

    @Test
    fun e49_regenerationExcludesGreetingRepetition() {
        val alice = makeCharacter(greeting = "УНИКАЛЬНОЕ_ПРИВЕТСТВИЕ")
        val res = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L, speaker = alice, isAutonomousTurn = true,
                currentUserMessage = "Инициатива", nowMs = 1_000L
            )
        )
        assertFalse(res.messages.any { it.content.contains("УНИКАЛЬНОЕ_ПРИВЕТСТВИЕ") })
    }

    @Test
    fun e50_userAssumptionNeverPromotedToConfirmedEvent() {
        val req = ContextBuildRequest(
            userId = 1L, speaker = makeCharacter(),
            currentUserMessage = "Возможно, кажется стражник украл ключ", nowMs = 10_000L
        )
        val m = ContextCollector.collect(req).first { it.id == "current_user_turn" }
        assertEquals(ContextEpistemicSource.ASSUMPTION, m.epistemicSource)
        assertEquals(ContextConfirmationStatus.UNCONFIRMED, m.confirmationStatus)
    }

    // ==================== F. FAILURE HANDLING & CORRUPTED DATA ====================

    @Test
    fun f51_emptyInputsBuildCleanlyWithoutErrors() {
        val res = ContextManager2.buildContext(ContextBuildRequest(userId = 1L, speaker = makeCharacter()))
        assertTrue(res.finalValidationPassed)
        assertTrue(res.systemPrompt.contains("Алиса"))
        assertTrue(res.inspectionReport.validationWarnings.isEmpty())
    }

    @Test
    fun f52_negativeTimestampsNormalizedSafely() {
        val mem = MemoryEntity(id = 1L, userId = 1L, characterId = 1L, content = "Старый факт", eventDate = -999L, updatedAt = -10L)
        val markers = ContextCollector.collect(ContextBuildRequest(userId = 1L, speaker = makeCharacter(), memoryEntities = listOf(mem), nowMs = 10_000L))
        val m = markers.first { it.id == "mem_1" }
        assertEquals(0L, m.timestampMs)
    }

    @Test
    fun f53_blankMemoriesLoreGoalsIgnored() {
        val markers = ContextCollector.collect(
            ContextBuildRequest(
                userId = 1L, speaker = makeCharacter(),
                memoryEntities = listOf(MemoryEntity(id = 1L, userId = 1L, characterId = 1L, content = "   ")),
                loreEntities = listOf(LoreEntryEntity(id = 2L, userId = 1L, title = "", content = "   ")),
                goalEntities = listOf(CharacterGoalEntity(id = 3L, userId = 1L, characterId = 1L, title = "   ")),
                nowMs = 10_000L
            )
        )
        assertTrue(markers.none { it.id in setOf("mem_1", "lore_2", "goal_3") })
    }

    @Test
    fun f54_cacheDisabledReportsBypassReason() {
        val req = ContextBuildRequest(userId = 1L, speaker = makeCharacter(), cacheDisabled = true)
        val res = ContextManager2.buildContext(req)
        assertFalse(res.inspectionReport.cacheHit)
        assertEquals("cache_disabled", res.inspectionReport.cacheBypassReason)
    }

    @Test
    fun f55_speakerAccountMismatchReturnsEmptyWithWarning() {
        val foreignSpeaker = makeCharacter(id = 1L, userId = 99L, name = "Чужой")
        val col = ContextCollector.collectWithDiagnostics(ContextBuildRequest(userId = 1L, speaker = foreignSpeaker))
        assertTrue(col.markers.isEmpty())
        assertTrue(col.warnings.isNotEmpty())
    }

    // ==================== G. REGRESSION ACROSS MODES & PROVIDERS ====================

    @Test
    fun g56_standardChatBuildValidatesCleanly() {
        val res = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L, speaker = makeCharacter(), persona = makePersona(),
                currentUserMessage = "Привет, Алиса!", mode = "friendship", nowMs = 10_000L
            )
        )
        assertTrue(res.finalValidationPassed)
        assertTrue(res.messages.any { it.role == "user" && it.content.contains("Привет, Алиса!") })
    }

    @Test
    fun g57_autonomousTurnBuildValidatesCleanly() {
        val res = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L, speaker = makeCharacter(), isAutonomousTurn = true,
                additionalInstructions = "Прояви инициативу.", currentUserMessage = "[Пауза в диалоге]", nowMs = 10_000L
            )
        )
        assertTrue(res.finalValidationPassed)
        assertTrue(res.systemPrompt.contains("Прояви инициативу."))
    }

    @Test
    fun g58_groupRoomWithVerifiedPresenceIncludesWitnessedOnly() {
        val alice = makeCharacter(id = 1L, name = "Алиса")
        val bob = makeCharacter(id = 2L, name = "Борис")
        val state = makeSceneWith(entries = listOf("Борис" to 1_100L, "Алиса" to 3_000L))
        val unseen = RoomChatMessageEntity(id = 1L, roomId = 5L, userId = 1L, characterId = 2L, senderType = "character", senderName = "Борис", content = "Тайная фраза до входа", timestamp = 1_500L)
        val seen = RoomChatMessageEntity(id = 2L, roomId = 5L, userId = 1L, characterId = 2L, senderType = "character", senderName = "Борис", content = "Приветствую, Алиса!", timestamp = 3_500L)
        val res = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L, speaker = alice, otherCharacters = listOf(bob),
                roomId = 5L, roomName = "Библиотека", sceneState = state,
                roomMessages = listOf(unseen, seen), currentUserMessage = "О чём речь?", nowMs = 4_000L
            )
        )
        val allText = res.messages.joinToString("\n") { it.content }
        assertFalse(allText.contains("Тайная фраза до входа"))
        assertTrue(allText.contains("Приветствую, Алиса!"))
    }

    @Test
    fun g59_polzaOpenAiCompatibleProfileValidates() {
        val profile = ModelBudgetProfile.resolve(isLocal = false, providerName = "Polza", modelName = "gpt-4o", requestedReplyMaxTokens = 600)
        assertTrue(profile.contextWindowTokens >= 32768)
        val res = ContextManager2.buildContext(ContextBuildRequest(userId = 1L, speaker = makeCharacter(), budgetProfile = profile, currentUserMessage = "Тест Polza"))
        assertTrue(res.finalValidationPassed)
        assertEquals("openai_compat_estimated", res.inspectionReport.budget.providerProfile)
    }

    @Test
    fun g60_deepSeekProfileResolves32kAndValidates() {
        val profile = ModelBudgetProfile.resolve(isLocal = false, providerName = "DeepSeek", modelName = "deepseek-chat", requestedReplyMaxTokens = 512)
        assertEquals(32768, profile.contextWindowTokens)
        val res = ContextManager2.buildContext(ContextBuildRequest(userId = 1L, speaker = makeCharacter(), budgetProfile = profile, currentUserMessage = "Тест DeepSeek"))
        assertTrue(res.finalValidationPassed)
        assertEquals("deepseek_qwen_estimated", res.inspectionReport.budget.providerProfile)
    }

    @Test
    fun g61_localGguf2048ProfileCompactsAndValidates() {
        val profile = ModelBudgetProfile.resolve(isLocal = true, localContextTokens = 2048, providerName = "Local llama.cpp", modelName = "Qwen-3B-Q4", requestedReplyMaxTokens = 360)
        val res = ContextManager2.buildContext(
            ContextBuildRequest(
                userId = 1L, speaker = makeCharacter(), compactNarrativeForLocal = true,
                budgetProfile = profile, currentUserMessage = "Тест локальной модели"
            )
        )
        assertTrue(res.finalValidationPassed)
        assertTrue(res.inspectionReport.budget.estimatedInputTokens <= profile.maxInputTokens)
        assertEquals("local_gguf_conservative", res.inspectionReport.budget.providerProfile)
    }
}
