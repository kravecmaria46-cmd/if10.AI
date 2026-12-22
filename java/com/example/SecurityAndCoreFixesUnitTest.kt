package com.example

import com.example.data.ai.HybridAiRepository
import com.example.data.ai.LlmCallResponse
import com.example.data.ai.ResponseVersioningLogic
import com.example.data.ai.UnifiedSequenceExecutor
import com.example.data.ai.sanitizeLlmOutputText
import com.example.data.local.CharacterEntity
import com.example.data.local.ChatHistoryEntity
import com.example.data.local.LlmTaskType
import com.example.data.local.PersonaEntity
import com.example.data.local.ResponseVersionEntity
import com.example.data.local.RoomChatMessageEntity
import com.example.data.security.KeyCipherBackend
import com.example.data.security.KeyPrefStore
import com.example.data.security.SecureKeyStorageException
import com.example.data.security.SecureKeyStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Base64

class SecurityAndCoreFixesUnitTest {

    private class InMemoryKeyPrefStore(
        initial: Map<String, String> = emptyMap()
    ) : KeyPrefStore {
        val data = initial.toMutableMap()
        override fun getString(key: String): String? = data[key]
        override fun putString(key: String, value: String) {
            data[key] = value
        }
        override fun remove(key: String) {
            data.remove(key)
        }
        override fun keys(): Set<String> = data.keys.toSet()
    }

    private class FakeAesCipherBackend(
        var failEncrypt: Boolean = false,
        var maliciousRawOutput: String? = null
    ) : KeyCipherBackend {
        override fun encrypt(plainText: String): String {
            maliciousRawOutput?.let { return it }
            if (failEncrypt) throw SecurityException("Keystore unavailable")
            val iv = Base64.getEncoder().encodeToString("test_iv_12345".toByteArray(Charsets.UTF_8))
            val body = Base64.getEncoder().encodeToString(plainText.reversed().toByteArray(Charsets.UTF_8))
            return "v1:$iv:$body"
        }

        override fun decrypt(payload: String): String {
            val parts = payload.split(":", limit = 3)
            if (parts.size != 3 || parts[0] != "v1") return ""
            return String(Base64.getDecoder().decode(parts[2]), Charsets.UTF_8).reversed()
        }
    }

    private fun sampleCharacter(
        id: Long = 7L,
        name: String = "Лина",
        goals: String? = "найти пропавший дневник"
    ) = CharacterEntity(
        id = id,
        userId = 1L,
        name = name,
        role = "Архивариус",
        description = "Наблюдательная хранительница старых карт.",
        personality = "Спокойная и внимательная",
        goals = goals,
        keyTraits = "наблюдательная, не склонна к панике"
    )

    private fun samplePersona() = PersonaEntity(
        id = 2L,
        userId = 1L,
        name = "Макс"
    )

    private fun fakeCallResponse(text: String) = LlmCallResponse(
        text = text,
        providerName = "TestProvider",
        modelName = "test-model",
        usedFallback = false,
        promptTokens = 100,
        completionTokens = 40,
        estimatedCostUsd = 0.0,
        durationMs = 25L
    )

    // =========================================================================
    // 1. SECURE KEY STORE TESTS (NO BASE64 FALLBACK, NO KEY LOSS)
    // =========================================================================

    @Test
    fun secureKeyStore_neverWritesBase64Fallback_andPreservesExistingKeysOnEncryptFailure() {
        val store = InMemoryKeyPrefStore()
        val cipher = FakeAesCipherBackend(failEncrypt = false)
        val keyStore = SecureKeyStore(store, cipher)

        // Save valid initial keys (provider, image, voice)
        keyStore.saveProviderApiKey(1L, 10L, "sk-old-provider-key-1111")
        keyStore.saveImageProviderApiKey(1L, "sk-old-image-key-2222")
        keyStore.saveVoiceProviderApiKey(1L, "sk-old-voice-key-3333")

        val oldProviderEncrypted = store.getString("pk_1_10")!!
        val oldImageEncrypted = store.getString("img_pk_1")!!
        val oldVoiceEncrypted = store.getString("voice_pk_1")!!
        assertTrue(oldProviderEncrypted.startsWith("v1:"))
        assertFalse(store.data.values.any { it.startsWith("b64:") })

        // Now simulate Keystore encryption failure
        cipher.failEncrypt = true

        try {
            keyStore.saveProviderApiKey(1L, 10L, "sk-new-key-9999")
            fail("Expected SecureKeyStorageException when encryption fails")
        } catch (e: SecureKeyStorageException) {
            assertTrue(e.message!!.isNotBlank())
        }

        // Also testResult API & new key insertion failure: never write b64: or plaintext
        val res = keyStore.saveProviderApiKeyResult(1L, 99L, "sk-brand-new-secret")
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull() is SecureKeyStorageException)
        assertNull(store.getString("pk_1_99"))

        try {
            keyStore.saveImageProviderApiKey(1L, "sk-new-image")
            fail("Expected SecureKeyStorageException for image key")
        } catch (_: SecureKeyStorageException) {
        }

        try {
            keyStore.saveVoiceProviderApiKey(1L, "sk-new-voice")
            fail("Expected SecureKeyStorageException for voice key")
        } catch (_: SecureKeyStorageException) {
        }

        // Verify ZERO b64: entries were written anywhere
        assertFalse(store.data.values.any { it.startsWith("b64:") || it.contains("sk-new") })
        // Verify ALL previous keys stayed completely intact and readable
        assertEquals(oldProviderEncrypted, store.getString("pk_1_10"))
        assertEquals(oldImageEncrypted, store.getString("img_pk_1"))
        assertEquals(oldVoiceEncrypted, store.getString("voice_pk_1"))
        assertEquals("sk-old-provider-key-1111", keyStore.getProviderApiKey(1L, 10L))
        assertEquals("sk-old-image-key-2222", keyStore.getImageProviderApiKey(1L))
        assertEquals("sk-old-voice-key-3333", keyStore.getVoiceProviderApiKey(1L))
    }

    @Test
    fun secureKeyStore_rejectsNonEncryptedOutputFromBackend() {
        val store = InMemoryKeyPrefStore()
        val cipher = FakeAesCipherBackend()
        val keyStore = SecureKeyStore(store, cipher)

        keyStore.saveProviderApiKey(1L, 5L, "sk-original-5555")
        val originalCiphertext = store.getString("pk_1_5")

        cipher.maliciousRawOutput = "b64:c2stZmFrZQ=="
        try {
            keyStore.saveProviderApiKey(1L, 5L, "sk-fake")
            fail("Expected rejection of b64: output")
        } catch (_: SecureKeyStorageException) {
        }
        assertEquals(originalCiphertext, store.getString("pk_1_5"))

        cipher.maliciousRawOutput = "sk-plaintext"
        try {
            keyStore.saveProviderApiKey(1L, 5L, "sk-plaintext")
            fail("Expected rejection of plaintext output")
        } catch (_: SecureKeyStorageException) {
        }
        assertEquals(originalCiphertext, store.getString("pk_1_5"))
    }

    @Test
    fun secureKeyStore_blocksLegacyBase64FallbackOnNormalRead_andMigratesExplicitly() {
        val legacyB64 = "b64:" + Base64.getEncoder().encodeToString("sk-legacy-7777".toByteArray(Charsets.UTF_8))
        val store = InMemoryKeyPrefStore(mapOf("pk_1_12" to legacyB64))
        val cipher = FakeAesCipherBackend(failEncrypt = true)
        val keyStore = SecureKeyStore(store, cipher)

        // Normal read MUST refuse unmigrated Base64 entries
        assertEquals("", keyStore.getProviderApiKey(1L, 12L))
        assertFalse(keyStore.hasProviderApiKey(1L, 12L))

        // Failed explicit migration MUST preserve old Base64 record untouched
        val failed = keyStore.migrateLegacyBase64ProviderKey(1L, 12L)
        assertTrue(failed is com.example.data.security.Base64MigrationResult.Failed)
        assertEquals(legacyB64, store.getString("pk_1_12"))
        assertEquals("", keyStore.getProviderApiKey(1L, 12L))

        // When cipher works again, explicit migration upgrades cleanly to v1:
        cipher.failEncrypt = false
        val migrated = keyStore.migrateLegacyBase64ProviderKey(1L, 12L)
        assertEquals(com.example.data.security.Base64MigrationResult.Migrated, migrated)
        val upgraded = store.getString("pk_1_12")!!
        assertTrue(upgraded.startsWith("v1:"))
        assertEquals("sk-legacy-7777", keyStore.getProviderApiKey(1L, 12L))
    }

    // =========================================================================
    // 2. UNIFIED REPETITION GUARD ACROSS CHAT, AUTONOMOUS & ROOM MODES
    // =========================================================================

    @Test
    fun unifiedRepetitionGuard_runsAcrossChatAutonomousAndGroupRoom() = runBlocking {
        val repo = HybridAiRepository()
        val char = sampleCharacter()
        val persona = samplePersona()
        val otherChar = sampleCharacter(id = 8L, name = "Артур", goals = "защитить архив")

        val repeatedReply = "Она слегка улыбнулась, тяжело вздохнула и отвела взгляд к окну."
        val freshChatReply = "Лина достала медный ключ из кармана пальто и отомкнула нижний ящик стола."
        val freshAutoReply = "Лина провела пальцем по пыльному переплёту и пододвинула к Максу раскрытый журнал."
        val freshRoomReply = "Лина повернулась к Артуру и тихо положила на карту тяжёлый латунный компас."

        // --- A. Normal Chat ---
        var chatCalls = 0
        val chatExec: UnifiedSequenceExecutor = { _, _, _, _, onStream ->
            chatCalls++
            if (chatCalls == 1) {
                onStream?.invoke("Она слегка улыбнулась...")
                fakeCallResponse(repeatedReply)
            } else {
                fakeCallResponse(freshChatReply)
            }
        }
        val chatRes = repo.executeChatReplySequence(
            character = char,
            persona = persona,
            history = emptyList(),
            memories = emptyList(),
            loreHints = emptyList(),
            userMessage = "Что в столе?",
            mode = "all",
            temperature = 0.8f,
            maxTokens = 800,
            recentBotResponses = listOf(repeatedReply),
            executor = chatExec
        )
        assertTrue("Expected retry in normal chat", chatCalls >= 2)
        assertTrue(chatRes.repetitionRetries >= 1)
        assertTrue(chatRes.text.contains("медный ключ"))

        // --- B. Autonomous Turn ---
        var autoCalls = 0
        val autoTemps = mutableListOf<Float>()
        var sawAutoDirective = false
        val autoExec: UnifiedSequenceExecutor = { _, messages, temp, _, _ ->
            autoCalls++
            autoTemps += temp
            val sys = messages.firstOrNull()?.content.orEmpty()
            if (sys.contains("РЕЖИМ АВТОНОМНОГО АГЕНТА")) sawAutoDirective = true
            if (autoCalls == 1) fakeCallResponse(repeatedReply) else fakeCallResponse(freshAutoReply)
        }
        val history = listOf(
            ChatHistoryEntity(
                id = 1L,
                userId = 1L,
                characterId = char.id,
                userMessage = "Привет",
                botResponse = repeatedReply
            )
        )
        val autoRes = repo.executeAutonomousTurnSequence(
            character = char,
            persona = persona,
            history = history,
            memories = emptyList(),
            loreHints = emptyList(),
            mode = "adventure",
            temperature = 0.8f,
            maxTokens = 800,
            recentBotResponses = listOf(repeatedReply),
            executor = autoExec
        )
        assertTrue("Autonomous system prompt must stay intact", sawAutoDirective)
        assertTrue("Expected retry in autonomous turn", autoCalls >= 2)
        assertTrue("Autonomous temp should bump modestly on retry", autoTemps.last() > autoTemps.first())
        assertTrue(autoRes.repetitionRetries >= 1)
        assertTrue(autoRes.text.contains("пыльному переплёту"))

        // --- C. Group Room ---
        var roomCalls = 0
        val roomMaxTokens = mutableListOf<Int>()
        val roomTaskTypes = mutableListOf<LlmTaskType>()
        var roomPromptContainedOtherChar = false
        val roomExec: UnifiedSequenceExecutor = { taskType, messages, _, maxTok, _ ->
            roomCalls++
            roomTaskTypes += taskType
            roomMaxTokens += maxTok
            val sys = messages.firstOrNull()?.content.orEmpty()
            if (sys.contains("Артур")) roomPromptContainedOtherChar = true
            if (roomCalls == 1) fakeCallResponse(repeatedReply) else fakeCallResponse(freshRoomReply)
        }
        val roomMsgs = listOf(
            RoomChatMessageEntity(
                id = 1L,
                roomId = 3L,
                userId = 1L,
                characterId = char.id,
                senderType = "character",
                senderName = char.name,
                content = repeatedReply
            )
        )
        val roomRes = repo.executeRoomReplySequence(
            character = char,
            persona = persona,
            roomName = "Старый архив",
            roomDescription = "Полутёмный зал",
            recentMessages = roomMsgs,
            memories = emptyList(),
            otherCharacters = listOf(otherChar),
            userMessage = "Макс: Что будем делать дальше?",
            executor = roomExec
        )
        assertTrue("Group room prompt must keep cast info", roomPromptContainedOtherChar)
        assertEquals(LlmTaskType.ROLEPLAY, roomTaskTypes.first())
        assertTrue("Group room maxTokens=360 must be preserved", roomMaxTokens.all { it == 360 })
        assertTrue("Expected retry in group room", roomCalls >= 2)
        assertTrue(roomRes.repetitionRetries >= 1)
        assertTrue(roomRes.text.contains("латунный компас"))
    }

    // =========================================================================
    // 3. EXTRANEOUS "null" ELIMINATION TESTS
    // =========================================================================

    @Test
    fun sanitizeLlmOutputText_stripsNullArtifactsSafelyWithoutBreakingNormalText() {
        assertEquals("", sanitizeLlmOutputText("null"))
        assertEquals("", sanitizeLlmOutputText("  null \n "))
        assertEquals("Привет!", sanitizeLlmOutputText("nullПривет!"))
        assertEquals("Привет!", sanitizeLlmOutputText("null Привет!"))
        assertEquals("*улыбнулась* Привет!", sanitizeLlmOutputText("null*улыбнулась* Привет!"))
        assertEquals("Привет!", sanitizeLlmOutputText("Привет!null"))
        assertEquals("Привет!", sanitizeLlmOutputText("Привет!\nnull\n"))
        assertEquals("Первая строка\nВторая строка", sanitizeLlmOutputText("Первая строка\nnull\nВторая строка"))
        assertEquals("Слово.", sanitizeLlmOutputText("Слово. null  "))

        // Preserve legitimate words and normal streaming spaces
        assertEquals("Привет ", sanitizeLlmOutputText("Привет "))
        assertEquals("Привет\n", sanitizeLlmOutputText("Привет\n"))
        assertEquals("Метод возвращает nullable тип.", sanitizeLlmOutputText("Метод возвращает nullable тип."))
    }

    @Test
    fun hybridAiRepository_stripsLeadingAndTrailingNullArtifactsInAllModes() = runBlocking {
        val repo = HybridAiRepository()
        val char = sampleCharacter()
        val chatRes = repo.executeChatReplySequence(
            character = char,
            persona = null,
            history = emptyList(),
            memories = emptyList(),
            loreHints = emptyList(),
            userMessage = "Привет",
            mode = "all",
            temperature = 0.7f,
            maxTokens = 500,
            executor = { _, _, _, _, _ -> fakeCallResponse("nullЗдравствуй, путник.\nnull") }
        )
        assertEquals("Здравствуй, путник.", chatRes.text)

        val autoRes = repo.executeAutonomousTurnSequence(
            character = char,
            persona = null,
            history = emptyList(),
            memories = emptyList(),
            loreHints = emptyList(),
            mode = "all",
            temperature = 0.7f,
            maxTokens = 500,
            executor = { _, _, _, _, _ -> fakeCallResponse("null Лина шагнула вперёд.null") }
        )
        assertEquals("Лина шагнула вперёд.", autoRes.text)

        val roomRes = repo.executeRoomReplySequence(
            character = char,
            persona = null,
            roomName = "Зал",
            roomDescription = null,
            recentMessages = emptyList(),
            memories = emptyList(),
            userMessage = "Привет",
            executor = { _, _, _, _, _ -> fakeCallResponse("Ответ в комнате\nnull\n") }
        )
        assertEquals("Ответ в комнате", roomRes.text)
    }

    // =========================================================================
    // 4. RESPONSE VERSIONING INVARIANTS TESTS
    // =========================================================================

    @Test
    fun responseVersioningLogic_preservesOrderLegacyFallbackAndConflictDetection() {
        val entry = ChatHistoryEntity(
            id = 42L,
            userId = 1L,
            characterId = 7L,
            userMessage = "Расскажи правду.",
            botResponse = "Старая версия ответа",
            timestamp = 1_700_000_000_000L,
            branchId = 0L
        )

        // Preserve legacy reply as v1 when no versions exist yet
        assertTrue(ResponseVersioningLogic.shouldPreserveLegacyVersion(emptyList(), entry.botResponse))
        assertEquals(2, ResponseVersioningLogic.nextVersionNumber(1))

        // Timestamp and ID must NOT shift when regenerating or switching version on an older message
        val updatedEntry = ResponseVersioningLogic.applyUpdatedResponsePreservingOrder(
            entry = entry,
            newContent = "Новая версия ответа\nnull"
        )
        assertEquals("Новая версия ответа", updatedEntry.botResponse)
        assertEquals(entry.timestamp, updatedEntry.timestamp)
        assertEquals(entry.id, updatedEntry.id)

        // Deleting an active version picks deterministic neighbor fallback; inactive returns null fallback
        val versions = listOf(
            ResponseVersionEntity(id = 101L, entryId = 42L, userId = 1L, characterId = 7L, versionNumber = 1, content = "v1", isActive = false),
            ResponseVersionEntity(id = 102L, entryId = 42L, userId = 1L, characterId = 7L, versionNumber = 2, content = "v2", isActive = true),
            ResponseVersionEntity(id = 103L, entryId = 42L, userId = 1L, characterId = 7L, versionNumber = 3, content = "v3", isActive = false)
        )
        val fallbackForActive = ResponseVersioningLogic.selectFallbackAfterDelete(versions, 102L)
        assertNotNull(fallbackForActive)
        assertEquals(101L, fallbackForActive!!.id)

        assertNull(ResponseVersioningLogic.selectFallbackAfterDelete(versions, 103L))
        assertNull(ResponseVersioningLogic.selectFallbackAfterDelete(listOf(versions[1]), 102L))

        // Deleting v1 when v1 is active chooses v2
        val versionsFirstActive = listOf(
            versions[0].copy(isActive = true),
            versions[1].copy(isActive = false)
        )
        assertEquals(102L, ResponseVersioningLogic.selectFallbackAfterDelete(versionsFirstActive, 101L)?.id)

        // Monotonic version number even after gaps
        assertEquals(4, ResponseVersioningLogic.nextVersionNumber(3))

        // Conflict check detects real subsequent dialogue only
        val historyWithBlankTrailing = listOf(
            entry,
            ChatHistoryEntity(id = 43L, userId = 1L, characterId = 7L, userMessage = "", botResponse = "")
        )
        assertFalse(ResponseVersioningLogic.hasSubsequentDialogue(historyWithBlankTrailing, 42L))

        val historyWithReply = historyWithBlankTrailing + ChatHistoryEntity(
            id = 44L,
            userId = 1L,
            characterId = 7L,
            userMessage = "Дальше?",
            botResponse = "Дальше."
        )
        assertTrue(ResponseVersioningLogic.hasSubsequentDialogue(historyWithReply, 42L))
    }
}
