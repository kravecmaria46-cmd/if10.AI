package com.example.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecureKeyStorageException(
    message: String,
    cause: Throwable? = null
) : IllegalStateException(message, cause)

internal sealed class StoredKeyState {
    data object Missing : StoredKeyState()
    data class ValidAes(val plainKey: String) : StoredKeyState()
    data object CorruptedAes : StoredKeyState()
    data class LegacyBase64(val plainKey: String) : StoredKeyState()
    data object UnknownFormat : StoredKeyState()
}

sealed class Base64MigrationResult {
    data object NoOp : Base64MigrationResult()
    data object Migrated : Base64MigrationResult()
    data class Failed(val safeMessage: String) : Base64MigrationResult()
}

internal interface KeyCipherBackend {
    fun encrypt(plainText: String): String
    fun decrypt(payload: String): String
}

internal interface KeyPrefStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
    fun keys(): Set<String>
}

private class SharedPreferencesKeyPrefStore(context: Context) : KeyPrefStore {
    private val prefs = context.getSharedPreferences("if10_secure_keys", Context.MODE_PRIVATE)

    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    override fun keys(): Set<String> = prefs.all.keys.toSet()
}

private object AndroidKeyStoreCipherBackend : KeyCipherBackend {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "if10_api_key_master_aes"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private fun getOrCreateSecretKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun encrypt(plainText: String): String {
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val iv = cipher.iv ?: throw SecureKeyStorageException("Не получен вектор инициализации AES-GCM")
            val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val encoder = Base64.getEncoder()
            val ivB64 = encoder.encodeToString(iv)
            val dataB64 = encoder.encodeToString(cipherBytes)
            return "v1:$ivB64:$dataB64"
        } catch (e: SecureKeyStorageException) {
            throw e
        } catch (e: Throwable) {
            throw SecureKeyStorageException(
                "Не удалось надёжно зашифровать API-ключ: существующий ключ сохранён без изменений",
                e
            )
        }
    }

    override fun decrypt(payload: String): String {
        val parts = payload.split(":", limit = 3)
        if (parts.size != 3 || parts[0] != "v1") return ""
        val decoder = Base64.getDecoder()
        val iv = decoder.decode(parts[1])
        val data = decoder.decode(parts[2])
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(data), Charsets.UTF_8)
    }
}

/**
 * Encrypts and stores sensitive API keys at rest using AndroidKeyStore AES-GCM.
 *
 * Security guarantees:
 * - Normal read APIs (`get*ApiKey`) ONLY return verified `v1:` AES-GCM keys.
 *   Legacy `b64:` records are NEVER returned during normal operation.
 * - Legacy `b64:` entries may only be decoded by explicit `migrateLegacyBase64*` procedures,
 *   which upgrade them to verified AES-GCM and preserve the old entry untouched on failure.
 * - Writes never fall back to Base64 or plaintext, and verify round-trip decryption before replacing
 *   an existing entry.
 * - All keys are strictly isolated per `userId`.
 */
class SecureKeyStore internal constructor(
    private val store: KeyPrefStore,
    private val cipher: KeyCipherBackend
) {
    constructor(context: Context) : this(
        store = SharedPreferencesKeyPrefStore(context),
        cipher = AndroidKeyStoreCipherBackend
    )

    fun saveProviderApiKey(userId: Long, providerId: Long, rawKey: String) {
        saveNamedKey(keyPrefName(userId, providerId), rawKey)
    }

    fun saveProviderApiKeyResult(userId: Long, providerId: Long, rawKey: String): Result<Unit> =
        runCatching { saveProviderApiKey(userId, providerId, rawKey) }

    fun getProviderApiKey(userId: Long, providerId: Long): String =
        getVerifiedAesKey(keyPrefName(userId, providerId))

    fun hasProviderApiKey(userId: Long, providerId: Long): Boolean =
        getProviderApiKey(userId, providerId).isNotBlank()

    fun deleteProviderApiKey(userId: Long, providerId: Long) {
        store.remove(keyPrefName(userId, providerId))
    }

    fun saveImageProviderApiKey(userId: Long, rawKey: String) {
        saveNamedKey(imageKeyPrefName(userId), rawKey)
    }

    fun saveImageProviderApiKeyResult(userId: Long, rawKey: String): Result<Unit> =
        runCatching { saveImageProviderApiKey(userId, rawKey) }

    fun getImageProviderApiKey(userId: Long): String = getVerifiedAesKey(imageKeyPrefName(userId))

    fun hasImageProviderApiKey(userId: Long): Boolean = getImageProviderApiKey(userId).isNotBlank()

    fun deleteImageProviderApiKey(userId: Long) {
        store.remove(imageKeyPrefName(userId))
    }

    fun saveVoiceProviderApiKey(userId: Long, rawKey: String) {
        saveNamedKey(voiceKeyPrefName(userId), rawKey)
    }

    fun saveVoiceProviderApiKeyResult(userId: Long, rawKey: String): Result<Unit> =
        runCatching { saveVoiceProviderApiKey(userId, rawKey) }

    fun getVoiceProviderApiKey(userId: Long): String = getVerifiedAesKey(voiceKeyPrefName(userId))

    fun hasVoiceProviderApiKey(userId: Long): Boolean = getVoiceProviderApiKey(userId).isNotBlank()

    fun deleteVoiceProviderApiKey(userId: Long) {
        store.remove(voiceKeyPrefName(userId))
    }

    /**
     * Explicit migration of a legacy `b64:` provider key into verified AES-GCM.
     * Never deletes or overwrites the existing entry if encryption or read-back fails.
     */
    fun migrateLegacyBase64ProviderKey(userId: Long, providerId: Long): Base64MigrationResult =
        migrateLegacyBase64NamedKey(keyPrefName(userId, providerId))

    /**
     * Explicit migration of a legacy `b64:` image provider key into verified AES-GCM.
     */
    fun migrateLegacyBase64ImageKey(userId: Long): Base64MigrationResult =
        migrateLegacyBase64NamedKey(imageKeyPrefName(userId))

    /**
     * Explicit migration of a legacy `b64:` voice provider key into verified AES-GCM.
     */
    fun migrateLegacyBase64VoiceKey(userId: Long): Base64MigrationResult =
        migrateLegacyBase64NamedKey(voiceKeyPrefName(userId))

    /**
     * Runs explicit `b64:` -> AES-GCM migration across all keys owned strictly by [userId].
     */
    fun migrateAllLegacyBase64KeysForUser(userId: Long): List<Base64MigrationResult> {
        val ownedKeys = ownedPrefKeysForUser(userId)
        return ownedKeys.mapNotNull { prefKey ->
            when (val res = migrateLegacyBase64NamedKey(prefKey)) {
                Base64MigrationResult.NoOp -> null
                else -> res
            }
        }
    }

    internal fun inspectProviderKeyState(userId: Long, providerId: Long): StoredKeyState =
        inspectNamedKeyState(keyPrefName(userId, providerId))

    private fun inspectNamedKeyState(prefKey: String): StoredKeyState {
        val stored = store.getString(prefKey) ?: return StoredKeyState.Missing
        if (stored.isBlank()) return StoredKeyState.Missing
        return when {
            stored.startsWith("v1:") -> {
                val decrypted = runCatching { sanitizeApiKey(cipher.decrypt(stored)) }.getOrDefault("")
                if (decrypted.isNotBlank()) StoredKeyState.ValidAes(decrypted)
                else StoredKeyState.CorruptedAes
            }
            stored.startsWith("b64:") -> {
                val legacyPlain = decodeLegacyBase64(stored)
                if (legacyPlain.isNotBlank()) StoredKeyState.LegacyBase64(legacyPlain)
                else StoredKeyState.UnknownFormat
            }
            else -> StoredKeyState.UnknownFormat
        }
    }

    private fun saveNamedKey(prefKey: String, rawKey: String) {
        val trimmed = sanitizeApiKey(rawKey)
        if (trimmed.isEmpty()) {
            store.remove(prefKey)
            return
        }
        val encrypted = encryptStrictAndVerify(trimmed)
        store.putString(prefKey, encrypted)
    }

    /**
     * Normal key read path: ONLY verified `v1:` AES-GCM entries are returned.
     * Legacy `b64:` entries return "" until explicitly migrated via [migrateLegacyBase64NamedKey].
     */
    private fun getVerifiedAesKey(prefKey: String): String {
        val stored = store.getString(prefKey) ?: return ""
        if (!stored.startsWith("v1:")) return ""
        val decrypted = runCatching { cipher.decrypt(stored) }.getOrDefault("")
        return sanitizeApiKey(decrypted)
    }

    private fun migrateLegacyBase64NamedKey(prefKey: String): Base64MigrationResult {
        val stored = store.getString(prefKey) ?: return Base64MigrationResult.NoOp
        if (stored.startsWith("v1:") || stored.isBlank()) return Base64MigrationResult.NoOp
        if (!stored.startsWith("b64:")) {
            return Base64MigrationResult.Failed(
                "Обнаружен неподдерживаемый формат записи API-ключа; существующая запись сохранена без изменений."
            )
        }
        val legacyPlain = decodeLegacyBase64(stored)
        if (legacyPlain.isBlank()) {
            return Base64MigrationResult.Failed(
                "Не удалось прочитать устаревшую запись API-ключа; запись сохранена без изменений."
            )
        }
        return try {
            val encrypted = encryptStrictAndVerify(legacyPlain)
            store.putString(prefKey, encrypted)
            val confirmed = getVerifiedAesKey(prefKey)
            if (confirmed != legacyPlain) {
                store.putString(prefKey, stored)
                return Base64MigrationResult.Failed(
                    "Не подтверждена расшифровка перенесённого API-ключа; прежняя запись сохранена без изменений."
                )
            }
            Base64MigrationResult.Migrated
        } catch (e: SecureKeyStorageException) {
            Base64MigrationResult.Failed(
                e.message ?: "Не удалось перевести устаревший API-ключ в AES-GCM; прежняя запись сохранена."
            )
        } catch (_: Throwable) {
            Base64MigrationResult.Failed(
                "Ошибка при переводе устаревшего API-ключа в защищённое хранилище; прежняя запись сохранена."
            )
        }
    }

    private fun decodeLegacyBase64(payload: String): String =
        runCatching {
            val decoded = Base64.getDecoder().decode(payload.removePrefix("b64:"))
            sanitizeApiKey(String(decoded, Charsets.UTF_8))
        }.getOrDefault("")

    fun deleteAllForUser(userId: Long) {
        ownedPrefKeysForUser(userId).forEach { store.remove(it) }
    }

    private fun ownedPrefKeysForUser(userId: Long): List<String> {
        val prefix = "pk_${userId}_"
        val imgKey = imageKeyPrefName(userId)
        val voiceKey = voiceKeyPrefName(userId)
        return store.keys().filter { it.startsWith(prefix) || it == imgKey || it == voiceKey }
    }

    private fun keyPrefName(userId: Long, providerId: Long): String = "pk_${userId}_$providerId"
    private fun imageKeyPrefName(userId: Long): String = "img_pk_$userId"
    private fun voiceKeyPrefName(userId: Long): String = "voice_pk_$userId"

    private fun encryptStrictAndVerify(plainText: String): String {
        val encrypted = encryptStrict(plainText)
        val roundTrip = runCatching { sanitizeApiKey(cipher.decrypt(encrypted)) }.getOrDefault("")
        if (roundTrip != plainText) {
            throw SecureKeyStorageException(
                "Проверка шифрования API-ключа не пройдена: существующий ключ сохранён без изменений"
            )
        }
        return encrypted
    }

    private fun encryptStrict(plainText: String): String {
        val encrypted = try {
            cipher.encrypt(plainText)
        } catch (e: SecureKeyStorageException) {
            throw e
        } catch (e: Throwable) {
            throw SecureKeyStorageException(
                "Не удалось надёжно зашифровать API-ключ: существующий ключ сохранён без изменений",
                e
            )
        }
        if (
            encrypted.isBlank() ||
            !encrypted.startsWith("v1:") ||
            encrypted.startsWith("b64:") ||
            encrypted == plainText
        ) {
            throw SecureKeyStorageException(
                "Шифратор вернул недопустимый формат хранения API-ключа; запись отменена"
            )
        }
        return encrypted
    }

    companion object {
        fun sanitizeApiKey(rawKey: String): String {
            var cleaned = rawKey
                .replace("\r", "")
                .replace("\n", "")
                .replace("\t", "")
                .trim()
            var changed = true
            while (changed) {
                changed = false
                if (
                    (cleaned.length >= 2 && cleaned.startsWith("\"") && cleaned.endsWith("\"")) ||
                    (cleaned.length >= 2 && cleaned.startsWith("'") && cleaned.endsWith("'")) ||
                    (cleaned.length >= 2 && cleaned.startsWith("`") && cleaned.endsWith("`"))
                ) {
                    cleaned = cleaned.substring(1, cleaned.length - 1).trim()
                    changed = true
                }
                if (cleaned.startsWith("bearer ", ignoreCase = true)) {
                    cleaned = cleaned.substring(7).trim()
                    changed = true
                }
            }
            return cleaned
        }
    }
}
