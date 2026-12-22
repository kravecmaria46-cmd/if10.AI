package com.example

import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.ai.AddresseeStatus
import com.example.data.ai.CharacterCoreBuilder
import com.example.data.ai.ContextManager
import com.example.data.ai.EmotionPersonalityDynamics
import com.example.data.ai.EpistemicStatus
import com.example.data.ai.EventFactuality
import com.example.data.ai.EventMotivation
import com.example.data.ai.EventTense
import com.example.data.ai.KnowledgeBasis
import com.example.data.ai.MemoryReliability
import com.example.data.ai.MemoryRetriever
import com.example.data.ai.PromptBuilder
import com.example.data.ai.RelationshipCodec
import com.example.data.ai.RelationshipEngine
import com.example.data.ai.RelationshipEventCandidate
import com.example.data.ai.RelationshipEventType
import com.example.data.ai.RelationshipExtractor
import com.example.data.ai.RelationshipHistoryEntry
import com.example.data.ai.RelationshipPromptFormatter
import com.example.data.ai.RelationshipUpdater
import com.example.data.ai.RelationshipWitnessResolver
import com.example.data.ai.ScenePresenceCodec
import com.example.data.ai.ScenePresenceEventType
import com.example.data.ai.ScenePresenceTracker
import com.example.data.ai.SincerityStatus
import com.example.data.ai.VoluntarinessStatus
import com.example.data.ai.WitnessPresenceStatus
import com.example.data.backup.BackupEntityKeys
import com.example.data.local.AppDatabase
import com.example.data.local.CharacterEntity
import com.example.data.local.CharacterRelationshipEntity
import com.example.data.local.MemoryEntity
import com.example.data.local.PersonaEntity
import com.example.data.local.RoomChatMessageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

/**
 * Pure-JVM unit tests for Stage 2: Relationship Engine.
 * Covers all 20 core behavioral, epistemic, migration, manual-override,
 * romance-gating, idempotency, and prompt-parity requirements.
 */
class RelationshipEngineUnitTest {

    private fun makeCharacter(
        id: Long,
        name: String,
        personality: String = "внимательный и рассудительный",
        temperament: String = "",
        keyTraits: String = "",
        fearsAndSecrets: String = "",
        userRelation: String? = null
    ) = CharacterEntity(
        id = id,
        userId = 1L,
        name = name,
        personality = personality,
        temperament = temperament,
        keyTraits = keyTraits,
        fearsAndSecrets = fearsAndSecrets,
        userRelation = userRelation
    )

    private fun makePersona(id: Long = 20L, name: String = "Алекс") = PersonaEntity(
        id = id,
        userId = 1L,
        name = name
    )

    // 1. Directed asymmetry: A -> B warm/trusting, B -> A distrustful/hostile, independent updates
    @Test
    fun scenario01_directedAsymmetryUpdatesIndependently() {
        val alice = makeCharacter(1L, "Алиса", personality = "эмпатичная и добрая")
        val boris = makeCharacter(2L, "Борис", personality = "недоверчивый циник")

        val aToB = RelationshipEngine.createBaseline(
            userId = 1L,
            characterId = alice.id,
            targetType = RelationshipEngine.TARGET_CHARACTER,
            relatedCharacterId = boris.id,
            relationshipType = "друг",
            strength = 7,
            isManualOverride = false
        )
        val bToA = RelationshipEngine.createBaseline(
            userId = 1L,
            characterId = boris.id,
            targetType = RelationshipEngine.TARGET_CHARACTER,
            relatedCharacterId = alice.id,
            relationshipType = "враг",
            strength = 6,
            isManualOverride = false
        )

        assertTrue(aToB.trust > 65 && aToB.affection > 60)
        assertTrue(bToA.trust < 25 && bToA.resentment >= 40)

        val event = RelationshipEventCandidate(
            eventKey = "room:1:B:A:help",
            eventType = RelationshipEventType.HELP_OR_SUPPORT,
            actorName = boris.name,
            actorIsPersona = false,
            actorCharacterId = boris.id,
            targetName = alice.name,
            targetIsPersona = false,
            targetCharacterId = alice.id,
            witnessNames = setOf(alice.name, boris.name),
            summary = "Борис помог Алисе"
        )
        val aUpdated = RelationshipUpdater.applyEvents(
            current = aToB,
            subject = alice,
            core = CharacterCoreBuilder.build(alice),
            events = listOf(event),
            targetName = boris.name
        )
        assertTrue(aUpdated.wasModified)
        assertTrue(aUpdated.updated.trust > aToB.trust)
        // B -> A remains completely unchanged until explicitly evolved
        assertTrue(bToA.trust < 25)
        assertEquals(0, bToA.historyJson.length)
    }

    // 2. Casual chat / greetings / small talk do NOT inflate trust, familiarity, or romance
    @Test
    fun scenario02_casualSmallTalkDoesNotInflateClosenessOrRomance() {
        val elena = makeCharacter(3L, "Елена")
        val persona = makePersona()

        val msgs = listOf(
            "Привет!",
            "Доброе утро, как дела?",
            "Спасибо",
            "Хорошая погода сегодня.",
            "Спокойной ночи!"
        )
        for ((idx, msg) in msgs.withIndex()) {
            val events = RelationshipExtractor.extractFromChatTurn(
                entryId = 100L + idx,
                userMessage = msg,
                botResponse = "Привет, всё нормально.",
                character = elena,
                persona = persona
            )
            assertTrue("Expected no relationship events for casual '$msg', got $events", events.isEmpty())
        }
    }

    // 3. Simple compliments do NOT create romanticInterest
    @Test
    fun scenario03_bareComplimentsNeverTriggerRomance() {
        val elena = makeCharacter(3L, "Елена")
        val persona = makePersona()

        val compliments = listOf(
            "Ты отлично выглядишь, молодец!",
            "У тебя классный стиль, ты красивая.",
            "Ты очень милая и умница."
        )
        for ((idx, msg) in compliments.withIndex()) {
            val events = RelationshipExtractor.extractFromChatTurn(
                entryId = 200L + idx,
                userMessage = msg,
                botResponse = "Благодарю.",
                character = elena,
                persona = persona
            )
            assertFalse(
                "Simple compliment '$msg' must never emit ROMANTIC_GESTURE",
                events.any { it.eventType == RelationshipEventType.ROMANTIC_GESTURE }
            )
        }
    }

    // 4. Kept vs broken promise moves trust/safety/loyalty in opposite directions
    @Test
    fun scenario04_keptAndBrokenPromisesEvolveTrustAndResentment() {
        val anna = makeCharacter(4L, "Анна")
        val persona = makePersona()
        val baseline = RelationshipEngine.createBaseline(
            userId = 1L,
            characterId = anna.id,
            targetType = RelationshipEngine.TARGET_PERSONA,
            targetPersonaId = persona.id,
            relationshipType = "знакомые",
            strength = 4,
            isManualOverride = false
        )
        val core = CharacterCoreBuilder.build(anna)

        val keptEv = RelationshipExtractor.extractFromChatTurn(
            entryId = 10L,
            userMessage = "Я сдержал слово и принёс лекарство как обещал.",
            botResponse = "Ты действительно не подвёл.",
            character = anna,
            persona = persona
        )
        assertTrue(keptEv.any { it.eventType == RelationshipEventType.PROMISE_KEPT })
        val afterKept = RelationshipUpdater.applyEvents(baseline, anna, core, events = keptEv, targetName = persona.name).updated
        assertTrue(afterKept.trust > baseline.trust)
        assertTrue(afterKept.safety > baseline.safety)
        assertTrue(afterKept.loyalty > baseline.loyalty)

        val brokenEv = RelationshipExtractor.extractFromChatTurn(
            entryId = 11L,
            userMessage = "Прости, я нарушил обещание и не пришёл на встречу.",
            botResponse = "Я ждала.",
            character = anna,
            persona = persona
        )
        assertTrue(brokenEv.any { it.eventType == RelationshipEventType.PROMISE_BROKEN })
        val afterBroken = RelationshipUpdater.applyEvents(afterKept, anna, core, events = brokenEv, targetName = persona.name).updated
        assertTrue(afterBroken.trust < afterKept.trust)
        assertTrue(afterBroken.loyalty < afterKept.loyalty)
        assertTrue(afterBroken.resentment > afterKept.resentment)
    }

    // 5. Betrayal triggers sharp drop in trust/safety/loyalty and strong resentment
    @Test
    fun scenario05_betrayalCausesSharpRupture() {
        val vika = makeCharacter(5L, "Вика")
        val persona = makePersona()
        val baseline = RelationshipEngine.createBaseline(
            userId = 1L,
            characterId = vika.id,
            targetType = RelationshipEngine.TARGET_PERSONA,
            targetPersonaId = persona.id,
            relationshipType = "друг",
            strength = 8,
            isManualOverride = false
        )
        val betrayalEvents = RelationshipExtractor.extractFromChatTurn(
            entryId = 30L,
            userMessage = "Я предал тебя и выдал твой секрет врагам.",
            botResponse = "Как ты мог...",
            character = vika,
            persona = persona
        )
        assertTrue(betrayalEvents.any { it.eventType == RelationshipEventType.BETRAYAL })

        val out = RelationshipUpdater.applyEvents(
            current = baseline,
            subject = vika,
            core = CharacterCoreBuilder.build(vika),
            events = betrayalEvents,
            targetName = persona.name
        )
        assertTrue(out.wasModified)
        assertTrue(baseline.trust - out.updated.trust >= 20)
        assertTrue(baseline.safety - out.updated.safety >= 15)
        assertTrue(baseline.loyalty - out.updated.loyalty >= 15)
        assertTrue(out.updated.resentment >= 20)
        assertNotNull(out.notableMemoryNote)
    }

    // 6. Forgiveness / apology NEVER resets trust back immediately after betrayal
    @Test
    fun scenario06_apologyAfterBetrayalDoesNotInstantaneouslyRestoreTrust() {
        val kira = makeCharacter(6L, "Кира", personality = "злопамятная и гордая")
        val persona = makePersona()
        val core = CharacterCoreBuilder.build(kira)
        val start = RelationshipEngine.createBaseline(
            userId = 1L,
            characterId = kira.id,
            targetType = RelationshipEngine.TARGET_PERSONA,
            targetPersonaId = persona.id,
            relationshipType = "друг",
            strength = 8,
            isManualOverride = false
        )
        val afterBetrayal = RelationshipUpdater.applyEvents(
            current = start,
            subject = kira,
            core = core,
            events = listOf(
                RelationshipEventCandidate(
                    eventKey = "chat:1:betrayal",
                    eventType = RelationshipEventType.BETRAYAL,
                    actorName = persona.name,
                    actorIsPersona = true,
                    targetName = kira.name,
                    targetIsPersona = false,
                    targetCharacterId = kira.id,
                    summary = "Предательство",
                    severity = 0.95f
                )
            ),
            targetName = persona.name
        ).updated

        val apologyEvents = RelationshipExtractor.extractFromChatTurn(
            entryId = 31L,
            userMessage = "Извини, я признаю свою ошибку, мне правда жаль, давай помиримся.",
            botResponse = "Словами такое не стереть.",
            character = kira,
            persona = persona
        )
        val afterApology = RelationshipUpdater.applyEvents(
            current = afterBetrayal,
            subject = kira,
            core = core,
            events = apologyEvents,
            targetName = persona.name
        ).updated

        assertTrue("Trust must stay bounded well below pre-betrayal height (${start.trust})", afterApology.trust <= 48)
        assertTrue("Resentment must persist after major betrayal", afterApology.resentment >= 15)
        assertTrue("Irritation should ease slightly on sincere apology", afterApology.irritation <= afterBetrayal.irritation)
    }

    // 7. Contradictions preserved: respect without trust, affection + resentment, fear + loyalty without dependence
    @Test
    fun scenario07_conflictingFeelingsCoexistAndAreDetected() {
        val rivalRel = CharacterRelationshipEntity(
            userId = 1L,
            characterId = 1L,
            relatedCharacterId = 2L,
            relationshipType = "соперник",
            trust = 22,
            respect = 78,
            affection = 15,
            resentment = 10,
            fear = 0,
            dependence = 0
        )
        val rivalContradictions = RelationshipPromptFormatter.detectContradictions(rivalRel)
        assertTrue(rivalContradictions.any { it.contains("уважаешь") && it.contains("не доверяешь") })

        val hurtLovedRel = CharacterRelationshipEntity(
            userId = 1L,
            characterId = 1L,
            relatedCharacterId = 3L,
            relationshipType = "семья",
            trust = 38,
            affection = 68,
            resentment = 42,
            dependence = 0
        )
        val hurtContradictions = RelationshipPromptFormatter.detectContradictions(hurtLovedRel)
        assertTrue(hurtContradictions.any { it.contains("привязанность") && it.contains("обида") })

        val fearedBossRel = CharacterRelationshipEntity(
            userId = 1L,
            characterId = 1L,
            relatedCharacterId = 4L,
            relationshipType = "наставник",
            trust = 30,
            respect = 64,
            fear = 52,
            loyalty = 48,
            dependence = 0
        )
        val fearContradictions = RelationshipPromptFormatter.detectContradictions(fearedBossRel)
        assertTrue(fearContradictions.any { it.contains("опасаешься") })
        assertEquals(0, fearedBossRel.dependence)
    }

    // 8. Different characters react differently to identical vulnerability / boundary violation
    @Test
    fun scenario08_characterCoreProducesDifferentReactionsToSameEvent() {
        val warmChar = makeCharacter(
            8L,
            "Мира",
            personality = "эмпатичная, добрая, заботливая, отзывчивая"
        )
        val cynicalChar = makeCharacter(
            9L,
            "Драго",
            personality = "циничный, беспощадный, презирает слабость, жёсткий"
        )
        val persona = makePersona()

        val warmBase = RelationshipEngine.createBaseline(1L, warmChar.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 4, isManualOverride = false)
        val cynBase = RelationshipEngine.createBaseline(1L, cynicalChar.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 4, isManualOverride = false)

        val vulnerabilityFromUser = RelationshipEventCandidate(
            eventKey = "shared:vuln:1",
            eventType = RelationshipEventType.VULNERABILITY_SHARED,
            actorName = persona.name,
            actorIsPersona = true,
            targetName = warmChar.name,
            targetIsPersona = false,
            summary = "Признался в личной слабости",
            severity = 0.7f
        )

        val warmRes = RelationshipUpdater.applyEvents(warmBase, warmChar, CharacterCoreBuilder.build(warmChar), events = listOf(vulnerabilityFromUser), targetName = persona.name).updated
        val cynRes = RelationshipUpdater.applyEvents(cynBase, cynicalChar, CharacterCoreBuilder.build(cynicOverride(cynicalChar)), events = listOf(vulnerabilityFromUser), targetName = persona.name).updated

        assertTrue(warmRes.affection > warmBase.affection)
        assertTrue(warmRes.trust > warmBase.trust)
        assertTrue(cynRes.respect < cynBase.respect)
        assertTrue(cynRes.irritation > cynBase.irritation)
    }

    private fun cynicOverride(ch: CharacterEntity): CharacterEntity = ch

    // 9. Unwitnessed events: absent Character C does NOT receive witness status or leak in room hints
    @Test
    fun scenario09_unwitnessedEventDoesNotLeakToAbsentCharacter() {
        val alice = makeCharacter(10L, "Алиса")
        val boris = makeCharacter(11L, "Борис")
        val carol = makeCharacter(12L, "Кэрол")
        val persona = makePersona()

        // Only Alice & Boris are present when betrayal occurs
        val extracted = RelationshipExtractor.extractFromRoomTurn(
            messageId = 500L,
            actorName = boris.name,
            actorIsPersona = false,
            actorCharacterId = boris.id,
            allRoomCharacters = listOf(alice, boris, carol),
            persona = persona,
            messageText = "Алиса, я предал тебя и сдал врагам.",
            recentContext = emptyList(),
            presentParticipantNames = setOf(alice.name, boris.name)
        )
        assertTrue(extracted.isNotEmpty())
        assertFalse(carol.name in extracted.first().witnessNames)

        val aliceToBoris = RelationshipUpdater.applyEvents(
            current = RelationshipEngine.createBaseline(1L, alice.id, RelationshipEngine.TARGET_CHARACTER, relatedCharacterId = boris.id, relationshipType = "знакомые", strength = 5, isManualOverride = false),
            subject = alice,
            core = CharacterCoreBuilder.build(alice),
            events = extracted,
            targetName = boris.name
        ).updated

        // Carol asks for room hints WITHOUT witnessing the event, no room memory, no open scene message
        val hintsForCarol = RelationshipPromptFormatter.buildRoomRelationHintsForSpeaker(
            speaker = carol,
            otherCharacters = listOf(alice, boris),
            persona = persona,
            allRelationships = listOf(aliceToBoris),
            visibleRoomMemories = emptyList(),
            recentMessages = emptyList()
        )
        assertTrue("Absent Carol must NOT see private Alice->Boris conflict, got $hintsForCarol", hintsForCarol.isEmpty())
    }

    // 10. Witnessed third-party conflict: witness receives ONLY external observation
    @Test
    fun scenario10_witnessedConflictProducesExternalObservationOnly() {
        val alice = makeCharacter(10L, "Алиса")
        val boris = makeCharacter(11L, "Борис")
        val carol = makeCharacter(12L, "Кэрол")
        val persona = makePersona()

        val extracted = RelationshipExtractor.extractFromRoomTurn(
            messageId = 501L,
            actorName = boris.name,
            actorIsPersona = false,
            actorCharacterId = boris.id,
            allRoomCharacters = listOf(alice, boris, carol),
            persona = persona,
            messageText = "Алиса, я ненавижу тебя, пошла вон!",
            recentContext = emptyList(),
            presentParticipantNames = setOf(alice.name, boris.name, carol.name)
        )
        val aliceToBoris = RelationshipUpdater.applyEvents(
            current = RelationshipEngine.createBaseline(1L, alice.id, RelationshipEngine.TARGET_CHARACTER, relatedCharacterId = boris.id, relationshipType = "знакомые", strength = 5, isManualOverride = false),
            subject = alice,
            core = CharacterCoreBuilder.build(alice),
            events = extracted,
            targetName = boris.name
        ).updated

        val hintsForCarol = RelationshipPromptFormatter.buildRoomRelationHintsForSpeaker(
            speaker = carol,
            otherCharacters = listOf(alice, boris),
            persona = persona,
            allRelationships = listOf(aliceToBoris),
            visibleRoomMemories = listOf(
                MemoryEntity(userId = 1L, roomId = 7L, content = "Борис резко накричал на Алису в таверне")
            ),
            recentMessages = listOf(
                RoomChatMessageEntity(roomId = 7L, userId = 1L, characterId = boris.id, senderType = "character", senderName = boris.name, content = "Алиса, я ненавижу тебя!")
            )
        )
        assertEquals(1, hintsForCarol.size)
        assertTrue(hintsForCarol.first().startsWith("Внешнее наблюдение"))
        assertTrue(hintsForCarol.first().contains(alice.name) && hintsForCarol.first().contains(boris.name))
    }

    // 11. Memory retrieval / re-evaluation idempotency: repeated eventKey never mutates state twice
    @Test
    fun scenario11_duplicateEventKeysAreIdempotentNoOps() {
        val alice = makeCharacter(10L, "Алиса")
        val persona = makePersona()
        val core = CharacterCoreBuilder.build(alice)
        val base = RelationshipEngine.createBaseline(1L, alice.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 5, isManualOverride = false)

        val ev = RelationshipEventCandidate(
            eventKey = "chat:777:u:help_or_support",
            eventType = RelationshipEventType.HELP_OR_SUPPORT,
            actorName = persona.name,
            actorIsPersona = true,
            targetName = alice.name,
            targetIsPersona = false,
            summary = "Поддержал в трудный момент"
        )
        val first = RelationshipUpdater.applyEvents(base, alice, core, events = listOf(ev), targetName = persona.name)
        assertTrue(first.wasModified)

        val second = RelationshipUpdater.applyEvents(first.updated, alice, core, events = listOf(ev), targetName = persona.name)
        assertFalse("Re-applying already recorded eventKey must be a no-op", second.wasModified)
        assertEquals(first.updated.trust, second.updated.trust)
        assertEquals(first.updated.historyJson, second.updated.historyJson)
    }

    // 12. Strict romance gating: blocked by canon/boundaries AND cold/low-trust states
    @Test
    fun scenario12_strictRomanceGatingPreventsUnwantedOrPrematureRomance() {
        val aromantic = makeCharacter(
            12L,
            "Вера",
            personality = "строго деловые отношения, только дружба, не влюбляется, аромантик",
            fearsAndSecrets = "дала обет безбрачия"
        )
        val normalChar = makeCharacter(13L, "Лиза")
        val persona = makePersona()

        // High trust & affection friend with aromantic canon still blocks romanticInterest
        val highFriend = RelationshipEngine.createBaseline(
            1L, aromantic.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id,
            relationshipType = "друг", strength = 8, isManualOverride = false
        )
        val romanticGesture = RelationshipEventCandidate(
            eventKey = "chat:88:u:romantic_gesture",
            eventType = RelationshipEventType.ROMANTIC_GESTURE,
            actorName = persona.name,
            actorIsPersona = true,
            targetName = aromantic.name,
            targetIsPersona = false,
            summary = "Признался в любви",
            isRomanticContextExplicit = true
        )
        val resAromantic = RelationshipUpdater.applyEvents(highFriend, aromantic, CharacterCoreBuilder.build(aromantic), events = listOf(romanticGesture), targetName = persona.name)
        assertEquals(0, resAromantic.updated.romanticInterest)

        // Cold/unfamiliar normal character also gets 0 romance (and boundary irritation!)
        val stranger = RelationshipEngine.createBaseline(
            1L, normalChar.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id,
            relationshipType = "знакомые", strength = 2, isManualOverride = false
        ).copy(trust = 25, familiarity = 15, liking = 30)
        val resStranger = RelationshipUpdater.applyEvents(stranger, normalChar, CharacterCoreBuilder.build(normalChar), events = listOf(romanticGesture), targetName = persona.name)
        assertEquals(0, resStranger.updated.romanticInterest)
        assertTrue(resStranger.updated.irritation > stranger.irritation)
    }

    // 13. Room migration 9 -> 10 SQL verification (preserves legacy data & creates indices without data loss)
    @Test
    fun scenario13_roomMigration9To10PreservesLegacyRowsAndExecutesCleanly() {
        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            when (method.name) {
                "execSQL" -> {
                    val sql = args?.firstOrNull() as? String
                    if (sql != null) executedSql += sql
                    null
                }
                "isOpen" -> true
                "inTransaction" -> false
                else -> null
            }
        } as SupportSQLiteDatabase

        AppDatabase.MIGRATION_9_10.migrate(dbProxy)

        assertTrue(executedSql.any { it.contains("ADD COLUMN `targetType`") })
        assertTrue(executedSql.any { it.contains("ADD COLUMN `targetPersonaId`") })
        assertTrue(executedSql.any { it.contains("ADD COLUMN `romanticInterest` INTEGER NOT NULL DEFAULT 0") })
        assertTrue(executedSql.any { it.contains("ADD COLUMN `dependence` INTEGER NOT NULL DEFAULT 0") })
        assertTrue(executedSql.any { it.contains("CREATE INDEX IF NOT EXISTS `index_character_relationships_userId_characterId`") })
        assertTrue(executedSql.any { it.contains("CREATE INDEX IF NOT EXISTS `index_character_relationships_userId_targetPersonaId`") })
        assertTrue(executedSql.any { it.contains("SET `isManualOverride` = 1") })
    }

    // 14. Manual edit priority: background events never overwrite manual stance, type, or strength
    @Test
    fun scenario14_manualOverrideLocksManualParametersAgainstAutoEvolution() {
        val alice = makeCharacter(14L, "Алиса")
        val persona = makePersona()
        val manualRel = RelationshipEngine.createBaseline(
            userId = 1L,
            characterId = alice.id,
            targetType = RelationshipEngine.TARGET_PERSONA,
            targetPersonaId = persona.id,
            relationshipType = "союзник",
            description = "Связь задана игроком вручную",
            strength = 9,
            isManualOverride = true
        )
        val harshEvent = RelationshipEventCandidate(
            eventKey = "chat:99:betrayal",
            eventType = RelationshipEventType.BETRAYAL,
            actorName = persona.name,
            actorIsPersona = true,
            targetName = alice.name,
            targetIsPersona = false,
            summary = "Спорная ситуация",
            severity = 0.9f
        )

        val out = RelationshipUpdater.applyEvents(
            current = manualRel,
            subject = alice,
            core = CharacterCoreBuilder.build(alice),
            events = listOf(harshEvent),
            targetName = persona.name
        )
        assertTrue(out.wasModified)
        assertTrue(out.skippedManualLock)
        assertEquals("союзник", out.updated.relationshipType)
        assertEquals(9, out.updated.strength)
        assertEquals(manualRel.trust, out.updated.trust)
        assertEquals(manualRel.loyalty, out.updated.loyalty)
        assertTrue(RelationshipCodec.decodeHistory(out.updated.historyJson).any {
            it.reason.contains("[ручная настройка сохранена]")
        })
    }

    // 15. Local vs Cloud prompt formatting parity without printing raw numerical telemetry
    @Test
    fun scenario15_localAndCloudPromptFormatsPreserveEssenceWithoutNumericScales() {
        val rel = CharacterRelationshipEntity(
            userId = 1L,
            characterId = 1L,
            relatedCharacterId = 0L,
            targetType = RelationshipEngine.TARGET_PERSONA,
            targetPersonaId = 20L,
            relationshipType = "сложное уважение без доверия",
            description = "Пережили засаду",
            trust = 24,
            respect = 76,
            affection = 55,
            resentment = 36,
            historyJson = RelationshipCodec.encodeHistory(
                listOf(
                    RelationshipHistoryEntry(
                        timestamp = 1000L,
                        eventType = RelationshipEventType.LIE_OR_CONCEALMENT.id,
                        actorName = "Алекс",
                        targetName = "Алиса",
                        reason = "Скрыл правду о ключе",
                        deltaSummary = "доверие -16",
                        witnessesCsv = "Алекс,Алиса",
                        reliability = "EXPLICIT",
                        confidence = 0.8f
                    )
                )
            )
        )

        val cloudBlock = RelationshipPromptFormatter.formatDirectedEdgeForPrompt(rel, "Алекс", compactForLocal = false)
        val localBlock = RelationshipPromptFormatter.formatDirectedEdgeForPrompt(rel, "Алекс", compactForLocal = true)

        assertTrue(cloudBlock.contains("уважаешь") && cloudBlock.contains("не доверяешь"))
        assertTrue(localBlock.contains("уважаешь") && localBlock.contains("не доверяешь"))
        assertTrue(cloudBlock.contains("Скрыл правду о ключе"))
        assertTrue(localBlock.contains("Скрыл правду о ключе"))
        assertFalse(cloudBlock.contains("/100"))
        assertFalse(localBlock.contains("/100"))
    }

    // 16. Zero-records fallback, PromptBuilder integration, and negation/quote/sarcasm resilience
    @Test
    fun scenario16_zeroRecordFallbackAndPragmaticGuardsWorkCleanly() {
        val char = makeCharacter(16L, "София", userRelation = "осторожная незнакомка")
        val persona = makePersona()

        val fallbackPrompt = PromptBuilder.buildSystemPrompt(
            character = char,
            persona = persona,
            memories = emptyList(),
            loreHints = emptyList(),
            mode = "roleplay",
            allowNsfw = false,
            worldContext = null,
            emotionState = null,
            relationshipState = null
        )
        assertTrue(fallbackPrompt.contains("осторожная незнакомка"))
        assertTrue(fallbackPrompt.contains("Не форсируй искусственную близость"))

        // Negated betrayal & quoted insult MUST NOT register as BETRAYAL / DISRESPECT
        val negated = RelationshipExtractor.extractFromChatTurn(
            entryId = 301L,
            userMessage = "Я тебя не предал и не обманул, успокойся.",
            botResponse = "Поняла.",
            character = char,
            persona = persona
        )
        assertFalse(negated.any { it.eventType == RelationshipEventType.BETRAYAL || it.eventType == RelationshipEventType.LIE_OR_CONCEALMENT })

        val quoted = RelationshipExtractor.extractFromChatTurn(
            entryId = 302L,
            userMessage = "В дневнике было написано: «Я ненавижу тебя, ты предатель и ничтожество».",
            botResponse = "Жуткие строки.",
            character = char,
            persona = persona
        )
        assertTrue("Quoted text alone must not trigger directed hostility", quoted.isEmpty())

        // Sarcasm MUST NOT auto-create DISRESPECT_OR_INSULT as CONFIRMED_FACT or invent help/trust
        val sarcasticDetailed = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = 303L,
            userMessage = "Ну спасибо, гений, очень помог...",
            botResponse = "Хм.",
            character = char,
            persona = persona,
            recentContext = listOf("Ты всё испортил")
        )
        assertTrue(
            "Sarcasm must never auto-create CONFIRMED DISRESPECT_OR_INSULT or HELP",
            sarcasticDetailed.confirmedEvents.isEmpty()
        )
        assertTrue(
            "Sarcasm should emit non-mutating irony observation",
            sarcasticDetailed.unconfirmedObservations.any {
                it.factuality == EventFactuality.RHETORICAL_IRONY && it.epistemicStatus != EpistemicStatus.CONFIRMED
            }
        )
    }

    // 17. Character.userRelation hints seed persona baseline accurately without dependence/romance invention
    @Test
    fun scenario17_personaBaselineSeedsFromUserRelationSafely() {
        val guarded = makeCharacter(17L, "Рейн", userRelation = "не доверяет игроку и боится угрозы")
        val persona = makePersona()
        val seeded = RelationshipEngine.createOrganicNeutralBaseline(
            userId = 1L,
            character = guarded,
            targetType = RelationshipEngine.TARGET_PERSONA,
            targetPersonaId = persona.id
        )
        assertEquals(RelationshipEngine.TARGET_PERSONA, seeded.targetType)
        assertEquals(persona.id, seeded.targetPersonaId)
        assertEquals(0L, seeded.relatedCharacterId)
        assertTrue(seeded.trust <= 28)
        assertTrue(seeded.fear >= 38)
        assertEquals(0, seeded.romanticInterest)
        assertEquals(0, seeded.dependence)
    }

    // 18. Directed backup key distinguishes Character->Character from Character->Persona
    @Test
    fun scenario18_directedKeysIsolateCharacterAndPersonaTargets() {
        val keyChar = BackupEntityKeys.relationshipDirected(
            charId = 10L,
            targetType = RelationshipEngine.TARGET_CHARACTER,
            relatedCharId = 20L,
            targetPersonaId = null,
            type = "друг"
        )
        val keyPersona = BackupEntityKeys.relationshipDirected(
            charId = 10L,
            targetType = RelationshipEngine.TARGET_PERSONA,
            relatedCharId = 0L,
            targetPersonaId = 20L,
            type = "друг"
        )
        assertTrue(keyChar != keyPersona)
        val defaultEntity = CharacterRelationshipEntity(
            userId = 1L,
            characterId = 10L,
            relatedCharacterId = 20L,
            relationshipType = "друг"
        )
        assertEquals(RelationshipEngine.TARGET_CHARACTER, defaultEntity.targetType)
        assertNull(defaultEntity.targetPersonaId)
    }

    // 19. RelationshipCodec round-trips baseline snapshots, escaped history, and caps sizes cleanly
    @Test
    fun scenario19_codecRoundTripsEscapedPayloadsAndEnforcesCaps() {
        val rel = RelationshipEngine.createBaseline(
            userId = 1L,
            characterId = 1L,
            relationshipType = "союзник",
            strength = 6,
            isManualOverride = false
        )
        val snap = RelationshipCodec.decodeInitialState(rel.initialStateJson)
        assertNotNull(snap)
        assertEquals(rel.trust, snap?.trust)
        assertEquals(rel.loyalty, snap?.loyalty)

        val entries = (1..30).map { idx ->
            RelationshipHistoryEntry(
                timestamp = 1000L + idx,
                eventType = RelationshipEventType.HELP_OR_SUPPORT.id,
                actorName = "A|B",
                targetName = "C\\D",
                reason = "Событие #$idx | проверка\nстроки",
                deltaSummary = "доверие +3",
                witnessesCsv = "A,C",
                reliability = "EXPLICIT",
                confidence = 0.75f
            )
        }
        val encoded = RelationshipCodec.encodeHistory(entries)
        val decoded = RelationshipCodec.decodeHistory(encoded)
        assertEquals(24, decoded.size)
        assertEquals("A|B", decoded.last().actorName)
        assertEquals("C\\D", decoded.last().targetName)
        assertTrue(decoded.last().reason.contains("#30 | проверка строки"))

        val keys = RelationshipCodec.appendAppliedKeys("", (1..60).map { "k:$it" })
        assertEquals(48, RelationshipCodec.parseAppliedKeys(keys).size)
    }

    // 20. Bilingual UI qualitative summary accurately reflects active feelings & contradictions
    @Test
    fun scenario20_uiQualitativeSummaryReflectsFeelingsInRuAndEn() {
        val rel = CharacterRelationshipEntity(
            userId = 1L,
            characterId = 1L,
            relatedCharacterId = 2L,
            relationshipType = "друг",
            trust = 78,
            affection = 70,
            resentment = 34
        )
        val ru = RelationshipPromptFormatter.summarizeForUi(rel, "ru")
        val en = RelationshipPromptFormatter.summarizeForUi(rel, "en")
        assertTrue(ru.contains("высокое доверие"))
        assertTrue(ru.contains("привязанность"))
        assertTrue(en.contains("high trust"))
        assertTrue(en.contains("warmth"))
        assertTrue(en.contains("resentment"))
    }

    // =========================================================================
    // CORRECTIVE PASS — 24 REQUIRED BEHAVIORAL & SAFETY TESTS
    // =========================================================================

    // C01. Room participant absent from active scene (never participated or explicitly left) does NOT become witness
    @Test
    fun corrective01_absentRoomParticipantNeverBecomesWitness() {
        val alice = makeCharacter(101L, "Алиса")
        val boris = makeCharacter(102L, "Борис")
        val carol = makeCharacter(103L, "Кэрол")
        val persona = makePersona()

        val recent = listOf(
            RoomChatMessageEntity(roomId = 1L, userId = 1L, characterId = carol.id, senderType = "character", senderName = carol.name, content = "Кэрол вышла из комнаты."),
            RoomChatMessageEntity(roomId = 1L, userId = 1L, characterId = boris.id, senderType = "character", senderName = boris.name, content = "Теперь мы одни.")
        )
        val witnesses = RelationshipWitnessResolver.resolveConfirmedSceneWitnesses(
            actorName = persona.name,
            recentMessages = recent,
            allRoomCharacters = listOf(alice, boris, carol),
            persona = persona,
            confirmedActiveResponders = setOf(alice.name)
        )
        assertTrue(alice.name in witnesses)
        assertTrue(boris.name in witnesses)
        assertFalse("Carol left the room and must NOT be confirmed witness", carol.name in witnesses)
    }

    // C02. Room membership alone NEVER distributes event knowledge to everyone automatically
    @Test
    fun corrective02_allRoomCharactersDoNotAutomaticallyReceiveEventKnowledge() {
        val alice = makeCharacter(101L, "Алиса")
        val boris = makeCharacter(102L, "Борис")
        val dmitry = makeCharacter(104L, "Дмитрий")
        val persona = makePersona()

        val recent = listOf(
            RoomChatMessageEntity(roomId = 1L, userId = 1L, characterId = alice.id, senderType = "character", senderName = alice.name, content = "Я слушаю.")
        )
        val witnesses = RelationshipWitnessResolver.resolveConfirmedSceneWitnesses(
            actorName = persona.name,
            recentMessages = recent,
            allRoomCharacters = listOf(alice, boris, dmitry),
            persona = persona,
            confirmedActiveResponders = emptySet()
        )
        assertFalse(boris.name in witnesses)
        assertFalse(dmitry.name in witnesses)

        val res = RelationshipExtractor.extractDetailedFromRoomTurn(
            messageId = 800L,
            actorName = persona.name,
            actorIsPersona = true,
            actorCharacterId = null,
            allRoomCharacters = listOf(alice, boris, dmitry),
            persona = persona,
            messageText = "Алиса, я помог тебе скрыться.",
            recentContext = emptyList(),
            presentParticipantNames = witnesses
        )
        assertEquals(1, res.confirmedEvents.size)
        assertEquals(setOf(persona.name, alice.name), res.confirmedEvents.first().witnessNames)
    }

    // C03. Unaddressed room event (NONE) does NOT change relationships with participants
    @Test
    fun corrective03_unaddressedRoomEventDoesNotMutateRelationships() {
        val alice = makeCharacter(101L, "Алиса")
        val boris = makeCharacter(102L, "Борис")
        val persona = makePersona()

        val res = RelationshipExtractor.extractDetailedFromRoomTurn(
            messageId = 801L,
            actorName = persona.name,
            actorIsPersona = true,
            actorCharacterId = null,
            allRoomCharacters = listOf(alice, boris),
            persona = persona,
            messageText = "Кто-то здесь явно нарушил обещание и всё скрыл.",
            recentContext = emptyList(),
            lastSpeakerName = alice.name,
            presentParticipantNames = setOf(persona.name, alice.name, boris.name)
        )
        assertEquals(AddresseeStatus.NONE, res.addresseeStatus)
        assertTrue("Unaddressed statement must produce 0 confirmed events", res.confirmedEvents.isEmpty())
    }

    // C04. Explicit addressee receives directed event (including inflected Russian names)
    @Test
    fun corrective04_explicitAddresseeReceivesDirectedEventOnly() {
        val alice = makeCharacter(101L, "Алиса")
        val boris = makeCharacter(102L, "Борис")
        val persona = makePersona()

        val res = RelationshipExtractor.extractDetailedFromRoomTurn(
            messageId = 802L,
            actorName = persona.name,
            actorIsPersona = true,
            actorCharacterId = null,
            allRoomCharacters = listOf(alice, boris),
            persona = persona,
            messageText = "Алисе я сдержал слово и принёс обещанный ключ.",
            recentContext = emptyList(),
            presentParticipantNames = setOf(persona.name, alice.name, boris.name)
        )
        assertEquals(AddresseeStatus.EXPLICIT_SINGLE, res.addresseeStatus)
        assertTrue(res.confirmedEvents.isNotEmpty())
        assertTrue(res.confirmedEvents.all { it.targetName == alice.name })
    }

    // C05. Ambiguous addressee never selects a random recipient and mutates 0 relationships
    @Test
    fun corrective05_ambiguousAddresseeNeverPicksRandomTarget() {
        val alice = makeCharacter(101L, "Алиса")
        val boris = makeCharacter(102L, "Борис")
        val persona = makePersona()

        val res = RelationshipExtractor.extractDetailedFromRoomTurn(
            messageId = 803L,
            actorName = persona.name,
            actorIsPersona = true,
            actorCharacterId = null,
            allRoomCharacters = listOf(alice, boris),
            persona = persona,
            messageText = "Алиса или Борис — кто-то из вас предал меня!",
            recentContext = emptyList(),
            presentParticipantNames = setOf(persona.name, alice.name, boris.name)
        )
        assertEquals(AddresseeStatus.AMBIGUOUS, res.addresseeStatus)
        assertTrue("Ambiguous addressee must NOT emit confirmed mutating events", res.confirmedEvents.isEmpty())
    }

    // C06. Explicit group address applies separately and ONLY to confirmed present members
    @Test
    fun corrective06_groupAddressAppliesOnlyToConfirmedPresentMembers() {
        val alice = makeCharacter(101L, "Алиса")
        val boris = makeCharacter(102L, "Борис")
        val absentCarol = makeCharacter(103L, "Кэрол")
        val persona = makePersona()

        val res = RelationshipExtractor.extractDetailedFromRoomTurn(
            messageId = 804L,
            actorName = persona.name,
            actorIsPersona = true,
            actorCharacterId = null,
            allRoomCharacters = listOf(alice, boris, absentCarol),
            persona = persona,
            messageText = "Ребята, я прикрыл вас всех и защитил от удара!",
            recentContext = emptyList(),
            presentParticipantNames = setOf(persona.name, alice.name, boris.name)
        )
        assertEquals(AddresseeStatus.GROUP_CONFIRMED, res.addresseeStatus)
        val targets = res.confirmedEvents.map { it.targetName }.toSet()
        assertEquals(setOf(alice.name, boris.name), targets)
        assertFalse(absentCarol.name in targets)
    }

    // C07. Negation ("Я никогда его не предавал") does NOT register action
    @Test
    fun corrective07_negatedBetrayalDoesNotMutateRelationship() {
        val alice = makeCharacter(101L, "Алиса")
        val persona = makePersona()
        val res = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = 901L,
            userMessage = "Я никогда его не предавал и не предавал тебя.",
            botResponse = "Хорошо.",
            character = alice,
            persona = persona
        )
        assertFalse(res.confirmedEvents.any { it.eventType == RelationshipEventType.BETRAYAL })
        assertTrue(res.unconfirmedObservations.any { it.factuality == EventFactuality.NEGATED })
    }

    // C08. Hypothetical ("Если бы я его предал...") does NOT alter relationships
    @Test
    fun corrective08_hypotheticalScenarioDoesNotAlterRelationships() {
        val alice = makeCharacter(101L, "Алиса")
        val persona = makePersona()
        val res = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = 902L,
            userMessage = "Если бы я предал тебя, всё пошло бы иначе.",
            botResponse = "Не стоит об этом.",
            character = alice,
            persona = persona
        )
        assertTrue("Hypothetical turn must have 0 confirmed mutating events", res.confirmedEvents.isEmpty())
        assertTrue(res.unconfirmedObservations.any {
            it.factuality == EventFactuality.HYPOTHETICAL && it.tense == EventTense.FUTURE_OR_CONDITIONAL
        })
    }

    // C09. Quoted speech ("Он сказал: \"Я тебя предал\"") is NOT speaker's own deed
    @Test
    fun corrective09_quotedSpeechIsNotTreatedAsSpeakersOwnAct() {
        val alice = makeCharacter(101L, "Алиса")
        val persona = makePersona()
        val res = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = 903L,
            userMessage = "Он сказал: \"Я тебя предал\"",
            botResponse = "Вот как он заговорил.",
            character = alice,
            persona = persona
        )
        assertTrue("Quoted statement must never register as speaker betrayal", res.confirmedEvents.isEmpty())
        assertTrue(res.unconfirmedObservations.any { it.factuality == EventFactuality.QUOTED_SPEECH })
    }

    // C10. Unverified 2nd-person accusation ("Ты меня предал") does NOT prove betrayal
    @Test
    fun corrective10_unverifiedAccusationDoesNotMutateAsProvenBetrayal() {
        val alice = makeCharacter(101L, "Алиса")
        val persona = makePersona()
        val res = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = 904L,
            userMessage = "Ты меня предал!",
            botResponse = "Погоди, выслушай.",
            character = alice,
            persona = persona
        )
        assertFalse(res.confirmedEvents.any { it.eventType == RelationshipEventType.BETRAYAL })
        assertTrue(res.unconfirmedObservations.any { it.factuality == EventFactuality.ACCUSATION_UNVERIFIED })
    }

    // C11. Past story ("Я помог ему вчера") is classified as PAST_EVENT_REPORT, not current action
    @Test
    fun corrective11_pastStoryReportIsNotAppliedAsCurrentTurnEvent() {
        val alice = makeCharacter(101L, "Алиса")
        val persona = makePersona()
        val res = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = 905L,
            userMessage = "Я помог ему вчера с документами.",
            botResponse = "Понятно.",
            character = alice,
            persona = persona
        )
        assertTrue(res.confirmedEvents.isEmpty())
        assertTrue(res.unconfirmedObservations.any {
            it.factuality == EventFactuality.PAST_EVENT_REPORT && it.tense == EventTense.PAST_REPORT
        })
    }

    // C12. Conditional intent ("Я помог бы ему, если бы он попросил") is NOT completed help
    @Test
    fun corrective12_conditionalIntentDoesNotRegisterCompletedHelp() {
        val alice = makeCharacter(101L, "Алиса")
        val persona = makePersona()
        val res = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = 906L,
            userMessage = "Я помог бы ему, если бы он попросил.",
            botResponse = "Возможно.",
            character = alice,
            persona = persona
        )
        assertTrue(res.confirmedEvents.isEmpty())
        assertTrue(res.unconfirmedObservations.any {
            it.factuality == EventFactuality.CONDITIONAL_INTENT && it.tense == EventTense.FUTURE_OR_CONDITIONAL
        })
    }

    // C13. Duplicate events blocked by BOTH eventKey and contentFingerprint across restarts/re-evaluations
    @Test
    fun corrective13_doubleIdempotencyBlocksDuplicateFingerprintAcrossDifferentKeys() {
        val alice = makeCharacter(101L, "Алиса")
        val persona = makePersona()
        val core = CharacterCoreBuilder.build(alice)
        val base = RelationshipEngine.createBaseline(1L, alice.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 5, isManualOverride = false)

        val evFirst = RelationshipExtractor.extractFromChatTurn(
            entryId = 1001L,
            userMessage = "Я выручил тебя и помог выбраться.",
            botResponse = "Спасибо.",
            character = alice,
            persona = persona
        )
        assertTrue(evFirst.isNotEmpty())
        val firstOutcome = RelationshipUpdater.applyEvents(base, alice, core, events = evFirst, targetName = persona.name)
        assertTrue(firstOutcome.wasModified)

        // Same turn text re-evaluated with a brand new entryId -> fingerprint deduplication must stop double mutation!
        val evReplayWithNewId = RelationshipExtractor.extractFromChatTurn(
            entryId = 9999L,
            userMessage = "Я выручил тебя и помог выбраться.",
            botResponse = "Спасибо.",
            character = alice,
            persona = persona
        )
        val replayOutcome = RelationshipUpdater.applyEvents(firstOutcome.updated, alice, core, events = evReplayWithNewId, targetName = persona.name)
        assertFalse("Duplicate contentFingerprint must prevent double relationship shift even on new entryId", replayOutcome.wasModified)
        assertEquals(firstOutcome.updated.trust, replayOutcome.updated.trust)
    }

    // C14. Two distinct CharacterCoreProfiles produce distinct Level B Perception & Level C Interpretation
    @Test
    fun corrective14_identicalEventProducesDifferentLevelBCPerceptionAndInterpretation() {
        val warmChar = makeCharacter(111L, "Мира", personality = "эмпатичная, добрая, заботливая, открытая")
        val distrustChar = makeCharacter(112L, "Корвин", personality = "подозрительный, недоверчивый циник, презирает слабость")
        val persona = makePersona()

        val warmBase = RelationshipEngine.createBaseline(1L, warmChar.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 4, isManualOverride = false)
        val distrustBase = RelationshipEngine.createBaseline(1L, distrustChar.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 4, isManualOverride = false)
            .copy(trust = 25)

        val helpEv = RelationshipExtractor.extractFromChatTurn(
            entryId = 910L,
            userMessage = "Я искренне ради тебя помог с перевязкой и поддержал, без всякой выгоды.",
            botResponse = "Хм.",
            character = warmChar,
            persona = persona
        )
        val warmOut = RelationshipUpdater.applyEvents(warmBase, warmChar, CharacterCoreBuilder.build(warmChar), events = helpEv, targetName = persona.name)
        val distrustOut = RelationshipUpdater.applyEvents(distrustBase, distrustChar, CharacterCoreBuilder.build(distrustChar), events = helpEv, targetName = persona.name)

        assertNotNull(warmOut.lastPerception)
        assertNotNull(warmOut.lastInterpretation)
        assertNotNull(distrustOut.lastInterpretation)
        assertTrue(warmOut.lastInterpretation!!.seesGenuineGoodwill)
        assertFalse(distrustOut.lastInterpretation!!.seesGenuineGoodwill)
        assertNotEquals(warmOut.lastPerception!!.perceptionSummary, distrustOut.lastPerception!!.perceptionSummary)
        assertTrue((warmOut.updated.trust - warmBase.trust) > (distrustOut.updated.trust - distrustBase.trust))
    }

    // C15. Self-serving help ("ради своей выгоды") does NOT automatically increase trust or affection
    @Test
    fun corrective15_selfServingHelpDoesNotIncreaseTrustOrAffection() {
        val alice = makeCharacter(101L, "Алиса")
        val persona = makePersona()
        val base = RelationshipEngine.createBaseline(1L, alice.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 4, isManualOverride = false)

        val extracted = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = 911L,
            userMessage = "Я помог тебе исключительно ради своей выгоды.",
            botResponse = "Я поняла, что у тебя свой расчёт.",
            character = alice,
            persona = persona
        )
        assertTrue(extracted.confirmedEvents.any {
            it.eventType == RelationshipEventType.HELP_OR_SUPPORT && it.motivation == EventMotivation.SELF_SERVING
        })
        val out = RelationshipUpdater.applyEvents(base, alice, CharacterCoreBuilder.build(alice), events = extracted.confirmedEvents, targetName = persona.name)
        assertTrue(out.wasModified)
        assertEquals(EventMotivation.SELF_SERVING, out.lastInterpretation?.attributedMotive)
        assertEquals("Selfish help must not raise trust", base.trust, out.updated.trust)
        assertEquals("Selfish help must not raise affection", base.affection, out.updated.affection)
        assertEquals("Selfish help must not raise loyalty", base.loyalty, out.updated.loyalty)
    }

    // C16. Apology does NOT automatically erase resentment or snap trust back after rupture
    @Test
    fun corrective16_apologyNeverAutomaticallyErasesResentment() {
        val kira = makeCharacter(115L, "Кира", personality = "злопамятная, суровая, не прощает предательств")
        val persona = makePersona()
        val bruised = RelationshipEngine.createBaseline(1L, kira.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "враг", strength = 7, isManualOverride = false)
            .copy(trust = 14, resentment = 56, historyJson = RelationshipCodec.encodeHistory(
                listOf(RelationshipHistoryEntry(1000L, RelationshipEventType.BETRAYAL.id, persona.name, kira.name, "Предательство", "доверие -30", "${persona.name},${kira.name}", "EXPLICIT", 0.9f))
            ))
        val apology = RelationshipExtractor.extractFromChatTurn(
            entryId = 912L,
            userMessage = "Прости меня, я правда сожалею и признаю ошибку.",
            botResponse = "Это ничего не меняет так быстро.",
            character = kira,
            persona = persona
        )
        val out = RelationshipUpdater.applyEvents(bruised, kira, CharacterCoreBuilder.build(kira), events = apology, targetName = persona.name)
        assertTrue("Resentment must remain substantial after betrayal + 1 apology", out.updated.resentment >= 50)
        assertTrue("Trust must stay severely bounded", out.updated.trust <= 20)
    }

    // C17. Uncertainty or unconfirmed evidence leaves all relationship metrics untouched
    @Test
    fun corrective17_uncertaintyNeverMutatesRelationshipMetrics() {
        val alice = makeCharacter(101L, "Алиса")
        val persona = makePersona()
        val base = RelationshipEngine.createBaseline(1L, alice.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 5, isManualOverride = false)

        val dubiousCandidates = listOf(
            RelationshipEventCandidate(
                eventKey = "u:hearsay",
                eventType = RelationshipEventType.BETRAYAL,
                actorName = persona.name,
                actorIsPersona = true,
                targetName = alice.name,
                targetIsPersona = false,
                summary = "Слух",
                factuality = EventFactuality.HEARSAY_OPINION,
                knowledgeBasis = KnowledgeBasis.HEARSAY_REPORTED,
                confidence = 0.25f
            ),
            RelationshipEventCandidate(
                eventKey = "u:ambig",
                eventType = RelationshipEventType.HELP_OR_SUPPORT,
                actorName = persona.name,
                actorIsPersona = true,
                targetName = alice.name,
                targetIsPersona = false,
                summary = "Неясный адресат",
                addresseeStatus = AddresseeStatus.AMBIGUOUS,
                knowledgeBasis = KnowledgeBasis.UNCONFIRMED,
                confidence = 0.30f
            )
        )
        val out = RelationshipUpdater.applyEvents(base, alice, CharacterCoreBuilder.build(alice), events = dubiousCandidates, targetName = persona.name)
        assertFalse(out.wasModified)
        assertEquals(base, out.updated)
    }

    // C18. Private memory isolation & separate UNCERTAIN hearsay record without private leaks
    @Test
    fun corrective18_hearsayCreatesUncertainRecordWithoutExposingPrivateDetails() {
        val alice = makeCharacter(101L, "Алиса")
        val boris = makeCharacter(102L, "Борис")
        val carol = makeCharacter(103L, "Кэрол")
        val persona = makePersona()

        // Carol did NOT witness Alice<->Boris event, then Boris later tells Carol about Alice
        val res = RelationshipExtractor.extractDetailedFromRoomTurn(
            messageId = 850L,
            actorName = boris.name,
            actorIsPersona = false,
            actorCharacterId = boris.id,
            allRoomCharacters = listOf(alice, boris, carol),
            persona = persona,
            messageText = "Кэрол, знаешь, вчера Алиса выдала тайну и предала меня.",
            recentContext = emptyList(),
            presentParticipantNames = setOf(boris.name, carol.name)
        )
        assertTrue(res.hearsayReports.isNotEmpty())
        val report = res.hearsayReports.first { it.recipientCharacterId == carol.id }
        assertEquals(boris.name, report.informantName)
        assertEquals(alice.name, report.subjectMentioned)

        val hearsayMem = MemoryEntity(
            userId = 1L,
            roomId = 7L,
            characterId = carol.id,
            content = "Со слов ${report.informantName}: «${report.reportedContent}»",
            sourceType = "hearsay",
            reliability = MemoryReliability.UNCERTAIN.id,
            participantsCsv = "${boris.name},${carol.name}"
        )
        // Strictly isolated to Carol, NEVER visible to Alice or Dmitry!
        assertTrue(MemoryRetriever.isWitnessOfMemory(hearsayMem, carol.id, carol.name))
        assertFalse(MemoryRetriever.isWitnessOfMemory(hearsayMem, alice.id, alice.name))

        val aliceToBorisSecret = RelationshipEngine.createBaseline(
            1L, alice.id, RelationshipEngine.TARGET_CHARACTER, relatedCharacterId = boris.id,
            relationshipType = "враг", strength = 8, isManualOverride = false
        ).copy(description = "Тайная слабость Алисы", trust = 12, resentment = 65)

        val hintsForCarol = RelationshipPromptFormatter.buildRoomRelationHintsForSpeaker(
            speaker = carol,
            otherCharacters = listOf(alice, boris),
            persona = persona,
            allRelationships = listOf(aliceToBorisSecret),
            visibleRoomMemories = listOf(hearsayMem),
            recentMessages = emptyList()
        )
        assertTrue(hintsForCarol.any { it.contains("Переданное сведение") && it.contains(boris.name) })
        assertFalse("Untold private secret of Alice must never leak into Carol's prompt", hintsForCarol.any { it.contains("Тайная слабость Алисы") })
    }

    // C19. Manual relationship parameters NEVER overridden by automatic turn events
    @Test
    fun corrective19_manualOverridePreservesUserSettingsAgainstAutoEvents() {
        val alice = makeCharacter(101L, "Алиса")
        val persona = makePersona()
        val locked = RelationshipEngine.createBaseline(1L, alice.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "наставник", strength = 8, isManualOverride = true)
        val act = RelationshipExtractor.extractFromChatTurn(
            entryId = 930L,
            userMessage = "Я оскорбляю тебя, ты идиот и ничтожество!",
            botResponse = "Достаточно.",
            character = alice,
            persona = persona
        )
        val out = RelationshipUpdater.applyEvents(locked, alice, CharacterCoreBuilder.build(alice), events = act, targetName = persona.name)
        assertTrue(out.skippedManualLock)
        assertEquals("наставник", out.updated.relationshipType)
        assertEquals(8, out.updated.strength)
        assertEquals(locked.trust, out.updated.trust)
    }

    // C20. Legacy saved relationships & legacy 9-field history decode cleanly
    @Test
    fun corrective20_legacyHistoryAndRelationshipRowsDecodeWithoutErrors() {
        val legacy9FieldLine = "1000|betrayal|Алекс|Алиса|Предал|доверие -20|Алекс,Алиса|EXPLICIT|0.85"
        val decoded = RelationshipCodec.decodeHistory(legacy9FieldLine)
        assertEquals(1, decoded.size)
        assertEquals("betrayal", decoded.first().eventType)
        assertEquals(EventFactuality.CONFIRMED_FACT.id, decoded.first().factuality)
        assertEquals(KnowledgeBasis.DIRECT_PARTICIPANT.id, decoded.first().knowledgeBasis)
        assertEquals("Алекс", decoded.first().sourceOfInfo)
    }

    // C21. Regular 1:1 chat prompt & context builder continue working cleanly
    @Test
    fun corrective21_regularOneToOneChatPipelineRemainsIntact() {
        val alice = makeCharacter(101L, "Алиса", personality = "внимательная")
        val persona = makePersona()
        val rel = RelationshipEngine.createBaseline(1L, alice.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "друг", strength = 6, isManualOverride = false)
        val prompt = PromptBuilder.buildSystemPrompt(
            character = alice,
            persona = persona,
            memories = listOf("Помог с ключом"),
            loreHints = emptyList(),
            mode = "roleplay",
            allowNsfw = false,
            worldContext = null,
            emotionState = null,
            relationshipState = rel
        )
        assertTrue(prompt.contains("Алиса"))
        assertTrue(prompt.contains("Твоё отношение к Алекс"))
        val seq = ContextManager.prepareChatTurnSequence(prompt, emptyList(), "Привет!")
        assertTrue(seq.size >= 2)
    }

    // C22. Group chat prompt & context builder continue working cleanly with epistemic hints
    @Test
    fun corrective22_groupChatPipelineRemainsIntact() {
        val alice = makeCharacter(101L, "Алиса")
        val boris = makeCharacter(102L, "Борис")
        val persona = makePersona()
        val hints = RelationshipPromptFormatter.buildRoomRelationHintsForSpeaker(
            speaker = alice,
            otherCharacters = listOf(boris),
            persona = persona,
            allRelationships = listOf(
                RelationshipEngine.createBaseline(1L, alice.id, RelationshipEngine.TARGET_CHARACTER, relatedCharacterId = boris.id, relationshipType = "союзник", strength = 6, isManualOverride = false)
            ),
            recentMessages = listOf(RoomChatMessageEntity(roomId = 1L, userId = 1L, characterId = boris.id, senderType = "character", senderName = boris.name, content = "Привет"))
        )
        val prompt = PromptBuilder.buildRoomSystemPrompt(
            character = alice,
            persona = persona,
            roomName = "Зал",
            roomDescription = "Переговоры",
            otherCharacters = listOf(boris),
            characterRelationsSummary = hints,
            memories = emptyList(),
            roomSharedMemories = emptyList(),
            loreHints = emptyList(),
            allowNsfw = false,
            worldContext = null,
            emotionState = null
        )
        assertTrue(prompt.contains("К Борис") || prompt.contains("Борис"))
    }

    // C23. Partial/interrupted streaming never runs relationship finalization
    @Test
    fun corrective23_partialStreamAndCancellationDoNotFinalizeRelationships() {
        val repoFile = File("app/src/main/java/com/example/data/repository/HygRepository.kt").let {
            if (it.exists()) it else File("src/main/java/com/example/data/repository/HygRepository.kt")
        }
        assertTrue("HygRepository.kt must exist for contract check", repoFile.exists())
        val src = repoFile.readText()
        val sendChatIdx = src.indexOf("suspend fun sendChatMessage(")
        assertTrue(sendChatIdx > 0)
        val partialCatchIdx = src.indexOf("} catch (e: PartialStreamException)", sendChatIdx)
        val chatRelCallIdx = src.indexOf("applyChatTurnRelationshipEvolution(", sendChatIdx)
        assertTrue(partialCatchIdx > sendChatIdx && chatRelCallIdx > partialCatchIdx)
        val partialBlock = src.substring(partialCatchIdx, src.indexOf("} catch (e: Exception)", partialCatchIdx))
        assertTrue("PartialStreamException handler must return early before relationship evolution", partialBlock.contains("return ChatTurnOutcome("))
        assertFalse(partialBlock.contains("applyChatTurnRelationshipEvolution"))
    }

    // C24. Relationship codec & backup keys preserve full Level B/C audit and double idempotency across backup/restore
    @Test
    fun corrective24_backupCodecPreservesLevelBCAuditAndFingerprints() {
        val alice = makeCharacter(101L, "Алиса", personality = "эмпатичная и добрая")
        val persona = makePersona()
        val core = CharacterCoreBuilder.build(alice)
        val base = RelationshipEngine.createBaseline(1L, alice.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 5, isManualOverride = false)

        val ev = RelationshipExtractor.extractFromChatTurn(
            entryId = 950L,
            userMessage = "Я защитил тебя от нападения и спас.",
            botResponse = "Ты рисковал ради меня.",
            character = alice,
            persona = persona
        )
        val out = RelationshipUpdater.applyEvents(base, alice, core, events = ev, targetName = persona.name)
        val encodedHistory = out.updated.historyJson
        val decodedHistory = RelationshipCodec.decodeHistory(encodedHistory)
        assertTrue(decodedHistory.isNotEmpty())
        assertTrue(decodedHistory.last().perceptionSummary.isNotBlank())
        assertTrue(decodedHistory.last().interpretationSummary.isNotBlank())
        assertEquals(EventFactuality.SELF_CLAIM.id, decodedHistory.last().factuality)

        // After simulated backup -> restore, appliedEventKeysCsv preserves contentFingerprint (`fp:...`)
        val appliedTokens = RelationshipCodec.parseAppliedKeys(out.updated.appliedEventKeysCsv)
        assertTrue(appliedTokens.any { it.startsWith("fp:") })
    }

    // =========================================================================
    // FINAL CORRECTIVE PASS — 20 REQUIRED EPISTEMIC & STABILIZATION TESTS
    // =========================================================================

    // F01. Unknown motivation MUST return AMBIGUOUS (never GENUINE_VOLUNTARY)
    @Test
    fun final01_unknownMotivationReturnsAmbiguousNeverGenuine() {
        val alice = makeCharacter(201L, "Алиса", personality = "добрая и внимательная")
        val persona = makePersona()
        val extracted = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = 2001L,
            userMessage = "Я помог тебе перенести ящики.",
            botResponse = "Спасибо.",
            character = alice,
            persona = persona
        )
        assertTrue(extracted.confirmedEvents.isNotEmpty())
        val ev = extracted.confirmedEvents.first()
        assertEquals(RelationshipEventType.HELP_OR_SUPPORT, ev.eventType)
        assertEquals(EventMotivation.AMBIGUOUS, ev.motivation)
        assertEquals(EventMotivation.AMBIGUOUS, RelationshipExtractor.detectMotivation("я помог тебе с дверью"))
    }

    // F02. Unknown motivation does NOT grant any sincerity bonus (seesGenuineGoodwill == false)
    @Test
    fun final02_unknownMotivationGrantsZeroSincerityBonus() {
        val warm = makeCharacter(202L, "Мира", personality = "эмпатичная, добрая, открытая")
        val persona = makePersona()
        val base = RelationshipEngine.createBaseline(1L, warm.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 4, isManualOverride = false)

        val ev = RelationshipExtractor.extractFromChatTurn(
            entryId = 2002L,
            userMessage = "Я помог тебе дойти до лагеря.",
            botResponse = "Спасибо.",
            character = warm,
            persona = persona
        )
        val out = RelationshipUpdater.applyEvents(base, warm, CharacterCoreBuilder.build(warm), events = ev, targetName = persona.name)
        assertNotNull(out.lastInterpretation)
        assertEquals(EventMotivation.AMBIGUOUS, out.lastInterpretation?.attributedMotive)
        assertFalse("Unknown motive must NEVER assume genuine goodwill", out.lastInterpretation!!.seesGenuineGoodwill)
        assertTrue("Sincerity score must stay neutral (<= 0.5)", out.lastInterpretation!!.perceivedSincerity <= 0.5f)
    }

    // F03. Help without known motive does NOT auto-raise affection; refusal without malice does NOT drop liking
    @Test
    fun final03_helpAndRefusalWithUnknownMotiveAvoidAffectionOrHostilityInvention() {
        val warm = makeCharacter(203L, "Алиса", personality = "добрая и тёплая")
        val persona = makePersona()
        val base = RelationshipEngine.createBaseline(1L, warm.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 4, isManualOverride = false)

        val helpEv = RelationshipExtractor.extractFromChatTurn(
            entryId = 2003L,
            userMessage = "Я помог тебе с документами.",
            botResponse = "Поняла.",
            character = warm,
            persona = persona
        )
        val afterHelp = RelationshipUpdater.applyEvents(base, warm, CharacterCoreBuilder.build(warm), events = helpEv, targetName = persona.name).updated
        assertEquals("Help with unknown motive must NOT auto-raise affection", base.affection, afterHelp.affection)

        val refusalEv = RelationshipExtractor.extractFromChatTurn(
            entryId = 2004L,
            userMessage = "Я отказался помочь с контрабандой.",
            botResponse = "Ладно.",
            character = warm,
            persona = persona
        )
        val afterRefusal = RelationshipUpdater.applyEvents(afterHelp, warm, CharacterCoreBuilder.build(warm), events = refusalEv, targetName = persona.name).updated
        assertEquals("Refusal with unknown motive must NOT auto-drop liking", afterHelp.liking, afterRefusal.liking)
    }

    // F04. Room membership does NOT automatically make participant a witness
    @Test
    fun final04_roomMembershipDoesNotMakeParticipantWitness() {
        val alice = makeCharacter(204L, "Алиса")
        val boris = makeCharacter(205L, "Борис")
        val silentElena = makeCharacter(206L, "Елена")
        val persona = makePersona()

        val recent = listOf(
            RoomChatMessageEntity(id = 1L, roomId = 10L, userId = 1L, characterId = alice.id, senderType = "character", senderName = alice.name, content = "Я здесь.", timestamp = 100L)
        )
        val presence = RelationshipWitnessResolver.resolveScenePresence(
            actorName = boris.name,
            recentMessages = recent,
            allRoomCharacters = listOf(alice, boris, silentElena),
            persona = persona,
            eventTimestampMs = 200L,
            eventMessageId = 2L
        )
        assertTrue(alice.name in presence.confirmedWitnesses)
        assertFalse("Silent room member must NOT become witness automatically", silentElena.name in presence.confirmedWitnesses)
    }

    // F05. Unknown scene presence stays UNKNOWN (never CONFIRMED / WITNESS)
    @Test
    fun final05_unknownPresenceStaysUnknownNotConfirmed() {
        val alice = makeCharacter(207L, "Алиса")
        val dmitry = makeCharacter(208L, "Дмитрий")
        val persona = makePersona()

        val presence = RelationshipWitnessResolver.resolveScenePresence(
            actorName = persona.name,
            recentMessages = listOf(
                RoomChatMessageEntity(id = 1L, roomId = 11L, userId = 1L, characterId = alice.id, senderType = "character", senderName = alice.name, content = "Я слушаю.", timestamp = 100L)
            ),
            allRoomCharacters = listOf(alice, dmitry),
            persona = persona,
            eventTimestampMs = 200L,
            eventMessageId = 2L
        )
        val dmitryRecord = presence.statusByName[dmitry.name]
        assertNotNull(dmitryRecord)
        assertEquals(WitnessPresenceStatus.UNKNOWN, dmitryRecord?.presenceStatus)
        assertEquals(EpistemicStatus.UNKNOWN, dmitryRecord?.epistemicStatus)
        assertTrue(dmitry.name in presence.unknownParticipants)
    }

    // F06. Late-joining character (entered AFTER event timestamp/message order) NEVER witnesses earlier event
    @Test
    fun final06_lateJoiningCharacterDoesNotBecomeWitnessOfEarlierEvent() {
        val alice = makeCharacter(209L, "Алиса")
        val carol = makeCharacter(210L, "Кэрол")
        val persona = makePersona()

        val timeline = listOf(
            RoomChatMessageEntity(id = 10L, roomId = 12L, userId = 1L, characterId = alice.id, senderType = "character", senderName = alice.name, content = "Мы вдвоём.", timestamp = 1000L),
            RoomChatMessageEntity(id = 11L, roomId = 12L, userId = 1L, senderType = "user", senderName = persona.name, content = "Алиса, я спас тебя от удара.", timestamp = 2000L),
            RoomChatMessageEntity(id = 12L, roomId = 12L, userId = 1L, characterId = carol.id, senderType = "character", senderName = carol.name, content = "Кэрол вошла в комнату. Что тут произошло?", timestamp = 3000L)
        )
        val presenceAtEvent = RelationshipWitnessResolver.resolveScenePresence(
            actorName = persona.name,
            recentMessages = timeline,
            allRoomCharacters = listOf(alice, carol),
            persona = persona,
            eventTimestampMs = 2000L,
            eventMessageId = 11L
        )
        assertTrue(alice.name in presenceAtEvent.confirmedWitnesses)
        assertFalse("Carol joined AFTER event timestamp and must NOT witness earlier event", carol.name in presenceAtEvent.confirmedWitnesses)
        assertEquals(EpistemicStatus.UNKNOWN, presenceAtEvent.statusByName[carol.name]?.epistemicStatus)
    }

    // F07. Later telling produces separate HearsayReport + UNCERTAIN hearsay basis, never direct witness certainty
    @Test
    fun final07_laterTellingCreatesSeparateHearsayBasisNotDirectWitness() {
        val alice = makeCharacter(211L, "Алиса")
        val boris = makeCharacter(212L, "Борис")
        val carol = makeCharacter(213L, "Кэрол")
        val persona = makePersona()

        val res = RelationshipExtractor.extractDetailedFromRoomTurn(
            messageId = 2007L,
            actorName = boris.name,
            actorIsPersona = false,
            actorCharacterId = boris.id,
            allRoomCharacters = listOf(alice, boris, carol),
            persona = persona,
            messageText = "Кэрол, Алиса нарушила обещание и сбежала.",
            recentContext = emptyList(),
            presentParticipantNames = setOf(boris.name, carol.name)
        )
        assertTrue(res.hearsayReports.isNotEmpty())
        val report = res.hearsayReports.first { it.recipientCharacterId == carol.id }
        assertEquals(EpistemicStatus.INFERRED, report.epistemicStatus)
        assertEquals(boris.name, report.informantName)
        assertEquals(alice.name, report.subjectMentioned)
        assertTrue(report.classificationBasis.isNotBlank())
    }

    // F08. Mentioning a character's name in message text NEVER confers presence/witness status
    @Test
    fun final08_nameMentionAloneDoesNotEstablishScenePresence() {
        val alice = makeCharacter(214L, "Алиса")
        val boris = makeCharacter(215L, "Борис")
        val persona = makePersona()

        val recent = listOf(
            RoomChatMessageEntity(id = 1L, roomId = 13L, userId = 1L, senderType = "user", senderName = persona.name, content = "Я знаю, что Борис где-то рядом, хотя его не видно.", timestamp = 100L)
        )
        val presence = RelationshipWitnessResolver.resolveScenePresence(
            actorName = persona.name,
            recentMessages = recent,
            allRoomCharacters = listOf(alice, boris),
            persona = persona,
            confirmedActiveResponders = emptySet(),
            eventTimestampMs = 200L,
            eventMessageId = 2L
        )
        assertFalse("Mentioning Boris by name must NOT make Boris present", boris.name in presence.confirmedWitnesses)
        assertEquals(EpistemicStatus.UNKNOWN, presence.statusByName[boris.name]?.epistemicStatus)

        // Verify HygRepository.sendRoomMessage does not leak explicitlyNamedResponders into confirmedActiveResponders
        val repoFile = File("app/src/main/java/com/example/data/repository/HygRepository.kt").let {
            if (it.exists()) it else File("src/main/java/com/example/data/repository/HygRepository.kt")
        }
        val src = repoFile.readText()
        assertFalse("HygRepository must not treat name-in-text as confirmedActiveResponders", src.contains("confirmedActiveResponders = explicitlyNamedResponders"))
    }

    // F09. Sarcasm NEVER auto-creates DISRESPECT_OR_INSULT as CONFIRMED_FACT
    @Test
    fun final09_sarcasmDoesNotAutoCreateConfirmedInsult() {
        val alice = makeCharacter(216L, "Алиса")
        val persona = makePersona()
        val base = RelationshipEngine.createBaseline(1L, alice.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 5, isManualOverride = false)

        val res = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = 2009L,
            userMessage = "Вот это помощь, гений /s",
            botResponse = "Поняла.",
            character = alice,
            persona = persona,
            recentContext = listOf("План провалился")
        )
        assertFalse(res.confirmedEvents.any { it.eventType == RelationshipEventType.DISRESPECT_OR_INSULT })
        assertTrue(res.unconfirmedObservations.any {
            it.factuality == EventFactuality.RHETORICAL_IRONY && it.epistemicStatus == EpistemicStatus.INFERRED
        })
        val out = RelationshipUpdater.applyEvents(base, alice, CharacterCoreBuilder.build(alice), events = res.confirmedEvents, targetName = persona.name)
        assertFalse(out.wasModified)
        assertEquals(base, out.updated)
    }

    // F10. Sincere praise ("Ты прекрасно справился, спасибо!") and bare punctuation/praise words NEVER classify as negative sarcasm
    @Test
    fun final10_sincerePraiseAndPunctuationDoNotMisclassifyAsNegative() {
        val alice = makeCharacter(217L, "Алиса")
        val persona = makePersona()

        val sincere = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = 2010L,
            userMessage = "Ты прекрасно справился, спасибо!",
            botResponse = "Рада помочь.",
            character = alice,
            persona = persona
        )
        assertFalse(sincere.confirmedEvents.any { it.eventType == RelationshipEventType.DISRESPECT_OR_INSULT })
        assertFalse(sincere.unconfirmedObservations.any { it.factuality == EventFactuality.RHETORICAL_IRONY })

        val barePhrase = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = 2011L,
            userMessage = "Вот это помощь!",
            botResponse = "Пожалуйста.",
            character = alice,
            persona = persona
        )
        assertFalse("Isolated 'Вот это помощь!' must NOT trigger DISRESPECT_OR_INSULT", barePhrase.confirmedEvents.any { it.eventType == RelationshipEventType.DISRESPECT_OR_INSULT })
        val pragWordOnly = EmotionPersonalityDynamics.analyzePragmatics(
            userMessage = "Прекрасно...",
            characterName = alice.name,
            recentContext = emptyList(),
            otherCharacterNames = emptyList(),
            isGroupContext = false
        )
        assertFalse("Punctuation '...' + single praise word must NOT mark sarcastic", pragWordOnly.isSarcastic)
    }

    // F11. Ambiguous irony ("Ну конечно, ты гений") remains AMBIGUOUS with separated literal text & 0 metric mutation
    @Test
    fun final11_ambiguousIronyRemainsAmbiguousWithoutMetricMutation() {
        val alice = makeCharacter(218L, "Алиса")
        val persona = makePersona()
        val base = RelationshipEngine.createBaseline(1L, alice.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 5, isManualOverride = false)

        val res = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = 2012L,
            userMessage = "Ну конечно, ты гений",
            botResponse = "Серьёзно?",
            character = alice,
            persona = persona
        )
        assertTrue(res.confirmedEvents.isEmpty())
        val obs = res.unconfirmedObservations.firstOrNull { it.factuality == EventFactuality.RHETORICAL_IRONY }
        assertNotNull(obs)
        assertEquals(EpistemicStatus.AMBIGUOUS, obs?.epistemicStatus)
        assertNotNull(obs?.literalText)
        assertNotNull(obs?.suspectedMeaning)
        val out = RelationshipUpdater.applyEvents(base, alice, CharacterCoreBuilder.build(alice), events = res.confirmedEvents, targetName = persona.name)
        assertEquals(base, out.updated)
    }

    // F12. Recipient emotional perception alone does NOT establish proven hostile speaker intent
    @Test
    fun final12_recipientOffensePerceptionDoesNotProveSpeakerHostileIntent() {
        val sensitive = makeCharacter(219L, "Ранимая", personality = "тревожная, очень чувствительная, ранимая")
        val persona = makePersona()
        val base = RelationshipEngine.createBaseline(1L, sensitive.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 4, isManualOverride = false)

        val res = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = 2013L,
            userMessage = "Ну конечно, ты гений...",
            botResponse = "Обидно такое слышать.",
            character = sensitive,
            persona = persona
        )
        assertFalse(res.confirmedEvents.any { it.eventType == RelationshipEventType.DISRESPECT_OR_INSULT })
        val out = RelationshipUpdater.applyEvents(base, sensitive, CharacterCoreBuilder.build(sensitive), events = res.confirmedEvents, targetName = persona.name)
        assertFalse(out.wasModified)
        assertEquals(base.resentment, out.updated.resentment)
    }

    // F13. Any uncertain epistemic status (INFERRED, AMBIGUOUS, UNKNOWN, REJECTED) yields 0 relationship metric changes
    @Test
    fun final13_uncertainDataCausesZeroMetricChanges() {
        val alice = makeCharacter(220L, "Алиса")
        val persona = makePersona()
        val base = RelationshipEngine.createBaseline(1L, alice.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 5, isManualOverride = false)

        val nonConfirmed = listOf(EpistemicStatus.INFERRED, EpistemicStatus.AMBIGUOUS, EpistemicStatus.UNKNOWN, EpistemicStatus.REJECTED).mapIndexed { idx, st ->
            RelationshipEventCandidate(
                eventKey = "uncertain:$idx:${st.id}",
                eventType = RelationshipEventType.BETRAYAL,
                actorName = persona.name,
                actorIsPersona = true,
                targetName = alice.name,
                targetIsPersona = false,
                summary = "Неподтверждённое событие ${st.id}",
                epistemicStatus = st
            )
        }
        val out = RelationshipUpdater.applyEvents(base, alice, CharacterCoreBuilder.build(alice), events = nonConfirmed, targetName = persona.name)
        assertFalse(out.wasModified)
        assertTrue(out.appliedEvents.isEmpty())
        assertEquals(base, out.updated)
    }

    // F14. INFERRED never auto-promotes to CONFIRMED through RelationshipUpdater / history pipeline
    @Test
    fun final14_inferredObservationNeverPromotesToConfirmed() {
        val alice = makeCharacter(221L, "Алиса")
        val persona = makePersona()
        val base = RelationshipEngine.createBaseline(1L, alice.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 5, isManualOverride = false)

        val inferredCandidate = RelationshipEventCandidate(
            eventKey = "inferred:step:1",
            eventType = RelationshipEventType.DISRESPECT_OR_INSULT,
            actorName = persona.name,
            actorIsPersona = true,
            targetName = alice.name,
            targetIsPersona = false,
            summary = "Домысел",
            epistemicStatus = EpistemicStatus.INFERRED,
            factuality = EventFactuality.CONFIRMED_FACT,
            confidence = 0.90f
        )
        val out = RelationshipUpdater.applyEvents(base, alice, CharacterCoreBuilder.build(alice), events = listOf(inferredCandidate), targetName = persona.name)
        assertFalse("INFERRED event must NEVER pass into CONFIRMED mutation", out.wasModified)
        assertEquals("", out.updated.historyJson)
    }

    // F15. Duplicate / repeated events blocked by both eventKey and contentFingerprint
    @Test
    fun final15_duplicateEventsBlockedByKeyAndFingerprint() {
        val alice = makeCharacter(222L, "Алиса")
        val persona = makePersona()
        val core = CharacterCoreBuilder.build(alice)
        val base = RelationshipEngine.createBaseline(1L, alice.id, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id, relationshipType = "знакомые", strength = 5, isManualOverride = false)

        val ev1 = RelationshipExtractor.extractFromChatTurn(3001L, "Я сдержал слово и выполнил обещание.", "Хорошо.", alice, persona)
        val ev2 = RelationshipExtractor.extractFromChatTurn(3002L, "Я сдержал слово и выполнил обещание.", "Хорошо.", alice, persona)
        val first = RelationshipUpdater.applyEvents(base, alice, core, events = ev1, targetName = persona.name)
        assertTrue(first.wasModified)
        val second = RelationshipUpdater.applyEvents(first.updated, alice, core, events = ev2, targetName = persona.name)
        assertFalse(second.wasModified)
        assertEquals(first.updated.trust, second.updated.trust)
    }

    // F16. 1:1 chat works normally end-to-end across RelationshipExtractor, Updater, PromptBuilder, ContextManager
    @Test
    fun final16_oneOnOneChatPipelineWorksNormally() {
        val alice = makeCharacter(223L, "Алиса", personality = "внимательная")
        val persona = makePersona()
        val core = CharacterCoreBuilder.build(alice)
        val base = RelationshipEngine.createOrganicNeutralBaseline(1L, alice, RelationshipEngine.TARGET_PERSONA, targetPersonaId = persona.id)
        val events = RelationshipExtractor.extractFromChatTurn(4001L, "Я защитил тебя от засады и прикрыл собой.", "Спасибо!", alice, persona)
        assertTrue(events.any { it.eventType == RelationshipEventType.PROTECTION })
        val out = RelationshipUpdater.applyEvents(base, alice, core, events = events, targetName = persona.name)
        assertTrue(out.wasModified)
        val prompt = PromptBuilder.buildSystemPrompt(
            character = alice,
            persona = persona,
            memories = emptyList(),
            loreHints = emptyList(),
            mode = "roleplay",
            allowNsfw = false,
            worldContext = null,
            emotionState = null,
            relationshipState = out.updated
        )
        assertTrue(prompt.contains("Твоё отношение к Алекс"))
    }

    // F17. Group chat witness isolation & prompt generation work normally
    @Test
    fun final17_groupChatWitnessIsolationWorksNormally() {
        val alice = makeCharacter(224L, "Алиса")
        val boris = makeCharacter(225L, "Борис")
        val lateCarol = makeCharacter(226L, "Кэрол")
        val persona = makePersona()

        val msgs = listOf(
            RoomChatMessageEntity(id = 1L, roomId = 20L, userId = 1L, characterId = boris.id, senderType = "character", senderName = boris.name, content = "Алиса, я тебя ненавижу!", timestamp = 100L),
            RoomChatMessageEntity(id = 2L, roomId = 20L, userId = 1L, characterId = lateCarol.id, senderType = "character", senderName = lateCarol.name, content = "Кэрол вошла позже.", timestamp = 500L)
        )
        val rel = RelationshipEngine.createBaseline(1L, alice.id, RelationshipEngine.TARGET_CHARACTER, relatedCharacterId = boris.id, relationshipType = "враг", strength = 7, isManualOverride = false)
            .copy(resentment = 60, irritation = 50)
        val hintsForLateCarol = RelationshipPromptFormatter.buildRoomRelationHintsForSpeaker(
            speaker = lateCarol,
            otherCharacters = listOf(alice, boris),
            persona = persona,
            allRelationships = listOf(rel),
            visibleRoomMemories = emptyList(),
            recentMessages = msgs
        )
        assertTrue("Late-arriving Carol must NOT see earlier Alice<-Boris open scene conflict", hintsForLateCarol.isEmpty())
    }

    // F18. Save & restore state (Codec baseline + 16-field epistemic history) works cleanly
    @Test
    fun final18_saveAndRestorePreservesEpistemicHistoryFields() {
        val entry = RelationshipHistoryEntry(
            timestamp = 5555L,
            eventType = RelationshipEventType.PROTECTION.id,
            actorName = "Алекс",
            targetName = "Алиса",
            reason = "Защитил в бою",
            deltaSummary = "безопасность +8",
            witnessesCsv = "Алекс,Алиса",
            reliability = MemoryReliability.EXPLICIT.id,
            confidence = 0.88f,
            factuality = EventFactuality.SELF_CLAIM.id,
            perceptionSummary = "почувствовала безопасность",
            interpretationSummary = "мотив неясен",
            knowledgeBasis = KnowledgeBasis.DIRECT_PARTICIPANT.id,
            sourceOfInfo = "Алекс",
            epistemicStatus = EpistemicStatus.CONFIRMED.id,
            classificationBasis = "SELF_CLAIM:motivation_ambiguous"
        )
        val decoded = RelationshipCodec.decodeHistory(RelationshipCodec.encodeHistory(listOf(entry)))
        assertEquals(1, decoded.size)
        assertEquals(EpistemicStatus.CONFIRMED.id, decoded.first().epistemicStatus)
        assertEquals("SELF_CLAIM:motivation_ambiguous", decoded.first().classificationBasis)
    }

    // F19. Export / import directed backup keys & Room migration remain intact
    @Test
    fun final19_exportImportBackupKeysAndLegacyCompatibilityWorkNormally() {
        val keyA = BackupEntityKeys.relationshipDirected(10L, RelationshipEngine.TARGET_CHARACTER, 20L, null, "союзник")
        val keyB = BackupEntityKeys.relationshipDirected(10L, RelationshipEngine.TARGET_PERSONA, 0L, 20L, "союзник")
        assertNotEquals(keyA, keyB)
        // Legacy 9-field and 14-field lines both decode with safe EpistemicStatus default
        val legacy14 = "1000|help_or_support|Алекс|Алиса|Помощь|доверие +2|Алекс,Алиса|EXPLICIT|0.78|SELF_CLAIM|сдержанно|мотив неизвестен|direct_participant|Алекс"
        val decoded = RelationshipCodec.decodeHistory(legacy14)
        assertEquals(1, decoded.size)
        assertEquals(EpistemicStatus.CONFIRMED.id, decoded.first().epistemicStatus)
    }

    // F20. Streaming cancellation / PartialStreamException never mutates relationships
    @Test
    fun final20_streamingCancellationDoesNotMutateOrFinalizeRelationships() {
        val repoFile = File("app/src/main/java/com/example/data/repository/HygRepository.kt").let {
            if (it.exists()) it else File("src/main/java/com/example/data/repository/HygRepository.kt")
        }
        val src = repoFile.readText()
        val sendChatIdx = src.indexOf("suspend fun sendChatMessage(")
        assertTrue(sendChatIdx > 0)
        val partialCatchIdx = src.indexOf("} catch (e: PartialStreamException)", sendChatIdx)
        val cancelCheck = src.indexOf("CancellationException", sendChatIdx)
        val chatRelCallIdx = src.indexOf("applyChatTurnRelationshipEvolution(", sendChatIdx)
        assertTrue(partialCatchIdx in (sendChatIdx + 1) until chatRelCallIdx)
        val catchSegment = src.substring(partialCatchIdx, chatRelCallIdx)
        assertTrue(catchSegment.contains("return ChatTurnOutcome("))
        assertTrue(cancelCheck > 0 || catchSegment.contains("throw"))
    }

    // =========================================================================
    // FINAL PATCH TESTS (patch01 - patch20)
    // =========================================================================

    // P01. «Я добровольно помог» -> VOLUNTARY + sincerity UNKNOWN (NOT GENUINE_SINCERE)
    @Test
    fun patch01_voluntaryHelpGivesVoluntaryWithUnknownSincerity() {
        val assessment = RelationshipExtractor.detectMotivationAssessment("я добровольно помог разобрать завал")
        assertEquals(VoluntarinessStatus.VOLUNTARY, assessment.voluntariness)
        assertEquals(SincerityStatus.UNKNOWN, assessment.sincerity)
        assertEquals(EventMotivation.AMBIGUOUS, assessment.motivation)
    }

    // P02. «Я добровольно помог» NEVER yields EventMotivation.GENUINE_SINCERE or seesGenuineGoodwill
    @Test
    fun patch02_voluntaryWithoutSincerityNeverProducesGenuineSincereOrGoodwillBonus() {
        val alice = makeCharacter(201L, "Алиса", personality = "добрая и внимательная")
        val persona = makePersona(201L, "Алекс")
        val core = CharacterCoreBuilder.build(alice)

        val extracted = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = 2001L,
            userMessage = "Я добровольно помог тебе донести ящики до лагеря.",
            botResponse = "Хорошо, поставь их у входа.",
            character = alice,
            persona = persona
        ).confirmedEvents
        assertTrue(extracted.isNotEmpty())
        val helpEv = extracted.first { it.eventType == RelationshipEventType.HELP_OR_SUPPORT }
        assertEquals(VoluntarinessStatus.VOLUNTARY, helpEv.voluntariness)
        assertEquals(SincerityStatus.UNKNOWN, helpEv.sincerity)
        assertNotEquals(EventMotivation.GENUINE_SINCERE, helpEv.motivation)
        assertEquals(EventMotivation.AMBIGUOUS, helpEv.motivation)

        val base = RelationshipEngine.createBaseline(
            userId = 1L,
            characterId = alice.id,
            targetType = RelationshipEngine.TARGET_PERSONA,
            targetPersonaId = persona.id,
            relationshipType = "знакомые",
            strength = 4,
            isManualOverride = false
        )
        val outcome = RelationshipUpdater.applyEvents(base, alice, core, events = listOf(helpEv), targetName = persona.name)
        assertFalse(outcome.lastInterpretation?.seesGenuineGoodwill ?: true)
        assertFalse(outcome.lastPerception?.feltWarmth ?: true)
        assertFalse(outcome.lastPerception?.feltCare ?: true)
        assertEquals(base.affection, outcome.updated.affection)
    }

    // P03. «Меня никто не заставлял» -> sincerity UNKNOWN and voluntariness UNKNOWN (absence of coercion != voluntariness & != sincerity)
    @Test
    fun patch03_absenceOfCoercionIsNeitherVoluntaryNorSincere() {
        val assessment = RelationshipExtractor.detectMotivationAssessment("я помог тебе с отчётом, меня никто не заставлял")
        assertEquals(VoluntarinessStatus.UNKNOWN, assessment.voluntariness)
        assertEquals(SincerityStatus.UNKNOWN, assessment.sincerity)
        assertEquals(EventMotivation.AMBIGUOUS, assessment.motivation)
    }

    // P04. «Я помог от чистого сердца» -> VOLUNTARY + GENUINE_SINCERE
    @Test
    fun patch04_genuineHeartfeltMarkerProducesVoluntaryAndGenuineSincere() {
        val alice = makeCharacter(204L, "Алиса", personality = "эмпатичная и добрая")
        val persona = makePersona(204L, "Алекс")
        val core = CharacterCoreBuilder.build(alice)

        val assessment = RelationshipExtractor.detectMotivationAssessment("я помог от чистого сердца")
        assertEquals(VoluntarinessStatus.VOLUNTARY, assessment.voluntariness)
        assertEquals(SincerityStatus.GENUINE_SINCERE, assessment.sincerity)
        assertEquals(EventMotivation.GENUINE_SINCERE, assessment.motivation)

        val events = RelationshipExtractor.extractFromChatTurn(
            entryId = 2004L,
            userMessage = "Я помог тебе от чистого сердца, мне ничего не нужно взамен.",
            botResponse = "Спасибо, я это чувствую.",
            character = alice,
            persona = persona
        )
        val helpEv = events.first { it.eventType == RelationshipEventType.HELP_OR_SUPPORT }
        assertEquals(SincerityStatus.GENUINE_SINCERE, helpEv.sincerity)

        val base = RelationshipEngine.createBaseline(
            userId = 1L,
            characterId = alice.id,
            targetType = RelationshipEngine.TARGET_PERSONA,
            targetPersonaId = persona.id,
            relationshipType = "знакомые",
            strength = 5,
            isManualOverride = false
        )
        val outcome = RelationshipUpdater.applyEvents(base, alice, core, events = listOf(helpEv), targetName = persona.name)
        assertTrue(outcome.lastInterpretation?.seesGenuineGoodwill == true)
        assertTrue(outcome.updated.affection > base.affection)
    }

    // P05. Neutral phrase without voluntariness OR coercion cues -> BOTH voluntariness and sincerity stay UNKNOWN
    @Test
    fun patch05_plainPhraseWithoutCuesNeverInfersVoluntaryOrCoerced() {
        val assessment = RelationshipExtractor.detectMotivationAssessment("я помог тебе перенести архив в соседний зал")
        assertEquals(VoluntarinessStatus.UNKNOWN, assessment.voluntariness)
        assertEquals(SincerityStatus.UNKNOWN, assessment.sincerity)
        assertEquals(EventMotivation.AMBIGUOUS, assessment.motivation)
        assertNotEquals(VoluntarinessStatus.COERCED, assessment.voluntariness)
        assertNotEquals(VoluntarinessStatus.VOLUNTARY, assessment.voluntariness)
    }

    // P06. Independent storage of voluntariness and sincerity (e.g., voluntary + calculating)
    @Test
    fun patch06_voluntarinessAndSincerityAreStoredIndependentlyIncludingContradictions() {
        val assessment = RelationshipExtractor.detectMotivationAssessment(
            "я добровольно помог ему, чтобы он был мне обязан"
        )
        assertEquals(VoluntarinessStatus.VOLUNTARY, assessment.voluntariness)
        assertEquals(SincerityStatus.CALCULATING, assessment.sincerity)
        assertEquals(EventMotivation.SELF_SERVING, assessment.motivation)

        val bob = makeCharacter(206L, "Борис", personality = "рассудительный")
        val persona = makePersona(206L, "Алекс")
        val ev = RelationshipExtractor.extractFromChatTurn(
            entryId = 2006L,
            userMessage = "Я добровольно помог тебе, чтобы ты был мне обязан.",
            botResponse = "Понятно, должок запишем.",
            character = bob,
            persona = persona
        ).first { it.eventType == RelationshipEventType.HELP_OR_SUPPORT }

        assertEquals(VoluntarinessStatus.VOLUNTARY, ev.voluntariness)
        assertEquals(SincerityStatus.CALCULATING, ev.sincerity)

        val base = RelationshipEngine.createBaseline(
            userId = 1L,
            characterId = bob.id,
            targetType = RelationshipEngine.TARGET_PERSONA,
            targetPersonaId = persona.id,
            relationshipType = "знакомые",
            strength = 5,
            isManualOverride = false
        )
        val outcome = RelationshipUpdater.applyEvents(base, bob, CharacterCoreBuilder.build(bob), events = listOf(ev), targetName = persona.name)
        assertEquals(VoluntarinessStatus.VOLUNTARY, outcome.lastInterpretation?.voluntariness)
        assertEquals(SincerityStatus.CALCULATING, outcome.lastInterpretation?.sincerityStatus)
        val decodedHistory = RelationshipCodec.decodeHistory(outcome.updated.historyJson)
        assertEquals(1, decodedHistory.size)
        assertEquals(VoluntarinessStatus.VOLUNTARY.id, decodedHistory.first().voluntariness)
        assertEquals(SincerityStatus.CALCULATING.id, decodedHistory.first().sincerity)
    }

    // P07. Calculating, pragmatic, fear-driven, and reluctant cues classify properly without fake sincerity
    @Test
    fun patch07_calculatingPragmaticFearAndReluctantMotivesAreDistinct() {
        val calc = RelationshipExtractor.detectMotivationAssessment("я помог, чтобы он был мне обязан")
        assertEquals(SincerityStatus.CALCULATING, calc.sincerity)
        assertEquals(EventMotivation.SELF_SERVING, calc.motivation)

        val prag = RelationshipExtractor.detectMotivationAssessment("я помог, потому что мне это было выгодно")
        assertEquals(SincerityStatus.PRAGMATIC, prag.sincerity)
        assertEquals(EventMotivation.SELF_SERVING, prag.motivation)

        val fear = RelationshipExtractor.detectMotivationAssessment("я помог, потому что боялся последствий отказа")
        assertEquals(VoluntarinessStatus.FEAR_DRIVEN, fear.voluntariness)
        assertEquals(SincerityStatus.UNKNOWN, fear.sincerity)
        assertEquals(EventMotivation.FEAR_DRIVEN, fear.motivation)

        val reluctant = RelationshipExtractor.detectMotivationAssessment("я помог, хотя не хотел этого делать")
        assertEquals(VoluntarinessStatus.RELUCTANT, reluctant.voluntariness)
        assertEquals(SincerityStatus.UNKNOWN, reluctant.sincerity)
        assertEquals(EventMotivation.RELUCTANT_PRAGMATIC, reluctant.motivation)
    }

    // P08. Room member without entering current scene -> NOT witness (UNKNOWN)
    @Test
    fun patch08_roomMembershipAloneDoesNotMakeCharacterWitnessInScene() {
        val alice = makeCharacter(2081L, "Алиса")
        val boris = makeCharacter(2082L, "Борис")
        val carol = makeCharacter(2083L, "Карол") // room member who never entered Scene 1
        val persona = makePersona(208L, "Алекс")

        var state = ScenePresenceTracker.startScene(roomId = 80L, nowMs = 1000L)
        state = ScenePresenceTracker.recordEnter(state, alice.name, alice.id, 1010L)
        state = ScenePresenceTracker.recordEnter(state, boris.name, boris.id, 1020L)

        val assessment = RelationshipWitnessResolver.resolveScenePresence(
            actorName = alice.name,
            recentMessages = listOf(
                RoomChatMessageEntity(id = 1L, roomId = 80L, userId = 1L, characterId = boris.id, senderType = "character", senderName = boris.name, content = "Я здесь, Алиса.", timestamp = 1030L)
            ),
            allRoomCharacters = listOf(alice, boris, carol),
            persona = persona,
            eventTimestampMs = 1040L,
            sceneState = state
        )
        assertTrue(boris.name in assessment.confirmedWitnesses)
        assertFalse(carol.name in assessment.confirmedWitnesses)
        assertEquals(EpistemicStatus.UNKNOWN, assessment.statusByName[carol.name]?.epistemicStatus)
    }

    // P09. Name mention in dialogue text NEVER establishes scene presence
    @Test
    fun patch09_nameMentionAloneNeverCreatesPresenceOrWitness() {
        val alice = makeCharacter(2091L, "Алиса")
        val boris = makeCharacter(2092L, "Борис")
        val carol = makeCharacter(2093L, "Карол")
        val persona = makePersona(209L, "Алекс")

        var state = ScenePresenceTracker.startScene(roomId = 90L, nowMs = 1000L)
        state = ScenePresenceTracker.recordEnter(state, alice.name, alice.id, 1010L)
        state = ScenePresenceTracker.recordEnter(state, boris.name, boris.id, 1020L)

        val assessment = RelationshipWitnessResolver.resolveScenePresence(
            actorName = alice.name,
            recentMessages = listOf(
                RoomChatMessageEntity(
                    id = 2L,
                    roomId = 90L,
                    userId = 1L,
                    characterId = alice.id,
                    senderType = "character",
                    senderName = alice.name,
                    content = "Карол нам позже поможет, когда узнает о нашем плане с Борисом.",
                    timestamp = 1030L
                )
            ),
            allRoomCharacters = listOf(alice, boris, carol),
            persona = persona,
            eventTimestampMs = 1040L,
            sceneState = state
        )
        assertFalse("Mentioning Карол must NEVER grant witness status", carol.name in assessment.confirmedWitnesses)
        assertEquals(WitnessPresenceStatus.UNKNOWN, assessment.statusByName[carol.name]?.presenceStatus)
        assertEquals(EpistemicStatus.UNKNOWN, assessment.statusByName[carol.name]?.epistemicStatus)
    }

    // P10. Speech line from another character ("Борис вошёл") is NOT physical proof of Boris's presence
    @Test
    fun patch10_otherCharactersSpeechClaimingThirdPartyEnteredIsNotPhysicalProof() {
        val alice = makeCharacter(2101L, "Алиса")
        val boris = makeCharacter(2102L, "Борис")
        val persona = makePersona(210L, "Алекс")

        var state = ScenePresenceTracker.startScene(roomId = 100L, nowMs = 1000L)
        state = ScenePresenceTracker.recordEnter(state, alice.name, alice.id, 1010L)

        val assessment = RelationshipWitnessResolver.resolveScenePresence(
            actorName = alice.name,
            recentMessages = listOf(
                RoomChatMessageEntity(
                    id = 10L,
                    roomId = 100L,
                    userId = 1L,
                    characterId = alice.id,
                    senderType = "character",
                    senderName = alice.name,
                    content = "Смотри, Борис уже вошёл в зал.",
                    timestamp = 1050L
                )
            ),
            allRoomCharacters = listOf(alice, boris),
            persona = persona,
            eventTimestampMs = 1060L,
            sceneState = state
        )
        assertFalse("Third-party remark about Boris entering must NOT confirm Boris as witness", boris.name in assessment.confirmedWitnesses)
        assertEquals(EpistemicStatus.UNKNOWN, assessment.statusByName[boris.name]?.epistemicStatus)
    }

    // P11. Explicit ENTER is recorded sequentially and is strictly idempotent
    @Test
    fun patch11_explicitEnterIsSequentialAndIdempotent() {
        val alice = makeCharacter(2111L, "Алиса")
        val boris = makeCharacter(2112L, "Борис")

        var state = ScenePresenceTracker.startScene(roomId = 110L, nowMs = 2000L)
        state = ScenePresenceTracker.recordEnter(state, alice.name, alice.id, 2010L, basis = "added_to_room")
        state = ScenePresenceTracker.recordEnter(state, boris.name, boris.id, 2020L, basis = "added_to_room")
        val beforeDuplicateCount = state.events.size

        // Repeated ENTER for Boris without an intervening EXIT -> zero duplicate ENTER events
        state = ScenePresenceTracker.recordEnter(state, boris.name, boris.id, 2030L, basis = "active_turn_in_scene")
        state = ScenePresenceTracker.recordEnter(state, boris.name, boris.id, 2040L, eventKey = "dup_enter_boris")

        assertEquals(beforeDuplicateCount, state.events.size)
        val borisEnters = state.events.filter {
            it.eventType == ScenePresenceEventType.ENTER && it.participantName == boris.name
        }
        assertEquals(1, borisEnters.size)
        assertTrue(ScenePresenceTracker.isPresentAt(state, alice.name, 2050L))
        assertTrue(ScenePresenceTracker.isPresentAt(state, boris.name, 2050L))
    }

    // P12. Explicit EXIT stops participant from witnessing subsequent events
    @Test
    fun patch12_explicitExitExcludesParticipantFromSubsequentEvents() {
        val alice = makeCharacter(2121L, "Алиса")
        val boris = makeCharacter(2122L, "Борис")
        val carol = makeCharacter(2123L, "Карол")
        val persona = makePersona(212L, "Алекс")

        var state = ScenePresenceTracker.startScene(roomId = 120L, nowMs = 3000L)
        state = ScenePresenceTracker.recordEnter(state, alice.name, alice.id, 3010L)
        state = ScenePresenceTracker.recordEnter(state, boris.name, boris.id, 3020L)
        state = ScenePresenceTracker.recordEnter(state, carol.name, carol.id, 3025L)
        // Carol exits explicitly at 3050L even though she spoke at 3030L
        state = ScenePresenceTracker.recordExit(state, carol.name, carol.id, 3050L, basis = "removed_from_room")

        val msgs = listOf(
            RoomChatMessageEntity(id = 1L, roomId = 120L, userId = 1L, characterId = carol.id, senderType = "character", senderName = carol.name, content = "Увидимся позже.", timestamp = 3030L),
            RoomChatMessageEntity(id = 2L, roomId = 120L, userId = 1L, characterId = boris.id, senderType = "character", senderName = boris.name, content = "Алиса, я тебя предал.", timestamp = 3080L)
        )
        val assessment = RelationshipWitnessResolver.resolveScenePresence(
            actorName = boris.name,
            recentMessages = msgs,
            allRoomCharacters = listOf(alice, boris, carol),
            persona = persona,
            eventTimestampMs = 3080L,
            eventMessageId = 2L,
            sceneState = state
        )
        assertTrue(alice.name in assessment.confirmedWitnesses)
        assertFalse("Carol exited at 3050L and must NOT witness event at 3080L", carol.name in assessment.confirmedWitnesses)
        assertTrue(carol.name in assessment.departedParticipants)
    }

    // P13. Temporary absence and return: ENTER -> EXIT -> ENTER
    @Test
    fun patch13_temporaryAbsenceAndReturnTracksWitnessWindowsAccurately() {
        val alice = makeCharacter(2131L, "Алиса")
        val boris = makeCharacter(2132L, "Борис")
        val carol = makeCharacter(2133L, "Карол")
        val persona = makePersona(213L, "Алекс")

        var state = ScenePresenceTracker.startScene(roomId = 130L, nowMs = 4000L)
        state = ScenePresenceTracker.recordEnter(state, alice.name, alice.id, 4010L)
        state = ScenePresenceTracker.recordEnter(state, boris.name, boris.id, 4010L)
        state = ScenePresenceTracker.recordEnter(state, carol.name, carol.id, 4015L)
        state = ScenePresenceTracker.recordExit(state, carol.name, carol.id, 4050L)
        state = ScenePresenceTracker.recordEnter(state, carol.name, carol.id, 4100L)

        // Event 1 at 4030L: Carol is present
        val at4030 = RelationshipWitnessResolver.resolveScenePresence(
            actorName = alice.name, recentMessages = emptyList(),
            allRoomCharacters = listOf(alice, boris, carol), persona = persona,
            eventTimestampMs = 4030L, sceneState = state
        )
        // Event 2 at 4075L: Carol is absent
        val at4075 = RelationshipWitnessResolver.resolveScenePresence(
            actorName = alice.name, recentMessages = emptyList(),
            allRoomCharacters = listOf(alice, boris, carol), persona = persona,
            eventTimestampMs = 4075L, sceneState = state
        )
        // Event 3 at 4120L: Carol has returned
        val at4120 = RelationshipWitnessResolver.resolveScenePresence(
            actorName = alice.name, recentMessages = emptyList(),
            allRoomCharacters = listOf(alice, boris, carol), persona = persona,
            eventTimestampMs = 4120L, sceneState = state
        )

        assertTrue(carol.name in at4030.confirmedWitnesses)
        assertFalse(carol.name in at4075.confirmedWitnesses)
        assertTrue(carol.name in at4120.confirmedWitnesses)
    }

    // P14. Ending Scene 1 prevents old Scene 1 messages from confirming presence in Scene 2
    @Test
    fun patch14_oldMessagesFromEndedSceneNeverConfirmPresenceInNewScene() {
        val alice = makeCharacter(2141L, "Алиса")
        val boris = makeCharacter(2142L, "Борис")
        val carol = makeCharacter(2143L, "Карол")
        val persona = makePersona(214L, "Алекс")

        var state = ScenePresenceTracker.startScene(roomId = 140L, nowMs = 5000L)
        state = ScenePresenceTracker.recordEnter(state, alice.name, alice.id, 5010L)
        state = ScenePresenceTracker.recordEnter(state, boris.name, boris.id, 5010L)
        state = ScenePresenceTracker.recordEnter(state, carol.name, carol.id, 5010L)

        val scene1Messages = listOf(
            RoomChatMessageEntity(id = 1L, roomId = 140L, userId = 1L, characterId = carol.id, senderType = "character", senderName = carol.name, content = "Я активно участвую в первой сцене.", timestamp = 5050L)
        )

        // End Scene 1 and start Scene 2; only Alice enters Scene 2
        state = ScenePresenceTracker.endScene(state, nowMs = 6000L, startNextScene = true)
        state = ScenePresenceTracker.recordEnter(state, alice.name, alice.id, 6020L)

        val scene2Assessment = RelationshipWitnessResolver.resolveScenePresence(
            actorName = alice.name,
            recentMessages = scene1Messages, // old messages still in caller buffer
            allRoomCharacters = listOf(alice, boris, carol),
            persona = persona,
            eventTimestampMs = 6050L,
            sceneState = state
        )

        assertFalse("Carol's Scene 1 message must NEVER confirm her in Scene 2", carol.name in scene2Assessment.confirmedWitnesses)
        assertFalse("Boris from Scene 1 must NOT leak into Scene 2", boris.name in scene2Assessment.confirmedWitnesses)
        assertEquals(EpistemicStatus.UNKNOWN, scene2Assessment.statusByName[carol.name]?.epistemicStatus)
    }

    // P15. Ending Scene 1 leaves room without inherited witnesses; new event after ending starts clean
    @Test
    fun patch15_newEventAfterSceneEndedStartsCleanWithoutInheritedPresence() {
        val alice = makeCharacter(2151L, "Алиса")
        val boris = makeCharacter(2152L, "Борис")
        val persona = makePersona(215L, "Алекс")

        var state = ScenePresenceTracker.startScene(roomId = 150L, nowMs = 7000L)
        state = ScenePresenceTracker.recordEnter(state, alice.name, alice.id, 7010L)
        state = ScenePresenceTracker.recordEnter(state, boris.name, boris.id, 7015L)

        val endedState = ScenePresenceTracker.endScene(state, nowMs = 7500L, startNextScene = false)
        assertFalse(endedState.currentScene.isActive)
        assertTrue(ScenePresenceTracker.activeParticipants(endedState).isEmpty())

        // Event recorded strictly after Scene 1 ended (before explicit Scene 2 start or upon Scene 2 start)
        val postEndAssessment = RelationshipWitnessResolver.resolveScenePresence(
            actorName = alice.name,
            recentMessages = emptyList(),
            allRoomCharacters = listOf(alice, boris),
            persona = persona,
            eventTimestampMs = 7600L,
            sceneState = endedState
        )
        assertEquals(setOf(alice.name), postEndAssessment.confirmedWitnesses)
        assertFalse(boris.name in postEndAssessment.confirmedWitnesses)
    }

    // P16. Participant who enters AFTER event is NOT witness; later telling creates HEARSAY_REPORTED only
    @Test
    fun patch16_enteredAfterEventIsNotWitnessAndTellingCreatesHearsayOnly() {
        val alice = makeCharacter(2161L, "Алиса")
        val boris = makeCharacter(2162L, "Борис")
        val carol = makeCharacter(2163L, "Карол")
        val persona = makePersona(216L, "Алекс")

        var state = ScenePresenceTracker.startScene(roomId = 160L, nowMs = 8000L)
        state = ScenePresenceTracker.recordEnter(state, alice.name, alice.id, 8010L)
        state = ScenePresenceTracker.recordEnter(state, boris.name, boris.id, 8010L)
        // Carol only enters LATER at 8100L
        state = ScenePresenceTracker.recordEnter(state, carol.name, carol.id, 8100L)

        val assessmentAt8050 = RelationshipWitnessResolver.resolveScenePresence(
            actorName = boris.name,
            recentMessages = emptyList(),
            allRoomCharacters = listOf(alice, boris, carol),
            persona = persona,
            eventTimestampMs = 8050L,
            sceneState = state
        )
        assertFalse("Carol entered at 8100L so she CANNOT be a witness of event at 8050L", carol.name in assessmentAt8050.confirmedWitnesses)
        assertEquals(WitnessPresenceStatus.ROOM_MEMBER, assessmentAt8050.statusByName[carol.name]?.presenceStatus)

        // Later at 8120L Carol IS present, Alice tells Carol what happened with Boris
        val presentAt8120 = RelationshipWitnessResolver.resolveConfirmedSceneWitnesses(
            actorName = alice.name,
            recentMessages = emptyList(),
            allRoomCharacters = listOf(alice, boris, carol),
            persona = persona,
            eventTimestampMs = 8120L,
            sceneState = state
        )
        assertTrue(carol.name in presentAt8120)

        val tellingResult = RelationshipExtractor.extractDetailedFromRoomTurn(
            messageId = 99L,
            actorName = alice.name,
            actorIsPersona = false,
            actorCharacterId = alice.id,
            allRoomCharacters = listOf(alice, boris, carol),
            persona = persona,
            messageText = "Карол, знаешь, Борис нарушил обещание и обманул меня.",
            recentContext = emptyList(),
            lastSpeakerName = carol.name,
            presentParticipantNames = presentAt8120,
            nowMs = 8120L
        )
        assertTrue(tellingResult.hearsayReports.any { it.recipientName == carol.name && it.subjectMentioned == boris.name })
    }

    // P17. Group mode lifecycle wiring: HygRepository connects ScenePresenceTracker to saveRoom, assignCharacterToRoom, sendRoomMessage, runRoomAutoTurn, endRoomScene
    @Test
    fun patch17_hygRepositoryWiresSceneLifecycleInGroupMode() {
        val repoFile = File("app/src/main/java/com/example/data/repository/HygRepository.kt").let {
            if (it.exists()) it else File("src/main/java/com/example/data/repository/HygRepository.kt")
        }
        val src = repoFile.readText()
        assertTrue(src.contains("fun endRoomScene("))
        assertTrue(src.contains("fun startNewRoomScene("))
        assertTrue(src.contains("fun recordRoomParticipantEnter("))
        assertTrue(src.contains("fun recordRoomParticipantExit("))
        assertTrue(src.contains("ScenePresenceTracker.startScene("))
        assertTrue(src.contains("ScenePresenceCodec.encode("))
        assertTrue(src.contains("sceneState = sceneState"))

        // End-to-end simulation: create room -> add A & B -> remove B -> return B -> end scene -> new scene event
        var s = ScenePresenceTracker.startScene(roomId = 170L, nowMs = 9000L)
        s = ScenePresenceTracker.recordEnter(s, "Алиса", 1L, 9010L, basis = "added_to_room")
        s = ScenePresenceTracker.recordEnter(s, "Борис", 2L, 9020L, basis = "added_to_room")
        s = ScenePresenceTracker.recordExit(s, "Борис", 2L, 9050L, basis = "removed_from_room")
        assertFalse(ScenePresenceTracker.isPresentAt(s, "Борис", 9060L))
        s = ScenePresenceTracker.recordEnter(s, "Борис", 2L, 9080L, basis = "added_to_room")
        assertTrue(ScenePresenceTracker.isPresentAt(s, "Борис", 9090L))
        s = ScenePresenceTracker.endScene(s, nowMs = 9100L, startNextScene = true)
        assertFalse(ScenePresenceTracker.isPresentAt(s, "Алиса", 9120L))
        assertFalse(ScenePresenceTracker.isPresentAt(s, "Борис", 9120L))
    }

    // P18. Regular 1:1 chat works normally with no regression
    @Test
    fun patch18_oneOnOneChatPromptAndEvolutionWorkNormally() {
        val alice = makeCharacter(218L, "Алиса", personality = "теплая и внимательная")
        val persona = makePersona(218L, "Алекс")
        val core = CharacterCoreBuilder.build(alice)

        val extraction = RelationshipExtractor.extractDetailedFromChatTurn(
            entryId = 2180L,
            userMessage = "Я сдержал слово и выполнил обещание, принёс лекарство вовремя.",
            botResponse = "Ты пришёл вовремя, спасибо тебе.",
            character = alice,
            persona = persona
        )
        assertTrue(extraction.confirmedEvents.any { it.eventType == RelationshipEventType.PROMISE_KEPT })

        val base = RelationshipEngine.createBaseline(
            userId = 1L,
            characterId = alice.id,
            targetType = RelationshipEngine.TARGET_PERSONA,
            targetPersonaId = persona.id,
            relationshipType = "союзник",
            strength = 5,
            isManualOverride = false
        )
        val updated = RelationshipUpdater.applyEvents(
            current = base,
            subject = alice,
            core = core,
            events = extraction.confirmedEvents,
            targetName = persona.name
        )
        assertTrue(updated.wasModified)
        assertTrue(updated.updated.trust >= base.trust)

        val prompt = PromptBuilder.buildSystemPrompt(
            character = alice,
            persona = persona,
            memories = emptyList(),
            loreHints = emptyList(),
            mode = "roleplay",
            allowNsfw = false,
            worldContext = null,
            emotionState = null,
            relationshipState = updated.updated
        )
        assertTrue(prompt.contains("Алиса"))
        assertTrue(prompt.contains("Алекс"))
    }

    // P19. Group chat prompt and relation hints remain isolated per scene and render cleanly
    @Test
    fun patch19_groupChatRelationHintsIsolateEndedScenesAndBuildRoomPrompt() {
        val alice = makeCharacter(2191L, "Алиса")
        val boris = makeCharacter(2192L, "Борис")
        val carol = makeCharacter(2193L, "Карол")
        val persona = makePersona(219L, "Алекс")

        val tenseAtoB = RelationshipEngine.createBaseline(
            userId = 1L,
            characterId = alice.id,
            targetType = RelationshipEngine.TARGET_CHARACTER,
            relatedCharacterId = boris.id,
            relationshipType = "враг",
            strength = 7,
            isManualOverride = false
        )
        var sceneState = ScenePresenceTracker.startScene(roomId = 190L, nowMs = 10000L)
        sceneState = ScenePresenceTracker.recordEnter(sceneState, alice.name, alice.id, 10010L)
        sceneState = ScenePresenceTracker.recordEnter(sceneState, boris.name, boris.id, 10010L)
        sceneState = ScenePresenceTracker.recordEnter(sceneState, carol.name, carol.id, 10010L)
        val oldSceneConflict = listOf(
            RoomChatMessageEntity(
                id = 1L, roomId = 190L, userId = 1L,
                characterId = alice.id, senderType = "character", senderName = alice.name,
                content = "Борис, я не забуду твой поступок!", timestamp = 10050L
            )
        )
        // End Scene 1 -> start Scene 2 -> Carol enters Scene 2 WITHOUT repeating the conflict
        sceneState = ScenePresenceTracker.endScene(sceneState, nowMs = 10100L, startNextScene = true)
        sceneState = ScenePresenceTracker.recordEnter(sceneState, carol.name, carol.id, 10120L)

        val hintsForCarol = RelationshipPromptFormatter.buildRoomRelationHintsForSpeaker(
            speaker = carol,
            otherCharacters = listOf(alice, boris),
            persona = persona,
            allRelationships = listOf(tenseAtoB),
            recentMessages = oldSceneConflict,
            sceneState = sceneState
        )
        assertTrue("Ended Scene 1 open conflict must NOT leak into Scene 2 hints for Carol", hintsForCarol.isEmpty())

        val roomPrompt = PromptBuilder.buildRoomSystemPrompt(
            character = carol,
            persona = persona,
            roomName = "Зал советов",
            roomDescription = "Переговоры",
            otherCharacters = listOf(alice, boris),
            characterRelationsSummary = hintsForCarol,
            memories = emptyList(),
            roomSharedMemories = emptyList(),
            loreHints = emptyList(),
            allowNsfw = false,
            worldContext = null,
            emotionState = null
        )
        assertTrue(roomPrompt.contains("Карол"))
        assertTrue(roomPrompt.contains("Зал советов"))
    }

    // P20. Save/restore codecs (RelationshipCodec 18-field + ScenePresenceCodec + BackupEntityKeys) preserve everything cleanly
    @Test
    fun patch20_saveAndRestoreCodecsPreserveVoluntarinessSincerityAndScenePresence() {
        val entry = RelationshipHistoryEntry(
            timestamp = 11111L,
            eventType = RelationshipEventType.HELP_OR_SUPPORT.id,
            actorName = "Алекс",
            targetName = "Алиса",
            reason = "Помог в лагере",
            deltaSummary = "доверие +2",
            witnessesCsv = "Алекс,Алиса",
            reliability = MemoryReliability.EXPLICIT.id,
            confidence = 0.82f,
            factuality = EventFactuality.SELF_CLAIM.id,
            perceptionSummary = "отмечает фактическую поддержку",
            interpretationSummary = "добровольный шаг без подтверждённой искренности",
            knowledgeBasis = KnowledgeBasis.DIRECT_PARTICIPANT.id,
            sourceOfInfo = "Алекс",
            epistemicStatus = EpistemicStatus.CONFIRMED.id,
            classificationBasis = "SELF_CLAIM:vol=voluntary;sinc=unknown",
            voluntariness = VoluntarinessStatus.VOLUNTARY.id,
            sincerity = SincerityStatus.UNKNOWN.id
        )
        val decodedRel = RelationshipCodec.decodeHistory(RelationshipCodec.encodeHistory(listOf(entry)))
        assertEquals(1, decodedRel.size)
        assertEquals(VoluntarinessStatus.VOLUNTARY.id, decodedRel.first().voluntariness)
        assertEquals(SincerityStatus.UNKNOWN.id, decodedRel.first().sincerity)

        // Legacy 16-field line still decodes cleanly with UNKNOWN defaults
        val legacy16 = "5000|help_or_support|Алекс|Алиса|Помощь|доверие +2|Алекс,Алиса|EXPLICIT|0.8|CONFIRMED_FACT|оценка|интерпретация|direct_participant|Алекс|CONFIRMED|basis"
        val decodedLegacy = RelationshipCodec.decodeHistory(legacy16).first()
        assertEquals(VoluntarinessStatus.UNKNOWN.id, decodedLegacy.voluntariness)
        assertEquals(SincerityStatus.UNKNOWN.id, decodedLegacy.sincerity)

        // ScenePresenceCodec roundtrip across scenes and EXIT/ENTER boundaries
        var state = ScenePresenceTracker.startScene(roomId = 200L, nowMs = 12000L)
        state = ScenePresenceTracker.recordEnter(state, "Алиса|Глав", 1L, 12010L, basis = "added_to_room")
        state = ScenePresenceTracker.recordEnter(state, "Борис", 2L, 12020L)
        state = ScenePresenceTracker.recordExit(state, "Борис", 2L, 12040L)
        state = ScenePresenceTracker.endScene(state, nowMs = 12100L, startNextScene = true)
        state = ScenePresenceTracker.recordEnter(state, "Карол", 3L, 12120L)

        val encoded = ScenePresenceCodec.encode(state)
        val restored = ScenePresenceCodec.decode(encoded)
        assertNotNull(restored)
        assertEquals(state.roomId, restored!!.roomId)
        assertEquals(state.currentScene.sceneId, restored.currentScene.sceneId)
        assertEquals(1, restored.archivedScenes.size)
        assertEquals(state.events.size, restored.events.size)
        assertTrue(ScenePresenceTracker.isPresentAt(restored, "Карол", 12150L))
        assertFalse(ScenePresenceTracker.isPresentAt(restored, "Борис", 12150L))
    }
}

