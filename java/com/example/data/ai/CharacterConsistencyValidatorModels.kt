package com.example.data.ai

import com.example.data.local.CharacterEmotionEntity
import com.example.data.local.CharacterEntity
import com.example.data.local.CharacterGoalEntity
import com.example.data.local.CharacterRelationshipEntity
import com.example.data.local.MemoryEntity
import java.util.concurrent.ConcurrentHashMap

/**
 * The 6 required dimensions checked by [CharacterConsistencyValidator],
 * plus optional narrative repetition when known facts are restated without purpose.
 */
enum class ConsistencyDimension(val labelRu: String) {
    PERSONALITY("Личность"),
    MEMORY("Память"),
    EMOTION("Эмоции"),
    RELATIONSHIP("Отношения"),
    GOAL("Цели"),
    KNOWLEDGE("Знания")
}

/**
 * Four severity tiers requested for Character Consistency validation.
 */
enum class ConsistencySeverity(val rank: Int, val labelRu: String) {
    ALLOWABLE(0, "Допустимое"),
    MODERATE(1, "Умеренное"),
    SERIOUS(2, "Серьёзное"),
    CRITICAL(3, "Критическое")
}

/**
 * Recommended action chosen based on severity, context, and retry state.
 */
enum class ConsistencyAction(val labelRu: String) {
    ACCEPT("Принять ответ"),
    ACCEPT_AS_DEVELOPMENT("Принять как развитие персонажа"),
    FIX("Исправить ответ"),
    REGENERATE("Перегенерировать"),
    LEAVE_TO_USER("Оставить на усмотрение пользователя")
}

data class ConsistencyFinding(
    val dimension: ConsistencyDimension,
    val severity: ConsistencySeverity,
    val code: String,
    val message: String,
    val excerpt: String = "",
    val justification: String? = null
)

data class ConsistencyValidationRequest(
    val candidateResponse: String,
    val character: CharacterEntity,
    val userMessage: String = "",
    val emotionState: CharacterEmotionEntity? = null,
    val relationshipState: CharacterRelationshipEntity? = null,
    val roomRelationships: List<CharacterRelationshipEntity> = emptyList(),
    val memories: List<MemoryEntity> = emptyList(),
    val goals: List<CharacterGoalEntity> = emptyList(),
    val forbiddenPrivateFacts: List<String> = emptyList(),
    val secretOtherGoals: List<CharacterGoalEntity> = emptyList(),
    val confirmedHistoryHints: List<String> = emptyList(),
    val knownFactStatements: List<String> = emptyList(),
    val recentPeerResponses: List<String> = emptyList(),
    val recentOwnResponses: List<String> = emptyList(),
    val isRoomContext: Boolean = false,
    val sceneState: ScenePresenceState? = null,
    val sceneLocationOrDescription: String? = null,
    val activeParticipantNames: Set<String> = emptySet(),
    val timeElapsedMs: Long = 0L,
    val hasPriorCorrectionAttempt: Boolean = false,
    val nowMs: Long = System.currentTimeMillis(),
    val developmentState: CharacterDevelopmentState? = null
)

data class ConsistencyValidationReport(
    val findings: List<ConsistencyFinding>,
    val highestSeverity: ConsistencySeverity?,
    val recommendedAction: ConsistencyAction,
    val score: Float, // 0f = fully consistent / allowable growth, 1f = severe/critical violation
    val isConsistent: Boolean,
    val hasDevelopmentSignal: Boolean = false,
    val baseCheckerReport: CharacterConsistencyReport? = null,
    val summaryRu: String = ""
) {
    val hasBlockingIssue: Boolean
        get() = highestSeverity == ConsistencySeverity.CRITICAL

    val requiresRetry: Boolean
        get() = recommendedAction == ConsistencyAction.FIX || recommendedAction == ConsistencyAction.REGENERATE
}

data class StateTransitionValidationRequest(
    val character: CharacterEntity,
    val versionIsConfirmed: Boolean,
    val isCancelledOrRejected: Boolean = false,
    val userMessage: String = "",
    val botResponse: String = "",
    val confirmedHistoryHints: List<String> = emptyList(),
    val timeElapsedMs: Long = 0L,
    val currentEmotion: CharacterEmotionEntity? = null,
    val proposedEmotion: CharacterEmotionEntity? = null,
    val currentRelationship: CharacterRelationshipEntity? = null,
    val proposedRelationship: CharacterRelationshipEntity? = null,
    val currentGoals: List<CharacterGoalEntity> = emptyList(),
    val proposedGoals: List<CharacterGoalEntity> = emptyList(),
    val existingMemories: List<MemoryEntity> = emptyList(),
    val proposedMemories: List<ExtractedMemoryCandidate> = emptyList(),
    val proposedWorldConsequence: String? = null,
    val hasVerifiedActionEvidence: Boolean = false
)

data class StateTransitionValidationReport(
    val findings: List<ConsistencyFinding>,
    val highestSeverity: ConsistencySeverity?,
    val recommendedAction: ConsistencyAction,
    val allowEmotionCommit: Boolean,
    val allowRelationshipCommit: Boolean,
    val allowGoalCommit: Boolean,
    val allowMemoryCommit: Boolean,
    val allowWorldCommit: Boolean,
    val blockedMemoryIndices: Set<Int> = emptySet(),
    val summaryRu: String = ""
)

/**
 * Snapshot of mutable character state for a turn or specific response version,
 * supporting baseline rollback, exact per-version switching, deferred confirmation,
 * and durable Room persistence across Android process restarts.
 */
data class TurnStateSnapshot(
    val userId: Long,
    val characterId: Long,
    val entryId: Long,
    val versionId: Long?,
    val isConfirmed: Boolean,
    val preEmotion: CharacterEmotionEntity? = null,
    val preRelationship: CharacterRelationshipEntity? = null,
    val preGoals: List<CharacterGoalEntity> = emptyList(),
    val pendingEmotion: CharacterEmotionEntity? = null,
    val pendingRelationship: CharacterRelationshipEntity? = null,
    val pendingGoals: List<CharacterGoalEntity> = emptyList(),
    val resultEmotion: CharacterEmotionEntity? = null,
    val resultRelationship: CharacterRelationshipEntity? = null,
    val resultGoals: List<CharacterGoalEntity> = emptyList(),
    val resultMemories: List<MemoryEntity> = emptyList(),
    val pendingUserMessage: String = "",
    val pendingBotResponse: String = "",
    val pendingReport: ConsistencyValidationReport? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Thread-safe coordinator backed by an optional [ConsistencySnapshotStore] (Room on Android)
 * ensuring:
 * 1. Cancelled, rejected, or unconfirmed (LEAVE_TO_USER) versions never mutate world state.
 * 2. Pending drafts, turn baselines, per-version states, and applied event keys survive process death.
 * 3. Re-confirming an already applied version is strictly idempotent.
 */
object ConsistencyStateGuard {
    private data class EntryKey(val userId: Long, val characterId: Long, val entryId: Long)
    private data class VersionKey(val userId: Long, val characterId: Long, val entryId: Long, val versionId: Long)

    @Volatile
    private var store: ConsistencySnapshotStore? = null

    @Volatile
    private var hydratedUsers: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    @Volatile
    private var hydratedAll: Boolean = false

    private val pendingByEntry = ConcurrentHashMap<EntryKey, TurnStateSnapshot>()
    private val pendingByVersion = ConcurrentHashMap<VersionKey, TurnStateSnapshot>()
    private val committedSnapshotsByEntry = ConcurrentHashMap<EntryKey, TurnStateSnapshot>()
    private val baselinesByEntry = ConcurrentHashMap<EntryKey, TurnStateSnapshot>()
    private val versionStates = ConcurrentHashMap<VersionKey, TurnStateSnapshot>()
    private val appliedEventKeys = ConcurrentHashMap<Pair<Long, String>, Long>()

    fun attachStore(snapshotStore: ConsistencySnapshotStore?) {
        store = snapshotStore
        hydratedAll = false
        hydratedUsers.clear()
    }

    suspend fun ensureHydrated(userId: Long? = null) {
        val activeStore = store ?: return
        if (userId == null) {
            if (hydratedAll) return
            val records = activeStore.getAll()
            applyLoadedRecords(records)
            hydratedAll = true
        } else {
            if (hydratedAll || userId in hydratedUsers) return
            val records = activeStore.getForUser(userId)
            applyLoadedRecords(records)
            hydratedUsers.add(userId)
        }
    }

    suspend fun reloadFromStore(userId: Long? = null) {
        val activeStore = store ?: return
        if (userId == null) {
            clearMemoryCaches()
            applyLoadedRecords(activeStore.getAll())
            hydratedAll = true
        } else {
            clearUserMemoryCaches(userId)
            applyLoadedRecords(activeStore.getForUser(userId))
            hydratedUsers.add(userId)
        }
    }

    private fun applyLoadedRecords(records: List<PersistedConsistencySnapshot>) {
        for (r in records) {
            val eKey = EntryKey(r.userId, r.characterId, r.entryId)
            when (r.recordKind) {
                ConsistencySnapshotKinds.TURN_BASELINE -> {
                    baselinesByEntry[eKey] = r.toTurnStateSnapshot(isConfirmed = false)
                }
                ConsistencySnapshotKinds.PENDING -> {
                    if (r.status == ConsistencySnapshotKinds.STATUS_PENDING) {
                        val snap = r.toTurnStateSnapshot(isConfirmed = false)
                        pendingByEntry[eKey] = snap
                        if (r.versionId > 0L) {
                            pendingByVersion[VersionKey(r.userId, r.characterId, r.entryId, r.versionId)] = snap
                        }
                    }
                }
                ConsistencySnapshotKinds.VERSION_STATE -> {
                    if (r.status == ConsistencySnapshotKinds.STATUS_CONFIRMED ||
                        r.status == ConsistencySnapshotKinds.STATUS_APPLIED
                    ) {
                        val snap = r.toTurnStateSnapshot(isConfirmed = true)
                        if (r.versionId > 0L) {
                            versionStates[VersionKey(r.userId, r.characterId, r.entryId, r.versionId)] = snap
                        }
                        committedSnapshotsByEntry[eKey] = snap
                        if (r.eventKey.isNotBlank()) {
                            appliedEventKeys[r.userId to r.eventKey] = r.updatedAtMs
                        }
                    }
                }
                ConsistencySnapshotKinds.APPLIED_EVENT -> {
                    if (r.eventKey.isNotBlank() && r.status == ConsistencySnapshotKinds.STATUS_APPLIED) {
                        appliedEventKeys[r.userId to r.eventKey] = r.updatedAtMs
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Durable async operations (used by HygRepository)
    // -------------------------------------------------------------------------

    suspend fun persistBaselineIfAbsent(snapshot: TurnStateSnapshot): TurnStateSnapshot {
        ensureHydrated(snapshot.userId)
        val eKey = EntryKey(snapshot.userId, snapshot.characterId, snapshot.entryId)
        val existing = baselinesByEntry[eKey]
        if (existing != null) return existing
        val baseline = snapshot.copy(versionId = null, isConfirmed = false)
        baselinesByEntry[eKey] = baseline
        store?.upsert(
            PersistedConsistencySnapshot(
                userId = baseline.userId,
                characterId = baseline.characterId,
                entryId = baseline.entryId,
                versionId = 0L,
                recordKind = ConsistencySnapshotKinds.TURN_BASELINE,
                status = ConsistencySnapshotKinds.STATUS_BASELINE,
                preEmotion = baseline.preEmotion,
                preRelationship = baseline.preRelationship,
                preGoals = baseline.preGoals,
                createdAtMs = baseline.createdAtMs,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        return baseline
    }

    suspend fun getBaselineDurable(userId: Long, characterId: Long, entryId: Long): TurnStateSnapshot? {
        ensureHydrated(userId)
        return baselinesByEntry[EntryKey(userId, characterId, entryId)]
    }

    suspend fun persistPending(snapshot: TurnStateSnapshot) {
        ensureHydrated(snapshot.userId)
        recordPending(snapshot)
        val now = System.currentTimeMillis()
        store?.upsert(
            PersistedConsistencySnapshot(
                userId = snapshot.userId,
                characterId = snapshot.characterId,
                entryId = snapshot.entryId,
                versionId = snapshot.versionId ?: 0L,
                recordKind = ConsistencySnapshotKinds.PENDING,
                status = ConsistencySnapshotKinds.STATUS_PENDING,
                preEmotion = snapshot.preEmotion,
                preRelationship = snapshot.preRelationship,
                preGoals = snapshot.preGoals,
                pendingEmotion = snapshot.pendingEmotion,
                pendingRelationship = snapshot.pendingRelationship,
                pendingGoals = snapshot.pendingGoals,
                pendingUserMessage = snapshot.pendingUserMessage,
                pendingBotResponse = snapshot.pendingBotResponse,
                reportSummaryRu = snapshot.pendingReport?.summaryRu.orEmpty(),
                reportSeverity = snapshot.pendingReport?.highestSeverity?.name.orEmpty(),
                reportAction = snapshot.pendingReport?.recommendedAction?.name.orEmpty(),
                reportScore = snapshot.pendingReport?.score ?: 0f,
                createdAtMs = snapshot.createdAtMs,
                updatedAtMs = now
            )
        )
    }

    suspend fun getPendingDurable(
        userId: Long,
        characterId: Long,
        entryId: Long,
        versionId: Long? = null
    ): TurnStateSnapshot? {
        ensureHydrated(userId)
        if (versionId != null && versionId > 0L) {
            pendingByVersion[VersionKey(userId, characterId, entryId, versionId)]?.let { return it }
        }
        val entrySnap = pendingByEntry[EntryKey(userId, characterId, entryId)] ?: return null
        return if (versionId == null || entrySnap.versionId == null || entrySnap.versionId == versionId) entrySnap else null
    }

    suspend fun hasPendingForVersion(userId: Long, characterId: Long, entryId: Long, versionId: Long): Boolean {
        ensureHydrated(userId)
        return pendingByVersion.containsKey(VersionKey(userId, characterId, entryId, versionId))
    }

    suspend fun discardPendingDurable(
        userId: Long,
        characterId: Long,
        entryId: Long,
        versionId: Long? = null
    ) {
        ensureHydrated(userId)
        val eKey = EntryKey(userId, characterId, entryId)
        if (versionId == null) {
            pendingByEntry.remove(eKey)
            val removedKeys = pendingByVersion.keys.filter {
                it.userId == userId && it.characterId == characterId && it.entryId == entryId
            }
            removedKeys.forEach { vKey ->
                pendingByVersion.remove(vKey)
                store?.deleteByKey(userId, entryId, vKey.versionId, ConsistencySnapshotKinds.PENDING)
            }
            store?.deleteByKey(userId, entryId, 0L, ConsistencySnapshotKinds.PENDING)
        } else {
            pendingByVersion.remove(VersionKey(userId, characterId, entryId, versionId))
            val cur = pendingByEntry[eKey]
            if (cur != null && (cur.versionId == null || cur.versionId == versionId)) {
                pendingByEntry.remove(eKey)
            }
            store?.deleteByKey(userId, entryId, versionId, ConsistencySnapshotKinds.PENDING)
        }
    }

    suspend fun persistVersionState(
        snapshot: TurnStateSnapshot,
        eventKey: String = ""
    ) {
        ensureHydrated(snapshot.userId)
        val now = System.currentTimeMillis()
        val confirmed = snapshot.copy(isConfirmed = true)
        val eKey = EntryKey(confirmed.userId, confirmed.characterId, confirmed.entryId)
        val vid = confirmed.versionId ?: 0L

        pendingByEntry.remove(eKey)
        if (vid > 0L) {
            val vKey = VersionKey(confirmed.userId, confirmed.characterId, confirmed.entryId, vid)
            pendingByVersion.remove(vKey)
            versionStates[vKey] = confirmed
            store?.deleteByKey(confirmed.userId, confirmed.entryId, vid, ConsistencySnapshotKinds.PENDING)
        }
        committedSnapshotsByEntry[eKey] = confirmed
        if (eventKey.isNotBlank()) {
            appliedEventKeys[confirmed.userId to eventKey] = now
        }

        store?.upsert(
            PersistedConsistencySnapshot(
                userId = confirmed.userId,
                characterId = confirmed.characterId,
                entryId = confirmed.entryId,
                versionId = vid,
                recordKind = ConsistencySnapshotKinds.VERSION_STATE,
                status = ConsistencySnapshotKinds.STATUS_CONFIRMED,
                eventKey = eventKey,
                preEmotion = confirmed.preEmotion,
                preRelationship = confirmed.preRelationship,
                preGoals = confirmed.preGoals,
                resultEmotion = confirmed.resultEmotion,
                resultRelationship = confirmed.resultRelationship,
                resultGoals = confirmed.resultGoals,
                resultMemories = confirmed.resultMemories,
                createdAtMs = confirmed.createdAtMs,
                updatedAtMs = now
            )
        )
    }

    suspend fun getVersionStateDurable(
        userId: Long,
        characterId: Long,
        entryId: Long,
        versionId: Long
    ): TurnStateSnapshot? {
        ensureHydrated(userId)
        return versionStates[VersionKey(userId, characterId, entryId, versionId)]
    }

    suspend fun hasEventBeenApplied(userId: Long, eventKey: String): Boolean {
        if (eventKey.isBlank()) return false
        ensureHydrated(userId)
        if (appliedEventKeys.containsKey(userId to eventKey)) return true
        val persisted = store?.getByEventKey(userId, eventKey)
        if (persisted != null &&
            (persisted.status == ConsistencySnapshotKinds.STATUS_APPLIED ||
                persisted.status == ConsistencySnapshotKinds.STATUS_CONFIRMED)
        ) {
            appliedEventKeys[userId to eventKey] = persisted.updatedAtMs
            return true
        }
        return false
    }

    suspend fun markEventApplied(userId: Long, characterId: Long, entryId: Long, versionId: Long, eventKey: String) {
        if (eventKey.isBlank()) return
        ensureHydrated(userId)
        val now = System.currentTimeMillis()
        appliedEventKeys[userId to eventKey] = now
        store?.upsert(
            PersistedConsistencySnapshot(
                userId = userId,
                characterId = characterId,
                entryId = entryId,
                versionId = versionId,
                recordKind = ConsistencySnapshotKinds.APPLIED_EVENT,
                status = ConsistencySnapshotKinds.STATUS_APPLIED,
                eventKey = eventKey,
                createdAtMs = now,
                updatedAtMs = now
            )
        )
    }

    suspend fun deleteVersionDurable(userId: Long, characterId: Long, entryId: Long, versionId: Long) {
        ensureHydrated(userId)
        val vKey = VersionKey(userId, characterId, entryId, versionId)
        pendingByVersion.remove(vKey)
        versionStates.remove(vKey)
        val eKey = EntryKey(userId, characterId, entryId)
        if (pendingByEntry[eKey]?.versionId == versionId) pendingByEntry.remove(eKey)
        if (committedSnapshotsByEntry[eKey]?.versionId == versionId) committedSnapshotsByEntry.remove(eKey)
        val confirmKey = ConsistencySnapshotKinds.confirmEventKey(entryId, versionId)
        appliedEventKeys.remove(userId to confirmKey)
        store?.deleteForVersion(userId, entryId, versionId)
    }

    suspend fun deleteEntryDurable(userId: Long, characterId: Long, entryId: Long) {
        ensureHydrated(userId)
        val eKey = EntryKey(userId, characterId, entryId)
        pendingByEntry.remove(eKey)
        committedSnapshotsByEntry.remove(eKey)
        baselinesByEntry.remove(eKey)
        pendingByVersion.keys.removeIf { it.userId == userId && it.characterId == characterId && it.entryId == entryId }
        versionStates.keys.removeIf { it.userId == userId && it.characterId == characterId && it.entryId == entryId }
        appliedEventKeys.keys.removeIf { it.first == userId && it.second.startsWith("confirm:$entryId:") }
        store?.deleteForEntry(userId, entryId)
    }

    suspend fun deleteCharacterDurable(userId: Long, characterId: Long) {
        ensureHydrated(userId)
        pendingByEntry.keys.removeIf { it.userId == userId && it.characterId == characterId }
        committedSnapshotsByEntry.keys.removeIf { it.userId == userId && it.characterId == characterId }
        baselinesByEntry.keys.removeIf { it.userId == userId && it.characterId == characterId }
        pendingByVersion.keys.removeIf { it.userId == userId && it.characterId == characterId }
        versionStates.keys.removeIf { it.userId == userId && it.characterId == characterId }
        store?.deleteForCharacter(userId, characterId)
    }

    suspend fun clearForUserDurable(userId: Long) {
        clearUserMemoryCaches(userId)
        hydratedUsers.remove(userId)
        store?.deleteAllForUser(userId)
    }

    // -------------------------------------------------------------------------
    // Synchronous cache API (preserved for backwards compatibility & fast checks)
    // -------------------------------------------------------------------------

    fun recordPending(snapshot: TurnStateSnapshot) {
        val eKey = EntryKey(snapshot.userId, snapshot.characterId, snapshot.entryId)
        val pending = snapshot.copy(isConfirmed = false)
        pendingByEntry[eKey] = pending
        snapshot.versionId?.takeIf { it > 0L }?.let { vid ->
            pendingByVersion[VersionKey(snapshot.userId, snapshot.characterId, snapshot.entryId, vid)] = pending
        }
        baselinesByEntry.putIfAbsent(eKey, pending.copy(versionId = null))
    }

    fun getPending(userId: Long, characterId: Long, entryId: Long): TurnStateSnapshot? =
        pendingByEntry[EntryKey(userId, characterId, entryId)]

    fun consumePending(
        userId: Long,
        characterId: Long,
        entryId: Long,
        versionId: Long? = null
    ): TurnStateSnapshot? {
        val eKey = EntryKey(userId, characterId, entryId)
        if (versionId != null && versionId > 0L) {
            val fromVer = pendingByVersion.remove(VersionKey(userId, characterId, entryId, versionId))
            if (fromVer != null) {
                if (pendingByEntry[eKey]?.versionId == versionId) pendingByEntry.remove(eKey)
                return fromVer
            }
        }
        val existing = pendingByEntry[eKey] ?: return null
        if (versionId != null && existing.versionId != null && existing.versionId != versionId) {
            return null
        }
        existing.versionId?.takeIf { it > 0L }?.let {
            pendingByVersion.remove(VersionKey(userId, characterId, entryId, it))
        }
        return pendingByEntry.remove(eKey)
    }

    fun discardPending(userId: Long, characterId: Long, entryId: Long, versionId: Long? = null) {
        val eKey = EntryKey(userId, characterId, entryId)
        if (versionId == null) {
            pendingByEntry.remove(eKey)
            pendingByVersion.keys.removeIf { it.userId == userId && it.characterId == characterId && it.entryId == entryId }
        } else {
            pendingByVersion.remove(VersionKey(userId, characterId, entryId, versionId))
            val current = pendingByEntry[eKey]
            if (current != null && (current.versionId == null || current.versionId == versionId)) {
                pendingByEntry.remove(eKey)
            }
        }
    }

    fun recordCommittedSnapshot(snapshot: TurnStateSnapshot) {
        val eKey = EntryKey(snapshot.userId, snapshot.characterId, snapshot.entryId)
        val confirmed = snapshot.copy(isConfirmed = true)
        pendingByEntry.remove(eKey)
        baselinesByEntry.putIfAbsent(eKey, confirmed.copy(versionId = null, isConfirmed = false))
        confirmed.versionId?.takeIf { it > 0L }?.let { vid ->
            val vKey = VersionKey(confirmed.userId, confirmed.characterId, confirmed.entryId, vid)
            pendingByVersion.remove(vKey)
            versionStates[vKey] = confirmed
        }
        committedSnapshotsByEntry[eKey] = confirmed
        if (committedSnapshotsByEntry.size > 200) {
            val oldest = committedSnapshotsByEntry.entries.minByOrNull { it.value.createdAtMs }?.key
            if (oldest != null) committedSnapshotsByEntry.remove(oldest)
        }
    }

    fun getCommittedSnapshot(userId: Long, characterId: Long, entryId: Long): TurnStateSnapshot? =
        committedSnapshotsByEntry[EntryKey(userId, characterId, entryId)]

    fun consumeCommittedSnapshot(userId: Long, characterId: Long, entryId: Long): TurnStateSnapshot? =
        committedSnapshotsByEntry.remove(EntryKey(userId, characterId, entryId))

    fun clearForUser(userId: Long) {
        clearUserMemoryCaches(userId)
    }

    /**
     * Simulates Android process death in JVM tests: clears ALL in-memory caches
     * while keeping the attached [ConsistencySnapshotStore] untouched.
     */
    fun simulateProcessRestartForTests() {
        clearMemoryCaches()
        hydratedAll = false
        hydratedUsers.clear()
    }

    fun clearAllForTests() {
        clearMemoryCaches()
        hydratedAll = false
        hydratedUsers.clear()
        store = null
    }

    private fun clearUserMemoryCaches(userId: Long) {
        pendingByEntry.keys.removeIf { it.userId == userId }
        pendingByVersion.keys.removeIf { it.userId == userId }
        committedSnapshotsByEntry.keys.removeIf { it.userId == userId }
        baselinesByEntry.keys.removeIf { it.userId == userId }
        versionStates.keys.removeIf { it.userId == userId }
        appliedEventKeys.keys.removeIf { it.first == userId }
    }

    private fun clearMemoryCaches() {
        pendingByEntry.clear()
        pendingByVersion.clear()
        committedSnapshotsByEntry.clear()
        baselinesByEntry.clear()
        versionStates.clear()
        appliedEventKeys.clear()
    }
}

