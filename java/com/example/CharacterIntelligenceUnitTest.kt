package com.example

import com.example.data.ai.CharacterConsistencyChecker
import com.example.data.ai.CharacterCoreBuilder
import com.example.data.ai.ConsistencyIssueType
import com.example.data.ai.EmotionPersonalityDynamics
import com.example.data.ai.HybridAiRepository
import com.example.data.ai.LlmCallResponse
import com.example.data.ai.MemoryRetriever
import com.example.data.ai.PersonalityEngine
import com.example.data.ai.PromptBuilder
import com.example.data.ai.SentenceRhythm
import com.example.data.ai.UnifiedMessage
import com.example.data.ai.UnifiedSequenceExecutor
import com.example.data.ai.VocabularyRegister
import com.example.data.local.CharacterEmotionEntity
import com.example.data.local.CharacterEntity
import com.example.data.local.EmotionAnalyzer
import com.example.data.local.MemoryEntity
import com.example.data.local.PersonaEntity
import com.example.data.local.RoomChatMessageEntity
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

class CharacterIntelligenceUnitTest {

    private val bluntSoldier = CharacterEntity(
        id = 1L,
        userId = 1L,
        name = "Гром",
        role = "Солдат",
        personality = "Суровый, прямолинейный, недоверчивый, сдержанный. Не терпит предательства.",
        temperament = "Стоик, флегматик",
        backstory = "Двадцать лет провёл на границе в осадных гарнизонах.",
        voice = "Хриплый, спокойный",
        speechStyle = "Короткие рубленые фразы, сухой тон без лишних слов",
        goals = "Довести отряд живым до перевала",
        fearsAndSecrets = "Боится повторить ошибку у северного моста",
        userRelation = "Недоверчивый незнакомец",
        keyTraits = "прямой, прагматичный, не врёт, не предаёт",
        autonomousEnabled = true
    )

    private val softIndecisiveSoldier = CharacterEntity(
        id = 3L,
        userId = 1L,
        name = "Митя",
        role = "Солдат",
        personality = "Мягкий, застенчивый, нерешительный, добрый, тревожный.",
        temperament = "Меланхолик",
        backstory = "Недавно зачислен в караул, мечтает вернуться в пекарню отца.",
        voice = "Тихий",
        speechStyle = "Осторожные фразы с паузами и многоточиями",
        goals = "Избежать лишней крови и вернуться домой",
        userRelation = "Смущённый попутчик",
        keyTraits = "мягкий, осторожный, избегает конфликтов",
        autonomousEnabled = true
    )

    private val diplomatScholar = CharacterEntity(
        id = 2L,
        userId = 1L,
        name = "Лина",
        role = "Учёный-архивариус и дипломат",
        personality = "Вежливая, аналитическая, импульсивная при несправедливости. Ценит правду, но вынуждена скрывать печать ордена.",
        temperament = "Холерик",
        backstory = "Выросла при архиве столицы, вела переговоры между домами.",
        voice = "Мягкий, размеренный",
        speechStyle = "Формальный интеллектуальный слог, длинные выверенные предложения",
        goals = "Расшифровать древний кодекс до совета",
        fearsAndSecrets = "Скрывает поддельную печать наставника",
        userRelation = "Коллега по расследованию",
        keyTraits = "дипломатичная, внимательная, ценит честность",
        autonomousEnabled = true
    )

    private val testPersona = PersonaEntity(
        id = 10L,
        userId = 1L,
        name = "Алексей",
        backstory = "Путешественник из южного порта"
    )

    private fun fakeResponse(text: String) = LlmCallResponse(
        text = text,
        providerName = "fake",
        modelName = "fake-model",
        usedFallback = false,
        promptTokens = 100,
        completionTokens = 40,
        estimatedCostUsd = 0.0,
        durationMs = 15L
    )

    // Test 1: Two characters of the SAME profession with completely different personalities
    @Test
    fun test01_sameProfessionCharactersHaveDistinctPersonalitiesAndVoices() {
        val gromCore = CharacterCoreBuilder.build(bluntSoldier)
        val mityaCore = CharacterCoreBuilder.build(softIndecisiveSoldier)

        assertEquals(bluntSoldier.role, softIndecisiveSoldier.role)
        assertEquals(VocabularyRegister.TERSE_PRAGMATIC, gromCore.voice.register)
        assertEquals(SentenceRhythm.CLIPPED_SHORT, gromCore.voice.rhythm)
        assertEquals(SentenceRhythm.HESITANT_GUARDED, mityaCore.voice.rhythm)
        assertNotEquals(gromCore.voice.directness, mityaCore.voice.directness)
        assertNotEquals(gromCore.thinkingStyle, mityaCore.thinkingStyle)
        assertNotEquals(gromCore.conflictBehavior, mityaCore.conflictBehavior)
    }

    // Test 2: Two characters with identical traits but different speech styles
    @Test
    fun test02_sameTraitsDifferentSpeechStylesProduceDistinctVoices() {
        val charA = CharacterEntity(
            id = 20L, userId = 1L, name = "Кира",
            personality = "Спокойная, наблюдательная, честная.",
            keyTraits = "наблюдательная, честная",
            speechStyle = "Короткие рубленые фразы, сухой стиль"
        )
        val charB = charA.copy(
            id = 21L, name = "Олег",
            speechStyle = "Длинные плавные развёрнутые предложения, поэтичный возвышенный слог"
        )
        val coreA = CharacterCoreBuilder.build(charA)
        val coreB = CharacterCoreBuilder.build(charB)

        assertEquals(VocabularyRegister.TERSE_PRAGMATIC, coreA.voice.register)
        assertEquals(SentenceRhythm.CLIPPED_SHORT, coreA.voice.rhythm)
        assertEquals(VocabularyRegister.ARCHAIC_ELEVATED, coreB.voice.register)
        assertEquals(SentenceRhythm.FLOWING_EXPRESSIVE, coreB.voice.rhythm)
    }

    // Test 3: Character without specified temperament does NOT automatically receive one
    @Test
    fun test03_missingTemperamentIsNotInventedAutomatically() {
        val blank = CharacterEntity(id = 30L, userId = 1L, name = "Нейт", role = "Капитан наёмников")
        val core = CharacterCoreBuilder.build(blank)
        val sens = EmotionPersonalityDynamics.computeSensitivity(blank)

        assertNull(core.temperament)
        assertFalse(core.isTemperamentExplicit)
        assertNull(core.emotionalSensitivity)
        assertFalse(sens.isExplicit)
        assertTrue(sens.baselineLabel.contains("не задано явно"))
    }

    // Test 4: Profession does NOT automatically assign psychological archetype or speech register
    @Test
    fun test04_professionDoesNotAssignArchetypeOrSpeechRegister() {
        val scientistNoStyle = CharacterEntity(id = 31L, userId = 1L, name = "Пётр", role = "Профессор физики и аналитик")
        val criminalWithCode = CharacterEntity(
            id = 32L, userId = 1L, name = "Сэм", role = "Преступник и вор",
            personality = "Обладает строгим моральным кодексом, держит слово."
        )
        val knightNoStyle = CharacterEntity(id = 33L, userId = 1L, name = "Жан", role = "Рыцарь и лорд")

        val sciCore = CharacterCoreBuilder.build(scientistNoStyle)
        val crimCore = CharacterCoreBuilder.build(criminalWithCode)
        val knightCore = CharacterCoreBuilder.build(knightNoStyle)

        assertEquals(VocabularyRegister.NATURAL_BALANCED, sciCore.voice.register)
        assertEquals(SentenceRhythm.ADAPTIVE_NATURAL, sciCore.voice.rhythm)
        assertNull(sciCore.thinkingStyle)
        assertEquals(VocabularyRegister.NATURAL_BALANCED, crimCore.voice.register)
        assertTrue(crimCore.decisionStyle.orEmpty().contains("принципы"))
        assertEquals(VocabularyRegister.NATURAL_BALANCED, knightCore.voice.register)
    }

    // Test 5: Sarcasm does NOT cause trust/affection gain
    @Test
    fun test05_sarcasmDoesNotIncreaseTrustOrAffection() {
        val base = CharacterEmotionEntity(userId = 1L, characterId = 2L, trust = 40, affection = 30, irritation = 10)
        val afterSarcasm = EmotionAnalyzer.evaluateTurnShift(
            current = base,
            userMessage = "Спасибо, очень помог...",
            botResponse = "Я старался.",
            character = diplomatScholar,
            recentContext = listOf("Ты всё испортил, план провалился!")
        )
        assertTrue("Sarcasm must NOT increase trust (${afterSarcasm.trust} vs ${base.trust})", afterSarcasm.trust <= base.trust)
        assertTrue("Sarcasm must NOT increase affection (${afterSarcasm.affection} vs ${base.affection})", afterSarcasm.affection <= base.affection)
        assertTrue("Sarcasm should raise irritation slightly (${afterSarcasm.irritation} vs ${base.irritation})", afterSarcasm.irritation > base.irritation)
    }

    // Test 6: Negation does NOT trigger erroneous fear/hostility
    @Test
    fun test06_negationDoesNotTriggerFearOrHostility() {
        val base = CharacterEmotionEntity(userId = 1L, characterId = 3L, trust = 45, affection = 40, irritation = 10, fear = 30)
        val reassured = EmotionAnalyzer.evaluateTurnShift(
            current = base,
            userMessage = "Не бойся, опасности нет, здесь не страшно.",
            botResponse = "Хорошо, я дышу ровнее.",
            character = softIndecisiveSoldier
        )
        assertTrue("Reassurance must calm fear (${reassured.fear} vs ${base.fear})", reassured.fear <= base.fear)

        val negatedHate = EmotionAnalyzer.evaluateTurnShift(
            current = base,
            userMessage = "Я тебя не ненавижу и не предавал.",
            botResponse = "Слышу тебя.",
            character = softIndecisiveSoldier
        )
        assertTrue("Negated insult must NOT raise irritation (${negatedHate.irritation} vs ${base.irritation})", negatedHate.irritation <= base.irritation)
        assertTrue("Negated insult must NOT drop trust (${negatedHate.trust} vs ${base.trust})", negatedHate.trust >= base.trust)
    }

    // Test 7: Quoting an insult does NOT trigger automatic irritation
    @Test
    fun test07_quotingInsultDoesNotTriggerIrritation() {
        val base = CharacterEmotionEntity(userId = 1L, characterId = 1L, trust = 50, affection = 40, irritation = 10)
        val quoted = EmotionAnalyzer.evaluateTurnShift(
            current = base,
            userMessage = "Стражник тогда крикнул: \"ты дурак, я тебя ненавижу и убью!\".",
            botResponse = "Понятно. Не стоит обращать на него внимания.",
            character = bluntSoldier
        )
        assertEquals(base.irritation, quoted.irritation)
        assertEquals(base.trust, quoted.trust)
        assertEquals(base.affection, quoted.affection)
    }

    // Test 8: Neutral message does NOT cause abrupt state changes
    @Test
    fun test08_neutralMessageDoesNotCauseAbruptShift() {
        val base = CharacterEmotionEntity(userId = 1L, characterId = 1L, moodLabel = "Спокойный", trust = 42, affection = 35, irritation = 12, fear = 8, interest = 50, fatigue = 20)
        val after = EmotionAnalyzer.evaluateTurnShift(
            current = base,
            userMessage = "Сейчас пойдёт дождь.",
            botResponse = "Похоже на то.",
            character = bluntSoldier
        )
        assertEquals(42, after.trust)
        assertEquals(35, after.affection)
        assertEquals(12, after.irritation)
        assertEquals(8, after.fear)
        assertEquals("Спокойный", after.moodLabel)
    }

    // Test 9: Long-term emotional state persists across turns & durable relation survives time pause
    @Test
    fun test09_longTermStatePersistsAndOnlyTransientSpikesRelaxAfterPause() {
        val t0 = 1_700_000_000_000L
        val tense = CharacterEmotionEntity(userId = 1L, characterId = 1L, moodLabel = "Раздражённый", trust = 22, affection = 18, irritation = 68, fear = 50, fatigue = 75, updatedAt = t0)

        // Next turn 1 minute later -> irritation & mood persist
        val nextMin = EmotionAnalyzer.evaluateTurnShift(
            current = tense,
            userMessage = "Куда дальше?",
            botResponse = "Прямо.",
            character = bluntSoldier,
            nowMs = t0 + 60_000L
        )
        assertEquals(68, nextMin.irritation)
        assertEquals("Раздражённый", nextMin.moodLabel)
        assertEquals(22, nextMin.trust)

        // After 24h pause -> transient spikes relax, trust/affection remain stable
        val after24h = EmotionAnalyzer.evaluateTurnShift(
            current = tense,
            userMessage = "Утро.",
            botResponse = "Утро.",
            character = bluntSoldier,
            nowMs = t0 + 24L * 3_600_000L
        )
        assertEquals(22, after24h.trust)
        assertEquals(18, after24h.affection)
        assertTrue(after24h.irritation < tense.irritation)
        assertTrue(after24h.fear < tense.fear)
        assertTrue(after24h.fatigue < tense.fatigue)
    }

    // Test 10: Character change after significant event is allowed
    @Test
    fun test10_changeAfterSignificantEventIsAllowed() {
        val distrust = CharacterEmotionEntity(userId = 1L, characterId = 1L, trust = 20, affection = 15, irritation = 45)
        val afterRescue = CharacterConsistencyChecker.evaluate(
            candidate = "*Гром опускает взгляд на перевязанную руку.* \"После того как ты спас меня у моста... доверяю тебе безоговорочно.\"",
            character = bluntSoldier,
            emotionState = distrust,
            userMessage = "Я вытащил тебя из завала и рискнул жизнью.",
            confirmedHistoryHints = listOf("Игрок спас Грома у северного моста")
        )
        assertFalse("Justified shift after rescue must not be blocked", afterRescue.issues.any { it.type == ConsistencyIssueType.SUDDEN_RELATION_SHIFT })
    }

    // Test 11: Character does NOT use another character's private memory
    @Test
    fun test11_characterCannotAccessOrLeakOtherCharactersPrivateMemory() {
        val memories = listOf(
            MemoryEntity(id = 1L, userId = 1L, characterId = 1L, content = "Гром обещал проверить северный перевал до рассвета."),
            MemoryEntity(id = 2L, userId = 1L, characterId = 2L, content = "Лина спрятала поддельную печать наставника под половицей архива.")
        )
        val gromView = MemoryRetriever.retrieve(memories, characterId = 1L, roomId = null, query = "поддельная печать наставника", characterName = "Гром")
        assertTrue(gromView.none { it.id == 2L })

        val leakReport = CharacterConsistencyChecker.evaluate(
            candidate = "*Гром щурится.* \"Лина спрятала поддельную печать наставника под половицей архива.\"",
            character = bluntSoldier,
            forbiddenPrivateFacts = listOf("Лина спрятала поддельную печать наставника под половицей архива.")
        )
        assertTrue(leakReport.issues.any { it.type == ConsistencyIssueType.EPISTEMIC_LEAK })
    }

    // Test 12: Character does NOT know a room event they did NOT witness (participantsCsv isolation)
    @Test
    fun test12_characterCannotKnowUnwitnessedRoomEvent() {
        val roomMemories = listOf(
            MemoryEntity(
                id = 10L, userId = 1L, roomId = 5L, characterId = null,
                content = "Лина и Митя тайно договорились вскрыть сейф в отсутствие Грома.",
                participantsCsv = "Лина, Митя"
            ),
            MemoryEntity(
                id = 11L, userId = 1L, roomId = 5L, characterId = null,
                content = "Все вместе обсуждали маршрут через перевал.",
                participantsCsv = "Гром, Лина, Митя"
            )
        )
        assertFalse(MemoryRetriever.isWitnessOfMemory(roomMemories[0], characterId = 1L, characterName = "Гром"))
        assertTrue(MemoryRetriever.isWitnessOfMemory(roomMemories[0], characterId = 2L, characterName = "Лина"))

        val gromRoomView = MemoryRetriever.retrieve(
            allMemories = roomMemories,
            characterId = 1L,
            roomId = 5L,
            query = "сейф вскрыть перевал",
            characterName = "Гром"
        )
        assertTrue("Grom must NOT see event he did not witness", gromRoomView.none { it.id == 10L })
        assertTrue("Grom MUST see event he witnessed", gromRoomView.any { it.id == 11L })
    }

    // Test 13: In group room, each character uses their OWN Character Core and speech style
    @Test
    fun test13_groupRoomBuildsDistinctCharacterCorePerParticipant() {
        val gromPrompt = PromptBuilder.buildRoomSystemPrompt(
            character = bluntSoldier, persona = testPersona, roomName = "Застава",
            roomDescription = "Зал крепости", otherCharacters = listOf(diplomatScholar),
            characterRelationsSummary = emptyList(), memories = emptyList(), roomSharedMemories = emptyList(),
            loreHints = emptyList(), allowNsfw = false, worldContext = null, emotionState = null
        )
        val linaPrompt = PromptBuilder.buildRoomSystemPrompt(
            character = diplomatScholar, persona = testPersona, roomName = "Застава",
            roomDescription = "Зал крепости", otherCharacters = listOf(bluntSoldier),
            characterRelationsSummary = emptyList(), memories = emptyList(), roomSharedMemories = emptyList(),
            loreHints = emptyList(), allowNsfw = false, worldContext = null, emotionState = null
        )
        assertTrue(gromPrompt.contains("Ты — Гром."))
        assertTrue(gromPrompt.contains("короткие, точные фразы"))
        assertTrue(linaPrompt.contains("Ты — Лина."))
        assertTrue(linaPrompt.contains("точный, выверенный словарь"))
        assertNotEquals(gromPrompt, linaPrompt)
    }

    // Test 14: Group prompt permits disagreement & forbids artificial consensus
    @Test
    fun test14_groupRoomAllowsDisagreementAndForbidsArtificialConsensus() {
        val prompt = PromptBuilder.buildRoomSystemPrompt(
            character = bluntSoldier, persona = testPersona, roomName = "Совет",
            roomDescription = null, otherCharacters = listOf(diplomatScholar),
            characterRelationsSummary = emptyList(), memories = emptyList(), roomSharedMemories = emptyList(),
            loreHints = emptyList(), allowNsfw = false, worldContext = null, emotionState = null
        )
        assertTrue(prompt.contains("не соглашайся искусственно"))
        assertTrue(prompt.contains("можешь возражать"))
        assertTrue(prompt.contains("Не повторяй чужую мысль"))
    }

    // Test 15: Characters do NOT repeat identical/near-identical peer responses
    @Test
    fun test15_peerRepetitionInGroupTriggersBoundedRetry() = runBlocking {
        val repo = HybridAiRepository()
        val calls = mutableListOf<List<UnifiedMessage>>()
        val peerLine = "*Лина указывает на карту.* \"Нам нужно срочно проверить восточный проход до наступления темноты.\""
        val executor: UnifiedSequenceExecutor = { _, msgs, _, _, _ ->
            calls += msgs
            if (calls.size == 1) {
                fakeResponse("*Гром смотрит на карту.* \"Нам нужно срочно проверить восточный проход до наступления темноты.\"")
            } else {
                fakeResponse("*Гром проверяет огниво.* \"Я останусь у входа и займусь костром.\"")
            }
        }
        val result = repo.executeRoomReplySequence(
            character = bluntSoldier, persona = testPersona, roomName = "Застава",
            roomDescription = "Холодный зал",
            recentMessages = listOf(
                RoomChatMessageEntity(id = 1L, roomId = 5L, userId = 1L, characterId = 2L, senderType = "character", senderName = "Лина", content = peerLine)
            ),
            memories = emptyList(), otherCharacters = listOf(diplomatScholar),
            userMessage = "Что делаем?", executor = executor
        )
        assertEquals(2, calls.size)
        assertTrue(calls[1].any { it.content.contains("Повторение чужой реплики") })
        assertTrue(result.text.contains("займусь костром"))
    }

    // Test 16: Consistency checker does NOT block justified evolution of traits/limits
    @Test
    fun test16_consistencyCheckerAllowsJustifiedTraitEvolution() {
        val unprovokedLie = "*Гром ухмыляется.* \"Я всегда вру, если выгодно.\""
        val rUnprovoked = CharacterConsistencyChecker.evaluate(unprovokedLie, bluntSoldier)
        assertTrue(rUnprovoked.issues.any { it.type == ConsistencyIssueType.CANON_LIMIT_VIOLATION })

        val justifiedShift = "*Гром глухо выдыхает.* \"Прости... после того как я осознал ошибку, признаю: я соврал, чтобы защитить отряд.\""
        val rJustified = CharacterConsistencyChecker.evaluate(
            candidate = justifiedShift,
            character = bluntSoldier,
            userMessage = "Почему ты так поступил? Скажи честно."
        )
        assertFalse("Justified change must not be blocked", rJustified.issues.any { it.type == ConsistencyIssueType.CANON_LIMIT_VIOLATION })
    }

    // Test 17: User actions, emotions, thoughts, and action completions are NOT hijacked
    @Test
    fun test17_userAgencyHijackAndActionCompletionBlockedOnlyOutsideQuotes() {
        val hijacks = listOf(
            "*Ты киваешь и соглашаешься.* \"Хорошо.\"",
            "*Тебе становится страшно и в твоей голове путаются мысли.* \"Стой.\"",
            "*Твой удар попадает точно в цель, ты заканчиваешь атаку.* \"Неплохо.\""
        )
        hijacks.forEach { sample ->
            val r = CharacterConsistencyChecker.evaluate(sample, bluntSoldier)
            assertTrue("Should catch hijack in: $sample", r.issues.any { it.type == ConsistencyIssueType.USER_AGENCY_HIJACK })
        }
        val quoted = "*Гром поправляет ремень.* \"Ты чувствуешь холод? Не стоило идти без плаща.\""
        val rq = CharacterConsistencyChecker.evaluate(quoted, bluntSoldier)
        assertFalse(rq.issues.any { it.type == ConsistencyIssueType.USER_AGENCY_HIJACK })
        assertTrue(rq.isConsistent)
    }

    // Test 18: Normal 1:1 dialogue works cleanly (clean = 1 call + streaming, violation = 1 retry, worse retry = fallback)
    @Test
    fun test18_normalChatPipelineStreamsAndRetriesSafely() = runBlocking {
        val repo = HybridAiRepository()
        val streamed = mutableListOf<String>()
        val cleanCalls = mutableListOf<List<UnifiedMessage>>()
        val cleanResult = repo.executeChatReplySequence(
            character = bluntSoldier, persona = testPersona, history = emptyList(),
            memories = emptyList(), loreHints = emptyList(), userMessage = "Что за дверью?",
            mode = "all", temperature = 0.7f, maxTokens = 300,
            executor = { _, msgs, _, _, onChunk ->
                cleanCalls += msgs
                onChunk?.invoke("*Гром слушает.* ")
                onChunk?.invoke("\"Тихо.\"")
                fakeResponse("*Гром слушает.* \"Тихо.\"")
            },
            onStreamChunk = { streamed += it }
        )
        assertEquals(1, cleanCalls.size)
        assertEquals(2, streamed.size)
        assertTrue(cleanResult.text.contains("Тихо."))

        val retryCalls = mutableListOf<List<UnifiedMessage>>()
        val worseResult = repo.executeChatReplySequence(
            character = bluntSoldier, persona = testPersona, history = emptyList(),
            memories = emptyList(), loreHints = emptyList(), userMessage = "План?",
            mode = "all", temperature = 0.7f, maxTokens = 300,
            executor = { _, msgs, _, _, _ ->
                retryCalls += msgs
                if (retryCalls.size == 1) {
                    val words = (1..62).joinToString(" ") { "слово" }
                    fakeResponse("*Гром вздыхает.* \"$words\"")
                } else {
                    fakeResponse("*Ты киваешь.* Как языковая модель я не могу.")
                }
            }
        )
        assertEquals(2, retryCalls.size)
        assertFalse(worseResult.text.contains("языковая модель"))
    }

    // Test 19: Group addressee dampening in EmotionAnalyzer & room epistemic boundary
    @Test
    fun test19_groupDialogueAddresseeDampeningAndEpistemicIsolation() {
        val base = CharacterEmotionEntity(userId = 1L, characterId = 1L, trust = 50, affection = 40, irritation = 10)
        // Insult directed at Лина should NOT heavily penalize Гром
        val gromWitness = EmotionAnalyzer.evaluateTurnShift(
            current = base,
            userMessage = "Лина, ты дура и предательница!",
            botResponse = "*Гром молча смотрит на спор.*",
            character = bluntSoldier,
            otherCharacterNames = listOf("Лина"),
            isGroupContext = true
        )
        val linaTarget = EmotionAnalyzer.evaluateTurnShift(
            current = base,
            userMessage = "Лина, ты дура и предательница!",
            botResponse = "*Лина холодно сжимает папку.*",
            character = diplomatScholar,
            otherCharacterNames = listOf("Гром"),
            isGroupContext = true
        )
        assertTrue(
            "Target Лина (${linaTarget.irritation}) should react much stronger than witness Гром (${gromWitness.irritation})",
            linaTarget.irritation > gromWitness.irritation + 4
        )
        assertEquals(base.trust, gromWitness.trust)
    }

    // Test 20: Streaming cancellation propagates CancellationException
    @Test
    fun test20_cancellationExceptionPropagatesProperly() = runBlocking {
        val repo = HybridAiRepository()
        try {
            repo.executeChatReplySequence(
                character = bluntSoldier, persona = testPersona, history = emptyList(),
                memories = emptyList(), loreHints = emptyList(), userMessage = "Привет",
                mode = "all", temperature = 0.7f, maxTokens = 200,
                executor = { _, _, _, _, _ -> throw CancellationException("cancelled by user") }
            )
            fail("CancellationException must propagate")
        } catch (_: CancellationException) {
            // expected
        }
    }

    // Regression 21: No auto-invented stock trope contradictions
    @Test
    fun regression_noAutoInventedStockContradictions() {
        val ch = CharacterEntity(
            id = 50L, userId = 1L, name = "Виктор",
            personality = "Холодный характер.",
            goals = "Забота о семье."
        )
        val core = CharacterCoreBuilder.build(ch)
        assertNull("Must NOT auto-invent 'холодный, но не равнодушен' trope", core.contradictions)

        val explicit = ch.copy(personality = "Ценит честность, но вынужден скрывать правду от совета.")
        val explicitCore = CharacterCoreBuilder.build(explicit)
        assertNotNull("Explicit contradiction should be kept", explicitCore.contradictions)
    }

    // Regression 22: Bare formal "Спасибо." & low-trust "Ты мне нравишься" don't snap affection
    @Test
    fun regression_formalThanksAndLowTrustAttractionAreCautious() {
        val distrust = CharacterEmotionEntity(userId = 1L, characterId = 1L, trust = 20, affection = 15, irritation = 10)
        val afterFormal = EmotionAnalyzer.evaluateTurnShift(distrust, "Спасибо.", "Пожалуйста.", character = bluntSoldier)
        assertEquals(20, afterFormal.trust)
        assertEquals(15, afterFormal.affection)

        val afterLike = EmotionAnalyzer.evaluateTurnShift(distrust, "Ты мне нравишься.", "Посмотрим.", character = bluntSoldier)
        assertTrue("Low-trust affection jump must be tiny (<= +2)", afterLike.affection - distrust.affection <= 2)
    }

    // Regression 23: Local compact mode stays shorter and keeps anti-stereotype/epistemic rules
    @Test
    fun regression_compactLocalModePreservesRulesAndIsShorter() {
        val fullBlock = PersonalityEngine.buildPersonalityBlock(bluntSoldier, "all", false, compactForLocal = false)
        val compactBlock = PersonalityEngine.buildPersonalityBlock(bluntSoldier, "all", false, compactForLocal = true)
        assertTrue(compactBlock.length < fullBlock.length)
        assertTrue(compactBlock.contains("Не следуй стереотипам"))
        assertTrue(compactBlock.contains("не управляй персонажем пользователя"))
        assertTrue(compactBlock.contains("Не используй знания"))
    }
}
