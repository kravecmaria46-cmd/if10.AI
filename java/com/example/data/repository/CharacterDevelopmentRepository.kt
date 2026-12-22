package com.example.data.repository

import com.example.data.ai.*
import com.example.data.local.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/**
 * Repository coordinating Room persistence, branch isolation, automation modes,
 * manual overrides/locks, proposal confirmation, and event processing for Character Development.
 */
class CharacterDevelopmentRepository(
    private val db: AppDatabase
) {
    private val dao = db.characterDevelopmentDao()

    fun observeState(
        userId: Long,
        characterId: Long,
        branchId: Long = 0L
    ): Flow<CharacterDevelopmentState?> {
        val profileFlow = dao.observeProfile(userId, characterId)
        val beliefsFlow = dao.observeBeliefs(userId, characterId, branchId)
        val valuesFlow = dao.observeValues(userId, characterId, branchId)
        val habitsFlow = dao.observeHabits(userId, characterId, branchId)
        val skillsFlow = dao.observeSkills(userId, characterId, branchId)
        val conflictsFlow = dao.observeConflicts(userId, characterId, branchId)
        val historyFlow = dao.observeHistory(userId, characterId, branchId)
        val proposalsFlow = dao.observeProposals(userId, characterId, branchId)

        val coreCombined = combine(profileFlow, beliefsFlow, valuesFlow, habitsFlow) { p, b, v, h ->
            Quad(p, b, v, h)
        }
        val tailCombined = combine(skillsFlow, conflictsFlow, historyFlow, proposalsFlow) { s, c, hi, pr ->
            Quad(s, c, hi, pr)
        }
        return combine(coreCombined, tailCombined) { first, second ->
            val profile = first.a ?: return@combine null
            CharacterDevelopmentState(
                userId = userId,
                characterId = characterId,
                branchId = branchId,
                core = DevelopmentCodec.decodeCore(profile.coreSnapshotEncoded),
                settings = DevelopmentSettings(
                    automationMode = DevelopmentAutomationMode.fromId(profile.automationMode),
                    autoDevelopmentEnabled = profile.autoDevelopmentEnabled,
                    eventSensitivity = profile.eventSensitivity,
                    consolidationSpeed = profile.consolidationSpeed
                ),
                beliefs = first.b.map { it.toModel() },
                values = first.c.map { it.toModel() },
                habits = first.d.map { it.toModel() },
                skills = second.a.map { it.toModel() },
                conflicts = second.b.map { it.toModel() },
                history = second.c.map { it.toModel() },
                pendingProposals = second.d.map { it.toModel() },
                updatedAt = profile.updatedAt
            )
        }
    }

    suspend fun getOrSeedState(
        userId: Long,
        character: CharacterEntity,
        branchId: Long = 0L
    ): CharacterDevelopmentState {
        val existingProfile = dao.getProfile(userId, character.id)
        if (existingProfile == null) {
            val seeded = CharacterDevelopmentEngine.seedInitialState(userId, character, branchId)
            persistSeededState(seeded)
            return loadState(userId, character.id, branchId) ?: seeded
        }
        val current = loadState(userId, character.id, branchId)
        if (current != null && current.beliefs.isEmpty() && current.values.isEmpty() && current.history.isEmpty() && branchId != 0L) {
            // New branch inherits baseline snapshot from branch 0 cleanly without cross-branch mutation
            cloneBranchState(userId, character.id, fromBranchId = 0L, toBranchId = branchId)
            return loadState(userId, character.id, branchId) ?: current
        }
        return current ?: CharacterDevelopmentEngine.seedInitialState(userId, character, branchId)
    }

    suspend fun loadState(
        userId: Long,
        characterId: Long,
        branchId: Long = 0L
    ): CharacterDevelopmentState? {
        val profile = dao.getProfile(userId, characterId) ?: return null
        val appliedKeys = dao.getAppliedEventKeys(userId, characterId, branchId).toSet()
        return CharacterDevelopmentState(
            userId = userId,
            characterId = characterId,
            branchId = branchId,
            core = DevelopmentCodec.decodeCore(profile.coreSnapshotEncoded),
            settings = DevelopmentSettings(
                automationMode = DevelopmentAutomationMode.fromId(profile.automationMode),
                autoDevelopmentEnabled = profile.autoDevelopmentEnabled,
                eventSensitivity = profile.eventSensitivity,
                consolidationSpeed = profile.consolidationSpeed
            ),
            beliefs = dao.getBeliefs(userId, characterId, branchId).map { it.toModel() },
            values = dao.getValues(userId, characterId, branchId).map { it.toModel() },
            habits = dao.getHabits(userId, characterId, branchId).map { it.toModel() },
            skills = dao.getSkills(userId, characterId, branchId).map { it.toModel() },
            conflicts = dao.getConflicts(userId, characterId, branchId).map { it.toModel() },
            history = dao.getHistory(userId, characterId, branchId).map { it.toModel() },
            pendingProposals = dao.getProposals(userId, characterId, branchId).map { it.toModel() },
            appliedEventKeys = appliedKeys,
            updatedAt = profile.updatedAt
        )
    }

    suspend fun processConfirmedEvent(
        userId: Long,
        character: CharacterEntity,
        event: DevelopmentEventInput
    ): DevelopmentEvaluationResult {
        val current = getOrSeedState(userId, character, event.branchId)
        val result = CharacterDevelopmentEngine.processEvent(current, event)

        if (!result.analysis.isDuplicate && event.isConfirmed && !event.isCancelledOrRejected &&
            current.settings.autoDevelopmentEnabled && current.settings.automationMode != DevelopmentAutomationMode.DISABLED
        ) {
            // Save event audit row (unique eventKey prevents duplicate processing)
            dao.insertEvent(
                CharacterDevelopmentEventEntity(
                    userId = userId,
                    characterId = character.id,
                    branchId = event.branchId,
                    entryId = event.entryId,
                    versionId = event.versionId,
                    eventKey = event.eventKey,
                    sourceType = event.sourceType.id,
                    content = event.content.take(500),
                    significanceLevel = result.analysis.significance.level,
                    compositeScore = result.analysis.compositeScore,
                    reliability = result.analysis.reliability,
                    emotionalSignificance = result.analysis.emotionalSignificance,
                    personalSignificance = result.analysis.personalSignificance,
                    reasoningRu = result.analysis.reasoningRu,
                    linkedBeliefIdsCsv = result.analysis.linkedBeliefIds.joinToString(","),
                    createdAt = event.timestampMs
                )
            )
            persistDelta(current, result)
        }
        return result
    }

    private suspend fun persistSeededState(state: CharacterDevelopmentState) {
        dao.upsertProfile(
            CharacterDevelopmentProfileEntity(
                userId = state.userId,
                characterId = state.characterId,
                coreSnapshotEncoded = DevelopmentCodec.encodeCore(state.core),
                automationMode = state.settings.automationMode.id,
                autoDevelopmentEnabled = state.settings.autoDevelopmentEnabled,
                eventSensitivity = state.settings.eventSensitivity,
                consolidationSpeed = state.settings.consolidationSpeed,
                createdAt = state.updatedAt,
                updatedAt = state.updatedAt
            )
        )
        state.beliefs.forEach { dao.insertBelief(it.toEntity()) }
        state.values.forEach { dao.insertValue(it.toEntity()) }
        state.habits.forEach { dao.insertHabit(it.toEntity()) }
        state.skills.forEach { dao.insertSkill(it.toEntity()) }
        state.conflicts.forEach { dao.insertConflict(it.toEntity()) }
        state.history.forEach { dao.insertHistory(it.toEntity()) }
    }

    private suspend fun persistDelta(before: CharacterDevelopmentState, result: DevelopmentEvaluationResult) {
        val after = result.updatedState
        val oldBeliefs = before.beliefs.associateBy { it.id }
        after.beliefs.forEach { b ->
            if (b.id == 0L) dao.insertBelief(b.toEntity())
            else if (oldBeliefs[b.id] != b) dao.updateBelief(b.toEntity())
        }
        val oldValues = before.values.associateBy { it.id }
        after.values.forEach { v ->
            if (v.id == 0L) dao.insertValue(v.toEntity())
            else if (oldValues[v.id] != v) dao.updateValue(v.toEntity())
        }
        val oldHabits = before.habits.associateBy { it.id }
        after.habits.forEach { h ->
            if (h.id == 0L) dao.insertHabit(h.toEntity())
            else if (oldHabits[h.id] != h) dao.updateHabit(h.toEntity())
        }
        val oldSkills = before.skills.associateBy { it.id }
        after.skills.forEach { s ->
            if (s.id == 0L) dao.insertSkill(s.toEntity())
            else if (oldSkills[s.id] != s) dao.updateSkill(s.toEntity())
        }
        val oldConflicts = before.conflicts.associateBy { it.id }
        after.conflicts.forEach { c ->
            if (c.id == 0L) dao.insertConflict(c.toEntity())
            else if (oldConflicts[c.id] != c) dao.updateConflict(c.toEntity())
        }
        result.appliedHistory.forEach { dao.insertHistory(it.toEntity()) }
        result.queuedProposals.forEach { dao.insertProposal(it.toEntity()) }
    }

    suspend fun updateSettings(userId: Long, character: CharacterEntity, settings: DevelopmentSettings) {
        getOrSeedState(userId, character, 0L)
        val profile = dao.getProfile(userId, character.id) ?: return
        dao.upsertProfile(
            profile.copy(
                automationMode = settings.automationMode.id,
                autoDevelopmentEnabled = settings.autoDevelopmentEnabled,
                eventSensitivity = settings.eventSensitivity.coerceIn(0.1f, 1.0f),
                consolidationSpeed = settings.consolidationSpeed.coerceIn(0.1f, 1.0f),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    // --- Manual CRUD & lock controls (used by CharacterDevelopmentViewModel) ---
    suspend fun saveBelief(userId: Long, belief: CharacterBelief, reason: String = "Ручное редактирование"): Long {
        val isNew = belief.id == 0L
        val id = if (isNew) dao.insertBelief(belief.toEntity()) else {
            dao.updateBelief(belief.toEntity())
            belief.id
        }
        dao.insertHistory(
            CharacterDevelopmentHistoryEntity(
                userId = userId, characterId = belief.characterId, branchId = belief.branchId,
                category = DevelopmentCategory.BELIEF.id, elementId = id, elementLabel = belief.domain.labelRu,
                changeState = belief.changeState.id, significanceLevel = 3,
                beforeSummary = if (isNew) "Отсутствовало" else "Обновлено пользователем",
                afterSummary = "${belief.content} (${belief.strength}%)",
                reason = reason, sourceType = EventSourceType.MANUAL_USER.id,
                appliedAutomatically = false, timestampMs = System.currentTimeMillis()
            )
        )
        return id
    }

    suspend fun deleteBelief(userId: Long, id: Long) = dao.deleteBelief(id, userId)

    suspend fun saveValue(userId: Long, value: CharacterValue, reason: String = "Ручное редактирование"): Long {
        val isNew = value.id == 0L
        val id = if (isNew) dao.insertValue(value.toEntity()) else {
            dao.updateValue(value.toEntity())
            value.id
        }
        dao.insertHistory(
            CharacterDevelopmentHistoryEntity(
                userId = userId, characterId = value.characterId, branchId = value.branchId,
                category = DevelopmentCategory.VALUE.id, elementId = id, elementLabel = value.title,
                changeState = DevelopmentChangeState.CONSOLIDATION.id, significanceLevel = 3,
                beforeSummary = if (isNew) "Отсутствовало" else "Обновлено пользователем",
                afterSummary = "${value.title} (${value.priority}%)",
                reason = reason, sourceType = EventSourceType.MANUAL_USER.id,
                appliedAutomatically = false, timestampMs = System.currentTimeMillis()
            )
        )
        return id
    }

    suspend fun deleteValue(userId: Long, id: Long) = dao.deleteValue(id, userId)

    suspend fun saveHabit(userId: Long, habit: CharacterHabit): Long =
        if (habit.id == 0L) dao.insertHabit(habit.toEntity()) else {
            dao.updateHabit(habit.toEntity()); habit.id
        }

    suspend fun deleteHabit(userId: Long, id: Long) = dao.deleteHabit(id, userId)

    suspend fun saveSkill(userId: Long, skill: CharacterSkill): Long =
        if (skill.id == 0L) dao.insertSkill(skill.toEntity()) else {
            dao.updateSkill(skill.toEntity()); skill.id
        }

    suspend fun deleteSkill(userId: Long, id: Long) = dao.deleteSkill(id, userId)

    suspend fun saveConflict(userId: Long, conflict: CharacterInternalConflict): Long =
        if (conflict.id == 0L) dao.insertConflict(conflict.toEntity()) else {
            dao.updateConflict(conflict.toEntity()); conflict.id
        }

    suspend fun deleteConflict(userId: Long, id: Long) = dao.deleteConflict(id, userId)

    suspend fun approveProposal(userId: Long, proposalId: Long): Boolean {
        val entity = dao.getProposalById(proposalId, userId) ?: return false
        if (entity.status != ProposalStatus.PENDING.id) return false
        val proposal = entity.toModel()
        val current = loadState(userId, entity.characterId, entity.branchId) ?: return false
        val updated = CharacterDevelopmentEngine.applyApprovedProposal(current, proposal)
        val now = System.currentTimeMillis()
        dao.updateProposal(entity.copy(status = ProposalStatus.APPROVED.id, decidedAt = now))
        updated.beliefs.forEach { if (it.id == 0L) dao.insertBelief(it.toEntity()) else dao.updateBelief(it.toEntity()) }
        updated.values.forEach { if (it.id == 0L) dao.insertValue(it.toEntity()) else dao.updateValue(it.toEntity()) }
        updated.habits.forEach { if (it.id == 0L) dao.insertHabit(it.toEntity()) else dao.updateHabit(it.toEntity()) }
        updated.skills.forEach { if (it.id == 0L) dao.insertSkill(it.toEntity()) else dao.updateSkill(it.toEntity()) }
        updated.history.firstOrNull { it.eventKey == proposal.eventKey && !it.appliedAutomatically }?.let {
            dao.insertHistory(it.toEntity())
        }
        return true
    }

    suspend fun rejectProposal(userId: Long, proposalId: Long): Boolean {
        val entity = dao.getProposalById(proposalId, userId) ?: return false
        if (entity.status != ProposalStatus.PENDING.id) return false
        dao.updateProposal(entity.copy(status = ProposalStatus.REJECTED.id, decidedAt = System.currentTimeMillis()))
        return true
    }

    suspend fun cloneBranchState(userId: Long, characterId: Long, fromBranchId: Long, toBranchId: Long) {
        if (fromBranchId == toBranchId) return
        dao.getBeliefs(userId, characterId, fromBranchId).forEach { dao.insertBelief(it.copy(id = 0L, branchId = toBranchId)) }
        dao.getValues(userId, characterId, fromBranchId).forEach { dao.insertValue(it.copy(id = 0L, branchId = toBranchId)) }
        dao.getHabits(userId, characterId, fromBranchId).forEach { dao.insertHabit(it.copy(id = 0L, branchId = toBranchId)) }
        dao.getSkills(userId, characterId, fromBranchId).forEach { dao.insertSkill(it.copy(id = 0L, branchId = toBranchId)) }
        dao.getConflicts(userId, characterId, fromBranchId).forEach { dao.insertConflict(it.copy(id = 0L, branchId = toBranchId)) }
        dao.getHistory(userId, characterId, fromBranchId).forEach { dao.insertHistory(it.copy(id = 0L, branchId = toBranchId)) }
    }

    suspend fun deleteBranchState(userId: Long, characterId: Long, branchId: Long) {
        dao.clearBeliefsForBranch(userId, characterId, branchId)
        dao.clearValuesForBranch(userId, characterId, branchId)
        dao.clearHabitsForBranch(userId, characterId, branchId)
        dao.clearSkillsForBranch(userId, characterId, branchId)
        dao.clearConflictsForBranch(userId, characterId, branchId)
        dao.clearEventsForBranch(userId, characterId, branchId)
        dao.clearHistoryForBranch(userId, characterId, branchId)
        dao.clearProposalsForBranch(userId, characterId, branchId)
    }

    suspend fun deleteEntryArtifacts(userId: Long, characterId: Long, branchId: Long, entryId: Long) {
        dao.deleteEventsForEntry(userId, characterId, branchId, entryId)
        dao.deleteHistoryForEntry(userId, characterId, branchId, entryId)
        dao.deleteProposalsForEntry(userId, characterId, branchId, entryId)
    }

    suspend fun rewindAfterEntry(userId: Long, characterId: Long, branchId: Long, afterEntryId: Long) {
        dao.deleteEventsAfterEntry(userId, characterId, branchId, afterEntryId)
        dao.deleteHistoryAfterEntry(userId, characterId, branchId, afterEntryId)
        dao.deleteProposalsAfterEntry(userId, characterId, branchId, afterEntryId)
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}

internal fun CharacterBeliefEntity.toModel() = CharacterBelief(
    id = id, userId = userId, characterId = characterId, branchId = branchId,
    domain = BeliefDomain.fromId(domain), topicKey = topicKey, content = content,
    priorContent = priorContent, strength = strength, confidence = confidence,
    source = EventSourceType.fromId(source), changeState = DevelopmentChangeState.fromId(changeState),
    isBaseline = isBaseline, isLocked = isLocked, isContradictoryActive = isContradictoryActive,
    contradictoryWithId = contradictoryWithId,
    sourceEventKeys = DevelopmentCodec.decodeEventKeyCsv(sourceEventKeysCsv),
    createdAt = createdAt, updatedAt = updatedAt
)

internal fun CharacterBelief.toEntity() = CharacterBeliefEntity(
    id = id, userId = userId, characterId = characterId, branchId = branchId,
    domain = domain.id, topicKey = topicKey, content = content,
    priorContent = priorContent, strength = strength, confidence = confidence,
    source = source.id, changeState = changeState.id,
    isBaseline = isBaseline, isLocked = isLocked, isContradictoryActive = isContradictoryActive,
    contradictoryWithId = contradictoryWithId,
    sourceEventKeysCsv = DevelopmentCodec.encodeEventKeyCsv(sourceEventKeys),
    createdAt = createdAt, updatedAt = updatedAt
)

internal fun CharacterValueEntity.toModel() = CharacterValue(
    id = id, userId = userId, characterId = characterId, branchId = branchId,
    category = ValueCategory.fromId(category), topicKey = topicKey, title = title,
    description = description, priority = priority, baselinePriority = baselinePriority,
    isBaseline = isBaseline, isLocked = isLocked, conflictNote = conflictNote,
    sourceEventKeys = DevelopmentCodec.decodeEventKeyCsv(sourceEventKeysCsv),
    createdAt = createdAt, updatedAt = updatedAt
)

internal fun CharacterValue.toEntity() = CharacterValueEntity(
    id = id, userId = userId, characterId = characterId, branchId = branchId,
    category = category.id, topicKey = topicKey, title = title,
    description = description, priority = priority, baselinePriority = baselinePriority,
    isBaseline = isBaseline, isLocked = isLocked, conflictNote = conflictNote,
    sourceEventKeysCsv = DevelopmentCodec.encodeEventKeyCsv(sourceEventKeys),
    createdAt = createdAt, updatedAt = updatedAt
)

internal fun CharacterHabitEntity.toModel() = CharacterHabit(
    id = id, userId = userId, characterId = characterId, branchId = branchId,
    kind = HabitKind.fromId(kind), topicKey = topicKey, description = description,
    strength = strength, reinforcementCount = reinforcementCount, status = HabitStatus.fromId(status),
    isBaseline = isBaseline, isLocked = isLocked,
    sourceEventKeys = DevelopmentCodec.decodeEventKeyCsv(sourceEventKeysCsv),
    createdAt = createdAt, updatedAt = updatedAt
)

internal fun CharacterHabit.toEntity() = CharacterHabitEntity(
    id = id, userId = userId, characterId = characterId, branchId = branchId,
    kind = kind.id, topicKey = topicKey, description = description,
    strength = strength, reinforcementCount = reinforcementCount, status = status.id,
    isBaseline = isBaseline, isLocked = isLocked,
    sourceEventKeysCsv = DevelopmentCodec.encodeEventKeyCsv(sourceEventKeys),
    createdAt = createdAt, updatedAt = updatedAt
)

internal fun CharacterSkillEntity.toModel() = CharacterSkill(
    id = id, userId = userId, characterId = characterId, branchId = branchId,
    domain = SkillDomain.fromId(domain), topicKey = topicKey, name = name,
    description = description, proficiency = proficiency, experienceCount = experienceCount,
    acquiredReason = acquiredReason, isBaseline = isBaseline, isLocked = isLocked,
    sourceEventKeys = DevelopmentCodec.decodeEventKeyCsv(sourceEventKeysCsv),
    createdAt = createdAt, updatedAt = updatedAt
)

internal fun CharacterSkill.toEntity() = CharacterSkillEntity(
    id = id, userId = userId, characterId = characterId, branchId = branchId,
    domain = domain.id, topicKey = topicKey, name = name,
    description = description, proficiency = proficiency, experienceCount = experienceCount,
    acquiredReason = acquiredReason, isBaseline = isBaseline, isLocked = isLocked,
    sourceEventKeysCsv = DevelopmentCodec.encodeEventKeyCsv(sourceEventKeys),
    createdAt = createdAt, updatedAt = updatedAt
)

internal fun CharacterInternalConflictEntity.toModel() = CharacterInternalConflict(
    id = id, userId = userId, characterId = characterId, branchId = branchId,
    kind = ConflictKind.fromId(kind), topicKey = topicKey, title = title,
    sideA = sideA, sideB = sideB, tension = tension, isResolved = isResolved,
    resolutionNote = resolutionNote, isLocked = isLocked,
    sourceEventKeys = DevelopmentCodec.decodeEventKeyCsv(sourceEventKeysCsv),
    createdAt = createdAt, updatedAt = updatedAt
)

internal fun CharacterInternalConflict.toEntity() = CharacterInternalConflictEntity(
    id = id, userId = userId, characterId = characterId, branchId = branchId,
    kind = kind.id, topicKey = topicKey, title = title,
    sideA = sideA, sideB = sideB, tension = tension, isResolved = isResolved,
    resolutionNote = resolutionNote, isLocked = isLocked,
    sourceEventKeysCsv = DevelopmentCodec.encodeEventKeyCsv(sourceEventKeys),
    createdAt = createdAt, updatedAt = updatedAt
)

internal fun CharacterDevelopmentHistoryEntity.toModel() = DevelopmentHistoryRecord(
    id = id, userId = userId, characterId = characterId, branchId = branchId,
    entryId = entryId, versionId = versionId, eventKey = eventKey,
    category = DevelopmentCategory.fromId(category), elementId = elementId,
    elementLabel = elementLabel, changeState = DevelopmentChangeState.fromId(changeState),
    significanceLevel = significanceLevel, beforeSummary = beforeSummary,
    afterSummary = afterSummary, reason = reason, sourceType = EventSourceType.fromId(sourceType),
    appliedAutomatically = appliedAutomatically, timestampMs = timestampMs
)

internal fun DevelopmentHistoryRecord.toEntity() = CharacterDevelopmentHistoryEntity(
    id = id, userId = userId, characterId = characterId, branchId = branchId,
    entryId = entryId, versionId = versionId, eventKey = eventKey,
    category = category.id, elementId = elementId,
    elementLabel = elementLabel, changeState = changeState.id,
    significanceLevel = significanceLevel, beforeSummary = beforeSummary,
    afterSummary = afterSummary, reason = reason, sourceType = sourceType.id,
    appliedAutomatically = appliedAutomatically, timestampMs = timestampMs
)

internal fun CharacterDevelopmentProposalEntity.toModel() = DevelopmentChangeProposal(
    id = id, userId = userId, characterId = characterId, branchId = branchId,
    entryId = entryId, versionId = versionId, eventKey = eventKey,
    category = DevelopmentCategory.fromId(category),
    changeState = DevelopmentChangeState.fromId(changeState),
    significance = ExperienceSignificance.fromLevel(significanceLevel),
    targetTopicKey = targetTopicKey, targetTitle = targetTitle,
    proposedContent = proposedContent, proposedDelta = proposedDelta,
    justification = justification, sourceType = EventSourceType.fromId(sourceType),
    domainOrKind = domainOrKind, status = ProposalStatus.fromId(status),
    createdAt = createdAt, decidedAt = decidedAt
)

internal fun DevelopmentChangeProposal.toEntity() = CharacterDevelopmentProposalEntity(
    id = id, userId = userId, characterId = characterId, branchId = branchId,
    entryId = entryId, versionId = versionId, eventKey = eventKey,
    category = category.id, changeState = changeState.id,
    significanceLevel = significance.level, targetTopicKey = targetTopicKey,
    targetTitle = targetTitle, proposedContent = proposedContent,
    proposedDelta = proposedDelta, justification = justification,
    sourceType = sourceType.id, domainOrKind = domainOrKind,
    status = status.id, createdAt = createdAt, decidedAt = decidedAt
)
