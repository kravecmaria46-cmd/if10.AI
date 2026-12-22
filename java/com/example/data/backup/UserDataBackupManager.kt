package com.example.data.backup

import androidx.room.withTransaction
import com.example.data.ai.NarrativeSettings
import com.example.data.ai.RelationshipEngine
import com.example.data.local.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class BackupSettingsSnapshot(
    val appLanguage: String,
    val nsfwEnabled: Boolean,
    val autoMemoryEnabled: Boolean,
    val memoryContextLimit: Int,
    val emotionEngineEnabled: Boolean,
    val narrativeSettings: NarrativeSettings
)

/**
 * Exports and atomically restores user-authored IF10.ai data using existing Room DAOs.
 *
 * Strictly excludes API keys, provider configs/routes tied to Keystore credentials,
 * password hashes, salts, usage telemetry, local binary models, and internal PNG paths.
 *
 * All writes during restore execute inside a single [AppDatabase.withTransaction] block,
 * and complete structural + referential + ownership validation runs strictly BEFORE any write.
 */
class UserDataBackupManager(
    private val db: AppDatabase
) {

    suspend fun exportToJson(
        userId: Long,
        settings: BackupSettingsSnapshot,
        ownerUsername: String? = null
    ): Pair<String, UserBackupSummary> = withContext(Dispatchers.IO) {
        val user = db.userDao().getById(userId)
        val personas = db.personaDao().observeAll(userId).first()
        val worlds = db.worldDao().observeAll(userId).first()
        val rooms = db.roomDao().observeAll(userId).first()
        val characters = db.characterDao().getAllForUser(userId)
        val relationships = db.relationshipDao().getAllForUser(userId)
        val emotions = db.emotionDao().getAllForUser(userId)
        val memories = db.memoryDao().getAllForUser(userId)
        val loreEntries = db.loreDao().getAll(userId)
        val loreLinks = db.loreLinkDao().getAllForUser(userId)
        val branches = db.chatBranchDao().getAllForUser(userId)
        val chatHistory = db.chatDao().getAllForUser(userId)
        val responseVersions = db.responseVersionDao().getAllForUser(userId)
        val savedArchives = db.chatDao().getAllArchivesForUser(userId)
        val roomMessages = db.roomChatDao().getAllForUser(userId)
        val triggers = db.chatTriggerDao().getAllForUser(userId)
        val themes = db.chatThemeDao().getAllForUser(userId)
        val homeCustomization = db.homeCustomizationDao().get(userId)
        val repetitionHistory = db.repetitionHistoryDao().getAllForUser(userId)
        val characterGoals = db.goalDao().getAllForUser(userId)

        val effectiveUsername = ownerUsername ?: user?.username
        val root = JSONObject()
            .put("format", BackupSecretGuard.FORMAT_NAME)
            .put("version", BackupSecretGuard.FORMAT_VERSION)
            .put("exportedAt", System.currentTimeMillis())

        if (!effectiveUsername.isNullOrBlank()) {
            root.put("ownerHintHash", BackupSecretGuard.computeOwnerHintHash(effectiveUsername))
        }

        if (user != null) {
            // Safe display-only profile snapshot (NEVER passwordHash, passwordSalt, polzaApiKey, or raw username)
            root.put(
                "profile",
                JSONObject()
                    .put("displayName", user.displayName)
                    .put("bio", user.bio)
                    .putOpt("avatar", user.avatar)
            )
        }

        root.put(
            "settings",
            JSONObject()
                .put("appLanguage", settings.appLanguage)
                .put("nsfwEnabled", settings.nsfwEnabled)
                .put("autoMemoryEnabled", settings.autoMemoryEnabled)
                .put("memoryContextLimit", settings.memoryContextLimit)
                .put("emotionEngineEnabled", settings.emotionEngineEnabled)
                .put("narrativeSettingsJson", settings.narrativeSettings.encode())
        )

        homeCustomization?.let { hc ->
            root.put("homeCustomization", homeCustomizationToJson(hc))
        }

        root
            .put("personas", JSONArray().apply { personas.forEach { put(personaToJson(it)) } })
            .put("worlds", JSONArray().apply { worlds.forEach { put(worldToJson(it)) } })
            .put("rooms", JSONArray().apply { rooms.forEach { put(roomToJson(it)) } })
            .put("characters", JSONArray().apply { characters.forEach { put(characterToJson(it)) } })
            .put("characterRelationships", JSONArray().apply { relationships.forEach { put(relationshipToJson(it)) } })
            .put("characterEmotions", JSONArray().apply { emotions.forEach { put(emotionToJson(it)) } })
            .put("memories", JSONArray().apply { memories.forEach { put(memoryToJson(it)) } })
            .put("loreEntries", JSONArray().apply { loreEntries.forEach { put(loreToJson(it)) } })
            .put("loreLinks", JSONArray().apply { loreLinks.forEach { put(loreLinkToJson(it)) } })
            .put("chatBranches", JSONArray().apply { branches.forEach { put(branchToJson(it)) } })
            .put("chatHistory", JSONArray().apply { chatHistory.forEach { put(chatToJson(it)) } })
            .put("responseVersions", JSONArray().apply { responseVersions.forEach { put(versionToJson(it)) } })
            .put("savedChatArchives", JSONArray().apply { savedArchives.forEach { put(archiveToJson(it)) } })
            .put("roomMessages", JSONArray().apply { roomMessages.forEach { put(roomMsgToJson(it)) } })
            .put("chatTriggers", JSONArray().apply { triggers.forEach { put(triggerToJson(it)) } })
            .put("chatThemes", JSONArray().apply { themes.forEach { put(themeToJson(it)) } })
            .put("repetitionHistory", JSONArray().apply { repetitionHistory.forEach { put(repetitionToJson(it)) } })
            .put("characterGoals", JSONArray().apply { characterGoals.forEach { put(goalToJson(it)) } })

        val devExport = CharacterDevelopmentBackupHelper.exportIntoRoot(db, userId, root)

        val allKeys = mutableListOf<String>()
        collectJsonKeys(root, allKeys)
        BackupSecretGuard.assertSafeExportKeys(allKeys)

        val summary = UserBackupSummary(
            formatVersion = BackupSecretGuard.FORMAT_VERSION,
            personasCount = personas.size,
            worldsCount = worlds.size,
            roomsCount = rooms.size,
            charactersCount = characters.size,
            memoriesCount = memories.size,
            loreEntriesCount = loreEntries.size,
            chatBranchesCount = branches.size,
            chatMessagesCount = chatHistory.size,
            responseVersionsCount = responseVersions.size,
            roomMessagesCount = roomMessages.size,
            triggersCount = triggers.size,
            themesCount = themes.size,
            relationshipsCount = relationships.size,
            emotionsCount = emotions.size,
            savedArchivesCount = savedArchives.size,
            loreLinksCount = loreLinks.size,
            repetitionHistoryCount = repetitionHistory.size,
            goalsCount = characterGoals.size,
            developmentProfilesCount = devExport.profilesCount,
            developmentItemsCount = devExport.itemsCount,
            homeCustomizationRestored = homeCustomization != null
        )
        root.toString(2) to summary
    }

    suspend fun restoreFromJson(
        targetUserId: Long,
        rawJson: String,
        mode: BackupRestoreMode = BackupRestoreMode.SKIP_DUPLICATES,
        targetUsername: String? = null,
        allowCrossAccount: Boolean = false,
        applySettings: (BackupSettingsSnapshot) -> Unit
    ): UserBackupSummary = withContext(Dispatchers.IO) {
        if (rawJson.isBlank()) {
            throw IllegalArgumentException("Файл резервной копии пуст")
        }

        val root = try {
            JSONObject(rawJson)
        } catch (e: Exception) {
            throw IllegalArgumentException("Некорректный формат JSON резервной копии: ${e.message ?: "синтаксическая ошибка"}")
        }

        // Strict pre-write validation: format, version, forbidden keys, IDs, required fields, cross-entity links, ownership.
        val allFieldNames = mutableListOf<String>()
        collectJsonKeys(root, allFieldNames)

        val effectiveTargetUsername = targetUsername ?: db.userDao().getById(targetUserId)?.username
        val validationInput = buildValidationInput(
            root = root,
            allFieldNames = allFieldNames,
            targetUsername = effectiveTargetUsername,
            allowCrossAccount = allowCrossAccount
        )
        val validation = UserBackupValidator.validate(validationInput)
        if (!validation.isValid) {
            throw IllegalArgumentException(
                "Проверка резервной копии не пройдена:\n• " + validation.errors.joinToString("\n• ")
            )
        }

        val version = root.optInt("version", 0)
        val settingsToApply: BackupSettingsSnapshot? = root.optJSONObject("settings")?.let { s ->
            BackupSettingsSnapshot(
                appLanguage = s.optString("appLanguage", "ru"),
                nsfwEnabled = s.optBoolean("nsfwEnabled", false),
                autoMemoryEnabled = s.optBoolean("autoMemoryEnabled", true),
                memoryContextLimit = s.optInt("memoryContextLimit", 8).coerceIn(2, 24),
                emotionEngineEnabled = s.optBoolean("emotionEngineEnabled", true),
                narrativeSettings = NarrativeSettings.decode(s.optNullableString("narrativeSettingsJson"))
            )
        }

        // Parse JSON arrays into strongly-typed intermediate records BEFORE entering transaction
        // so any malformed JSON field aborts cleanly with zero DB mutations.
        val worldObjs = root.optJSONArray("worlds").objects()
        val roomObjs = root.optJSONArray("rooms").objects()
        val personaObjs = root.optJSONArray("personas").objects()
        val charObjs = root.optJSONArray("characters").objects()
        val relObjs = root.optJSONArray("characterRelationships").objects()
        val emotionObjs = root.optJSONArray("characterEmotions").objects()
        val loreObjs = root.optJSONArray("loreEntries").objects()
        val loreLinkObjs = root.optJSONArray("loreLinks").objects()
        val branchObjs = root.optJSONArray("chatBranches").objects()
        val chatObjs = root.optJSONArray("chatHistory").objects()
        val versionObjs = root.optJSONArray("responseVersions").objects()
        val archiveObjs = root.optJSONArray("savedChatArchives").objects()
        val memoryObjs = root.optJSONArray("memories").objects()
        val roomMsgObjs = root.optJSONArray("roomMessages").objects()
        val triggerObjs = root.optJSONArray("chatTriggers").objects()
        val themeObjs = root.optJSONArray("chatThemes").objects()
        val repetitionObjs = root.optJSONArray("repetitionHistory").objects()
        val goalObjs = root.optJSONArray("characterGoals").objects()
        val homeObj = root.optJSONObject("homeCustomization")
        val profileObj = root.optJSONObject("profile")

        // Atomic Room transaction: ANY failure rolls back ALL inserts/updates/deletes.
        val summary = db.withTransaction {
            if (mode == BackupRestoreMode.REPLACE_EXISTING) {
                clearTargetUserContent(targetUserId)
            }

            val skipDupes = mode == BackupRestoreMode.SKIP_DUPLICATES
            var skippedCount = 0

            val existingWorlds = if (skipDupes) {
                db.worldDao().observeAll(targetUserId).first()
                    .associateByTo(mutableMapOf()) { BackupEntityKeys.world(it.name, it.createdAt) }
            } else mutableMapOf()
            val existingRooms = if (skipDupes) {
                db.roomDao().observeAll(targetUserId).first()
                    .associateByTo(mutableMapOf()) { BackupEntityKeys.room(it.name, it.createdAt) }
            } else mutableMapOf()
            val existingPersonas = if (skipDupes) {
                db.personaDao().observeAll(targetUserId).first()
                    .associateByTo(mutableMapOf()) { BackupEntityKeys.persona(it.name, it.createdAt) }
            } else mutableMapOf()
            val existingChars = if (skipDupes) {
                db.characterDao().getAllForUser(targetUserId)
                    .associateByTo(mutableMapOf()) { BackupEntityKeys.character(it.name, it.createdAt) }
            } else mutableMapOf()
            val existingRels = if (skipDupes) {
                db.relationshipDao().getAllForUser(targetUserId)
                    .mapTo(mutableSetOf()) {
                        BackupEntityKeys.relationshipDirected(
                            it.characterId,
                            it.targetType,
                            it.relatedCharacterId,
                            it.targetPersonaId,
                            it.relationshipType
                        )
                    }
            } else mutableSetOf()
            val existingEmotions = if (skipDupes) {
                db.emotionDao().getAllForUser(targetUserId)
                    .mapTo(mutableSetOf()) { it.characterId }
            } else mutableSetOf()
            val existingLore = if (skipDupes) {
                db.loreDao().getAll(targetUserId)
                    .associateByTo(mutableMapOf()) { BackupEntityKeys.lore(it.title, it.createdAt) }
            } else mutableMapOf()
            val existingLoreLinks = if (skipDupes) {
                db.loreLinkDao().getAllForUser(targetUserId)
                    .mapTo(mutableSetOf()) { BackupEntityKeys.loreLink(it.sourceLoreId, it.targetLoreId, it.linkType) }
            } else mutableSetOf()
            val existingBranches = if (skipDupes) {
                db.chatBranchDao().getAllForUser(targetUserId)
                    .associateByTo(mutableMapOf()) { BackupEntityKeys.branch(it.characterId, it.name, it.createdAt) }
            } else mutableMapOf()
            val existingChats = if (skipDupes) {
                db.chatDao().getAllForUser(targetUserId)
                    .associateByTo(mutableMapOf()) { BackupEntityKeys.chat(it.characterId, it.branchId, it.timestamp, it.userMessage) }
            } else mutableMapOf()
            val existingVersions = if (skipDupes) {
                db.responseVersionDao().getAllForUser(targetUserId)
                    .mapTo(mutableSetOf()) { BackupEntityKeys.version(it.entryId, it.versionNumber) }
            } else mutableSetOf()
            val existingArchives = if (skipDupes) {
                db.chatDao().getAllArchivesForUser(targetUserId)
                    .mapTo(mutableSetOf()) { BackupEntityKeys.archive(it.characterId, it.title, it.createdAt) }
            } else mutableSetOf()
            val existingRoomMsgs = if (skipDupes) {
                db.roomChatDao().getAllForUser(targetUserId)
                    .mapTo(mutableSetOf()) { BackupEntityKeys.roomMsg(it.roomId, it.senderType, it.timestamp, it.content) }
            } else mutableSetOf()
            val existingMemories = if (skipDupes) {
                db.memoryDao().getAllForUser(targetUserId)
                    .associateByTo(mutableMapOf()) { BackupEntityKeys.memory(it.characterId, it.roomId, it.content, it.createdAt) }
            } else mutableMapOf()
            val existingTriggers = if (skipDupes) {
                db.chatTriggerDao().getAllForUser(targetUserId)
                    .mapTo(mutableSetOf()) { BackupEntityKeys.trigger(it.characterId, it.word, it.action) }
            } else mutableSetOf()
            val existingThemes = if (skipDupes) {
                db.chatThemeDao().getAllForUser(targetUserId)
                    .mapTo(mutableSetOf()) { BackupEntityKeys.theme(it.targetType, it.targetId) }
            } else mutableSetOf()
            val existingReps = if (skipDupes) {
                db.repetitionHistoryDao().getAllForUser(targetUserId)
                    .mapTo(mutableSetOf()) { BackupEntityKeys.repetition(it.characterId, it.branchId, it.entryId, it.createdAt) }
            } else mutableSetOf()
            val existingGoals = if (skipDupes) {
                db.goalDao().getAllForUser(targetUserId)
                    .associateByTo(mutableMapOf()) { BackupEntityKeys.goal(it.characterId, it.title, it.createdAt) }
            } else mutableMapOf()

            val worldMap = mutableMapOf<Long, Long>()
            val roomMap = mutableMapOf<Long, Long>()
            val personaMap = mutableMapOf<Long, Long>()
            val charMap = mutableMapOf<Long, Long>()
            val loreMap = mutableMapOf<Long, Long>()
            val branchMap = mutableMapOf<Long, Long>(0L to 0L)
            val entryMap = mutableMapOf<Long, Long>()
            val memoryMap = mutableMapOf<Long, Long>()
            val goalMap = mutableMapOf<Long, Long>()

            // 1. Worlds
            var worldsRestored = 0
            for (obj in worldObjs) {
                val oldId = obj.optLong("id", 0L)
                val entity = worldFromJson(obj, targetUserId)
                val key = BackupEntityKeys.world(entity.name, entity.createdAt)
                val existing = existingWorlds[key]
                val newId = if (skipDupes && existing != null) {
                    skippedCount++
                    existing.id
                } else {
                    val insertedId = db.worldDao().insert(entity)
                    if (skipDupes) existingWorlds[key] = entity.copy(id = insertedId)
                    worldsRestored++
                    insertedId
                }
                if (oldId > 0L) worldMap[oldId] = newId
            }

            // 2. Rooms
            var roomsRestored = 0
            for (obj in roomObjs) {
                val oldId = obj.optLong("id", 0L)
                val entity = roomFromJson(obj, targetUserId, worldMap)
                val key = BackupEntityKeys.room(entity.name, entity.createdAt)
                val existing = existingRooms[key]
                val newId = if (skipDupes && existing != null) {
                    skippedCount++
                    existing.id
                } else {
                    val insertedId = db.roomDao().insert(entity)
                    if (skipDupes) existingRooms[key] = entity.copy(id = insertedId)
                    roomsRestored++
                    insertedId
                }
                if (oldId > 0L) roomMap[oldId] = newId
            }

            // 3. Personas
            var personasRestored = 0
            for (obj in personaObjs) {
                val oldId = obj.optLong("id", 0L)
                val entity = personaFromJson(obj, targetUserId, worldMap)
                val key = BackupEntityKeys.persona(entity.name, entity.createdAt)
                val existing = existingPersonas[key]
                val newId = if (skipDupes && existing != null) {
                    skippedCount++
                    existing.id
                } else {
                    val insertedId = db.personaDao().insert(entity)
                    if (skipDupes) existingPersonas[key] = entity.copy(id = insertedId)
                    personasRestored++
                    insertedId
                }
                if (oldId > 0L) personaMap[oldId] = newId
            }

            // 4. Characters
            var charsRestored = 0
            for (obj in charObjs) {
                val oldId = obj.optLong("id", 0L)
                val entity = characterFromJson(obj, targetUserId, worldMap, roomMap)
                val key = BackupEntityKeys.character(entity.name, entity.createdAt)
                val existing = existingChars[key]
                val newId = if (skipDupes && existing != null) {
                    skippedCount++
                    existing.id
                } else {
                    val insertedId = db.characterDao().insert(entity)
                    if (skipDupes) existingChars[key] = entity.copy(id = insertedId)
                    charsRestored++
                    insertedId
                }
                if (oldId > 0L) charMap[oldId] = newId
            }

            // 5. Character Relationships
            var relsRestored = 0
            for (obj in relObjs) {
                val mappedA = charMap[obj.optLong("characterId", 0L)]
                    ?: throw IllegalStateException("Не найдена связь персонажа ${obj.optLong("characterId")} для relationship")
                val targetType = obj.optString("targetType", RelationshipEngine.TARGET_CHARACTER)
                    .takeIf { it == RelationshipEngine.TARGET_CHARACTER || it == RelationshipEngine.TARGET_PERSONA }
                    ?: RelationshipEngine.TARGET_CHARACTER
                val mappedB: Long
                val mappedPersona: Long?
                if (targetType == RelationshipEngine.TARGET_PERSONA) {
                    mappedB = 0L
                    val rawPid = obj.optNullableLong("targetPersonaId")
                    mappedPersona = rawPid?.let {
                        personaMap[it] ?: throw IllegalStateException("Не найдена связь персоны $it для relationship")
                    }
                } else {
                    mappedB = charMap[obj.optLong("relatedCharacterId", 0L)]
                        ?: throw IllegalStateException("Не найдена связь персонажа ${obj.optLong("relatedCharacterId")} для relationship")
                    mappedPersona = null
                }

                val type = obj.optString("relationshipType", "знакомые")
                val key = BackupEntityKeys.relationshipDirected(mappedA, targetType, mappedB, mappedPersona, type)
                if (skipDupes && key in existingRels) {
                    skippedCount++
                    continue
                }
                val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                val strength = obj.optInt("strength", 5).coerceIn(1, 10)
                val desc = obj.optNullableString("description")
                val entity = if (obj.has("trust") && obj.has("familiarity")) {
                    CharacterRelationshipEntity(
                        userId = targetUserId,
                        characterId = mappedA,
                        relatedCharacterId = mappedB,
                        relationshipType = type,
                        description = desc,
                        strength = strength,
                        createdAt = createdAt,
                        targetType = targetType,
                        targetPersonaId = mappedPersona,
                        trust = obj.optInt("trust", 50).coerceIn(0, 100),
                        respect = obj.optInt("respect", 50).coerceIn(0, 100),
                        affection = obj.optInt("affection", 35).coerceIn(0, 100),
                        liking = obj.optInt("liking", 45).coerceIn(0, 100),
                        romanticInterest = obj.optInt("romanticInterest", 0).coerceIn(0, 100),
                        irritation = obj.optInt("irritation", 10).coerceIn(0, 100),
                        resentment = obj.optInt("resentment", 0).coerceIn(0, 100),
                        fear = obj.optInt("fear", 0).coerceIn(0, 100),
                        safety = obj.optInt("safety", 50).coerceIn(0, 100),
                        familiarity = obj.optInt("familiarity", 20).coerceIn(0, 100),
                        loyalty = obj.optInt("loyalty", 35).coerceIn(0, 100),
                        dependence = obj.optInt("dependence", 0).coerceIn(0, 100),
                        initialStateJson = obj.optString("initialStateJson", ""),
                        historyJson = obj.optString("historyJson", ""),
                        changeReasons = obj.optString("changeReasons", ""),
                        confidence = obj.optDouble("confidence", 0.5).toFloat().coerceIn(0f, 1f),
                        isManualOverride = obj.optBoolean("isManualOverride", false),
                        appliedEventKeysCsv = obj.optString("appliedEventKeysCsv", ""),
                        lastEventAt = obj.optLong("lastEventAt", 0L),
                        updatedAt = obj.optLong("updatedAt", createdAt)
                    )
                } else {
                    // Legacy v1/v2 upgrade on restore: preserve original type/desc/strength as manual baseline
                    RelationshipEngine.createBaseline(
                        userId = targetUserId,
                        characterId = mappedA,
                        targetType = targetType,
                        relatedCharacterId = mappedB,
                        targetPersonaId = mappedPersona,
                        relationshipType = type,
                        description = desc,
                        strength = strength,
                        isManualOverride = true,
                        nowMs = createdAt
                    )
                }
                db.relationshipDao().insertCharacterRel(entity)
                if (skipDupes) existingRels += key
                relsRestored++
            }

            // 6. Character Emotions
            var emotionsRestored = 0
            for (obj in emotionObjs) {
                val mappedCharId = charMap[obj.optLong("characterId", 0L)]
                    ?: throw IllegalStateException("Не найдена связь персонажа ${obj.optLong("characterId")} для emotion")
                if (skipDupes && mappedCharId in existingEmotions) {
                    skippedCount++
                    continue
                }
                db.emotionDao().upsert(
                    CharacterEmotionEntity(
                        userId = targetUserId,
                        characterId = mappedCharId,
                        moodLabel = obj.optString("moodLabel", "Спокойный"),
                        trust = obj.optInt("trust", 50).coerceIn(0, 100),
                        affection = obj.optInt("affection", 40).coerceIn(0, 100),
                        irritation = obj.optInt("irritation", 10).coerceIn(0, 100),
                        fear = obj.optInt("fear", 10).coerceIn(0, 100),
                        interest = obj.optInt("interest", 60).coerceIn(0, 100),
                        fatigue = obj.optInt("fatigue", 15).coerceIn(0, 100),
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                    )
                )
                if (skipDupes) existingEmotions += mappedCharId
                emotionsRestored++
            }

            // 7. Lore Entries + second-pass parentId remap
            var loreRestored = 0
            val pendingLoreParents = mutableListOf<Pair<Long, Long>>()
            for (obj in loreObjs) {
                val oldId = obj.optLong("id", 0L)
                val oldParentId = obj.optNullableLong("parentId")
                val entity = loreFromJson(obj, targetUserId, charMap, worldMap, roomMap)
                val key = BackupEntityKeys.lore(entity.title, entity.createdAt)
                val existing = existingLore[key]
                val newId = if (skipDupes && existing != null) {
                    skippedCount++
                    existing.id
                } else {
                    val insertedId = db.loreDao().insert(entity)
                    if (skipDupes) existingLore[key] = entity.copy(id = insertedId)
                    if (oldParentId != null && oldParentId > 0L) pendingLoreParents += insertedId to oldParentId
                    loreRestored++
                    insertedId
                }
                if (oldId > 0L) loreMap[oldId] = newId
            }
            for ((newId, oldParentId) in pendingLoreParents) {
                val mappedParent = loreMap[oldParentId] ?: continue
                db.loreDao().getById(newId, targetUserId)?.let { existing ->
                    db.loreDao().update(existing.copy(parentId = mappedParent))
                }
            }

            // 8. Lore Links
            var loreLinksRestored = 0
            for (obj in loreLinkObjs) {
                val mappedSrc = loreMap[obj.optLong("sourceLoreId", 0L)]
                    ?: throw IllegalStateException("Не найдена запись лора ${obj.optLong("sourceLoreId")} для loreLink")
                val mappedDst = loreMap[obj.optLong("targetLoreId", 0L)]
                    ?: throw IllegalStateException("Не найдена запись лора ${obj.optLong("targetLoreId")} для loreLink")
                val linkType = obj.optString("linkType", "related")
                val key = BackupEntityKeys.loreLink(mappedSrc, mappedDst, linkType)
                if (skipDupes && key in existingLoreLinks) {
                    skippedCount++
                    continue
                }
                db.loreLinkDao().insert(
                    LoreLinkEntity(
                        userId = targetUserId,
                        sourceLoreId = mappedSrc,
                        targetLoreId = mappedDst,
                        linkType = linkType,
                        note = obj.optNullableString("note"),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
                if (skipDupes) existingLoreLinks += key
                loreLinksRestored++
            }

            // 9. Chat Branches (parentBranchId + forkedFromEntryId remapped in second pass after chatHistory)
            var branchesRestored = 0
            val pendingBranchLinks = mutableListOf<Triple<Long, Long, Long?>>()
            for (obj in branchObjs) {
                val oldId = obj.optLong("id", 0L)
                val mappedCharId = charMap[obj.optLong("characterId", 0L)]
                    ?: throw IllegalStateException("Не найден персонаж ${obj.optLong("characterId")} для chatBranch")
                val name = obj.optString("name", "Ветка")
                val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                val oldParentBranchId = obj.optLong("parentBranchId", 0L)
                val oldForkEntryId = obj.optNullableLong("forkedFromEntryId")
                val key = BackupEntityKeys.branch(mappedCharId, name, createdAt)
                val existing = existingBranches[key]
                val newId = if (skipDupes && existing != null) {
                    skippedCount++
                    existing.id
                } else {
                    val entity = ChatBranchEntity(
                        userId = targetUserId,
                        characterId = mappedCharId,
                        name = name,
                        parentBranchId = 0L,
                        forkedFromEntryId = null,
                        createdAt = createdAt
                    )
                    val insertedId = db.chatBranchDao().insert(entity)
                    if (skipDupes) existingBranches[key] = entity.copy(id = insertedId)
                    if (oldParentBranchId > 0L || (oldForkEntryId != null && oldForkEntryId > 0L)) {
                        pendingBranchLinks += Triple(insertedId, oldParentBranchId, oldForkEntryId)
                    }
                    branchesRestored++
                    insertedId
                }
                if (oldId > 0L) branchMap[oldId] = newId
            }

            // 10. Chat History
            var chatsRestored = 0
            for (obj in chatObjs) {
                val oldId = obj.optLong("id", 0L)
                val mappedCharId = charMap[obj.optLong("characterId", 0L)]
                    ?: throw IllegalStateException("Не найден персонаж ${obj.optLong("characterId")} для chatHistory")
                val oldBranch = obj.optLong("branchId", 0L)
                val mappedBranch = branchMap[oldBranch]
                    ?: throw IllegalStateException("Не найдена ветка $oldBranch для chatHistory")
                val entity = ChatHistoryEntity(
                    userId = targetUserId,
                    characterId = mappedCharId,
                    personaId = obj.optNullableLong("personaId")?.let { personaMap[it] },
                    userMessage = obj.optString("userMessage", ""),
                    botResponse = obj.optString("botResponse", ""),
                    timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                    branchId = mappedBranch
                )
                val key = BackupEntityKeys.chat(entity.characterId, entity.branchId, entity.timestamp, entity.userMessage)
                val existing = existingChats[key]
                val newId = if (skipDupes && existing != null) {
                    skippedCount++
                    existing.id
                } else {
                    val insertedId = db.chatDao().insert(entity)
                    if (skipDupes) existingChats[key] = entity.copy(id = insertedId)
                    chatsRestored++
                    insertedId
                }
                if (oldId > 0L) entryMap[oldId] = newId
            }

            // 9b. Second-pass remap for branch hierarchy links (parentBranchId + forkedFromEntryId)
            for ((newBranchId, oldParentBranchId, oldForkEntryId) in pendingBranchLinks) {
                val mappedParent = if (oldParentBranchId > 0L) branchMap[oldParentBranchId] ?: 0L else 0L
                val mappedFork = oldForkEntryId?.takeIf { it > 0L }?.let { entryMap[it] }
                if (mappedParent > 0L || mappedFork != null) {
                    db.chatBranchDao().getById(newBranchId, targetUserId)?.let { branch ->
                        db.chatBranchDao().update(
                            branch.copy(
                                parentBranchId = mappedParent,
                                forkedFromEntryId = mappedFork
                            )
                        )
                    }
                }
            }

            // 11. Response Versions
            var versionsRestored = 0
            for (obj in versionObjs) {
                val mappedEntryId = entryMap[obj.optLong("entryId", 0L)]
                    ?: throw IllegalStateException("Не найдено сообщение ${obj.optLong("entryId")} для responseVersion")
                val mappedCharId = charMap[obj.optLong("characterId", 0L)]
                    ?: throw IllegalStateException("Не найден персонаж ${obj.optLong("characterId")} для responseVersion")
                val oldBranch = obj.optLong("branchId", 0L)
                val mappedBranch = branchMap[oldBranch]
                    ?: throw IllegalStateException("Не найдена ветка $oldBranch для responseVersion")
                val versionNumber = obj.optInt("versionNumber", 1).coerceAtLeast(1)
                val key = BackupEntityKeys.version(mappedEntryId, versionNumber)
                if (skipDupes && key in existingVersions) {
                    skippedCount++
                    continue
                }
                db.responseVersionDao().insert(
                    ResponseVersionEntity(
                        entryId = mappedEntryId,
                        userId = targetUserId,
                        characterId = mappedCharId,
                        branchId = mappedBranch,
                        versionNumber = versionNumber,
                        content = obj.optString("content", ""),
                        isActive = obj.optBoolean("isActive", false),
                        repetitionScore = obj.optDouble("repetitionScore", 0.0).toFloat(),
                        modelInfo = obj.optString("modelInfo", ""),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
                if (skipDupes) existingVersions += key
                versionsRestored++
            }

            // 12. Saved Chat Archives
            var archivesRestored = 0
            for (obj in archiveObjs) {
                val mappedCharId = charMap[obj.optLong("characterId", 0L)]
                    ?: throw IllegalStateException("Не найден персонаж ${obj.optLong("characterId")} для savedChatArchive")
                val title = obj.optString("title", "Архив")
                val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                val key = BackupEntityKeys.archive(mappedCharId, title, createdAt)
                if (skipDupes && key in existingArchives) {
                    skippedCount++
                    continue
                }
                db.chatDao().insertArchive(
                    SavedChatArchiveEntity(
                        userId = targetUserId,
                        characterId = mappedCharId,
                        title = title,
                        messagesJson = obj.optString("messagesJson", "[]"),
                        messageCount = obj.optInt("messageCount", 0),
                        preview = obj.optString("preview", ""),
                        createdAt = createdAt
                    )
                )
                if (skipDupes) existingArchives += key
                archivesRestored++
            }

            // 13. Memories + second-pass relatedMemoryIdsCsv remap
            var memoriesRestored = 0
            val pendingMemoryLinks = mutableListOf<Pair<Long, String>>()
            for (obj in memoryObjs) {
                val oldId = obj.optLong("id", 0L)
                val rawRelated = obj.optString("relatedMemoryIdsCsv", "")
                val entity = memoryFromJson(obj, targetUserId, charMap, personaMap, roomMap, entryMap)
                val key = BackupEntityKeys.memory(entity.characterId, entity.roomId, entity.content, entity.createdAt)
                val existing = existingMemories[key]
                val newId = if (skipDupes && existing != null) {
                    skippedCount++
                    existing.id
                } else {
                    val insertedId = db.memoryDao().insert(entity)
                    if (skipDupes) existingMemories[key] = entity.copy(id = insertedId)
                    if (rawRelated.isNotBlank()) pendingMemoryLinks += insertedId to rawRelated
                    memoriesRestored++
                    insertedId
                }
                if (oldId > 0L) memoryMap[oldId] = newId
            }
            for ((newId, rawRelated) in pendingMemoryLinks) {
                val remapped = rawRelated.split(",")
                    .mapNotNull { it.trim().toLongOrNull() }
                    .mapNotNull { memoryMap[it] }
                    .distinct()
                    .joinToString(",")
                if (remapped.isNotEmpty()) {
                    db.memoryDao().getById(newId, targetUserId)?.let { existing ->
                        db.memoryDao().update(existing.copy(relatedMemoryIdsCsv = remapped))
                    }
                }
            }

            // 14. Room Messages
            var roomMsgsRestored = 0
            for (obj in roomMsgObjs) {
                val mappedRoomId = roomMap[obj.optLong("roomId", 0L)]
                    ?: throw IllegalStateException("Не найдена комната ${obj.optLong("roomId")} для roomMessage")
                val senderType = obj.optString("senderType", "user")
                val timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                val content = obj.optString("content", "")
                val key = BackupEntityKeys.roomMsg(mappedRoomId, senderType, timestamp, content)
                if (skipDupes && key in existingRoomMsgs) {
                    skippedCount++
                    continue
                }
                db.roomChatDao().insert(
                    RoomChatMessageEntity(
                        roomId = mappedRoomId,
                        userId = targetUserId,
                        characterId = obj.optNullableLong("characterId")?.let { charMap[it] },
                        senderType = senderType,
                        senderName = obj.optString("senderName", ""),
                        avatar = obj.optNullableString("avatar"),
                        content = content,
                        timestamp = timestamp
                    )
                )
                if (skipDupes) existingRoomMsgs += key
                roomMsgsRestored++
            }

            // 15. Chat Triggers
            var triggersRestored = 0
            for (obj in triggerObjs) {
                val word = obj.optString("word", "").trim()
                val action = obj.optString("action", "block")
                val mappedCharId = obj.optNullableLong("characterId")?.let { charMap[it] }
                val key = BackupEntityKeys.trigger(mappedCharId, word, action)
                if (skipDupes && key in existingTriggers) {
                    skippedCount++
                    continue
                }
                db.chatTriggerDao().insert(
                    ChatTriggerEntity(
                        userId = targetUserId,
                        characterId = mappedCharId,
                        word = word,
                        action = action,
                        replacement = obj.optString("replacement", "***"),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
                if (skipDupes) existingTriggers += key
                triggersRestored++
            }

            // 16. Chat Themes
            var themesRestored = 0
            for (obj in themeObjs) {
                val targetType = obj.optString("targetType", "character")
                val oldTargetId = obj.optLong("targetId", 0L)
                val mappedTargetId = when (targetType) {
                    "character" -> charMap[oldTargetId]
                    "room" -> roomMap[oldTargetId]
                    else -> null
                } ?: throw IllegalStateException("Не найдена цель $targetType:$oldTargetId для chatTheme")
                val key = BackupEntityKeys.theme(targetType, mappedTargetId)
                if (skipDupes && key in existingThemes) {
                    skippedCount++
                    continue
                }
                db.chatThemeDao().insert(
                    ChatThemeEntity(
                        userId = targetUserId,
                        targetType = targetType,
                        targetId = mappedTargetId,
                        chatBgHex = obj.optNullableString("chatBgHex"),
                        chatBgImage = obj.optNullableString("chatBgImage"),
                        bgOverlayAlpha = obj.optDouble("bgOverlayAlpha", 0.45).toFloat(),
                        botBubbleBgHex = obj.optNullableString("botBubbleBgHex"),
                        botTextHex = obj.optNullableString("botTextHex"),
                        userBubbleBgHex = obj.optNullableString("userBubbleBgHex"),
                        userTextHex = obj.optNullableString("userTextHex"),
                        updatedAt = System.currentTimeMillis(),
                        fontSizeSp = obj.optDouble("fontSizeSp", 15.0).toFloat()
                    )
                )
                if (skipDupes) existingThemes += key
                themesRestored++
            }

            // 17. Repetition History
            var repetitionRestored = 0
            for (obj in repetitionObjs) {
                val mappedCharId = charMap[obj.optLong("characterId", 0L)]
                    ?: throw IllegalStateException("Не найден персонаж ${obj.optLong("characterId")} для repetitionHistory")
                val oldBranch = obj.optLong("branchId", 0L)
                val mappedBranch = branchMap[oldBranch]
                    ?: throw IllegalStateException("Не найдена ветка $oldBranch для repetitionHistory")
                val mappedEntry = obj.optNullableLong("entryId")?.let { entryMap[it] }
                val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                val key = BackupEntityKeys.repetition(mappedCharId, mappedBranch, mappedEntry, createdAt)
                if (skipDupes && key in existingReps) {
                    skippedCount++
                    continue
                }
                db.repetitionHistoryDao().insert(
                    RepetitionHistoryEntity(
                        userId = targetUserId,
                        characterId = mappedCharId,
                        branchId = mappedBranch,
                        entryId = mappedEntry,
                        responseText = obj.optString("responseText", ""),
                        sentencesJson = obj.optString("sentencesJson", "[]"),
                        actionsJson = obj.optString("actionsJson", "[]"),
                        emotionsJson = obj.optString("emotionsJson", "[]"),
                        openingsJson = obj.optString("openingsJson", "[]"),
                        createdAt = createdAt
                    )
                )
                if (skipDupes) existingReps += key
                repetitionRestored++
            }

            // 17b. Autonomous Character Goals + dependency ID remap
            var goalsRestored = 0
            val pendingGoalDeps = mutableListOf<Pair<Long, String>>()
            for (obj in goalObjs) {
                val oldId = obj.optLong("id", 0L)
                val mappedCharId = charMap[obj.optLong("characterId", 0L)]
                    ?: throw IllegalStateException("Не найден персонаж ${obj.optLong("characterId")} для characterGoals")
                val rawDeps = obj.optString("dependencyGoalIdsCsv", "")
                val entity = goalFromJson(obj, targetUserId, mappedCharId)
                val key = BackupEntityKeys.goal(entity.characterId, entity.title, entity.createdAt)
                val existing = existingGoals[key]
                val newId = if (skipDupes && existing != null) {
                    skippedCount++
                    existing.id
                } else {
                    val insertedId = db.goalDao().insert(entity)
                    if (skipDupes) existingGoals[key] = entity.copy(id = insertedId)
                    if (rawDeps.isNotBlank()) pendingGoalDeps += insertedId to rawDeps
                    goalsRestored++
                    insertedId
                }
                if (oldId > 0L) goalMap[oldId] = newId
            }
            for ((newId, rawDeps) in pendingGoalDeps) {
                val remapped = rawDeps.split(",")
                    .mapNotNull { it.trim().toLongOrNull() }
                    .mapNotNull { goalMap[it] }
                    .distinct()
                    .joinToString(",")
                if (remapped.isNotEmpty()) {
                    db.goalDao().getById(newId, targetUserId)?.let { existing ->
                        db.goalDao().update(existing.copy(dependencyGoalIdsCsv = remapped))
                    }
                }
            }

            // 17c. Character Development (all 9 tables, remapped IDs)
            val devRestored = CharacterDevelopmentBackupHelper.restoreFromRoot(
                db = db,
                root = root,
                targetUserId = targetUserId,
                skipDupes = skipDupes,
                charMap = charMap,
                branchMap = branchMap,
                entryMap = entryMap
            )
            skippedCount += devRestored.skippedCount

            // 18. Home Customization
            var homeRestored = false
            if (homeObj != null) {
                val existingHome = if (skipDupes) db.homeCustomizationDao().get(targetUserId) else null
                if (!skipDupes || existingHome == null) {
                    db.homeCustomizationDao().upsert(homeCustomizationFromJson(homeObj, targetUserId))
                    homeRestored = true
                } else {
                    skippedCount++
                }
            }

            // Safe display-only profile metadata restore (never touches passwordHash/passwordSalt/polzaApiKey/username)
            if (profileObj != null && mode == BackupRestoreMode.REPLACE_EXISTING) {
                db.userDao().getById(targetUserId)?.let { current ->
                    val newDisplay = profileObj.optNullableString("displayName") ?: current.displayName
                    val newBio = if (profileObj.has("bio") && !profileObj.isNull("bio")) profileObj.optString("bio", current.bio) else current.bio
                    val newAvatar = if (profileObj.has("avatar")) profileObj.optNullableString("avatar") else current.avatar
                    db.userDao().update(
                        current.copy(
                            displayName = newDisplay,
                            bio = newBio,
                            avatar = newAvatar,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }

            UserBackupSummary(
                formatVersion = version,
                personasCount = personasRestored,
                worldsCount = worldsRestored,
                roomsCount = roomsRestored,
                charactersCount = charsRestored,
                memoriesCount = memoriesRestored,
                loreEntriesCount = loreRestored,
                chatBranchesCount = branchesRestored,
                chatMessagesCount = chatsRestored,
                responseVersionsCount = versionsRestored,
                roomMessagesCount = roomMsgsRestored,
                triggersCount = triggersRestored,
                themesCount = themesRestored,
                relationshipsCount = relsRestored,
                emotionsCount = emotionsRestored,
                savedArchivesCount = archivesRestored,
                loreLinksCount = loreLinksRestored,
                repetitionHistoryCount = repetitionRestored,
                goalsCount = goalsRestored,
                developmentProfilesCount = devRestored.profilesCount,
                developmentItemsCount = devRestored.itemsCount,
                homeCustomizationRestored = homeRestored,
                skippedDuplicatesCount = skippedCount,
                restoreMode = mode
            )
        }

        // Settings are applied ONLY after the Room transaction has committed successfully.
        settingsToApply?.let(applySettings)

        summary
    }

    private suspend fun clearTargetUserContent(userId: Long) {
        // Delete child/dependent records first. NEVER touches users, llm_providers, llm_task_routes,
        // image_provider_configs, voice_provider_configs, local_models, or SecureKeyStore.
        db.repetitionHistoryDao().deleteAllForUser(userId)
        db.consistencySnapshotDao().deleteAllForUser(userId)
        db.responseVersionDao().deleteAllForUser(userId)
        db.chatDao().deleteAllForUser(userId)
        db.chatDao().deleteAllArchivesForUser(userId)
        db.chatBranchDao().deleteAllForUser(userId)
        db.roomChatDao().deleteAllForUser(userId)
        db.memoryDao().deleteAllForUser(userId)
        db.loreLinkDao().deleteAllForUser(userId)
        db.loreDao().deleteAllForUser(userId)
        db.chatTriggerDao().deleteAllForUser(userId)
        db.chatThemeDao().deleteAllForUser(userId)
        db.emotionDao().deleteAllForUser(userId)
        db.goalDao().deleteAllForUser(userId)
        CharacterDevelopmentBackupHelper.clearTargetUser(db, userId)
        db.relationshipDao().deleteAllCharRelsForUser(userId)
        db.characterDao().deleteAllForUser(userId)
        db.personaDao().deleteAllForUser(userId)
        db.roomDao().deleteAllForUser(userId)
        db.worldDao().deleteAllForUser(userId)
        db.homeCustomizationDao().deleteForUser(userId)
    }

    private fun buildValidationInput(
        root: JSONObject,
        allFieldNames: Collection<String>,
        targetUsername: String?,
        allowCrossAccount: Boolean
    ): BackupValidationInput {
        val worlds = root.optJSONArray("worlds").objects()
        val rooms = root.optJSONArray("rooms").objects()
        val personas = root.optJSONArray("personas").objects()
        val characters = root.optJSONArray("characters").objects()
        val relationships = root.optJSONArray("characterRelationships").objects()
        val emotions = root.optJSONArray("characterEmotions").objects()
        val loreEntries = root.optJSONArray("loreEntries").objects()
        val loreLinks = root.optJSONArray("loreLinks").objects()
        val branches = root.optJSONArray("chatBranches").objects()
        val chats = root.optJSONArray("chatHistory").objects()
        val versions = root.optJSONArray("responseVersions").objects()
        val archives = root.optJSONArray("savedChatArchives").objects()
        val memories = root.optJSONArray("memories").objects()
        val roomMsgs = root.optJSONArray("roomMessages").objects()
        val triggers = root.optJSONArray("chatTriggers").objects()
        val themes = root.optJSONArray("chatThemes").objects()
        val repetitions = root.optJSONArray("repetitionHistory").objects()
        val goals = root.optJSONArray("characterGoals").objects()
        val devRefs = CharacterDevelopmentBackupHelper.populateValidationRefs(root)

        val requiredFields = buildList {
            worlds.forEach { add("worlds" to it.optString("name", "")) }
            rooms.forEach { add("rooms" to it.optString("name", "")) }
            personas.forEach { add("personas" to it.optString("name", "")) }
            characters.forEach { add("characters" to it.optString("name", "")) }
            loreEntries.forEach { add("loreEntries" to it.optString("title", "")) }
            branches.forEach { add("chatBranches" to it.optString("name", "")) }
            archives.forEach { add("savedChatArchives" to it.optString("title", "")) }
            goals.forEach { add("characterGoals" to it.optString("title", "")) }
        }

        val versionNumbersByEntry = mutableMapOf<Long, MutableList<Int>>()
        versions.forEach { v ->
            val eId = v.optLong("entryId", -1L)
            val vNum = v.optInt("versionNumber", 0)
            versionNumbersByEntry.getOrPut(eId) { mutableListOf() }.add(vNum)
        }

        val memoryRelatedRefs = memories.flatMap { m ->
            m.optString("relatedMemoryIdsCsv", "")
                .split(",")
                .mapNotNull { it.trim().takeIf(String::isNotEmpty)?.toLongOrNull() }
        }

        return BackupValidationInput(
            format = root.optString("format", ""),
            version = root.optInt("version", 0),
            allFieldNames = allFieldNames,
            ownerHintHash = root.optNullableString("ownerHintHash"),
            targetUsername = targetUsername,
            allowCrossAccount = allowCrossAccount,
            worldIds = worlds.map { it.optLong("id", 0L) },
            roomIds = rooms.map { it.optLong("id", 0L) },
            personaIds = personas.map { it.optLong("id", 0L) },
            characterIds = characters.map { it.optLong("id", 0L) },
            loreIds = loreEntries.map { it.optLong("id", 0L) },
            branchIds = branches.map { it.optLong("id", 0L) },
            chatIds = chats.map { it.optLong("id", 0L) },
            memoryIds = memories.map { it.optLong("id", 0L) },
            requiredFields = requiredFields,
            roomWorldRefs = rooms.map { it.optNullableLong("worldId") },
            personaWorldRefs = personas.map { it.optNullableLong("worldId") },
            characterWorldRefs = characters.map { it.optNullableLong("worldId") },
            characterRoomRefs = characters.map { it.optNullableLong("roomId") },
            relationshipRefs = relationships
                .filter { it.optString("targetType", RelationshipEngine.TARGET_CHARACTER) != RelationshipEngine.TARGET_PERSONA }
                .map { it.optLong("characterId", -1L) to it.optLong("relatedCharacterId", -1L) },
            personaRelationshipRefs = relationships
                .filter { it.optString("targetType", RelationshipEngine.TARGET_CHARACTER) == RelationshipEngine.TARGET_PERSONA }
                .map { it.optLong("characterId", -1L) to it.optNullableLong("targetPersonaId") },
            relationshipMetricBoundsValid = relationships.all { r ->
                val metricKeys = listOf(
                    "trust", "respect", "affection", "liking", "romanticInterest",
                    "irritation", "resentment", "fear", "safety", "familiarity", "loyalty", "dependence"
                )
                val metricsOk = metricKeys.all { k -> !r.has(k) || r.optInt(k, 0) in 0..100 }
                val confOk = !r.has("confidence") || r.optDouble("confidence", 0.5) in 0.0..1.0
                metricsOk && confOk
            },
            emotionCharRefs = emotions.map { it.optLong("characterId", -1L) },
            loreParentRefs = loreEntries.map { it.optNullableLong("parentId") },
            loreCharRefs = loreEntries.map { it.optNullableLong("characterId") },
            loreWorldRefs = loreEntries.map { it.optNullableLong("worldId") },
            loreRoomRefs = loreEntries.map { it.optNullableLong("roomId") },
            loreLinkRefs = loreLinks.map { it.optLong("sourceLoreId", -1L) to it.optLong("targetLoreId", -1L) },
            branchCharRefs = branches.map { it.optLong("characterId", -1L) },
            branchParentRefs = branches.map { it.optLong("parentBranchId", 0L) },
            branchForkEntryRefs = branches.map { it.optNullableLong("forkedFromEntryId") },
            chatCharRefs = chats.map { it.optLong("characterId", -1L) },
            chatBranchRefs = chats.map { it.optLong("branchId", 0L) },
            chatPersonaRefs = chats.map { it.optNullableLong("personaId") },
            versionEntryRefs = versions.map { it.optLong("entryId", -1L) },
            versionCharRefs = versions.map { it.optLong("characterId", -1L) },
            versionBranchRefs = versions.map { it.optLong("branchId", 0L) },
            versionNumbersByEntry = versionNumbersByEntry,
            archiveCharRefs = archives.map { it.optLong("characterId", -1L) },
            roomMessageRoomRefs = roomMsgs.map { it.optLong("roomId", -1L) },
            roomMessageCharRefs = roomMsgs.map { it.optNullableLong("characterId") },
            memoryCharRefs = memories.map { it.optNullableLong("characterId") },
            memoryRoomRefs = memories.map { it.optNullableLong("roomId") },
            memoryPersonaRefs = memories.map { it.optNullableLong("personaId") },
            memorySourceEntryRefs = memories.map { it.optNullableLong("sourceEntryId") },
            memoryRelatedRefs = memoryRelatedRefs,
            triggerCharRefs = triggers.map { it.optNullableLong("characterId") },
            triggerWords = triggers.map { it.optString("word", "") },
            themeTargets = themes.map { it.optString("targetType", "") to it.optLong("targetId", -1L) },
            repetitionCharRefs = repetitions.map { it.optLong("characterId", -1L) },
            repetitionBranchRefs = repetitions.map { it.optLong("branchId", 0L) },
            repetitionEntryRefs = repetitions.map { it.optNullableLong("entryId") },
            goalIds = goals.map { it.optLong("id", 0L) },
            goalCharRefs = goals.map { it.optLong("characterId", -1L) },
            goalDependencyRefs = goals.flatMap { g ->
                g.optString("dependencyGoalIdsCsv", "")
                    .split(",")
                    .mapNotNull { it.trim().takeIf(String::isNotEmpty)?.toLongOrNull() }
            },
            goalMetricBoundsValid = goals.all { g ->
                val impOk = !g.has("importance") || g.optInt("importance", 5) in 1..10
                val urgOk = !g.has("urgency") || g.optInt("urgency", 5) in 1..10
                val progOk = !g.has("progress") || g.optInt("progress", 0) in 0..100
                impOk && urgOk && progOk
            },
            devProfileCharRefs = devRefs.profileCharRefs,
            devBeliefCharRefs = devRefs.beliefCharRefs,
            devBeliefBranchRefs = devRefs.beliefBranchRefs,
            devValueCharRefs = devRefs.valueCharRefs,
            devValueBranchRefs = devRefs.valueBranchRefs,
            devHabitCharRefs = devRefs.habitCharRefs,
            devHabitBranchRefs = devRefs.habitBranchRefs,
            devSkillCharRefs = devRefs.skillCharRefs,
            devSkillBranchRefs = devRefs.skillBranchRefs,
            devConflictCharRefs = devRefs.conflictCharRefs,
            devConflictBranchRefs = devRefs.conflictBranchRefs,
            devEventCharRefs = devRefs.eventCharRefs,
            devEventBranchRefs = devRefs.eventBranchRefs,
            devEventEntryRefs = devRefs.eventEntryRefs,
            devHistoryCharRefs = devRefs.historyCharRefs,
            devHistoryBranchRefs = devRefs.historyBranchRefs,
            devHistoryEntryRefs = devRefs.historyEntryRefs,
            devProposalCharRefs = devRefs.proposalCharRefs,
            devProposalBranchRefs = devRefs.proposalBranchRefs,
            devProposalEntryRefs = devRefs.proposalEntryRefs,
            devMetricBoundsValid = devRefs.metricBoundsValid
        )
    }

    private fun collectJsonKeys(obj: JSONObject, out: MutableList<String>) {
        val iter = obj.keys()
        while (iter.hasNext()) {
            val key = iter.next()
            out += key
            when (val v = obj.opt(key)) {
                is JSONObject -> collectJsonKeys(v, out)
                is JSONArray -> {
                    for (i in 0 until v.length()) {
                        (v.opt(i) as? JSONObject)?.let { collectJsonKeys(it, out) }
                    }
                }
            }
        }
    }

    private fun JSONArray?.objects(): List<JSONObject> {
        if (this == null) return emptyList()
        val list = ArrayList<JSONObject>(length())
        for (i in 0 until length()) {
            val item = optJSONObject(i)
                ?: throw IllegalArgumentException("Некорректный элемент массива на позиции $i (ожидался JSON-объект)")
            list += item
        }
        return list
    }

    private fun personaToJson(p: PersonaEntity) = JSONObject()
        .put("id", p.id)
        .put("name", p.name)
        .putOpt("age", p.age)
        .putOpt("appearance", p.appearance)
        .putOpt("personality", p.personality)
        .putOpt("backstory", p.backstory)
        .putOpt("skills", p.skills)
        .putOpt("goal", p.goal)
        .putOpt("avatar", p.avatar)
        .put("isActive", p.isActive)
        .putOpt("worldId", p.worldId)
        .put("createdAt", p.createdAt)
        .put("updatedAt", p.updatedAt)

    private fun personaFromJson(o: JSONObject, userId: Long, worldMap: Map<Long, Long>) = PersonaEntity(
        userId = userId,
        name = o.optString("name", "Персона"),
        age = o.optNullableInt("age"),
        appearance = o.optNullableString("appearance"),
        personality = o.optNullableString("personality"),
        backstory = o.optNullableString("backstory"),
        skills = o.optNullableString("skills"),
        goal = o.optNullableString("goal"),
        avatar = o.optNullableString("avatar"),
        isActive = o.optBoolean("isActive", false),
        worldId = o.optNullableLong("worldId")?.let { worldMap[it] },
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
    )

    private fun worldToJson(w: WorldEntity) = JSONObject()
        .put("id", w.id)
        .put("name", w.name)
        .put("worldMode", w.worldMode)
        .putOpt("description", w.description)
        .putOpt("genre", w.genre)
        .putOpt("setting", w.setting)
        .putOpt("rules", w.rules)
        .putOpt("storyPremise", w.storyPremise)
        .put("milestonesJson", w.milestonesJson)
        .putOpt("geography", w.geography)
        .putOpt("worldHistory", w.worldHistory)
        .putOpt("organizations", w.organizations)
        .putOpt("npcsSummary", w.npcsSummary)
        .putOpt("playerConsequences", w.playerConsequences)
        .putOpt("avatar", w.avatar)
        .put("isPublic", w.isPublic)
        .put("createdAt", w.createdAt)
        .put("updatedAt", w.updatedAt)

    private fun worldFromJson(o: JSONObject, userId: Long) = WorldEntity(
        userId = userId,
        name = o.optString("name", "Мир"),
        worldMode = o.optString("worldMode", "sandbox"),
        description = o.optNullableString("description"),
        genre = o.optNullableString("genre"),
        setting = o.optNullableString("setting"),
        rules = o.optNullableString("rules"),
        storyPremise = o.optNullableString("storyPremise"),
        milestonesJson = o.optString("milestonesJson", "[]"),
        geography = o.optNullableString("geography"),
        worldHistory = o.optNullableString("worldHistory"),
        organizations = o.optNullableString("organizations"),
        npcsSummary = o.optNullableString("npcsSummary"),
        playerConsequences = o.optNullableString("playerConsequences"),
        avatar = o.optNullableString("avatar"),
        isPublic = o.optBoolean("isPublic", false),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
    )

    private fun roomToJson(r: RoomEntity) = JSONObject()
        .put("id", r.id)
        .put("name", r.name)
        .putOpt("description", r.description)
        .putOpt("worldId", r.worldId)
        .put("createdAt", r.createdAt)
        .put("updatedAt", r.updatedAt)

    private fun roomFromJson(o: JSONObject, userId: Long, worldMap: Map<Long, Long>) = RoomEntity(
        ownerId = userId,
        name = o.optString("name", "Комната"),
        description = o.optNullableString("description"),
        worldId = o.optNullableLong("worldId")?.let { worldMap[it] },
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
    )

    private fun characterToJson(c: CharacterEntity) = JSONObject()
        .put("id", c.id)
        .put("name", c.name)
        .putOpt("role", c.role)
        .putOpt("description", c.description)
        .putOpt("personality", c.personality)
        .putOpt("temperament", c.temperament)
        .putOpt("backstory", c.backstory)
        .putOpt("appearance", c.appearance)
        .putOpt("voice", c.voice)
        .putOpt("speechStyle", c.speechStyle)
        .putOpt("goals", c.goals)
        .putOpt("fearsAndSecrets", c.fearsAndSecrets)
        .putOpt("userRelation", c.userRelation)
        .putOpt("greeting", c.greeting)
        .putOpt("keyTraits", c.keyTraits)
        .putOpt("avatar", c.avatar)
        .put("isPublic", c.isPublic)
        .put("autonomousEnabled", c.autonomousEnabled)
        .putOpt("worldId", c.worldId)
        .putOpt("roomId", c.roomId)
        .putOpt("faceHairEyes", c.faceHairEyes)
        .putOpt("bodyBuild", c.bodyBuild)
        .putOpt("distinguishingFeatures", c.distinguishingFeatures)
        .putOpt("baseOutfit", c.baseOutfit)
        .put("referenceImagesJson", c.referenceImagesJson)
        .put("voiceEnabled", c.voiceEnabled)
        .put("voiceProviderType", c.voiceProviderType)
        .put("voiceId", c.voiceId)
        .put("voiceName", c.voiceName)
        .put("voicePitch", c.voicePitch.toDouble())
        .put("voiceRate", c.voiceRate.toDouble())
        .put("voiceIntonation", c.voiceIntonation)
        .put("voiceEmotionalColoring", c.voiceEmotionalColoring.toDouble())
        .put("createdAt", c.createdAt)
        .put("updatedAt", c.updatedAt)

    private fun characterFromJson(
        o: JSONObject,
        userId: Long,
        worldMap: Map<Long, Long>,
        roomMap: Map<Long, Long>
    ) = CharacterEntity(
        userId = userId,
        name = o.optString("name", "Персонаж"),
        role = o.optNullableString("role"),
        description = o.optNullableString("description"),
        personality = o.optNullableString("personality"),
        temperament = o.optNullableString("temperament"),
        backstory = o.optNullableString("backstory"),
        appearance = o.optNullableString("appearance"),
        voice = o.optNullableString("voice"),
        speechStyle = o.optNullableString("speechStyle"),
        goals = o.optNullableString("goals"),
        fearsAndSecrets = o.optNullableString("fearsAndSecrets"),
        userRelation = o.optNullableString("userRelation"),
        greeting = o.optNullableString("greeting"),
        keyTraits = o.optNullableString("keyTraits"),
        avatar = o.optNullableString("avatar"),
        isPublic = o.optBoolean("isPublic", false),
        autonomousEnabled = o.optBoolean("autonomousEnabled", true),
        worldId = o.optNullableLong("worldId")?.let { worldMap[it] },
        roomId = o.optNullableLong("roomId")?.let { roomMap[it] },
        faceHairEyes = o.optNullableString("faceHairEyes"),
        bodyBuild = o.optNullableString("bodyBuild"),
        distinguishingFeatures = o.optNullableString("distinguishingFeatures"),
        baseOutfit = o.optNullableString("baseOutfit"),
        referenceImagesJson = o.optString("referenceImagesJson", "[]"),
        voiceEnabled = o.optBoolean("voiceEnabled", true),
        voiceProviderType = o.optString("voiceProviderType", "system"),
        voiceId = o.optString("voiceId", ""),
        voiceName = o.optString("voiceName", "Системный голос"),
        voicePitch = o.optDouble("voicePitch", 1.0).toFloat(),
        voiceRate = o.optDouble("voiceRate", 1.0).toFloat(),
        voiceIntonation = o.optString("voiceIntonation", "natural"),
        voiceEmotionalColoring = o.optDouble("voiceEmotionalColoring", 0.7).toFloat(),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
    )

    private fun relationshipToJson(r: CharacterRelationshipEntity) = JSONObject()
        .put("characterId", r.characterId)
        .put("relatedCharacterId", r.relatedCharacterId)
        .put("targetType", r.targetType)
        .putOpt("targetPersonaId", r.targetPersonaId)
        .put("relationshipType", r.relationshipType)
        .putOpt("description", r.description)
        .put("strength", r.strength)
        .put("trust", r.trust)
        .put("respect", r.respect)
        .put("affection", r.affection)
        .put("liking", r.liking)
        .put("romanticInterest", r.romanticInterest)
        .put("irritation", r.irritation)
        .put("resentment", r.resentment)
        .put("fear", r.fear)
        .put("safety", r.safety)
        .put("familiarity", r.familiarity)
        .put("loyalty", r.loyalty)
        .put("dependence", r.dependence)
        .put("initialStateJson", r.initialStateJson)
        .put("historyJson", r.historyJson)
        .put("changeReasons", r.changeReasons)
        .put("confidence", r.confidence.toDouble())
        .put("isManualOverride", r.isManualOverride)
        .put("appliedEventKeysCsv", r.appliedEventKeysCsv)
        .put("lastEventAt", r.lastEventAt)
        .put("updatedAt", r.updatedAt)
        .put("createdAt", r.createdAt)

    private fun emotionToJson(e: CharacterEmotionEntity) = JSONObject()
        .put("characterId", e.characterId)
        .put("moodLabel", e.moodLabel)
        .put("trust", e.trust)
        .put("affection", e.affection)
        .put("irritation", e.irritation)
        .put("fear", e.fear)
        .put("interest", e.interest)
        .put("fatigue", e.fatigue)
        .put("updatedAt", e.updatedAt)

    private fun memoryToJson(m: MemoryEntity) = JSONObject()
        .put("id", m.id)
        .putOpt("characterId", m.characterId)
        .putOpt("personaId", m.personaId)
        .putOpt("roomId", m.roomId)
        .put("content", m.content)
        .put("memoryType", m.memoryType)
        .put("category", m.category)
        .put("importance", m.importance.toDouble())
        .put("isAuto", m.isAuto)
        .put("isPinned", m.isPinned)
        .put("isEnabled", m.isEnabled)
        .put("contextTagsCsv", m.contextTagsCsv)
        .put("emotionalTagsCsv", m.emotionalTagsCsv)
        .put("reliability", m.reliability)
        .put("sourceType", m.sourceType)
        .put("perspective", m.perspective)
        .put("participantsCsv", m.participantsCsv)
        .put("eventDate", m.eventDate)
        .put("isPermanent", m.isPermanent)
        .put("decayScore", m.decayScore.toDouble())
        .putOpt("sourceEntryId", m.sourceEntryId)
        .put("relatedMemoryIdsCsv", m.relatedMemoryIdsCsv)
        .putOpt("contradictionNote", m.contradictionNote)
        .put("revisionHistoryJson", m.revisionHistoryJson)
        .put("createdAt", m.createdAt)
        .put("updatedAt", m.updatedAt)

    private fun memoryFromJson(
        o: JSONObject,
        userId: Long,
        charMap: Map<Long, Long>,
        personaMap: Map<Long, Long>,
        roomMap: Map<Long, Long>,
        entryMap: Map<Long, Long>
    ) = MemoryEntity(
        userId = userId,
        characterId = o.optNullableLong("characterId")?.let { charMap[it] },
        personaId = o.optNullableLong("personaId")?.let { personaMap[it] },
        roomId = o.optNullableLong("roomId")?.let { roomMap[it] },
        content = o.optString("content", ""),
        memoryType = o.optString("memoryType", "EPISODIC"),
        category = o.optString("category", "general"),
        importance = o.optDouble("importance", 0.6).toFloat(),
        isAuto = o.optBoolean("isAuto", false),
        isPinned = o.optBoolean("isPinned", false),
        isEnabled = o.optBoolean("isEnabled", true),
        contextTagsCsv = o.optString("contextTagsCsv", ""),
        emotionalTagsCsv = o.optString("emotionalTagsCsv", ""),
        reliability = o.optString("reliability", "EXPLICIT"),
        sourceType = o.optString("sourceType", "user_message"),
        perspective = o.optString("perspective", "shared"),
        participantsCsv = o.optString("participantsCsv", ""),
        eventDate = o.optLong("eventDate", 0L),
        isPermanent = o.optBoolean("isPermanent", false),
        decayScore = o.optDouble("decayScore", 1.0).toFloat(),
        sourceEntryId = o.optNullableLong("sourceEntryId")?.let { entryMap[it] },
        relatedMemoryIdsCsv = "", // Remapped in second pass
        contradictionNote = o.optNullableString("contradictionNote"),
        revisionHistoryJson = o.optString("revisionHistoryJson", "[]"),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        updatedAt = o.optLong("updatedAt", 0L)
    )

    private fun loreToJson(l: LoreEntryEntity) = JSONObject()
        .put("id", l.id)
        .put("title", l.title)
        .put("content", l.content)
        .put("category", l.category)
        .put("loreType", l.loreType)
        .putOpt("subcategory", l.subcategory)
        .put("tagsCsv", l.tagsCsv)
        .put("importance", l.importance)
        .putOpt("timelineDate", l.timelineDate)
        .putOpt("location", l.location)
        .put("isSecret", l.isSecret)
        .putOpt("characterId", l.characterId)
        .putOpt("worldId", l.worldId)
        .putOpt("roomId", l.roomId)
        .putOpt("parentId", l.parentId)
        .put("createdAt", l.createdAt)
        .put("updatedAt", l.updatedAt)

    private fun loreFromJson(
        o: JSONObject,
        userId: Long,
        charMap: Map<Long, Long>,
        worldMap: Map<Long, Long>,
        roomMap: Map<Long, Long>
    ) = LoreEntryEntity(
        userId = userId,
        title = o.optString("title", "Запись"),
        content = o.optString("content", ""),
        category = o.optString("category", "general"),
        loreType = o.optString("loreType", "general"),
        subcategory = o.optNullableString("subcategory"),
        tagsCsv = o.optString("tagsCsv", ""),
        importance = o.optInt("importance", 3),
        timelineDate = o.optNullableString("timelineDate"),
        location = o.optNullableString("location"),
        isSecret = o.optBoolean("isSecret", false),
        characterId = o.optNullableLong("characterId")?.let { charMap[it] },
        worldId = o.optNullableLong("worldId")?.let { worldMap[it] },
        roomId = o.optNullableLong("roomId")?.let { roomMap[it] },
        parentId = null,
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
    )

    private fun loreLinkToJson(ll: LoreLinkEntity) = JSONObject()
        .put("sourceLoreId", ll.sourceLoreId)
        .put("targetLoreId", ll.targetLoreId)
        .put("linkType", ll.linkType)
        .putOpt("note", ll.note)
        .put("createdAt", ll.createdAt)

    private fun branchToJson(b: ChatBranchEntity) = JSONObject()
        .put("id", b.id)
        .put("characterId", b.characterId)
        .put("name", b.name)
        .put("parentBranchId", b.parentBranchId)
        .putOpt("forkedFromEntryId", b.forkedFromEntryId)
        .put("createdAt", b.createdAt)

    private fun chatToJson(c: ChatHistoryEntity) = JSONObject()
        .put("id", c.id)
        .put("characterId", c.characterId)
        .putOpt("personaId", c.personaId)
        .put("userMessage", c.userMessage)
        .put("botResponse", c.botResponse)
        .put("timestamp", c.timestamp)
        .put("branchId", c.branchId)

    private fun versionToJson(v: ResponseVersionEntity) = JSONObject()
        .put("entryId", v.entryId)
        .put("characterId", v.characterId)
        .put("branchId", v.branchId)
        .put("versionNumber", v.versionNumber)
        .put("content", v.content)
        .put("isActive", v.isActive)
        .put("repetitionScore", v.repetitionScore.toDouble())
        .put("modelInfo", v.modelInfo)
        .put("createdAt", v.createdAt)

    private fun archiveToJson(a: SavedChatArchiveEntity) = JSONObject()
        .put("characterId", a.characterId)
        .put("title", a.title)
        .put("messagesJson", a.messagesJson)
        .put("messageCount", a.messageCount)
        .put("preview", a.preview)
        .put("createdAt", a.createdAt)

    private fun roomMsgToJson(m: RoomChatMessageEntity) = JSONObject()
        .put("roomId", m.roomId)
        .putOpt("characterId", m.characterId)
        .put("senderType", m.senderType)
        .put("senderName", m.senderName)
        .putOpt("avatar", m.avatar)
        .put("content", m.content)
        .put("timestamp", m.timestamp)

    private fun triggerToJson(t: ChatTriggerEntity) = JSONObject()
        .putOpt("characterId", t.characterId)
        .put("word", t.word)
        .put("action", t.action)
        .put("replacement", t.replacement)
        .put("createdAt", t.createdAt)

    private fun themeToJson(t: ChatThemeEntity) = JSONObject()
        .put("targetType", t.targetType)
        .put("targetId", t.targetId)
        .putOpt("chatBgHex", t.chatBgHex)
        .putOpt("chatBgImage", t.chatBgImage)
        .put("bgOverlayAlpha", t.bgOverlayAlpha.toDouble())
        .putOpt("botBubbleBgHex", t.botBubbleBgHex)
        .putOpt("botTextHex", t.botTextHex)
        .putOpt("userBubbleBgHex", t.userBubbleBgHex)
        .putOpt("userTextHex", t.userTextHex)
        .put("fontSizeSp", t.fontSizeSp.toDouble())

    private fun repetitionToJson(r: RepetitionHistoryEntity) = JSONObject()
        .put("characterId", r.characterId)
        .put("branchId", r.branchId)
        .putOpt("entryId", r.entryId)
        .put("responseText", r.responseText)
        .put("sentencesJson", r.sentencesJson)
        .put("actionsJson", r.actionsJson)
        .put("emotionsJson", r.emotionsJson)
        .put("openingsJson", r.openingsJson)
        .put("createdAt", r.createdAt)

    private fun goalToJson(g: CharacterGoalEntity) = JSONObject()
        .put("id", g.id)
        .put("characterId", g.characterId)
        .put("title", g.title)
        .put("description", g.description)
        .put("originReason", g.originReason)
        .put("internalMotivation", g.internalMotivation)
        .put("importance", g.importance)
        .put("urgency", g.urgency)
        .put("timeHorizon", g.timeHorizon)
        .put("achievementConditions", g.achievementConditions)
        .put("progress", g.progress)
        .put("dependencyGoalIdsCsv", g.dependencyGoalIdsCsv)
        .put("obstaclesJson", g.obstaclesJson)
        .put("requiredResourcesJson", g.requiredResourcesJson)
        .put("risksJson", g.risksJson)
        .put("affectedParticipantsJson", g.affectedParticipantsJson)
        .put("knownByParticipantsCsv", g.knownByParticipantsCsv)
        .put("suspectedByParticipantsCsv", g.suspectedByParticipantsCsv)
        .put("conflictsJson", g.conflictsJson)
        .put("currentIntention", g.currentIntention)
        .put("strategyNotes", g.strategyNotes)
        .put("secrecyLevel", g.secrecyLevel)
        .put("status", g.status)
        .put("epistemicOrigin", g.epistemicOrigin)
        .put("reliability", g.reliability)
        .put("isManualOverride", g.isManualOverride)
        .put("appliedEventKeysCsv", g.appliedEventKeysCsv)
        .put("historyJson", g.historyJson)
        .putOpt("deadlineAt", g.deadlineAt)
        .put("createdAt", g.createdAt)
        .put("updatedAt", g.updatedAt)

    private fun goalFromJson(o: JSONObject, userId: Long, mappedCharId: Long) = CharacterGoalEntity(
        userId = userId,
        characterId = mappedCharId,
        title = o.optString("title", "Цель"),
        description = o.optString("description", ""),
        originReason = o.optString("originReason", ""),
        internalMotivation = o.optString("internalMotivation", ""),
        importance = o.optInt("importance", 5).coerceIn(1, 10),
        urgency = o.optInt("urgency", 5).coerceIn(1, 10),
        timeHorizon = o.optString("timeHorizon", "MEDIUM_TERM"),
        achievementConditions = o.optString("achievementConditions", ""),
        progress = o.optInt("progress", 0).coerceIn(0, 100),
        dependencyGoalIdsCsv = "", // Remapped in second pass
        obstaclesJson = o.optString("obstaclesJson", "[]"),
        requiredResourcesJson = o.optString("requiredResourcesJson", "[]"),
        risksJson = o.optString("risksJson", "[]"),
        affectedParticipantsJson = o.optString("affectedParticipantsJson", "[]"),
        knownByParticipantsCsv = o.optString("knownByParticipantsCsv", ""),
        suspectedByParticipantsCsv = o.optString("suspectedByParticipantsCsv", ""),
        conflictsJson = o.optString("conflictsJson", "[]"),
        currentIntention = o.optString("currentIntention", ""),
        strategyNotes = o.optString("strategyNotes", ""),
        secrecyLevel = o.optString("secrecyLevel", "SECRET"),
        status = o.optString("status", "ACTIVE"),
        epistemicOrigin = o.optString("epistemicOrigin", "CHARACTER_CORE"),
        reliability = o.optString("reliability", "CONFIRMED"),
        isManualOverride = o.optBoolean("isManualOverride", false),
        appliedEventKeysCsv = o.optString("appliedEventKeysCsv", ""),
        historyJson = o.optString("historyJson", "[]"),
        deadlineAt = o.optNullableLong("deadlineAt"),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
    )

    private fun homeCustomizationToJson(h: HomeCustomizationEntity) = JSONObject()
        .put("heroTitle", h.heroTitle)
        .put("heroSubtitle", h.heroSubtitle)
        .putOpt("heroBannerImage", h.heroBannerImage)
        .putOpt("pageBgHex", h.pageBgHex)
        .putOpt("pageBgImage", h.pageBgImage)
        .put("pageOverlayAlpha", h.pageOverlayAlpha.toDouble())
        .putOpt("accentHex", h.accentHex)
        .putOpt("textHex", h.textHex)
        .put("showLogoInHero", h.showLogoInHero)
        .put("showStats", h.showStats)
        .put("showQuickActions", h.showQuickActions)
        .put("showCharacters", h.showCharacters)
        .put("showRecentChats", h.showRecentChats)
        .put("charactersLayout", h.charactersLayout)
        .put("fontScale", h.fontScale.toDouble())

    private fun homeCustomizationFromJson(o: JSONObject, userId: Long) = HomeCustomizationEntity(
        userId = userId,
        heroTitle = o.optString("heroTitle", "IF10"),
        heroSubtitle = o.optString("heroSubtitle", "IF10.ai • Локальное пространство историй"),
        heroBannerImage = o.optNullableString("heroBannerImage"),
        pageBgHex = o.optNullableString("pageBgHex"),
        pageBgImage = o.optNullableString("pageBgImage"),
        pageOverlayAlpha = o.optDouble("pageOverlayAlpha", 0.45).toFloat(),
        accentHex = o.optNullableString("accentHex"),
        textHex = o.optNullableString("textHex"),
        showLogoInHero = o.optBoolean("showLogoInHero", true),
        showStats = o.optBoolean("showStats", true),
        showQuickActions = o.optBoolean("showQuickActions", true),
        showCharacters = o.optBoolean("showCharacters", true),
        showRecentChats = o.optBoolean("showRecentChats", false),
        charactersLayout = o.optString("charactersLayout", "grid"),
        updatedAt = System.currentTimeMillis(),
        fontScale = o.optDouble("fontScale", 1.0).toFloat()
    )

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key, "").takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun JSONObject.optNullableLong(key: String): Long? =
        if (!has(key) || isNull(key)) null else optLong(key)

    private fun JSONObject.optNullableInt(key: String): Int? =
        if (!has(key) || isNull(key)) null else optInt(key)
}
