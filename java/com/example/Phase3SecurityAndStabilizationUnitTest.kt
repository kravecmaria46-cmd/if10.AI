package com.example

import com.example.data.backup.BackupSecretGuard
import com.example.data.network.AuthFailedException
import com.example.data.network.ErrorSanitizer
import com.example.data.network.HttpStatusException
import com.example.data.network.NetworkErrorKind
import com.example.data.network.PartialStreamException
import com.example.data.network.PolzaTransport
import com.example.data.security.Base64MigrationResult
import com.example.data.security.KeyCipherBackend
import com.example.data.security.KeyPrefStore
import com.example.data.security.LegacyApiKeyMigrator
import com.example.data.security.LegacyMigrationResult
import com.example.data.security.SecureKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.EOFException
import java.net.SocketTimeoutException
import java.util.Base64

class Phase3SecurityAndStabilizationUnitTest {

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

    private class ControllableCipherBackend(
        var failEncrypt: Boolean = false,
        var failDecrypt: Boolean = false,
        var corruptDecrypt: Boolean = false
    ) : KeyCipherBackend {
        override fun encrypt(plainText: String): String {
            if (failEncrypt) throw SecurityException("Keystore unavailable")
            val iv = Base64.getEncoder().encodeToString("iv_phase3_9999".toByteArray(Charsets.UTF_8))
            val body = Base64.getEncoder().encodeToString(plainText.reversed().toByteArray(Charsets.UTF_8))
            return "v1:$iv:$body"
        }

        override fun decrypt(payload: String): String {
            if (failDecrypt) throw SecurityException("Keystore decrypt failed")
            if (corruptDecrypt) return "corrupted-value"
            val parts = payload.split(":", limit = 3)
            if (parts.size != 3 || parts[0] != "v1") return ""
            return String(Base64.getDecoder().decode(parts[2]), Charsets.UTF_8).reversed()
        }
    }

    // =========================================================================
    // 1. LEGACY MIGRATION CONFLICT, CORRUPTED KEY, AND SAFE RETRY
    // =========================================================================

    @Test
    fun legacyMigration_conflictPreservesWorkingAesKey_andLeavesRoomFieldUntouched() = runBlocking {
        val workingKey = "sk-active-aes-key-2026"
        val differentOldKey = "sk-old-room-key-1999"
        var roomPolzaField = differentOldKey

        val store = InMemoryKeyPrefStore()
        val cipher = ControllableCipherBackend()
        val keyStore = SecureKeyStore(store, cipher)

        // User already has a valid encrypted AES-GCM key for provider 7
        keyStore.saveProviderApiKey(1L, 7L, workingKey)
        val originalCiphertext = store.getString("pk_1_7")

        val result = LegacyApiKeyMigrator.migratePolzaKeyIfNeeded(
            userId = 1L,
            legacyPolzaKeyRaw = differentOldKey,
            existingPolzaProviderId = 7L,
            secureKeyStore = keyStore,
            createPolzaProvider = { fail("Must not create duplicate provider"); 0L },
            deleteProviderById = { fail("Must not delete existing provider") },
            markProviderUpdated = { fail("Must not touch provider timestamp on conflict") },
            clearLegacyRoomField = { roomPolzaField = "" }
        )

        assertTrue(result is LegacyMigrationResult.Conflict)
        val msg = (result as LegacyMigrationResult.Conflict).safeMessage
        assertFalse(msg.contains(workingKey))
        assertFalse(msg.contains(differentOldKey))
        assertEquals(originalCiphertext, store.getString("pk_1_7"))
        assertEquals(workingKey, keyStore.getProviderApiKey(1L, 7L))
        assertEquals(differentOldKey, roomPolzaField)
    }

    @Test
    fun legacyMigration_matchingAesKeyClearsRoomWithoutOverwriting() = runBlocking {
        val sameKey = "sk-same-key-both-places"
        var roomPolzaField = sameKey

        val store = InMemoryKeyPrefStore()
        val keyStore = SecureKeyStore(store, ControllableCipherBackend())
        keyStore.saveProviderApiKey(1L, 3L, sameKey)
        val originalCiphertext = store.getString("pk_1_3")

        val result = LegacyApiKeyMigrator.migratePolzaKeyIfNeeded(
            userId = 1L,
            legacyPolzaKeyRaw = sameKey,
            existingPolzaProviderId = 3L,
            secureKeyStore = keyStore,
            createPolzaProvider = { fail("Should reuse existing provider"); 0L },
            deleteProviderById = { fail("Must not delete") },
            markProviderUpdated = {},
            clearLegacyRoomField = { roomPolzaField = "" }
        )

        assertTrue(result is LegacyMigrationResult.AlreadyMigrated)
        assertEquals("", roomPolzaField)
        assertEquals("Existing AES ciphertext must not be rewritten unnecessarily", originalCiphertext, store.getString("pk_1_3"))
    }

    @Test
    fun legacyMigration_corruptedAesKeyIsNeverDeletedOrOverwritten() = runBlocking {
        val oldKey = "sk-legacy-backup-key"
        var roomPolzaField = oldKey
        val corruptedPayload = "v1:AAAA:BBBB"
        val store = InMemoryKeyPrefStore(mapOf("pk_1_9" to corruptedPayload))
        val cipher = ControllableCipherBackend(failDecrypt = true)
        val keyStore = SecureKeyStore(store, cipher)

        val result = LegacyApiKeyMigrator.migratePolzaKeyIfNeeded(
            userId = 1L,
            legacyPolzaKeyRaw = oldKey,
            existingPolzaProviderId = 9L,
            secureKeyStore = keyStore,
            createPolzaProvider = { fail("Should not create provider"); 0L },
            deleteProviderById = { fail("Must not delete provider") },
            markProviderUpdated = { fail("Must not mark updated") },
            clearLegacyRoomField = { roomPolzaField = "" }
        )

        assertTrue(result is LegacyMigrationResult.Failed)
        assertFalse((result as LegacyMigrationResult.Failed).safeMessage.contains(oldKey))
        assertEquals(corruptedPayload, store.getString("pk_1_9"))
        assertEquals(oldKey, roomPolzaField)
    }

    @Test
    fun legacyMigration_safeRetrySucceedsAfterTransientFailure() = runBlocking {
        val legacyKey = "sk-retry-polza-key-555"
        var roomPolzaField = legacyKey
        val deletedIds = mutableListOf<Long>()
        val store = InMemoryKeyPrefStore()
        val cipher = ControllableCipherBackend(failEncrypt = true)
        val keyStore = SecureKeyStore(store, cipher)

        // First attempt fails
        val first = LegacyApiKeyMigrator.migratePolzaKeyIfNeeded(
            userId = 1L,
            legacyPolzaKeyRaw = legacyKey,
            existingPolzaProviderId = null,
            secureKeyStore = keyStore,
            createPolzaProvider = { 101L },
            deleteProviderById = { deletedIds.add(it) },
            markProviderUpdated = {},
            clearLegacyRoomField = { roomPolzaField = "" }
        )
        assertTrue(first is LegacyMigrationResult.Failed)
        assertEquals(listOf(101L), deletedIds)
        assertEquals(legacyKey, roomPolzaField)

        // Second attempt succeeds after cipher recovers
        cipher.failEncrypt = false
        val second = LegacyApiKeyMigrator.migratePolzaKeyIfNeeded(
            userId = 1L,
            legacyPolzaKeyRaw = legacyKey,
            existingPolzaProviderId = null,
            secureKeyStore = keyStore,
            createPolzaProvider = { 102L },
            deleteProviderById = { deletedIds.add(it) },
            markProviderUpdated = {},
            clearLegacyRoomField = { roomPolzaField = "" }
        )
        assertTrue(second is LegacyMigrationResult.Migrated)
        assertEquals("", roomPolzaField)
        assertEquals(legacyKey, keyStore.getProviderApiKey(1L, 102L))
    }

    // =========================================================================
    // 2. STRICT BASE64 CLOSURE (PROVIDER, IMAGE, VOICE)
    // =========================================================================

    @Test
    fun secureKeyStore_refusesAllLegacyBase64KeysOnNormalRead() {
        fun b64(s: String) = "b64:" + Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_8))

        val store = InMemoryKeyPrefStore(
            mapOf(
                "pk_1_1" to b64("sk-provider-b64"),
                "img_pk_1" to b64("sk-image-b64"),
                "voice_pk_1" to b64("sk-voice-b64")
            )
        )
        val cipher = ControllableCipherBackend(failEncrypt = true)
        val keyStore = SecureKeyStore(store, cipher)

        // Normal getters must NEVER return unencrypted Base64 keys
        assertEquals("", keyStore.getProviderApiKey(1L, 1L))
        assertEquals("", keyStore.getImageProviderApiKey(1L))
        assertEquals("", keyStore.getVoiceProviderApiKey(1L))
        assertFalse(keyStore.hasProviderApiKey(1L, 1L))
        assertFalse(keyStore.hasImageProviderApiKey(1L))
        assertFalse(keyStore.hasVoiceProviderApiKey(1L))

        // Failed migration preserves all 3 legacy entries intact
        val failedResults = keyStore.migrateAllLegacyBase64KeysForUser(1L)
        assertEquals(3, failedResults.size)
        assertTrue(failedResults.all { it is Base64MigrationResult.Failed })
        assertTrue(store.getString("pk_1_1")!!.startsWith("b64:"))
        assertTrue(store.getString("img_pk_1")!!.startsWith("b64:"))
        assertTrue(store.getString("voice_pk_1")!!.startsWith("b64:"))

        // Once cipher works, explicit migration upgrades all 3 to v1: AES-GCM
        cipher.failEncrypt = false
        val okResults = keyStore.migrateAllLegacyBase64KeysForUser(1L)
        assertEquals(3, okResults.size)
        assertTrue(okResults.all { it is Base64MigrationResult.Migrated })
        assertEquals("sk-provider-b64", keyStore.getProviderApiKey(1L, 1L))
        assertEquals("sk-image-b64", keyStore.getImageProviderApiKey(1L))
        assertEquals("sk-voice-b64", keyStore.getVoiceProviderApiKey(1L))
        assertTrue(store.data.values.all { it.startsWith("v1:") })
    }

    @Test
    fun secureKeyStore_strictPerUserIsolation_andFullKeyLifecycle() {
        val store = InMemoryKeyPrefStore()
        val keyStore = SecureKeyStore(store, ControllableCipherBackend())

        // User 1 and User 10 share overlapping numeric prefix; keys MUST remain strictly isolated
        keyStore.saveProviderApiKey(1L, 5L, "sk-user1-provider")
        keyStore.saveImageProviderApiKey(1L, "sk-user1-image")
        keyStore.saveVoiceProviderApiKey(1L, "sk-user1-voice")
        keyStore.saveProviderApiKey(10L, 5L, "sk-user10-provider")
        keyStore.saveImageProviderApiKey(10L, "sk-user10-image")

        assertEquals("sk-user1-provider", keyStore.getProviderApiKey(1L, 5L))
        assertEquals("sk-user10-provider", keyStore.getProviderApiKey(10L, 5L))

        // Delete individual image/voice keys for user 1
        keyStore.deleteImageProviderApiKey(1L)
        keyStore.deleteVoiceProviderApiKey(1L)
        assertEquals("", keyStore.getImageProviderApiKey(1L))
        assertEquals("", keyStore.getVoiceProviderApiKey(1L))
        assertEquals("sk-user10-image", keyStore.getImageProviderApiKey(10L))

        // Delete all keys for user 1 must NOT affect user 10
        keyStore.deleteAllForUser(1L)
        assertEquals("", keyStore.getProviderApiKey(1L, 5L))
        assertEquals("sk-user10-provider", keyStore.getProviderApiKey(10L, 5L))
        assertEquals("sk-user10-image", keyStore.getImageProviderApiKey(10L))
    }

    @Test
    fun legacyMigration_base64ConflictDoesNotOverwriteExistingKey() = runBlocking {
        val b64Val = "b64:" + Base64.getEncoder().encodeToString("sk-b64-existing".toByteArray(Charsets.UTF_8))
        val roomVal = "sk-room-different"
        var roomField = roomVal
        val store = InMemoryKeyPrefStore(mapOf("pk_1_4" to b64Val))
        val keyStore = SecureKeyStore(store, ControllableCipherBackend())

        val result = LegacyApiKeyMigrator.migratePolzaKeyIfNeeded(
            userId = 1L,
            legacyPolzaKeyRaw = roomVal,
            existingPolzaProviderId = 4L,
            secureKeyStore = keyStore,
            createPolzaProvider = { 0L },
            deleteProviderById = {},
            markProviderUpdated = {},
            clearLegacyRoomField = { roomField = "" }
        )

        assertTrue(result is LegacyMigrationResult.Conflict)
        assertEquals(b64Val, store.getString("pk_1_4"))
        assertEquals(roomVal, roomField)
    }

    // =========================================================================
    // 3. BACKUP SECRET GUARD & TRANSPORT RETRY / SANITIZATION RULES
    // =========================================================================

    @Test
    fun backupSecretGuard_blocksForbiddenFieldNames_andDetectsLeakedKeyValues() {
        assertTrue(BackupSecretGuard.isForbiddenFieldName("polzaApiKey"))
        assertTrue(BackupSecretGuard.isForbiddenFieldName("api_key"))
        assertTrue(BackupSecretGuard.isForbiddenFieldName("passwordHash"))
        assertTrue(BackupSecretGuard.isForbiddenFieldName("passwordSalt"))
        assertTrue(BackupSecretGuard.isForbiddenFieldName("if10_secure_keys"))
        assertFalse(BackupSecretGuard.isForbiddenFieldName("characters"))
        assertFalse(BackupSecretGuard.isForbiddenFieldName("chatHistory"))

        try {
            BackupSecretGuard.assertSafeExportKeys(listOf("format", "characters", "polzaApiKey"))
            fail("Expected SecurityException for forbidden field")
        } catch (_: SecurityException) {
        }

        assertTrue(BackupSecretGuard.containsPotentialSecretValue("key=sk-1234567890abcdef"))
        assertFalse(BackupSecretGuard.containsPotentialSecretValue("Обычный текст диалога"))
    }

    @Test
    fun transportRetryRules_neverReplayAfterPartialStreamAuthCancelOrReadTimeout() {
        assertFalse(PolzaTransport.isSafeToRetryPostBeforeResponse(CancellationException("cancelled")))
        assertFalse(PolzaTransport.isSafeToRetryPostBeforeResponse(AuthFailedException(401, "Polza", "bad key")))
        assertFalse(
            PolzaTransport.isSafeToRetryPostBeforeResponse(
                PartialStreamException(
                    partialText = "part",
                    errorKind = NetworkErrorKind.TIMEOUT,
                    message = "dropped"
                )
            )
        )
        assertFalse(PolzaTransport.isSafeToRetryPostBeforeResponse(SocketTimeoutException("Read timed out")))
        assertFalse(PolzaTransport.isSafeToRetryPostBeforeResponse(EOFException("mid-stream EOF")))
        assertFalse(PolzaTransport.isSafeToRetryPostBeforeResponse(HttpStatusException(400, "bad request")))
        assertTrue(PolzaTransport.isSafeToRetryPostBeforeResponse(HttpStatusException(503, "busy")))
        assertTrue(PolzaTransport.isSafeToRetryPostBeforeResponse(SocketTimeoutException("failed to connect")))
    }

    @Test
    fun errorSanitizer_stripsSecretsFromSseAndHttpErrorMessages() {
        val secret = "sk-deepseek-ultra-secret-999999"
        val sseErr = "Invalid API key provided: $secret (Authorization: Bearer $secret)"
        val cleaned = ErrorSanitizer.sanitize(sseErr, secret)
        assertFalse(cleaned.contains(secret))
    }
}
