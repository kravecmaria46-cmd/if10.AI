package com.example.data.backup

import com.example.data.local.AppDatabase
import com.example.data.local.CharacterBeliefEntity
import com.example.data.local.CharacterDevelopmentEventEntity
import com.example.data.local.CharacterDevelopmentHistoryEntity
import com.example.data.local.CharacterDevelopmentProfileEntity
import com.example.data.local.CharacterDevelopmentProposalEntity
import com.example.data.local.CharacterHabitEntity
import com.example.data.local.CharacterInternalConflictEntity
import com.example.data.local.CharacterSkillEntity
import com.example.data.local.CharacterValueEntity
import org.json.JSONArray
import org.json.JSONObject

internal data class DevelopmentExportCounts(
    val profilesCount: Int,
    val itemsCount: Int
)

internal data class DevelopmentRestoreCounts(
    val profilesCount: Int,
    val itemsCount: Int,
    val skippedCount: Int
)

internal object CharacterDevelopmentBackupHelper {

    suspend fun exportIntoRoot(
        db: AppDatabase,
        userId: Long,
        root: JSONObject
    ): DevelopmentExportCounts {
        val dao = db.characterDevelopmentDao()
        val profiles = dao.getAllProfilesForUser(userId)
        val beliefs = dao.getAllBeliefsForUser(userId)
        val values = dao.getAllValuesForUser(userId)
        val habits = dao.getAllHabitsForUser(userId)
        val skills = dao.getAllSkillsForUser(userId)
        val conflicts = dao.getAllConflictsForUser(userId)
        val events = dao.getAllEventsForUser(userId)
        val history = dao.getAllHistoryForUser(userId)
        val proposals = dao.getAllProposalsForUser(userId)

        root
            .put("characterDevelopmentProfiles", JSONArray().apply { profiles.forEach { put(profileToJson(it)) } })
            .put("characterBeliefs", JSONArray().apply { beliefs.forEach { put(beliefToJson(it)) } })
            .put("characterValues", JSONArray().apply { values.forEach { put(valueToJson(it)) } })
            .put("characterHabits", JSONArray().apply { habits.forEach { put(habitToJson(it)) } })
            .put("characterSkills", JSONArray().apply { skills.forEach { put(skillToJson(it)) } })
            .put("characterInternalConflicts", JSONArray().apply { conflicts.forEach { put(conflictToJson(it)) } })
            .put("characterDevelopmentEvents", JSONArray().apply { events.forEach { put(eventToJson(it)) } })
            .put("characterDevelopmentHistory", JSONArray().apply { history.forEach { put(historyToJson(it)) } })
            .put("characterDevelopmentProposals", JSONArray().apply { proposals.forEach { put(proposalToJson(it)) } })

        val totalItems = beliefs.size + values.size + habits.size + skills.size +
            conflicts.size + events.size + history.size + proposals.size
        return DevelopmentExportCounts(profilesCount = profiles.size, itemsCount = totalItems)
    }

    suspend fun clearTargetUser(db: AppDatabase, userId: Long) {
        val dao = db.characterDevelopmentDao()
        dao.deleteAllProposalsForUser(userId)
        dao.deleteAllHistoryForUser(userId)
        dao.deleteAllEventsForUser(userId)
        dao.deleteAllConflictsForUser(userId)
        dao.deleteAllSkillsForUser(userId)
        dao.deleteAllHabitsForUser(userId)
        dao.deleteAllValuesForUser(userId)
        dao.deleteAllBeliefsForUser(userId)
        dao.deleteAllProfilesForUser(userId)
    }

    fun populateValidationRefs(root: JSONObject): ValidationRefBundle {
        val profiles = root.optJSONArray("characterDevelopmentProfiles").objects()
        val beliefs = root.optJSONArray("characterBeliefs").objects()
        val values = root.optJSONArray("characterValues").objects()
        val habits = root.optJSONArray("characterHabits").objects()
        val skills = root.optJSONArray("characterSkills").objects()
        val conflicts = root.optJSONArray("characterInternalConflicts").objects()
        val events = root.optJSONArray("characterDevelopmentEvents").objects()
        val history = root.optJSONArray("characterDevelopmentHistory").objects()
        val proposals = root.optJSONArray("characterDevelopmentProposals").objects()

        val boundsOk =
            profiles.all {
                (!it.has("eventSensitivity") || it.optDouble("eventSensitivity", 0.55) in 0.0..1.0) &&
                    (!it.has("consolidationSpeed") || it.optDouble("consolidationSpeed", 0.45) in 0.0..1.0)
            } &&
            beliefs.all {
                (!it.has("strength") || it.optInt("strength", 50) in 0..100) &&
                    (!it.has("confidence") || it.optDouble("confidence", 0.6) in 0.0..1.0)
            } &&
            values.all {
                (!it.has("priority") || it.optInt("priority", 50) in 0..100) &&
                    (!it.has("baselinePriority") || it.optInt("baselinePriority", 50) in 0..100)
            } &&
            habits.all { !it.has("strength") || it.optInt("strength", 25) in 0..100 } &&
            skills.all { !it.has("proficiency") || it.optInt("proficiency", 15) in 0..100 } &&
            conflicts.all { !it.has("tension") || it.optInt("tension", 50) in 0..100 } &&
            events.all {
                (!it.has("significanceLevel") || it.optInt("significanceLevel", 1) in 1..5) &&
                    (!it.has("reliability") || it.optDouble("reliability", 0.5) in 0.0..1.0)
            } &&
            proposals.all { !it.has("significanceLevel") || it.optInt("significanceLevel", 1) in 1..5 }

        return ValidationRefBundle(
            profileCharRefs = profiles.map { it.optLong("characterId", -1L) },
            beliefCharRefs = beliefs.map { it.optLong("characterId", -1L) },
            beliefBranchRefs = beliefs.map { it.optLong("branchId", 0L) },
            valueCharRefs = values.map { it.optLong("characterId", -1L) },
            valueBranchRefs = values.map { it.optLong("branchId", 0L) },
            habitCharRefs = habits.map { it.optLong("characterId", -1L) },
            habitBranchRefs = habits.map { it.optLong("branchId", 0L) },
            skillCharRefs = skills.map { it.optLong("characterId", -1L) },
            skillBranchRefs = skills.map { it.optLong("branchId", 0L) },
            conflictCharRefs = conflicts.map { it.optLong("characterId", -1L) },
            conflictBranchRefs = conflicts.map { it.optLong("branchId", 0L) },
            eventCharRefs = events.map { it.optLong("characterId", -1L) },
            eventBranchRefs = events.map { it.optLong("branchId", 0L) },
            eventEntryRefs = events.map { it.optNullableLong("entryId") },
            historyCharRefs = history.map { it.optLong("characterId", -1L) },
            historyBranchRefs = history.map { it.optLong("branchId", 0L) },
            historyEntryRefs = history.map { it.optNullableLong("entryId") },
            proposalCharRefs = proposals.map { it.optLong("characterId", -1L) },
            proposalBranchRefs = proposals.map { it.optLong("branchId", 0L) },
            proposalEntryRefs = proposals.map { it.optNullableLong("entryId") },
            metricBoundsValid = boundsOk
        )
    }

    suspend fun restoreFromRoot(
        db: AppDatabase,
        root: JSONObject,
        targetUserId: Long,
        skipDupes: Boolean,
        charMap: Map<Long, Long>,
        branchMap: Map<Long, Long>,
        entryMap: Map<Long, Long>
    ): DevelopmentRestoreCounts {
        val dao = db.characterDevelopmentDao()
        val profileObjs = root.optJSONArray("characterDevelopmentProfiles").objects()
        val beliefObjs = root.optJSONArray("characterBeliefs").objects()
        val valueObjs = root.optJSONArray("characterValues").objects()
        val habitObjs = root.optJSONArray("characterHabits").objects()
        val skillObjs = root.optJSONArray("characterSkills").objects()
        val conflictObjs = root.optJSONArray("characterInternalConflicts").objects()
        val eventObjs = root.optJSONArray("characterDevelopmentEvents").objects()
        val historyObjs = root.optJSONArray("characterDevelopmentHistory").objects()
        val proposalObjs = root.optJSONArray("characterDevelopmentProposals").objects()

        if (
            profileObjs.isEmpty() && beliefObjs.isEmpty() && valueObjs.isEmpty() &&
            habitObjs.isEmpty() && skillObjs.isEmpty() && conflictObjs.isEmpty() &&
            eventObjs.isEmpty() && historyObjs.isEmpty() && proposalObjs.isEmpty()
        ) {
            return DevelopmentRestoreCounts(0, 0, 0)
        }

        val existingProfiles = if (skipDupes) dao.getAllProfilesForUser(targetUserId).map { it.characterId }.toMutableSet() else mutableSetOf()
        val existingBeliefs = if (skipDupes) dao.getAllBeliefsForUser(targetUserId).associateByTo(mutableMapOf()) {
            beliefKey(it.characterId, it.branchId, it.topicKey, it.content)
        } else mutableMapOf()
        val existingValues = if (skipDupes) dao.getAllValuesForUser(targetUserId).mapTo(mutableSetOf()) {
            itemKey(it.characterId, it.branchId, it.topicKey, it.title)
        } else mutableSetOf()
        val existingHabits = if (skipDupes) dao.getAllHabitsForUser(targetUserId).mapTo(mutableSetOf()) {
            itemKey(it.characterId, it.branchId, it.topicKey, it.description)
        } else mutableSetOf()
        val existingSkills = if (skipDupes) dao.getAllSkillsForUser(targetUserId).mapTo(mutableSetOf()) {
            itemKey(it.characterId, it.branchId, it.topicKey, it.name)
        } else mutableSetOf()
        val existingConflicts = if (skipDupes) dao.getAllConflictsForUser(targetUserId).mapTo(mutableSetOf()) {
            itemKey(it.characterId, it.branchId, it.topicKey, it.title)
        } else mutableSetOf()
        val existingEvents = if (skipDupes) dao.getAllEventsForUser(targetUserId).mapTo(mutableSetOf()) {
            "${it.characterId}|${it.branchId}|${it.eventKey}"
        } else mutableSetOf()
        val existingHistory = if (skipDupes) dao.getAllHistoryForUser(targetUserId).mapTo(mutableSetOf()) {
            "${it.characterId}|${it.branchId}|${it.eventKey}|${it.elementLabel}|${it.timestampMs}"
        } else mutableSetOf()
        val existingProposals = if (skipDupes) dao.getAllProposalsForUser(targetUserId).mapTo(mutableSetOf()) {
            "${it.characterId}|${it.branchId}|${it.eventKey}|${it.targetTopicKey}|${it.targetTitle}"
        } else mutableSetOf()

        var profilesRestored = 0
        var itemsRestored = 0
        var skipped = 0

        for (o in profileObjs) {
            val mappedChar = charMap[o.optLong("characterId", -1L)]
                ?: throw IllegalStateException("Не найден персонаж для characterDevelopmentProfiles")
            if (skipDupes && mappedChar in existingProfiles) {
                skipped++
                continue
            }
            dao.upsertProfile(
                CharacterDevelopmentProfileEntity(
                    userId = targetUserId,
                    characterId = mappedChar,
                    coreSnapshotEncoded = o.optString("coreSnapshotEncoded", ""),
                    automationMode = o.optString("automationMode", "auto_protected"),
                    autoDevelopmentEnabled = o.optBoolean("autoDevelopmentEnabled", true),
                    eventSensitivity = o.optDouble("eventSensitivity", 0.55).toFloat().coerceIn(0f, 1f),
                    consolidationSpeed = o.optDouble("consolidationSpeed", 0.45).toFloat().coerceIn(0f, 1f),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                )
            )
            existingProfiles += mappedChar
            profilesRestored++
        }

        val beliefMap = mutableMapOf<Long, Long>()
        val pendingContradictions = mutableListOf<Pair<CharacterBeliefEntity, Long>>()
        for (o in beliefObjs) {
            val oldId = o.optLong("id", 0L)
            val mappedChar = charMap[o.optLong("characterId", -1L)]
                ?: throw IllegalStateException("Не найден персонаж для characterBeliefs")
            val mappedBranch = branchMap[o.optLong("branchId", 0L)]
                ?: throw IllegalStateException("Не найдена ветка для characterBeliefs")
            val topicKey = o.optString("topicKey", "general")
            val content = o.optString("content", "")
            val key = beliefKey(mappedChar, mappedBranch, topicKey, content)
            val existing = existingBeliefs[key]
            val newId = if (skipDupes && existing != null) {
                skipped++
                existing.id
            } else {
                val entity = CharacterBeliefEntity(
                    userId = targetUserId,
                    characterId = mappedChar,
                    branchId = mappedBranch,
                    domain = o.optString("domain", "worldview"),
                    topicKey = topicKey,
                    content = content,
                    priorContent = o.optNullableString("priorContent"),
                    strength = o.optInt("strength", 50).coerceIn(0, 100),
                    confidence = o.optDouble("confidence", 0.6).toFloat().coerceIn(0f, 1f),
                    source = o.optString("source", "direct_experience"),
                    changeState = o.optString("changeState", "forming"),
                    isBaseline = o.optBoolean("isBaseline", false),
                    isLocked = o.optBoolean("isLocked", false),
                    isContradictoryActive = o.optBoolean("isContradictoryActive", false),
                    contradictoryWithId = null,
                    sourceEventKeysCsv = o.optString("sourceEventKeysCsv", ""),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                )
                val insertedId = dao.insertBelief(entity)
                val saved = entity.copy(id = insertedId)
                if (skipDupes) existingBeliefs[key] = saved
                o.optNullableLong("contradictoryWithId")?.takeIf { it > 0L }?.let {
                    pendingContradictions += saved to it
                }
                itemsRestored++
                insertedId
            }
            if (oldId > 0L) beliefMap[oldId] = newId
        }
        for ((belief, oldPeerId) in pendingContradictions) {
            val mappedPeer = beliefMap[oldPeerId] ?: continue
            dao.updateBelief(belief.copy(contradictoryWithId = mappedPeer))
        }

        for (o in valueObjs) {
            val mappedChar = charMap[o.optLong("characterId", -1L)]
                ?: throw IllegalStateException("Не найден персонаж для characterValues")
            val mappedBranch = branchMap[o.optLong("branchId", 0L)]
                ?: throw IllegalStateException("Не найдена ветка для characterValues")
            val topicKey = o.optString("topicKey", "general")
            val title = o.optString("title", "")
            val key = itemKey(mappedChar, mappedBranch, topicKey, title)
            if (skipDupes && key in existingValues) {
                skipped++
                continue
            }
            dao.insertValue(
                CharacterValueEntity(
                    userId = targetUserId,
                    characterId = mappedChar,
                    branchId = mappedBranch,
                    category = o.optString("category", "loyalty"),
                    topicKey = topicKey,
                    title = title,
                    description = o.optString("description", ""),
                    priority = o.optInt("priority", 50).coerceIn(0, 100),
                    baselinePriority = o.optInt("baselinePriority", 50).coerceIn(0, 100),
                    isBaseline = o.optBoolean("isBaseline", false),
                    isLocked = o.optBoolean("isLocked", false),
                    conflictNote = o.optString("conflictNote", ""),
                    sourceEventKeysCsv = o.optString("sourceEventKeysCsv", ""),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                )
            )
            existingValues += key
            itemsRestored++
        }

        for (o in habitObjs) {
            val mappedChar = charMap[o.optLong("characterId", -1L)]
                ?: throw IllegalStateException("Не найден персонаж для characterHabits")
            val mappedBranch = branchMap[o.optLong("branchId", 0L)]
                ?: throw IllegalStateException("Не найдена ветка для characterHabits")
            val topicKey = o.optString("topicKey", "general")
            val desc = o.optString("description", "")
            val key = itemKey(mappedChar, mappedBranch, topicKey, desc)
            if (skipDupes && key in existingHabits) {
                skipped++
                continue
            }
            dao.insertHabit(
                CharacterHabitEntity(
                    userId = targetUserId,
                    characterId = mappedChar,
                    branchId = mappedBranch,
                    kind = o.optString("kind", "behavioral"),
                    topicKey = topicKey,
                    description = desc,
                    strength = o.optInt("strength", 25).coerceIn(0, 100),
                    reinforcementCount = o.optInt("reinforcementCount", 1).coerceAtLeast(1),
                    status = o.optString("status", "forming"),
                    isBaseline = o.optBoolean("isBaseline", false),
                    isLocked = o.optBoolean("isLocked", false),
                    sourceEventKeysCsv = o.optString("sourceEventKeysCsv", ""),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                )
            )
            existingHabits += key
            itemsRestored++
        }

        for (o in skillObjs) {
            val mappedChar = charMap[o.optLong("characterId", -1L)]
                ?: throw IllegalStateException("Не найден персонаж для characterSkills")
            val mappedBranch = branchMap[o.optLong("branchId", 0L)]
                ?: throw IllegalStateException("Не найдена ветка для characterSkills")
            val topicKey = o.optString("topicKey", "general")
            val name = o.optString("name", "")
            val key = itemKey(mappedChar, mappedBranch, topicKey, name)
            if (skipDupes && key in existingSkills) {
                skipped++
                continue
            }
            dao.insertSkill(
                CharacterSkillEntity(
                    userId = targetUserId,
                    characterId = mappedChar,
                    branchId = mappedBranch,
                    domain = o.optString("domain", "social"),
                    topicKey = topicKey,
                    name = name,
                    description = o.optString("description", ""),
                    proficiency = o.optInt("proficiency", 15).coerceIn(0, 100),
                    experienceCount = o.optInt("experienceCount", 1).coerceAtLeast(1),
                    acquiredReason = o.optString("acquiredReason", ""),
                    isBaseline = o.optBoolean("isBaseline", false),
                    isLocked = o.optBoolean("isLocked", false),
                    sourceEventKeysCsv = o.optString("sourceEventKeysCsv", ""),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                )
            )
            existingSkills += key
            itemsRestored++
        }

        for (o in conflictObjs) {
            val mappedChar = charMap[o.optLong("characterId", -1L)]
                ?: throw IllegalStateException("Не найден персонаж для characterInternalConflicts")
            val mappedBranch = branchMap[o.optLong("branchId", 0L)]
                ?: throw IllegalStateException("Не найдена ветка для characterInternalConflicts")
            val topicKey = o.optString("topicKey", "general")
            val title = o.optString("title", "")
            val key = itemKey(mappedChar, mappedBranch, topicKey, title)
            if (skipDupes && key in existingConflicts) {
                skipped++
                continue
            }
            dao.insertConflict(
                CharacterInternalConflictEntity(
                    userId = targetUserId,
                    characterId = mappedChar,
                    branchId = mappedBranch,
                    kind = o.optString("kind", "belief_vs_belief"),
                    topicKey = topicKey,
                    title = title,
                    sideA = o.optString("sideA", ""),
                    sideB = o.optString("sideB", ""),
                    tension = o.optInt("tension", 50).coerceIn(0, 100),
                    isResolved = o.optBoolean("isResolved", false),
                    resolutionNote = o.optString("resolutionNote", ""),
                    isLocked = o.optBoolean("isLocked", false),
                    sourceEventKeysCsv = o.optString("sourceEventKeysCsv", ""),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                )
            )
            existingConflicts += key
            itemsRestored++
        }

        for (o in eventObjs) {
            val mappedChar = charMap[o.optLong("characterId", -1L)]
                ?: throw IllegalStateException("Не найден персонаж для characterDevelopmentEvents")
            val mappedBranch = branchMap[o.optLong("branchId", 0L)]
                ?: throw IllegalStateException("Не найдена ветка для characterDevelopmentEvents")
            val eventKey = o.optString("eventKey", "")
            val key = "$mappedChar|$mappedBranch|$eventKey"
            if (skipDupes && key in existingEvents) {
                skipped++
                continue
            }
            val remappedLinked = o.optString("linkedBeliefIdsCsv", "")
                .split(",")
                .mapNotNull { it.trim().toLongOrNull() }
                .mapNotNull { beliefMap[it] }
                .distinct()
                .joinToString(",")
            dao.insertEvent(
                CharacterDevelopmentEventEntity(
                    userId = targetUserId,
                    characterId = mappedChar,
                    branchId = mappedBranch,
                    entryId = o.optNullableLong("entryId")?.let { entryMap[it] },
                    versionId = o.optNullableLong("versionId"),
                    eventKey = eventKey,
                    sourceType = o.optString("sourceType", "dialogue"),
                    content = o.optString("content", ""),
                    significanceLevel = o.optInt("significanceLevel", 1).coerceIn(1, 5),
                    compositeScore = o.optDouble("compositeScore", 0.0).toFloat(),
                    reliability = o.optDouble("reliability", 0.5).toFloat().coerceIn(0f, 1f),
                    emotionalSignificance = o.optDouble("emotionalSignificance", 0.0).toFloat(),
                    personalSignificance = o.optDouble("personalSignificance", 0.0).toFloat(),
                    reasoningRu = o.optString("reasoningRu", ""),
                    linkedBeliefIdsCsv = remappedLinked,
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            )
            existingEvents += key
            itemsRestored++
        }

        for (o in historyObjs) {
            val mappedChar = charMap[o.optLong("characterId", -1L)]
                ?: throw IllegalStateException("Не найден персонаж для characterDevelopmentHistory")
            val mappedBranch = branchMap[o.optLong("branchId", 0L)]
                ?: throw IllegalStateException("Не найдена ветка для characterDevelopmentHistory")
            val eventKey = o.optString("eventKey", "")
            val label = o.optString("elementLabel", "")
            val ts = o.optLong("timestampMs", System.currentTimeMillis())
            val key = "$mappedChar|$mappedBranch|$eventKey|$label|$ts"
            if (skipDupes && key in existingHistory) {
                skipped++
                continue
            }
            dao.insertHistory(
                CharacterDevelopmentHistoryEntity(
                    userId = targetUserId,
                    characterId = mappedChar,
                    branchId = mappedBranch,
                    entryId = o.optNullableLong("entryId")?.let { entryMap[it] },
                    versionId = o.optNullableLong("versionId"),
                    eventKey = eventKey,
                    category = o.optString("category", "belief"),
                    elementId = o.optNullableLong("elementId"),
                    elementLabel = label,
                    changeState = o.optString("changeState", "forming"),
                    significanceLevel = o.optInt("significanceLevel", 1).coerceIn(1, 5),
                    beforeSummary = o.optString("beforeSummary", ""),
                    afterSummary = o.optString("afterSummary", ""),
                    reason = o.optString("reason", ""),
                    sourceType = o.optString("sourceType", "dialogue"),
                    appliedAutomatically = o.optBoolean("appliedAutomatically", true),
                    timestampMs = ts
                )
            )
            existingHistory += key
            itemsRestored++
        }

        for (o in proposalObjs) {
            val mappedChar = charMap[o.optLong("characterId", -1L)]
                ?: throw IllegalStateException("Не найден персонаж для characterDevelopmentProposals")
            val mappedBranch = branchMap[o.optLong("branchId", 0L)]
                ?: throw IllegalStateException("Не найдена ветка для characterDevelopmentProposals")
            val eventKey = o.optString("eventKey", "")
            val topic = o.optString("targetTopicKey", "")
            val title = o.optString("targetTitle", "")
            val key = "$mappedChar|$mappedBranch|$eventKey|$topic|$title"
            if (skipDupes && key in existingProposals) {
                skipped++
                continue
            }
            dao.insertProposal(
                CharacterDevelopmentProposalEntity(
                    userId = targetUserId,
                    characterId = mappedChar,
                    branchId = mappedBranch,
                    entryId = o.optNullableLong("entryId")?.let { entryMap[it] },
                    versionId = o.optNullableLong("versionId"),
                    eventKey = eventKey,
                    category = o.optString("category", "belief"),
                    changeState = o.optString("changeState", "forming"),
                    significanceLevel = o.optInt("significanceLevel", 1).coerceIn(1, 5),
                    targetTopicKey = topic,
                    targetTitle = title,
                    proposedContent = o.optString("proposedContent", ""),
                    proposedDelta = o.optInt("proposedDelta", 0),
                    justification = o.optString("justification", ""),
                    sourceType = o.optString("sourceType", "dialogue"),
                    domainOrKind = o.optString("domainOrKind", ""),
                    status = o.optString("status", "pending"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    decidedAt = o.optNullableLong("decidedAt")
                )
            )
            existingProposals += key
            itemsRestored++
        }

        return DevelopmentRestoreCounts(profilesRestored, itemsRestored, skipped)
    }

    internal data class ValidationRefBundle(
        val profileCharRefs: List<Long>,
        val beliefCharRefs: List<Long>,
        val beliefBranchRefs: List<Long>,
        val valueCharRefs: List<Long>,
        val valueBranchRefs: List<Long>,
        val habitCharRefs: List<Long>,
        val habitBranchRefs: List<Long>,
        val skillCharRefs: List<Long>,
        val skillBranchRefs: List<Long>,
        val conflictCharRefs: List<Long>,
        val conflictBranchRefs: List<Long>,
        val eventCharRefs: List<Long>,
        val eventBranchRefs: List<Long>,
        val eventEntryRefs: List<Long?>,
        val historyCharRefs: List<Long>,
        val historyBranchRefs: List<Long>,
        val historyEntryRefs: List<Long?>,
        val proposalCharRefs: List<Long>,
        val proposalBranchRefs: List<Long>,
        val proposalEntryRefs: List<Long?>,
        val metricBoundsValid: Boolean
    )

    private fun beliefKey(charId: Long, branchId: Long, topicKey: String, content: String) =
        "$charId|$branchId|${topicKey.trim().lowercase()}|${content.trim().lowercase().take(120)}"

    private fun itemKey(charId: Long, branchId: Long, topicKey: String, label: String) =
        "$charId|$branchId|${topicKey.trim().lowercase()}|${label.trim().lowercase().take(120)}"

    private fun profileToJson(p: CharacterDevelopmentProfileEntity) = JSONObject()
        .put("characterId", p.characterId)
        .put("coreSnapshotEncoded", p.coreSnapshotEncoded)
        .put("automationMode", p.automationMode)
        .put("autoDevelopmentEnabled", p.autoDevelopmentEnabled)
        .put("eventSensitivity", p.eventSensitivity.toDouble())
        .put("consolidationSpeed", p.consolidationSpeed.toDouble())
        .put("createdAt", p.createdAt)
        .put("updatedAt", p.updatedAt)

    private fun beliefToJson(b: CharacterBeliefEntity) = JSONObject()
        .put("id", b.id)
        .put("characterId", b.characterId)
        .put("branchId", b.branchId)
        .put("domain", b.domain)
        .put("topicKey", b.topicKey)
        .put("content", b.content)
        .putOpt("priorContent", b.priorContent)
        .put("strength", b.strength)
        .put("confidence", b.confidence.toDouble())
        .put("source", b.source)
        .put("changeState", b.changeState)
        .put("isBaseline", b.isBaseline)
        .put("isLocked", b.isLocked)
        .put("isContradictoryActive", b.isContradictoryActive)
        .putOpt("contradictoryWithId", b.contradictoryWithId)
        .put("sourceEventKeysCsv", b.sourceEventKeysCsv)
        .put("createdAt", b.createdAt)
        .put("updatedAt", b.updatedAt)

    private fun valueToJson(v: CharacterValueEntity) = JSONObject()
        .put("id", v.id)
        .put("characterId", v.characterId)
        .put("branchId", v.branchId)
        .put("category", v.category)
        .put("topicKey", v.topicKey)
        .put("title", v.title)
        .put("description", v.description)
        .put("priority", v.priority)
        .put("baselinePriority", v.baselinePriority)
        .put("isBaseline", v.isBaseline)
        .put("isLocked", v.isLocked)
        .put("conflictNote", v.conflictNote)
        .put("sourceEventKeysCsv", v.sourceEventKeysCsv)
        .put("createdAt", v.createdAt)
        .put("updatedAt", v.updatedAt)

    private fun habitToJson(h: CharacterHabitEntity) = JSONObject()
        .put("id", h.id)
        .put("characterId", h.characterId)
        .put("branchId", h.branchId)
        .put("kind", h.kind)
        .put("topicKey", h.topicKey)
        .put("description", h.description)
        .put("strength", h.strength)
        .put("reinforcementCount", h.reinforcementCount)
        .put("status", h.status)
        .put("isBaseline", h.isBaseline)
        .put("isLocked", h.isLocked)
        .put("sourceEventKeysCsv", h.sourceEventKeysCsv)
        .put("createdAt", h.createdAt)
        .put("updatedAt", h.updatedAt)

    private fun skillToJson(s: CharacterSkillEntity) = JSONObject()
        .put("id", s.id)
        .put("characterId", s.characterId)
        .put("branchId", s.branchId)
        .put("domain", s.domain)
        .put("topicKey", s.topicKey)
        .put("name", s.name)
        .put("description", s.description)
        .put("proficiency", s.proficiency)
        .put("experienceCount", s.experienceCount)
        .put("acquiredReason", s.acquiredReason)
        .put("isBaseline", s.isBaseline)
        .put("isLocked", s.isLocked)
        .put("sourceEventKeysCsv", s.sourceEventKeysCsv)
        .put("createdAt", s.createdAt)
        .put("updatedAt", s.updatedAt)

    private fun conflictToJson(c: CharacterInternalConflictEntity) = JSONObject()
        .put("id", c.id)
        .put("characterId", c.characterId)
        .put("branchId", c.branchId)
        .put("kind", c.kind)
        .put("topicKey", c.topicKey)
        .put("title", c.title)
        .put("sideA", c.sideA)
        .put("sideB", c.sideB)
        .put("tension", c.tension)
        .put("isResolved", c.isResolved)
        .put("resolutionNote", c.resolutionNote)
        .put("isLocked", c.isLocked)
        .put("sourceEventKeysCsv", c.sourceEventKeysCsv)
        .put("createdAt", c.createdAt)
        .put("updatedAt", c.updatedAt)

    private fun eventToJson(e: CharacterDevelopmentEventEntity) = JSONObject()
        .put("id", e.id)
        .put("characterId", e.characterId)
        .put("branchId", e.branchId)
        .putOpt("entryId", e.entryId)
        .putOpt("versionId", e.versionId)
        .put("eventKey", e.eventKey)
        .put("sourceType", e.sourceType)
        .put("content", e.content)
        .put("significanceLevel", e.significanceLevel)
        .put("compositeScore", e.compositeScore.toDouble())
        .put("reliability", e.reliability.toDouble())
        .put("emotionalSignificance", e.emotionalSignificance.toDouble())
        .put("personalSignificance", e.personalSignificance.toDouble())
        .put("reasoningRu", e.reasoningRu)
        .put("linkedBeliefIdsCsv", e.linkedBeliefIdsCsv)
        .put("createdAt", e.createdAt)

    private fun historyToJson(h: CharacterDevelopmentHistoryEntity) = JSONObject()
        .put("id", h.id)
        .put("characterId", h.characterId)
        .put("branchId", h.branchId)
        .putOpt("entryId", h.entryId)
        .putOpt("versionId", h.versionId)
        .put("eventKey", h.eventKey)
        .put("category", h.category)
        .putOpt("elementId", h.elementId)
        .put("elementLabel", h.elementLabel)
        .put("changeState", h.changeState)
        .put("significanceLevel", h.significanceLevel)
        .put("beforeSummary", h.beforeSummary)
        .put("afterSummary", h.afterSummary)
        .put("reason", h.reason)
        .put("sourceType", h.sourceType)
        .put("appliedAutomatically", h.appliedAutomatically)
        .put("timestampMs", h.timestampMs)

    private fun proposalToJson(p: CharacterDevelopmentProposalEntity) = JSONObject()
        .put("id", p.id)
        .put("characterId", p.characterId)
        .put("branchId", p.branchId)
        .putOpt("entryId", p.entryId)
        .putOpt("versionId", p.versionId)
        .put("eventKey", p.eventKey)
        .put("category", p.category)
        .put("changeState", p.changeState)
        .put("significanceLevel", p.significanceLevel)
        .put("targetTopicKey", p.targetTopicKey)
        .put("targetTitle", p.targetTitle)
        .put("proposedContent", p.proposedContent)
        .put("proposedDelta", p.proposedDelta)
        .put("justification", p.justification)
        .put("sourceType", p.sourceType)
        .put("domainOrKind", p.domainOrKind)
        .put("status", p.status)
        .put("createdAt", p.createdAt)
        .putOpt("decidedAt", p.decidedAt)

    private fun JSONArray?.objects(): List<JSONObject> {
        if (this == null) return emptyList()
        val list = ArrayList<JSONObject>(length())
        for (i in 0 until length()) {
            val item = optJSONObject(i)
                ?: throw IllegalArgumentException("Некорректный элемент массива развития персонажа на позиции $i")
            list += item
        }
        return list
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key, "").takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun JSONObject.optNullableLong(key: String): Long? =
        if (!has(key) || isNull(key)) null else optLong(key)
}
