package com.example.data.security

sealed class LegacyMigrationResult {
    data object NoOp : LegacyMigrationResult()
    data class Migrated(val providerId: Long) : LegacyMigrationResult()
    data class AlreadyMigrated(val providerId: Long) : LegacyMigrationResult()
    data class Conflict(val providerId: Long, val safeMessage: String) : LegacyMigrationResult()
    data class Failed(val safeMessage: String) : LegacyMigrationResult()
}

/**
 * Safely migrates a legacy plaintext POLZA API key from Room ([UserEntity.polzaApiKey])
 * into [SecureKeyStore] (Android Keystore AES-GCM).
 *
 * Guarantees:
 * - Checks existing key state before writing anything.
 * - Never overwrites a working AES-GCM key (even on conflict with a different legacy key).
 * - Never deletes/overwrites a corrupted or unreadable encrypted key and never clears Room on conflict/error.
 * - Clears legacy Room field ONLY after confirmed match or verified AES-GCM encryption + read-back.
 * - Safe to retry repeatedly after transient failure.
 * - Error messages never contain the API key value.
 */
object LegacyApiKeyMigrator {

    suspend fun migratePolzaKeyIfNeeded(
        userId: Long,
        legacyPolzaKeyRaw: String,
        existingPolzaProviderId: Long?,
        secureKeyStore: SecureKeyStore,
        createPolzaProvider: suspend () -> Long,
        deleteProviderById: suspend (Long) -> Unit,
        markProviderUpdated: suspend (Long) -> Unit,
        clearLegacyRoomField: suspend () -> Unit,
        onMigrationSuccess: () -> Unit = {}
    ): LegacyMigrationResult {
        val cleanLegacy = SecureKeyStore.sanitizeApiKey(legacyPolzaKeyRaw)
        if (cleanLegacy.isBlank()) {
            return LegacyMigrationResult.NoOp
        }

        // 1. Inspect existing provider key BEFORE any write/overwrite
        if (existingPolzaProviderId != null) {
            when (val existingState = secureKeyStore.inspectProviderKeyState(userId, existingPolzaProviderId)) {
                is StoredKeyState.ValidAes -> {
                    if (existingState.plainKey == cleanLegacy) {
                        clearLegacyRoomField()
                        onMigrationSuccess()
                        return LegacyMigrationResult.AlreadyMigrated(existingPolzaProviderId)
                    }
                    // Conflict: preserve working encrypted key, do NOT overwrite or clear Room automatically
                    return LegacyMigrationResult.Conflict(
                        providerId = existingPolzaProviderId,
                        safeMessage = "Для Polza.ai уже сохранён другой защищённый API-ключ. Действующий ключ сохранён без изменений; старая запись не перезаписана."
                    )
                }
                StoredKeyState.CorruptedAes -> {
                    return LegacyMigrationResult.Failed(
                        "Существующий зашифрованный ключ Polza.ai не удалось расшифровать. Записи сохранены без изменений для восстановления."
                    )
                }
                is StoredKeyState.LegacyBase64 -> {
                    if (existingState.plainKey != cleanLegacy) {
                        return LegacyMigrationResult.Conflict(
                            providerId = existingPolzaProviderId,
                            safeMessage = "Обнаружено расхождение между старой записью Polza.ai в базе и в хранилище ключей. Автоматическая замена отменена."
                        )
                    }
                    return when (val b64Res = secureKeyStore.migrateLegacyBase64ProviderKey(userId, existingPolzaProviderId)) {
                        Base64MigrationResult.Migrated -> {
                            val verified = SecureKeyStore.sanitizeApiKey(
                                secureKeyStore.getProviderApiKey(userId, existingPolzaProviderId)
                            )
                            if (verified != cleanLegacy) {
                                return LegacyMigrationResult.Failed(
                                    "Проверка чтения перенесённого API-ключа не совпала; старая запись оставлена без изменений."
                                )
                            }
                            markProviderUpdated(existingPolzaProviderId)
                            clearLegacyRoomField()
                            onMigrationSuccess()
                            LegacyMigrationResult.Migrated(existingPolzaProviderId)
                        }
                        is Base64MigrationResult.Failed -> LegacyMigrationResult.Failed(b64Res.safeMessage)
                        Base64MigrationResult.NoOp -> LegacyMigrationResult.Failed(
                            "Не удалось завершить перенос устаревшего ключа Polza.ai; старая запись сохранена."
                        )
                    }
                }
                StoredKeyState.UnknownFormat -> {
                    return LegacyMigrationResult.Failed(
                        "Обнаружен неподдерживаемый формат ключа Polza.ai. Существующая запись и старый ключ сохранены без изменений."
                    )
                }
                StoredKeyState.Missing -> {
                    // Safe to proceed with AES-GCM encryption into existing provider slot
                }
            }
        }

        // 2. No valid existing key: create provider if missing, encrypt strictly, verify read-back, then clear Room
        var createdProviderId: Long? = null
        val targetProviderId = existingPolzaProviderId ?: try {
            createPolzaProvider().also { createdProviderId = it }
        } catch (_: Throwable) {
            return LegacyMigrationResult.Failed(
                "Не удалось создать провайдер Polza.ai для переноса старого API-ключа. Ключ сохранён без потерь."
            )
        }

        return try {
            secureKeyStore.saveProviderApiKey(userId, targetProviderId, cleanLegacy)
            val verified = SecureKeyStore.sanitizeApiKey(
                secureKeyStore.getProviderApiKey(userId, targetProviderId)
            )
            if (verified != cleanLegacy) {
                throw SecureKeyStorageException(
                    "Проверка чтения зашифрованного API-ключа не совпала; старый ключ оставлен без изменений"
                )
            }
            markProviderUpdated(targetProviderId)
            clearLegacyRoomField()
            onMigrationSuccess()
            LegacyMigrationResult.Migrated(targetProviderId)
        } catch (e: SecureKeyStorageException) {
            val rollbackId = createdProviderId
            if (rollbackId != null) {
                runCatching { deleteProviderById(rollbackId) }
            }
            LegacyMigrationResult.Failed(
                e.message ?: "Не удалось перенести старый API-ключ в защищённое хранилище. Ключ не удалён."
            )
        } catch (_: Throwable) {
            val rollbackId = createdProviderId
            if (rollbackId != null) {
                runCatching { deleteProviderById(rollbackId) }
            }
            LegacyMigrationResult.Failed(
                "Ошибка при безопасном переносе старого API-ключа Polza.ai. Ключ сохранён без потерь."
            )
        }
    }

    /**
     * Resolves an endpoint API key strictly from verified AES-GCM entries in [SecureKeyStore].
     * Legacy plaintext fields (such as UserEntity.polzaApiKey) and unmigrated Base64 entries are never returned.
     */
    fun resolveProviderKeyStrictly(
        userId: Long,
        providerId: Long,
        secureKeyStore: SecureKeyStore
    ): String = SecureKeyStore.sanitizeApiKey(secureKeyStore.getProviderApiKey(userId, providerId))
}
