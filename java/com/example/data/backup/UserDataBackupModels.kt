package com.example.data.backup

import java.security.MessageDigest

/**
 * Explicit user-selectable strategy for restoring a backup archive.
 * Default is [SKIP_DUPLICATES] so repeating the same restore never duplicates records.
 */
enum class BackupRestoreMode {
    SKIP_DUPLICATES,
    REPLACE_EXISTING,
    IMPORT_AS_COPY
}

data class UserBackupSummary(
    val formatVersion: Int,
    val personasCount: Int,
    val worldsCount: Int,
    val roomsCount: Int,
    val charactersCount: Int,
    val memoriesCount: Int,
    val loreEntriesCount: Int,
    val chatBranchesCount: Int,
    val chatMessagesCount: Int,
    val responseVersionsCount: Int,
    val roomMessagesCount: Int,
    val triggersCount: Int,
    val themesCount: Int,
    val relationshipsCount: Int = 0,
    val emotionsCount: Int = 0,
    val savedArchivesCount: Int = 0,
    val loreLinksCount: Int = 0,
    val repetitionHistoryCount: Int = 0,
    val goalsCount: Int = 0,
    val developmentProfilesCount: Int = 0,
    val developmentItemsCount: Int = 0,
    val homeCustomizationRestored: Boolean = false,
    val skippedDuplicatesCount: Int = 0,
    val restoreMode: BackupRestoreMode = BackupRestoreMode.SKIP_DUPLICATES
)

data class BackupValidationResult(
    val isValid: Boolean,
    val errors: List<String> = emptyList()
)

/**
 * Pure-Kotlin representation of archive metadata and foreign-key references
 * checked BEFORE any Room transaction begins.
 */
data class BackupValidationInput(
    val format: String,
    val version: Int,
    val allFieldNames: Collection<String>,
    val ownerHintHash: String? = null,
    val targetUsername: String? = null,
    val allowCrossAccount: Boolean = false,
    val worldIds: List<Long> = emptyList(),
    val roomIds: List<Long> = emptyList(),
    val personaIds: List<Long> = emptyList(),
    val characterIds: List<Long> = emptyList(),
    val loreIds: List<Long> = emptyList(),
    val branchIds: List<Long> = emptyList(),
    val chatIds: List<Long> = emptyList(),
    val memoryIds: List<Long> = emptyList(),
    val requiredFields: List<Pair<String, String>> = emptyList(),
    val roomWorldRefs: List<Long?> = emptyList(),
    val personaWorldRefs: List<Long?> = emptyList(),
    val characterWorldRefs: List<Long?> = emptyList(),
    val characterRoomRefs: List<Long?> = emptyList(),
    val relationshipRefs: List<Pair<Long, Long>> = emptyList(),
    val personaRelationshipRefs: List<Pair<Long, Long?>> = emptyList(),
    val relationshipMetricBoundsValid: Boolean = true,
    val emotionCharRefs: List<Long> = emptyList(),
    val loreParentRefs: List<Long?> = emptyList(),
    val loreCharRefs: List<Long?> = emptyList(),
    val loreWorldRefs: List<Long?> = emptyList(),
    val loreRoomRefs: List<Long?> = emptyList(),
    val loreLinkRefs: List<Pair<Long, Long>> = emptyList(),
    val branchCharRefs: List<Long> = emptyList(),
    val branchParentRefs: List<Long> = emptyList(),
    val branchForkEntryRefs: List<Long?> = emptyList(),
    val chatCharRefs: List<Long> = emptyList(),
    val chatBranchRefs: List<Long> = emptyList(),
    val chatPersonaRefs: List<Long?> = emptyList(),
    val versionEntryRefs: List<Long> = emptyList(),
    val versionCharRefs: List<Long> = emptyList(),
    val versionBranchRefs: List<Long> = emptyList(),
    val versionNumbersByEntry: Map<Long, List<Int>> = emptyMap(),
    val archiveCharRefs: List<Long> = emptyList(),
    val roomMessageRoomRefs: List<Long> = emptyList(),
    val roomMessageCharRefs: List<Long?> = emptyList(),
    val memoryCharRefs: List<Long?> = emptyList(),
    val memoryRoomRefs: List<Long?> = emptyList(),
    val memoryPersonaRefs: List<Long?> = emptyList(),
    val memorySourceEntryRefs: List<Long?> = emptyList(),
    val memoryRelatedRefs: List<Long> = emptyList(),
    val triggerCharRefs: List<Long?> = emptyList(),
    val triggerWords: List<String> = emptyList(),
    val themeTargets: List<Pair<String, Long>> = emptyList(),
    val repetitionCharRefs: List<Long> = emptyList(),
    val repetitionBranchRefs: List<Long> = emptyList(),
    val repetitionEntryRefs: List<Long?> = emptyList(),
    val goalIds: List<Long> = emptyList(),
    val goalCharRefs: List<Long> = emptyList(),
    val goalDependencyRefs: List<Long> = emptyList(),
    val goalMetricBoundsValid: Boolean = true,
    val devProfileCharRefs: List<Long> = emptyList(),
    val devBeliefCharRefs: List<Long> = emptyList(),
    val devBeliefBranchRefs: List<Long> = emptyList(),
    val devValueCharRefs: List<Long> = emptyList(),
    val devValueBranchRefs: List<Long> = emptyList(),
    val devHabitCharRefs: List<Long> = emptyList(),
    val devHabitBranchRefs: List<Long> = emptyList(),
    val devSkillCharRefs: List<Long> = emptyList(),
    val devSkillBranchRefs: List<Long> = emptyList(),
    val devConflictCharRefs: List<Long> = emptyList(),
    val devConflictBranchRefs: List<Long> = emptyList(),
    val devEventCharRefs: List<Long> = emptyList(),
    val devEventBranchRefs: List<Long> = emptyList(),
    val devEventEntryRefs: List<Long?> = emptyList(),
    val devHistoryCharRefs: List<Long> = emptyList(),
    val devHistoryBranchRefs: List<Long> = emptyList(),
    val devHistoryEntryRefs: List<Long?> = emptyList(),
    val devProposalCharRefs: List<Long> = emptyList(),
    val devProposalBranchRefs: List<Long> = emptyList(),
    val devProposalEntryRefs: List<Long?> = emptyList(),
    val devMetricBoundsValid: Boolean = true
)

/**
 * Pure-Kotlin safeguard ensuring exported user data backups never include
 * API keys, credentials, password hashes, salts, or Keystore payloads.
 */
object BackupSecretGuard {
    const val FORMAT_NAME = "if10_user_backup"
    const val MIN_SUPPORTED_VERSION = 1
    const val FORMAT_VERSION = 5

    val FORBIDDEN_FIELD_NAMES: Set<String> = setOf(
        "polzaapikey",
        "apikey",
        "api_key",
        "passwordhash",
        "password_hash",
        "passwordsalt",
        "password_salt",
        "authorization",
        "bearer",
        "secret",
        "token",
        "accesstoken",
        "access_token",
        "refreshtoken",
        "refresh_token",
        "keystore",
        "securekey",
        "if10_secure_keys"
    )

    private val SECRET_KEY_VALUE_REGEX = Regex(
        """\b(sk-[A-Za-z0-9_\-]{12,}|pk_[A-Za-z0-9_\-]{12,}|AIza[0-9A-Za-z_\-]{20,})\b"""
    )

    fun isForbiddenFieldName(name: String): Boolean {
        val normalized = name.trim().lowercase()
        return normalized in FORBIDDEN_FIELD_NAMES ||
            normalized.contains("apikey") ||
            normalized.contains("api_key") ||
            normalized.contains("password") ||
            normalized.contains("keystore")
    }

    fun containsPotentialSecretValue(text: String): Boolean {
        if (text.isBlank()) return false
        return SECRET_KEY_VALUE_REGEX.containsMatchIn(text) ||
            (text.contains("b64:", ignoreCase = false) && text.length > 24 && text.contains("sk-"))
    }

    fun assertSafeExportKeys(fieldNames: Collection<String>) {
        val bad = fieldNames.firstOrNull { isForbiddenFieldName(it) }
        if (bad != null) {
            throw SecurityException("Экспорт остановлен: запрещённое служебное поле «$bad»")
        }
    }

    /**
     * Non-reversible SHA-256 fingerprint of a normalized account username.
     * Used strictly to prevent accidental cross-account restore without storing credentials.
     */
    fun computeOwnerHintHash(username: String): String {
        val normalized = username.trim().lowercase()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("if10_owner:$normalized".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

/**
 * Pure-Kotlin validator invoked strictly BEFORE starting the Room write transaction.
 */
object UserBackupValidator {

    fun validate(input: BackupValidationInput): BackupValidationResult {
        val errors = mutableListOf<String>()

        if (input.format != BackupSecretGuard.FORMAT_NAME) {
            errors += "Неподдерживаемый формат резервной копии IF10"
        }
        if (input.version !in BackupSecretGuard.MIN_SUPPORTED_VERSION..BackupSecretGuard.FORMAT_VERSION) {
            errors += "Неподдерживаемая версия резервной копии (${input.version})"
        }

        val forbiddenKey = input.allFieldNames.firstOrNull { BackupSecretGuard.isForbiddenFieldName(it) }
        if (forbiddenKey != null) {
            errors += "Архив содержит запрещённое поле секрета «$forbiddenKey»"
        }

        // Cross-account protection: reject if archive has ownerHintHash from a different account
        val archiveOwner = input.ownerHintHash?.takeIf { it.isNotBlank() }
        val targetUser = input.targetUsername?.takeIf { it.isNotBlank() }
        if (!input.allowCrossAccount && archiveOwner != null && targetUser != null) {
            val expected = BackupSecretGuard.computeOwnerHintHash(targetUser)
            if (!archiveOwner.equals(expected, ignoreCase = true)) {
                errors += "Архив принадлежит другому аккаунту IF10. Восстановление в чужой профиль заблокировано"
            }
        }

        // Validate IDs are non-negative and unique inside each section
        fun checkSectionIds(label: String, ids: List<Long>): Set<Long> {
            val seen = mutableSetOf<Long>()
            for (id in ids) {
                if (id < 0L) {
                    errors += "Некорректный отрицательный ID ($id) в разделе «$label»"
                } else if (id > 0L && !seen.add(id)) {
                    errors += "Обнаружен дублирующийся ID ($id) в разделе «$label»"
                }
            }
            return seen
        }

        val worldSet = checkSectionIds("worlds", input.worldIds)
        val roomSet = checkSectionIds("rooms", input.roomIds)
        val personaSet = checkSectionIds("personas", input.personaIds)
        val charSet = checkSectionIds("characters", input.characterIds)
        val loreSet = checkSectionIds("loreEntries", input.loreIds)
        val branchSet = checkSectionIds("chatBranches", input.branchIds)
        val chatSet = checkSectionIds("chatHistory", input.chatIds)
        val memorySet = checkSectionIds("memories", input.memoryIds)
        val goalSet = checkSectionIds("characterGoals", input.goalIds)

        // Required non-blank text fields
        for ((label, value) in input.requiredFields) {
            if (value.isBlank()) {
                errors += "Пустое обязательное поле в разделе «$label»"
            }
        }
        if (input.triggerWords.any { it.isBlank() }) {
            errors += "Пустое слово-триггер в разделе «chatTriggers»"
        }

        // Cross-entity foreign-key reference checks
        fun checkNullableRefs(ownerLabel: String, refLabel: String, refs: List<Long?>, valid: Set<Long>) {
            for (r in refs) {
                if (r == null) continue
                if (r < 0L || (r > 0L && r !in valid)) {
                    errors += "Нарушена связь $ownerLabel -> $refLabel (ID=$r)"
                }
            }
        }

        fun checkRequiredRefs(ownerLabel: String, refLabel: String, refs: List<Long>, valid: Set<Long>, allowZero: Boolean = false) {
            for (r in refs) {
                if (r < 0L || (!allowZero && r == 0L) || (r > 0L && r !in valid)) {
                    errors += "Нарушена обязательная связь $ownerLabel -> $refLabel (ID=$r)"
                }
            }
        }

        checkNullableRefs("rooms", "worlds", input.roomWorldRefs, worldSet)
        checkNullableRefs("personas", "worlds", input.personaWorldRefs, worldSet)
        checkNullableRefs("characters", "worlds", input.characterWorldRefs, worldSet)
        checkNullableRefs("characters", "rooms", input.characterRoomRefs, roomSet)

        for ((a, b) in input.relationshipRefs) {
            if (a <= 0L || a !in charSet || b <= 0L || b !in charSet) {
                errors += "Нарушена связь characterRelationships ($a <-> $b)"
            }
        }
        for ((a, pId) in input.personaRelationshipRefs) {
            if (a <= 0L || a !in charSet || (pId != null && (pId <= 0L || pId !in personaSet))) {
                errors += "Нарушена связь characterRelationships -> personas ($a -> $pId)"
            }
        }
        if (!input.relationshipMetricBoundsValid) {
            errors += "Некорректный диапазон метрик отношений в разделе characterRelationships"
        }
        checkRequiredRefs("characterEmotions", "characters", input.emotionCharRefs, charSet)
        checkNullableRefs("loreEntries", "parentId", input.loreParentRefs, loreSet)
        checkNullableRefs("loreEntries", "characters", input.loreCharRefs, charSet)
        checkNullableRefs("loreEntries", "worlds", input.loreWorldRefs, worldSet)
        checkNullableRefs("loreEntries", "rooms", input.loreRoomRefs, roomSet)

        for ((src, dst) in input.loreLinkRefs) {
            if (src <= 0L || src !in loreSet || dst <= 0L || dst !in loreSet) {
                errors += "Нарушена связь loreLinks ($src -> $dst)"
            }
        }

        checkRequiredRefs("chatBranches", "characters", input.branchCharRefs, charSet)
        checkRequiredRefs("chatBranches", "parentBranchId", input.branchParentRefs, branchSet, allowZero = true)
        checkNullableRefs("chatBranches", "forkedFromEntryId", input.branchForkEntryRefs, chatSet)

        checkRequiredRefs("chatHistory", "characters", input.chatCharRefs, charSet)
        checkRequiredRefs("chatHistory", "chatBranches", input.chatBranchRefs, branchSet, allowZero = true)
        checkNullableRefs("chatHistory", "personas", input.chatPersonaRefs, personaSet)

        checkRequiredRefs("responseVersions", "chatHistory", input.versionEntryRefs, chatSet)
        checkRequiredRefs("responseVersions", "characters", input.versionCharRefs, charSet)
        checkRequiredRefs("responseVersions", "chatBranches", input.versionBranchRefs, branchSet, allowZero = true)
        for ((entryId, numbers) in input.versionNumbersByEntry) {
            if (numbers.any { it < 1 }) {
                errors += "Некорректный номер версии ответа для сообщения ID=$entryId"
            }
            if (numbers.size != numbers.distinct().size) {
                errors += "Дублирующийся номер версии ответа для сообщения ID=$entryId"
            }
        }

        checkRequiredRefs("savedChatArchives", "characters", input.archiveCharRefs, charSet)
        checkRequiredRefs("roomMessages", "rooms", input.roomMessageRoomRefs, roomSet)
        checkNullableRefs("roomMessages", "characters", input.roomMessageCharRefs, charSet)

        checkNullableRefs("memories", "characters", input.memoryCharRefs, charSet)
        checkNullableRefs("memories", "rooms", input.memoryRoomRefs, roomSet)
        checkNullableRefs("memories", "personas", input.memoryPersonaRefs, personaSet)
        checkNullableRefs("memories", "sourceEntryId", input.memorySourceEntryRefs, chatSet)
        if (memorySet.isNotEmpty()) {
            for (relId in input.memoryRelatedRefs) {
                if (relId <= 0L || relId !in memorySet) {
                    errors += "Нарушена связь memories.relatedMemoryIdsCsv (ID=$relId)"
                }
            }
        }

        checkNullableRefs("chatTriggers", "characters", input.triggerCharRefs, charSet)
        for ((targetType, targetId) in input.themeTargets) {
            when (targetType) {
                "character" -> if (targetId <= 0L || targetId !in charSet) {
                    errors += "Нарушена связь chatThemes -> character (ID=$targetId)"
                }
                "room" -> if (targetId <= 0L || targetId !in roomSet) {
                    errors += "Нарушена связь chatThemes -> room (ID=$targetId)"
                }
                else -> errors += "Неизвестный тип цели темы чата: «$targetType»"
            }
        }

        checkRequiredRefs("repetitionHistory", "characters", input.repetitionCharRefs, charSet)
        checkRequiredRefs("repetitionHistory", "chatBranches", input.repetitionBranchRefs, branchSet, allowZero = true)
        checkNullableRefs("repetitionHistory", "chatHistory", input.repetitionEntryRefs, chatSet)

        checkRequiredRefs("characterGoals", "characters", input.goalCharRefs, charSet)
        if (goalSet.isNotEmpty()) {
            for (depId in input.goalDependencyRefs) {
                if (depId <= 0L || depId !in goalSet) {
                    errors += "Нарушена связь characterGoals.dependencyGoalIdsCsv (ID=$depId)"
                }
            }
        }
        if (!input.goalMetricBoundsValid) {
            errors += "Некорректный диапазон важности, срочности или прогресса в разделе characterGoals"
        }

        checkRequiredRefs("characterDevelopmentProfiles", "characters", input.devProfileCharRefs, charSet)
        checkRequiredRefs("characterBeliefs", "characters", input.devBeliefCharRefs, charSet)
        checkRequiredRefs("characterBeliefs", "chatBranches", input.devBeliefBranchRefs, branchSet, allowZero = true)
        checkRequiredRefs("characterValues", "characters", input.devValueCharRefs, charSet)
        checkRequiredRefs("characterValues", "chatBranches", input.devValueBranchRefs, branchSet, allowZero = true)
        checkRequiredRefs("characterHabits", "characters", input.devHabitCharRefs, charSet)
        checkRequiredRefs("characterHabits", "chatBranches", input.devHabitBranchRefs, branchSet, allowZero = true)
        checkRequiredRefs("characterSkills", "characters", input.devSkillCharRefs, charSet)
        checkRequiredRefs("characterSkills", "chatBranches", input.devSkillBranchRefs, branchSet, allowZero = true)
        checkRequiredRefs("characterInternalConflicts", "characters", input.devConflictCharRefs, charSet)
        checkRequiredRefs("characterInternalConflicts", "chatBranches", input.devConflictBranchRefs, branchSet, allowZero = true)
        checkRequiredRefs("characterDevelopmentEvents", "characters", input.devEventCharRefs, charSet)
        checkRequiredRefs("characterDevelopmentEvents", "chatBranches", input.devEventBranchRefs, branchSet, allowZero = true)
        checkNullableRefs("characterDevelopmentEvents", "chatHistory", input.devEventEntryRefs, chatSet)
        checkRequiredRefs("characterDevelopmentHistory", "characters", input.devHistoryCharRefs, charSet)
        checkRequiredRefs("characterDevelopmentHistory", "chatBranches", input.devHistoryBranchRefs, branchSet, allowZero = true)
        checkNullableRefs("characterDevelopmentHistory", "chatHistory", input.devHistoryEntryRefs, chatSet)
        checkRequiredRefs("characterDevelopmentProposals", "characters", input.devProposalCharRefs, charSet)
        checkRequiredRefs("characterDevelopmentProposals", "chatBranches", input.devProposalBranchRefs, branchSet, allowZero = true)
        checkNullableRefs("characterDevelopmentProposals", "chatHistory", input.devProposalEntryRefs, chatSet)
        if (!input.devMetricBoundsValid) {
            errors += "Некорректный диапазон метрик в разделах развития персонажа"
        }

        return BackupValidationResult(
            isValid = errors.isEmpty(),
            errors = errors.distinct().take(12)
        )
    }
}

/**
 * Deterministic normalized keys used by [BackupRestoreMode.SKIP_DUPLICATES]
 * so repeated restores of the same archive remain idempotent without schema changes.
 */
object BackupEntityKeys {
    private fun norm(s: String?): String = s.orEmpty().trim().lowercase()

    fun world(name: String, createdAt: Long) = "${norm(name)}|$createdAt"
    fun room(name: String, createdAt: Long) = "${norm(name)}|$createdAt"
    fun persona(name: String, createdAt: Long) = "${norm(name)}|$createdAt"
    fun character(name: String, createdAt: Long) = "${norm(name)}|$createdAt"
    fun lore(title: String, createdAt: Long) = "${norm(title)}|$createdAt"
    fun loreLink(srcId: Long, dstId: Long, linkType: String) = "$srcId|$dstId|${norm(linkType)}"
    fun relationship(charId: Long, relatedCharId: Long, type: String) = "$charId|$relatedCharId|${norm(type)}"
    fun relationshipDirected(
        charId: Long,
        targetType: String,
        relatedCharId: Long,
        targetPersonaId: Long?,
        type: String
    ) = "$charId|${norm(targetType)}|$relatedCharId|${targetPersonaId ?: -1}|${norm(type)}"
    fun branch(charId: Long, name: String, createdAt: Long) = "$charId|${norm(name)}|$createdAt"
    fun chat(charId: Long, branchId: Long, timestamp: Long, userMessage: String) =
        "$charId|$branchId|$timestamp|${norm(userMessage).take(120)}"
    fun version(entryId: Long, versionNumber: Int) = "$entryId|$versionNumber"
    fun archive(charId: Long, title: String, createdAt: Long) = "$charId|${norm(title)}|$createdAt"
    fun roomMsg(roomId: Long, senderType: String, timestamp: Long, content: String) =
        "$roomId|${norm(senderType)}|$timestamp|${norm(content).take(120)}"
    fun memory(charId: Long?, roomId: Long?, content: String, createdAt: Long) =
        "${charId ?: -1}|${roomId ?: -1}|$createdAt|${norm(content).take(120)}"
    fun trigger(charId: Long?, word: String, action: String) =
        "${charId ?: -1}|${norm(word)}|${norm(action)}"
    fun theme(targetType: String, targetId: Long) = "${norm(targetType)}|$targetId"
    fun repetition(charId: Long, branchId: Long, entryId: Long?, createdAt: Long) =
        "$charId|$branchId|${entryId ?: -1}|$createdAt"
    fun goal(charId: Long, title: String, createdAt: Long) =
        "$charId|${norm(title).take(120)}|$createdAt"
}
