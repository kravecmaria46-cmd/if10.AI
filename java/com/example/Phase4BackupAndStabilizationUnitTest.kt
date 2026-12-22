package com.example

import com.example.data.backup.BackupEntityKeys
import com.example.data.backup.BackupRestoreMode
import com.example.data.backup.BackupSecretGuard
import com.example.data.backup.BackupValidationInput
import com.example.data.backup.UserBackupValidator
import com.example.data.backup.UserBackupSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests for Stage 4:
 * - Pre-write structural & referential backup validation
 * - Cross-account ownership guard (SHA-256 ownerHintHash)
 * - Secret field exclusion guard
 * - Idempotent duplicate-detection keys
 * - Restore mode contract
 */
class Phase4BackupAndStabilizationUnitTest {

    private fun validInput(
        ownerUsername: String = "alice"
    ): BackupValidationInput = BackupValidationInput(
        format = BackupSecretGuard.FORMAT_NAME,
        version = BackupSecretGuard.FORMAT_VERSION,
        allFieldNames = listOf("format", "version", "ownerHintHash", "worlds", "rooms", "characters", "loreEntries", "loreLinks", "chatBranches", "chatHistory", "responseVersions", "memories"),
        ownerHintHash = BackupSecretGuard.computeOwnerHintHash(ownerUsername),
        targetUsername = ownerUsername,
        worldIds = listOf(1L),
        roomIds = listOf(10L),
        personaIds = listOf(20L),
        characterIds = listOf(100L, 101L),
        loreIds = listOf(200L, 201L),
        branchIds = listOf(300L),
        chatIds = listOf(400L, 401L),
        memoryIds = listOf(500L, 501L),
        requiredFields = listOf(
            "worlds" to "Этерния",
            "rooms" to "Таверна",
            "personas" to "Искатель",
            "characters" to "Алиса",
            "loreEntries" to "Договор",
            "chatBranches" to "Альтернатива"
        ),
        roomWorldRefs = listOf(1L),
        personaWorldRefs = listOf(1L),
        characterWorldRefs = listOf(1L, null),
        characterRoomRefs = listOf(10L, 10L),
        relationshipRefs = listOf(100L to 101L),
        emotionCharRefs = listOf(100L),
        loreParentRefs = listOf(null, 200L),
        loreCharRefs = listOf(100L, null),
        loreWorldRefs = listOf(1L, 1L),
        loreRoomRefs = listOf(null, 10L),
        loreLinkRefs = listOf(200L to 201L),
        branchCharRefs = listOf(100L),
        branchParentRefs = listOf(0L),
        branchForkEntryRefs = listOf(400L),
        chatCharRefs = listOf(100L, 100L),
        chatBranchRefs = listOf(0L, 300L),
        chatPersonaRefs = listOf(20L, null),
        versionEntryRefs = listOf(400L, 400L, 401L),
        versionCharRefs = listOf(100L, 100L, 100L),
        versionBranchRefs = listOf(0L, 0L, 300L),
        versionNumbersByEntry = mapOf(400L to listOf(1, 2), 401L to listOf(1)),
        archiveCharRefs = listOf(100L),
        roomMessageRoomRefs = listOf(10L),
        roomMessageCharRefs = listOf(100L),
        memoryCharRefs = listOf(100L, 101L),
        memoryRoomRefs = listOf(null, 10L),
        memoryPersonaRefs = listOf(20L, null),
        memorySourceEntryRefs = listOf(400L, null),
        memoryRelatedRefs = listOf(501L, 500L),
        triggerCharRefs = listOf(100L, null),
        triggerWords = listOf("спойлер", "стоп"),
        themeTargets = listOf("character" to 100L, "room" to 10L),
        repetitionCharRefs = listOf(100L),
        repetitionBranchRefs = listOf(0L),
        repetitionEntryRefs = listOf(400L)
    )

    @Test
    fun validV2ArchivePassesValidation() {
        val result = UserBackupValidator.validate(validInput())
        assertTrue("Expected valid archive, got errors: ${result.errors}", result.isValid)
        assertTrue(result.errors.isEmpty())
    }

    @Test
    fun v1ArchiveRemainsBackwardCompatible() {
        val result = UserBackupValidator.validate(validInput().copy(version = 1, ownerHintHash = null))
        assertTrue("Expected v1 archive compatibility, got errors: ${result.errors}", result.isValid)
    }

    @Test
    fun invalidFormatAndVersionRejectedBeforeWrite() {
        val res = UserBackupValidator.validate(validInput().copy(format = "other_app", version = 99))
        assertFalse(res.isValid)
        assertTrue(res.errors.any { it.contains("формат") })
        assertTrue(res.errors.any { it.contains("версия") })
    }

    @Test
    fun forbiddenSecretFieldsRejected() {
        val badKeys = listOf("polzaApiKey", "passwordHash", "passwordSalt", "api_key", "if10_secure_keys")
        for (bad in badKeys) {
            assertTrue("Expected $bad forbidden", BackupSecretGuard.isForbiddenFieldName(bad))
            val res = UserBackupValidator.validate(
                validInput().copy(allFieldNames = listOf("format", "version", bad))
            )
            assertFalse("Expected archive with $bad to fail validation", res.isValid)
        }
    }

    @Test
    fun crossAccountRestoreBlockedByOwnerHintHash() {
        val hashAlice = BackupSecretGuard.computeOwnerHintHash("Alice")
        val hashAliceLower = BackupSecretGuard.computeOwnerHintHash("  alice  ")
        val hashBob = BackupSecretGuard.computeOwnerHintHash("bob")

        assertEquals(hashAlice, hashAliceLower)
        assertNotEquals(hashAlice, hashBob)

        val blocked = UserBackupValidator.validate(
            validInput(ownerUsername = "alice").copy(targetUsername = "bob", allowCrossAccount = false)
        )
        assertFalse(blocked.isValid)
        assertTrue(blocked.errors.any { it.contains("другому аккаунту") })

        val allowedExplicit = UserBackupValidator.validate(
            validInput(ownerUsername = "alice").copy(targetUsername = "bob", allowCrossAccount = true)
        )
        assertTrue(allowedExplicit.isValid)
    }

    @Test
    fun brokenForeignKeysRejectedBeforeAnyWrite() {
        val brokenChatChar = UserBackupValidator.validate(validInput().copy(chatCharRefs = listOf(999L, 100L)))
        assertFalse(brokenChatChar.isValid)
        assertTrue(brokenChatChar.errors.any { it.contains("chatHistory -> characters") })

        val brokenVersionEntry = UserBackupValidator.validate(validInput().copy(versionEntryRefs = listOf(999L)))
        assertFalse(brokenVersionEntry.isValid)
        assertTrue(brokenVersionEntry.errors.any { it.contains("responseVersions -> chatHistory") })

        val brokenLoreLink = UserBackupValidator.validate(validInput().copy(loreLinkRefs = listOf(200L to 999L)))
        assertFalse(brokenLoreLink.isValid)
        assertTrue(brokenLoreLink.errors.any { it.contains("loreLinks") })

        val brokenRel = UserBackupValidator.validate(validInput().copy(relationshipRefs = listOf(100L to 999L)))
        assertFalse(brokenRel.isValid)
        assertTrue(brokenRel.errors.any { it.contains("characterRelationships") })

        val brokenBranchFork = UserBackupValidator.validate(validInput().copy(branchForkEntryRefs = listOf(999L)))
        assertFalse(brokenBranchFork.isValid)
        assertTrue(brokenBranchFork.errors.any { it.contains("forkedFromEntryId") })

        val brokenRoomMsg = UserBackupValidator.validate(validInput().copy(roomMessageRoomRefs = listOf(999L)))
        assertFalse(brokenRoomMsg.isValid)
        assertTrue(brokenRoomMsg.errors.any { it.contains("roomMessages -> rooms") })

        val brokenTheme = UserBackupValidator.validate(validInput().copy(themeTargets = listOf("unknown" to 1L)))
        assertFalse(brokenTheme.isValid)
        assertTrue(brokenTheme.errors.any { it.contains("Неизвестный тип цели") })
    }

    @Test
    fun duplicateIdsAndDuplicateVersionNumbersRejected() {
        val dupChars = UserBackupValidator.validate(validInput().copy(characterIds = listOf(100L, 100L)))
        assertFalse(dupChars.isValid)
        assertTrue(dupChars.errors.any { it.contains("дублирующийся ID") })

        val dupVersions = UserBackupValidator.validate(
            validInput().copy(versionNumbersByEntry = mapOf(400L to listOf(1, 1)))
        )
        assertFalse(dupVersions.isValid)
        assertTrue(dupVersions.errors.any { it.contains("Дублирующийся номер версии") })

        val negativeId = UserBackupValidator.validate(validInput().copy(worldIds = listOf(-5L)))
        assertFalse(negativeId.isValid)
        assertTrue(negativeId.errors.any { it.contains("отрицательный ID") })
    }

    @Test
    fun blankRequiredFieldsRejected() {
        val res = UserBackupValidator.validate(
            validInput().copy(
                requiredFields = listOf("characters" to "   "),
                triggerWords = listOf("")
            )
        )
        assertFalse(res.isValid)
        assertTrue(res.errors.any { it.contains("characters") })
        assertTrue(res.errors.any { it.contains("chatTriggers") })
    }

    @Test
    fun entityDeduplicationKeysAreDeterministicAndNormalized() {
        assertEquals(
            BackupEntityKeys.world(" Этерния ", 1234L),
            BackupEntityKeys.world("этерния", 1234L)
        )
        assertEquals(
            BackupEntityKeys.character("Алиса", 500L),
            BackupEntityKeys.character(" алиса ", 500L)
        )
        assertEquals(
            BackupEntityKeys.chat(10L, 0L, 999L, "Привет!"),
            BackupEntityKeys.chat(10L, 0L, 999L, " привет! ")
        )
        assertEquals(
            BackupEntityKeys.loreLink(1L, 2L, "Related"),
            BackupEntityKeys.loreLink(1L, 2L, "related")
        )
        assertEquals(
            BackupEntityKeys.relationship(10L, 11L, "Друзья"),
            BackupEntityKeys.relationship(10L, 11L, " друзья ")
        )
        assertEquals(
            BackupEntityKeys.relationshipDirected(10L, "persona", 0L, 20L, "Доверие"),
            BackupEntityKeys.relationshipDirected(10L, "PERSONA", 0L, 20L, " доверие ")
        )
        assertNotEquals(
            BackupEntityKeys.version(100L, 1),
            BackupEntityKeys.version(100L, 2)
        )
    }

    @Test
    fun v3PersonaRelationshipsAndMetricBoundsAreValidated() {
        val validV3 = UserBackupValidator.validate(
            validInput().copy(
                version = 3,
                personaRelationshipRefs = listOf(100L to 20L, 101L to null),
                relationshipMetricBoundsValid = true
            )
        )
        assertTrue("Expected valid v3 archive, got errors: ${validV3.errors}", validV3.isValid)

        val brokenPersonaRel = UserBackupValidator.validate(
            validInput().copy(
                version = 3,
                personaRelationshipRefs = listOf(100L to 999L)
            )
        )
        assertFalse(brokenPersonaRel.isValid)
        assertTrue(brokenPersonaRel.errors.any { it.contains("characterRelationships -> personas") })

        val badBounds = UserBackupValidator.validate(
            validInput().copy(
                version = 3,
                relationshipMetricBoundsValid = false
            )
        )
        assertFalse(badBounds.isValid)
        assertTrue(badBounds.errors.any { it.contains("диапазон метрик отношений") })
    }

    @Test
    fun defaultRestoreModeIsNonDuplicating() {
        val summary = UserBackupSummary(
            formatVersion = BackupSecretGuard.FORMAT_VERSION,
            personasCount = 1,
            worldsCount = 1,
            roomsCount = 1,
            charactersCount = 2,
            memoriesCount = 2,
            loreEntriesCount = 2,
            chatBranchesCount = 1,
            chatMessagesCount = 2,
            responseVersionsCount = 3,
            roomMessagesCount = 1,
            triggersCount = 2,
            themesCount = 2
        )
        assertEquals(BackupRestoreMode.SKIP_DUPLICATES, summary.restoreMode)
        assertEquals(BackupSecretGuard.FORMAT_VERSION, summary.formatVersion)
    }
}
