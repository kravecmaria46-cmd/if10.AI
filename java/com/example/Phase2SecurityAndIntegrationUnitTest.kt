package com.example

import com.example.data.ai.HybridAiRepository
import com.example.data.ai.LlmCallResponse
import com.example.data.ai.ResponseVersioningLogic
import com.example.data.ai.UnifiedSequenceExecutor
import com.example.data.local.CharacterEntity
import com.example.data.local.ChatHistoryEntity
import com.example.data.local.PersonaEntity
import com.example.data.local.ResponseVersionEntity
import com.example.data.local.RoomChatMessageEntity
import com.example.data.network.ErrorSanitizer
import com.example.data.security.KeyCipherBackend
import com.example.data.security.KeyPrefStore
import com.example.data.security.LegacyApiKeyMigrator
import com.example.data.security.LegacyMigrationResult
import com.example.data.security.SecureKeyStorageException
import com.example.data.security.SecureKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Base64

class Phase2SecurityAndIntegrationUnitTest {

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

    private class ConfigurableCipherBackend(
        var failEncrypt: Boolean = false,
        var corruptDecrypt: Boolean = false
    ) : KeyCipherBackend {
        override fun encrypt(plainText: String): String {
            if (failEncrypt) throw SecurityException("Keystore unavailable")
            val iv = Base64.getEncoder().encodeToString("iv_phase2_1234".toByteArray(Charsets.UTF_8))
            val body = Base64.getEncoder().encodeToString(plainText.reversed().toByteArray(Charsets.UTF_8))
            return "v1:$iv:$body"
        }

        override fun decrypt(payload: String): String {
            if (corruptDecrypt) return "corrupted-readback"
            val parts = payload.split(":", limit = 3)
            if (parts.size != 3 || parts[0] != "v1") return ""
            return String(Base64.getDecoder().decode(parts[2]), Charsets.UTF_8).reversed()
        }
    }

    private fun sampleCharacter(id: Long = 10L, name: String = "Мира") = CharacterEntity(
        id = id,
        userId = 1L,
        name = name,
        role = "Навигатор",
        description = "Спокойная исследовательница.",
        personality = "Внимательная",
        goals = "добраться до маяка",
        keyTraits = "спокойная, не любит спешку"
    )

    private fun fakeCallResponse(text: String) = LlmCallResponse(
        text = text,
        providerName = "TestProvider",
        modelName = "test-model",
        usedFallback = false,
        promptTokens = 80,
        completionTokens = 30,
        estimatedCostUsd = 0.0,
        durationMs = 15L
    )

    // =========================================================================
    // 1. LEGACY POLZA KEY MIGRATION & NO PLAINTEXT FALLBACK
    // =========================================================================

    @Test
    fun legacyMigration_encryptsVerifiesReadBack_andClearsRoomFieldOnlyAfterSuccess() = runBlocking {
        val secretKey = "sk-polza-legacy-secret-987654"
        var roomPolzaField = secretKey
        val createdProviders = mutableListOf<Long>()
        val deletedProviders = mutableListOf<Long>()
        var updatedProviderId: Long? = null
        var notified = false

        val store = InMemoryKeyPrefStore()
        val cipher = ConfigurableCipherBackend()
        val keyStore = SecureKeyStore(store, cipher)

        val result = LegacyApiKeyMigrator.migratePolzaKeyIfNeeded(
            userId = 1L,
            legacyPolzaKeyRaw = "  Bearer $secretKey  ",
            existingPolzaProviderId = null,
            secureKeyStore = keyStore,
            createPolzaProvider = {
                42L.also { createdProviders.add(it) }
            },
            deleteProviderById = { deletedProviders.add(it) },
            markProviderUpdated = { updatedProviderId = it },
            clearLegacyRoomField = { roomPolzaField = "" },
            onMigrationSuccess = { notified = true }
        )

        assertTrue(result is LegacyMigrationResult.Migrated)
        assertEquals(42L, (result as LegacyMigrationResult.Migrated).providerId)
        assertEquals(listOf(42L), createdProviders)
        assertTrue(deletedProviders.isEmpty())
        assertEquals(42L, updatedProviderId)
        assertTrue(notified)
        assertEquals("Room plaintext field must be cleared after verified AES-GCM save", "", roomPolzaField)

        val storedRaw = store.getString("pk_1_42")!!
        assertTrue(storedRaw.startsWith("v1:"))
        assertFalse(storedRaw.startsWith("b64:"))
        assertFalse(storedRaw.contains(secretKey))
        assertEquals(secretKey, keyStore.getProviderApiKey(1L, 42L))
    }

    @Test
    fun legacyMigration_encryptFailure_keepsRoomKey_rollsBackProvider_andLeaksNoSecret() = runBlocking {
        val secretKey = "sk-polza-must-not-be-lost-or-logged-777"
        var roomPolzaField = secretKey
        val deletedProviders = mutableListOf<Long>()
        var markedUpdated = false

        val store = InMemoryKeyPrefStore()
        val cipher = ConfigurableCipherBackend(failEncrypt = true)
        val keyStore = SecureKeyStore(store, cipher)

        val result = LegacyApiKeyMigrator.migratePolzaKeyIfNeeded(
            userId = 1L,
            legacyPolzaKeyRaw = secretKey,
            existingPolzaProviderId = null,
            secureKeyStore = keyStore,
            createPolzaProvider = { 99L },
            deleteProviderById = { deletedProviders.add(it) },
            markProviderUpdated = { markedUpdated = true },
            clearLegacyRoomField = { roomPolzaField = "" }
        )

        assertTrue(result is LegacyMigrationResult.Failed)
        val safeMsg = (result as LegacyMigrationResult.Failed).safeMessage
        assertFalse("Error message must never contain API key", safeMsg.contains(secretKey))
        assertEquals("Room key must NOT be cleared on failure", secretKey, roomPolzaField)
        assertEquals(listOf(99L), deletedProviders)
        assertFalse(markedUpdated)
        assertTrue("No fallback entry may be written to prefs", store.data.isEmpty())
    }

    @Test
    fun legacyMigration_readBackMismatch_preservesExistingEncryptedKey_andKeepsRoomKey() = runBlocking {
        val oldKey = "sk-existing-safe-key-111"
        val legacyKey = "sk-legacy-mismatch-222"
        var roomPolzaField = legacyKey
        val store = InMemoryKeyPrefStore()
        val cipher = ConfigurableCipherBackend(failEncrypt = false, corruptDecrypt = false)
        val keyStore = SecureKeyStore(store, cipher)

        // Seed an existing valid encrypted key for provider 5
        keyStore.saveProviderApiKey(1L, 5L, oldKey)
        val oldEncrypted = store.getString("pk_1_5")

        // Now corrupt decryption so round-trip verification fails
        cipher.corruptDecrypt = true
        val result = LegacyApiKeyMigrator.migratePolzaKeyIfNeeded(
            userId = 1L,
            legacyPolzaKeyRaw = legacyKey,
            existingPolzaProviderId = 5L,
            secureKeyStore = keyStore,
            createPolzaProvider = { fail("Should reuse existing provider 5"); 0L },
            deleteProviderById = { fail("Must not delete existing provider 5") },
            markProviderUpdated = { fail("Must not mark updated on failure") },
            clearLegacyRoomField = { roomPolzaField = "" }
        )

        val msg = when (result) {
            is LegacyMigrationResult.Conflict -> result.safeMessage
            is LegacyMigrationResult.Failed -> result.safeMessage
            else -> {
                fail("Expected Conflict or Failed when existing encrypted entry mismatches legacy key, got $result")
                ""
            }
        }
        assertFalse(msg.contains(legacyKey))
        assertEquals(legacyKey, roomPolzaField)
        assertEquals("Existing encrypted entry must remain untouched", oldEncrypted, store.getString("pk_1_5"))

        // Confirm old key is still intact once decryption works again
        cipher.corruptDecrypt = false
        assertEquals(oldKey, keyStore.getProviderApiKey(1L, 5L))
    }

    @Test
    fun strictEndpointKeyResolution_neverFallsBackToPlaintextRoomKey() {
        val store = InMemoryKeyPrefStore()
        val keyStore = SecureKeyStore(store, ConfigurableCipherBackend())

        // Simulate a user who has no entry in SecureKeyStore (even if legacy Room field is non-empty)
        val resolvedMissing = LegacyApiKeyMigrator.resolveProviderKeyStrictly(
            userId = 1L,
            providerId = 7L,
            secureKeyStore = keyStore
        )
        assertEquals("", resolvedMissing)

        // After saving via SecureKeyStore, strict resolution returns the decrypted key
        keyStore.saveProviderApiKey(1L, 7L, "sk-verified-keystore-key")
        assertEquals(
            "sk-verified-keystore-key",
            LegacyApiKeyMigrator.resolveProviderKeyStrictly(1L, 7L, keyStore)
        )
    }

    @Test
    fun secureKeyStore_roundTripFailureThrowsWithoutOverwritingPreviousKey() {
        val store = InMemoryKeyPrefStore()
        val cipher = ConfigurableCipherBackend()
        val keyStore = SecureKeyStore(store, cipher)

        keyStore.saveImageProviderApiKey(1L, "sk-img-old")
        val savedCiphertext = store.getString("img_pk_1")

        cipher.corruptDecrypt = true
        try {
            keyStore.saveImageProviderApiKey(1L, "sk-img-new")
            fail("Expected SecureKeyStorageException when round-trip decrypt mismatches")
        } catch (_: SecureKeyStorageException) {
        }
        assertEquals(savedCiphertext, store.getString("img_pk_1"))
    }

    @Test
    fun errorSanitizer_masksApiKeysInProviderErrors() {
        val secret = "sk-live-secret-token-ABCDEF12345"
        val raw = "Unauthorized: invalid key $secret with Authorization: Bearer $secret"
        val sanitized = ErrorSanitizer.sanitize(raw, secret)
        assertFalse("Sanitized message must not expose raw API key", sanitized.contains(secret))
    }

    // =========================================================================
    // 2. REPETITION GUARD CANCELLATION & ERROR FALLBACK (ALL 3 MODES)
    // =========================================================================

    @Test
    fun repetitionGuard_propagatesCancellationException_inChatAutonomousAndRoom() = runBlocking {
        val repo = HybridAiRepository()
        val char = sampleCharacter()
        val persona = PersonaEntity(id = 2L, userId = 1L, name = "Алекс")
        val repeated = "Она тяжело вздохнула, посмотрела в окно и тихо улыбнулась."

        fun cancellingExecutor(): UnifiedSequenceExecutor {
            var calls = 0
            return { _, _, _, _, _ ->
                calls++
                if (calls == 1) fakeCallResponse(repeated)
                else throw CancellationException("User cancelled during retry")
            }
        }

        // Normal chat
        try {
            repo.executeChatReplySequence(
                character = char,
                persona = persona,
                history = emptyList(),
                memories = emptyList(),
                loreHints = emptyList(),
                userMessage = "Что дальше?",
                mode = "all",
                temperature = 0.8f,
                maxTokens = 600,
                recentBotResponses = listOf(repeated),
                executor = cancellingExecutor()
            )
            fail("Expected CancellationException to propagate from chat Repetition Guard retry")
        } catch (_: CancellationException) {
            // Expected
        }

        // Autonomous turn
        try {
            repo.executeAutonomousTurnSequence(
                character = char,
                persona = persona,
                history = listOf(
                    ChatHistoryEntity(id = 1L, userId = 1L, characterId = char.id, userMessage = "Привет", botResponse = repeated)
                ),
                memories = emptyList(),
                loreHints = emptyList(),
                mode = "all",
                temperature = 0.8f,
                maxTokens = 600,
                recentBotResponses = listOf(repeated),
                executor = cancellingExecutor()
            )
            fail("Expected CancellationException to propagate from autonomous Repetition Guard retry")
        } catch (_: CancellationException) {
            // Expected
        }

        // Group room
        try {
            repo.executeRoomReplySequence(
                character = char,
                persona = persona,
                roomName = "Маяк",
                roomDescription = "Высокая башня",
                recentMessages = listOf(
                    RoomChatMessageEntity(
                        id = 1L,
                        roomId = 1L,
                        userId = 1L,
                        characterId = char.id,
                        senderType = "character",
                        senderName = char.name,
                        content = repeated
                    )
                ),
                memories = emptyList(),
                userMessage = "Алекс: Слышишь шторм?",
                executor = cancellingExecutor()
            )
            fail("Expected CancellationException to propagate from room Repetition Guard retry")
        } catch (_: CancellationException) {
            // Expected
        }
    }

    @Test
    fun repetitionGuard_failedRetryReturnsOriginalCandidateWithoutBlankOrDuplicate() = runBlocking {
        val repo = HybridAiRepository()
        val char = sampleCharacter()
        val repeated = "Она тяжело вздохнула, посмотрела в окно и тихо улыбнулась."
        var calls = 0

        val result = repo.executeChatReplySequence(
            character = char,
            persona = null,
            history = emptyList(),
            memories = emptyList(),
            loreHints = emptyList(),
            userMessage = "Идём?",
            mode = "all",
            temperature = 0.8f,
            maxTokens = 600,
            recentBotResponses = listOf(repeated),
            executor = { _, _, _, _, _ ->
                calls++
                if (calls == 1) fakeCallResponse(repeated)
                else throw RuntimeException("Transient network error on retry")
            }
        )

        assertTrue("Retry should have been attempted", calls >= 2)
        assertEquals(repeated, result.text)
    }

    // =========================================================================
    // 3. STREAMING & VERSION SWITCHING CONSISTENCY
    // =========================================================================

    @Test
    fun streamingChat_emitsChunksAndFinalTextRemainsIntactAndSanitized() = runBlocking {
        val repo = HybridAiRepository()
        val char = sampleCharacter()
        val seenChunks = mutableListOf<String>()

        val result = repo.executeChatReplySequence(
            character = char,
            persona = null,
            history = emptyList(),
            memories = emptyList(),
            loreHints = emptyList(),
            userMessage = "Расскажи о маяке.",
            mode = "all",
            temperature = 0.7f,
            maxTokens = 400,
            executor = { _, _, _, _, onStream ->
                onStream?.invoke("Луч маяка ")
                onStream?.invoke("Луч маяка скользит по воде.")
                fakeCallResponse("Луч маяка скользит по воде.\nnull")
            },
            onStreamChunk = { chunk -> seenChunks.add(chunk) }
        )

        assertEquals(listOf("Луч маяка ", "Луч маяка скользит по воде."), seenChunks)
        assertEquals("Луч маяка скользит по воде.", result.text)
    }

    @Test
    fun responseVersioning_switchDeleteAndOrderPreservationStayConsistent() {
        val originalTimestamp = 1_710_000_000_000L
        val oldEntry = ChatHistoryEntity(
            id = 55L,
            userId = 1L,
            characterId = 10L,
            userMessage = "Первый вопрос",
            botResponse = "Версия 1",
            timestamp = originalTimestamp,
            branchId = 2L
        )
        val versions = listOf(
            ResponseVersionEntity(id = 1L, entryId = 55L, userId = 1L, characterId = 10L, versionNumber = 1, content = "Версия 1", isActive = false),
            ResponseVersionEntity(id = 2L, entryId = 55L, userId = 1L, characterId = 10L, versionNumber = 2, content = "Версия 2", isActive = false),
            ResponseVersionEntity(id = 3L, entryId = 55L, userId = 1L, characterId = 10L, versionNumber = 3, content = "Версия 3", isActive = true)
        )

        // Switching to version 2 preserves ID, branch, and timestamp
        val switched = ResponseVersioningLogic.applyUpdatedResponsePreservingOrder(oldEntry, versions[1].content)
        assertEquals(55L, switched.id)
        assertEquals(2L, switched.branchId)
        assertEquals(originalTimestamp, switched.timestamp)
        assertEquals("Версия 2", switched.botResponse)

        // Deleting active last version (v3) falls back cleanly to previous (v2)
        val fallback = ResponseVersioningLogic.selectFallbackAfterDelete(versions, 3L)
        assertEquals(2L, fallback?.id)

        // Deleting inactive version (v1) keeps current active unchanged (returns null fallback)
        assertNull(ResponseVersioningLogic.selectFallbackAfterDelete(versions, 1L))
    }
}
