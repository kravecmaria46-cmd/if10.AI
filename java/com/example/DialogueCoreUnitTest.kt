package com.example

import com.example.data.ai.ConsolidationDecision
import com.example.data.ai.ContextAnalyzer
import com.example.data.ai.ContextTag
import com.example.data.ai.ContextTagger
import com.example.data.ai.MemoryConsolidator
import com.example.data.ai.MemoryDecayManager
import com.example.data.ai.MemoryEngine
import com.example.data.ai.MemoryExtractor
import com.example.data.ai.MemoryReliability
import com.example.data.ai.MemoryRetriever
import com.example.data.ai.MemoryScorer
import com.example.data.ai.MemoryType2
import com.example.data.ai.MemoryUpdater
import com.example.data.ai.PromptBuilder
import com.example.data.ai.RepetitionGuard
import com.example.data.ai.RepetitionType
import com.example.data.ai.TextSimilarity
import com.example.data.local.CharacterEntity
import com.example.data.local.MemoryEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DialogueCoreUnitTest {

    // =========================================================================
    // 1. MEMORY ENGINE 2.0 TESTS
    // =========================================================================

    @Test
    fun memoryExtractor_savesMeaningfulEventsAndRejectsTrivialNoise() {
        val greetingCtx = ContextAnalyzer.analyze(
            userMessage = "Привет, как дела?",
            botResponse = "Всё хорошо, рад тебя видеть.",
            userName = "Алекс",
            characterName = "Лина"
        )
        assertTrue(greetingCtx.isTrivialSmallTalk)
        assertTrue(MemoryExtractor.extractFromTurn(greetingCtx, sourceEntryId = 1L).isEmpty())

        val shortNoiseCtx = ContextAnalyzer.analyze(
            userMessage = "Ок, понял.",
            botResponse = "Хорошо.",
            userName = "Алекс",
            characterName = "Лина"
        )
        assertTrue(MemoryExtractor.extractFromTurn(shortNoiseCtx, sourceEntryId = 2L).isEmpty())

        val promiseCtx = ContextAnalyzer.analyze(
            userMessage = "Обещаю, что завтра встретимся в том старом кафе и я всё честно расскажу, это мой секрет.",
            botResponse = "Я запомню это обещание. Никому не скажу о твоём секрете.",
            userName = "Алекс",
            characterName = "Лина"
        )
        val extracted = MemoryExtractor.extractFromTurn(promiseCtx, sourceEntryId = 3L)
        assertTrue("Expected meaningful promise/secret to be extracted", extracted.isNotEmpty())
        val userMem = extracted.first()
        assertTrue(userMem.importance >= MemoryExtractor.MIN_SAVE_SCORE)
        assertTrue(userMem.isPermanent)
        assertTrue(ContextTag.PROMISE in userMem.contextTags)
        assertTrue(ContextTag.SECRET in userMem.contextTags)
    }

    @Test
    fun memoryExtractor_savesPersonalFactAndClassifiesCorrectly() {
        val ctx = ContextAnalyzer.analyze(
            userMessage = "Меня зовут Алекс, я работаю врачом в ночной смене и люблю чёрный кофе без сахара.",
            botResponse = "Приятно узнать тебя ближе, Алекс.",
            userName = "Игрок",
            characterName = "Лина"
        )
        val extracted = MemoryExtractor.extractFromTurn(ctx, sourceEntryId = 10L)
        assertTrue(extracted.isNotEmpty())
        val fact = extracted.first()
        assertEquals(MemoryType2.SEMANTIC, fact.memoryType)
        assertTrue(ContextTag.PERSONAL_INFORMATION in fact.contextTags)
        assertTrue(fact.isPermanent)
    }

    @Test
    fun memoryRetriever_associativeRecallAndStrictPerspectiveIsolation() {
        val now = 1_750_000_000_000L
        val cafeAfterFight = MemoryEntity(
            id = 1L,
            userId = 1L,
            characterId = 10L,
            content = "Алекс и Лина поссорились, а потом долго разговаривали и помирились в маленьком кафе на углу.",
            memoryType = MemoryType2.EPISODIC.id,
            contextTagsCsv = "${ContextTag.CONFLICT.id},${ContextTag.RECONCILIATION.id},${ContextTag.LOCATION.id}",
            importance = 0.80f,
            perspective = "shared",
            isPermanent = true,
            lastAccessed = now - 30 * 86_400_000L
        )
        val unrelatedHobby = MemoryEntity(
            id = 2L,
            userId = 1L,
            characterId = 10L,
            content = "Алекс однажды упомянул, что чинит старые велосипеды в гараже.",
            memoryType = MemoryType2.SEMANTIC.id,
            importance = 0.45f,
            perspective = "user_told",
            lastAccessed = now
        )
        val otherCharSecret = MemoryEntity(
            id = 3L,
            userId = 1L,
            characterId = 99L, // DIFFERENT character!
            content = "Тайный шифр сейфа для персонажа Марк, который Лина не знает.",
            memoryType = MemoryType2.EPISODIC.id,
            contextTagsCsv = ContextTag.SECRET.id,
            importance = 0.99f,
            isPinned = true,
            perspective = "character",
            lastAccessed = now
        )

        val recalledForLina = MemoryRetriever.retrieve(
            allMemories = listOf(cafeAfterFight, unrelatedHobby, otherCharSecret),
            characterId = 10L,
            roomId = null,
            query = "Может встретимся снова в кофейне после той ссоры?",
            limit = 5,
            nowMs = now
        )

        // Strict isolation: Mark's secret NEVER leaks to Lina
        assertFalse(recalledForLina.any { it.id == 3L })
        // Associative recall ranks the cafe-after-argument memory first
        assertTrue(recalledForLina.isNotEmpty())
        assertEquals(1L, recalledForLina.first().id)

        // Mark sees only his own memory
        val recalledForMark = MemoryRetriever.retrieve(
            allMemories = listOf(cafeAfterFight, unrelatedHobby, otherCharSecret),
            characterId = 99L,
            roomId = null,
            query = "сейф",
            limit = 5,
            nowMs = now
        )
        assertTrue(recalledForMark.any { it.id == 3L })
        assertFalse(recalledForMark.any { it.id == 1L })
    }

    @Test
    fun memoryConsolidator_mergesDuplicatesAndMarksContradictions() {
        val existingLike = MemoryEntity(
            id = 1L,
            userId = 1L,
            characterId = 10L,
            content = "Алекс: Я люблю чёрный кофе по утрам",
            memoryType = MemoryType2.SEMANTIC.id,
            contextTagsCsv = ContextTag.PERSONAL_INFORMATION.id,
            importance = 0.65f,
            reliability = MemoryReliability.EXPLICIT.id
        )

        // Duplicate fact should MERGE_EXISTING
        val dupCtx = ContextAnalyzer.analyze(
            userMessage = "Я люблю чёрный кофе по утрам",
            botResponse = "Помню.",
            userName = "Алекс",
            characterName = "Лина"
        )
        val dupCand = MemoryExtractor.extractFromTurn(dupCtx, sourceEntryId = 2L).first()
        val dupDecision = MemoryConsolidator.decide(dupCand, listOf(existingLike), characterId = 10L)
        assertEquals(ConsolidationDecision.Action.MERGE_EXISTING, dupDecision.action)

        // Contradictory fact must be MARK_CONTRADICTION, never silently overwritten
        val contraCtx = ContextAnalyzer.analyze(
            userMessage = "Я ненавижу чёрный кофе, он вызывает у меня тревогу",
            botResponse = "Ого, раньше ты говорил иначе.",
            userName = "Алекс",
            characterName = "Лина"
        )
        val contraCand = MemoryExtractor.extractFromTurn(contraCtx, sourceEntryId = 3L).first()
        val contraDecision = MemoryConsolidator.decide(contraCand, listOf(existingLike), characterId = 10L)
        assertEquals(ConsolidationDecision.Action.MARK_CONTRADICTION, contraDecision.action)
        assertNotNull(contraDecision.contradictionNote)
        assertEquals(MemoryReliability.CONTRADICTED, contraDecision.candidateToInsert?.reliability)
    }

    @Test
    fun memoryDecayAndRevisionHistory_workAsSpecified() {
        val now = 1_750_000_000_000L
        val oldMs = now - 90L * 86_400_000L

        val promiseMem = MemoryEntity(
            id = 1L,
            userId = 1L,
            characterId = 10L,
            content = "Обещала вернуть ключ",
            memoryType = MemoryType2.PROSPECTIVE.id,
            contextTagsCsv = ContextTag.PROMISE.id,
            importance = 0.55f,
            isPermanent = false,
            lastAccessed = oldMs
        )
        val ephemeralMem = MemoryEntity(
            id = 2L,
            userId = 1L,
            characterId = 10L,
            content = "Сегодня шёл дождь за окном",
            memoryType = MemoryType2.EPISODIC.id,
            importance = 0.40f,
            isPermanent = false,
            lastAccessed = oldMs
        )

        assertEquals(1.0f, MemoryDecayManager.computeDecay(promiseMem, now), 0.001f)
        assertTrue(MemoryDecayManager.computeDecay(ephemeralMem, now) < 0.5f)

        // Legacy importance normalization
        assertEquals(0.8f, MemoryScorer.normalizeLegacyImportance(1.6f), 0.001f)
        assertEquals(0.55f, MemoryScorer.normalizeLegacyImportance(0.55f), 0.001f)

        // Revision history round-trip on user edit
        val edited = MemoryUpdater.withUserEdit(promiseMem, "Обещала вернуть старый латунный ключ", now)
        val revs = MemoryUpdater.decodeRevisions(edited.revisionHistoryJson)
        assertEquals(1, revs.size)
        assertEquals("Обещала вернуть ключ", revs.first().previousContent)
        assertEquals(MemoryReliability.CONFIRMED.id, edited.reliability)
    }

    // =========================================================================
    // 2. REPETITION GUARD 2.0 — 30-TURN SEQUENCE TEST
    // =========================================================================

    @Test
    fun repetitionGuard_30TurnDialogueDetectsExactSemanticBehavioralEmotionalAndFillerRepeats() {
        val protectedNames = setOf("Лина", "Алекс")
        val history = mutableListOf<String>()
        var exactDetected = 0
        var semanticOrBehavioralDetected = 0
        var emotionalDetected = 0
        var fillerDetected = 0

        val freshTurns = listOf(
            "Лина открыла карту квартала и провела пальцем вдоль старой набережной.",
            "Дождь барабанил по жестяному козырьку, пока Алекс складывал зонт у входа.",
            "На прилавке звенели медные ключи, и продавец не торопился поднимать голову.",
            "Трамвай свернул за угол, осветив мокрый асфальт оранжевым светом фар.",
            "Она достала блокнот с потёртым корешком и записала короткий адрес.",
            "Из пекарни пахло тёплым кардамоном, и улица казалась чуть спокойнее.",
            "У ворот стоял почтовый ящик с облупившейся синей краской.",
            "Алекс передал термос, и пар сразу окутал озябшие ладони.",
            "Лина прислушалась к шагам на лестнице, но там пробежала только кошка.",
            "Часы на вокзале пробили половину седьмого глухим, протяжным ударом."
        )

        // First 10 varied turns should stay clean even with repeated protected character names
        freshTurns.forEach { turn ->
            val report = RepetitionGuard.analyze(turn, history.reversed(), protectedNames)
            assertFalse("Expected fresh turn to be clean: '$turn' (score=${report.score}, matches=${report.matches})", report.shouldRegenerate)
            history.add(turn)
        }

        // Next 20 turns intentionally mix repeats (exact, semantic smiles, gestures, emotions, fillers)
        val repetitiveTurns = listOf(
            "Она достала блокнот с потёртым корешком и записала короткий адрес.", // EXACT
            "Лина слегка улыбнулась и поправила шарф.", // smile #1
            "На её лице появилась лёгкая улыбка, когда она посмотрела на него.", // smile #2 (semantic/behavioral)
            "Лина едва заметно улыбнулась и отвела взгляд.", // smile #3 + gaze
            "Она тяжело вздохнула и отвела взгляд к окну.", // sigh + gaze
            "Знаешь, она тяжело вздохнула и снова отвела взгляд.", // filler + sigh + gaze
            "Знаешь, тепло произнесла Лина, скрестив руки.", // filler + emotion + gesture
            "Знаешь, тепло ответила Лина, кивнув головой.", // filler + emotion + nod
            "Лина тихо сказала, слегка улыбнувшись.", // smile + quiet voice
            "Лина тихо добавила, тяжело вздохнув и кивнув.", // quiet voice + sigh + nod
            "Хм, пожала плечами и помолчала.",
            "Хм, пожала плечами, и повисла пауза.",
            "Хм, скрестила руки и отвела взгляд.",
            "На её лице снова появилась лёгкая улыбка.",
            "Она едва заметно улыбнулась.",
            "Знаешь, тихо сказала она, отведя взгляд.",
            "Лина коротко кивнула и скрестила руки.",
            "Лина медленно кивнула, тепло произнеся имя.",
            "Тяжело вздохнув, она прикрыла глаза.",
            "Повисла пауза, она тяжело вздохнула и прикрыла глаза."
        )
        assertEquals(30, freshTurns.size + repetitiveTurns.size)

        repetitiveTurns.forEach { turn ->
            val report = RepetitionGuard.analyze(turn, history.reversed(), protectedNames)
            if (report.matches.any { it.type == RepetitionType.EXACT }) exactDetected++
            if (report.matches.any { it.type == RepetitionType.BEHAVIORAL || it.type == RepetitionType.SEMANTIC }) semanticOrBehavioralDetected++
            if (report.matches.any { it.type == RepetitionType.EMOTIONAL }) emotionalDetected++
            if (report.matches.any { it.type == RepetitionType.FILLER }) fillerDetected++
            history.add(turn)
        }

        assertTrue("Expected EXACT repetition detected, got $exactDetected", exactDetected >= 1)
        assertTrue("Expected BEHAVIORAL/SEMANTIC smile/gaze repeats detected, got $semanticOrBehavioralDetected", semanticOrBehavioralDetected >= 6)
        assertTrue("Expected EMOTIONAL tone repeats detected, got $emotionalDetected", emotionalDetected >= 1)
        assertTrue("Expected FILLER opening repeats detected, got $fillerDetected", fillerDetected >= 2)
    }

    @Test
    fun repetitionGuard_autoRegenCapsAtTwoRetriesAndPicksBestCandidate() = runBlocking {
        val recent = listOf("Она слегка улыбнулась, тяжело вздохнула и отвела взгляд к окну.")
        var calls = 0
        val (chosen, report) = RepetitionGuard.evaluateWithAutoRegen(
            initialCandidate = "Она слегка улыбнулась, тяжело вздохнула и отвела взгляд к окну.",
            recentResponses = recent,
            protectedNames = setOf("Лина")
        ) { attempt, instruction ->
            calls++
            assertTrue(instruction.contains("Лина"))
            if (attempt == 1) {
                "Лина слегка улыбнулась и отвела взгляд."
            } else {
                "Лина расстегнула портфель и положила на стол старую фотографию маяка."
            }
        }
        assertEquals(2, calls)
        assertTrue(chosen.contains("маяка"))
        assertFalse(report.shouldRegenerate)
    }

    @Test
    fun repetitionGuard_defaultsAndCodecRoundTrip() {
        val cfg = RepetitionGuard.DEFAULT_CONFIG
        assertEquals(20, cfg.exactDepth)
        assertEquals(15, cfg.sentenceDepth)
        assertEquals(10, cfg.structuralDepth)
        assertEquals(12, cfg.actionDepth)
        assertEquals(2, cfg.maxAutoRetries)

        val encoded = RepetitionGuard.encodeStringList(listOf("улыбка", "взгляд", "вздох", "улыбка"))
        assertEquals(listOf("улыбка", "взгляд", "вздох"), RepetitionGuard.decodeStringList(encoded))
    }

    // =========================================================================
    // 3. PROMPT INTEGRATION & MEMORY BLOCK TESTS
    // =========================================================================

    @Test
    fun promptBuilder_injectsPartVRulesWithoutDuplicationAndCompactModeForLocal() {
        val char = CharacterEntity(
            id = 1L,
            userId = 1L,
            name = "Лина",
            role = "Хранительница архива",
            personality = "Спокойная, наблюдательная"
        )
        val cloudPrompt = PromptBuilder.buildSystemPrompt(
            character = char,
            persona = null,
            memories = listOf("[EPISODIC • PROMISE] Обещала встретиться у маяка"),
            loreHints = emptyList(),
            mode = "all",
            allowNsfw = false,
            worldContext = null,
            emotionState = null,
            compactNarrativeForLocal = false
        )
        assertTrue(cloudPrompt.contains("ANTI-REPETITION:"))
        assertTrue(cloudPrompt.contains("MEMORY CONSISTENCY:"))
        assertTrue(cloudPrompt.contains("NARRATIVE CONTINUITY:"))
        assertEquals(1, cloudPrompt.windowed("ANTI-REPETITION:".length).count { it == "ANTI-REPETITION:" })

        val localPrompt = PromptBuilder.buildSystemPrompt(
            character = char,
            persona = null,
            memories = emptyList(),
            loreHints = emptyList(),
            mode = "all",
            allowNsfw = false,
            worldContext = null,
            emotionState = null,
            compactNarrativeForLocal = true
        )
        assertTrue(localPrompt.contains("ПРАВИЛА КАЧЕСТВА:"))
        assertFalse(localPrompt.contains("ANTI-REPETITION:"))

        val memBlock = MemoryEngine.buildMemoryBlock(listOf("Тестовое воспоминание"))
        assertTrue(memBlock.contains("ЛИЧНАЯ ПАМЯТЬ ПЕРСОНАЖА"))
        assertTrue(memBlock.contains("противоречия"))
    }

    @Test
    fun contextTagger_andTextSimilarity_handleRussianStemsAndClusters() {
        val tags = ContextTagger.extractContextTags("Мы впервые поссорились в кафе, но я обещаю не хранить секреты.")
        assertTrue(ContextTag.FIRST_MEETING in tags)
        assertTrue(ContextTag.CONFLICT in tags)
        assertTrue(ContextTag.LOCATION in tags)
        assertTrue(ContextTag.PROMISE in tags)
        assertTrue(ContextTag.SECRET in tags)

        val sim = TextSimilarity.similarity(
            "Она слегка улыбнулась",
            "На её лице появилась лёгкая улыбка"
        )
        assertTrue("Expected positive similarity between smile phrasings, got $sim", sim >= 0.25f)
    }
}
