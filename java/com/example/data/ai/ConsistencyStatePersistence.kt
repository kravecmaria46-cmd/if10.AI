package com.example.data.ai

import com.example.data.local.CharacterEmotionEntity
import com.example.data.local.CharacterGoalEntity
import com.example.data.local.CharacterRelationshipEntity
import com.example.data.local.ConsistencyStateSnapshotDao
import com.example.data.local.ConsistencyStateSnapshotEntity
import com.example.data.local.MemoryEntity
import java.util.concurrent.ConcurrentHashMap

object ConsistencySnapshotKinds {
    const val TURN_BASELINE = "TURN_BASELINE"
    const val PENDING = "PENDING"
    const val VERSION_STATE = "VERSION_STATE"
    const val APPLIED_EVENT = "APPLIED_EVENT"

    const val STATUS_BASELINE = "BASELINE"
    const val STATUS_PENDING = "PENDING"
    const val STATUS_CONFIRMED = "CONFIRMED"
    const val STATUS_APPLIED = "APPLIED"
    const val STATUS_REJECTED = "REJECTED"

    fun confirmEventKey(entryId: Long, versionId: Long): String = "confirm:$entryId:$versionId"
}

/**
 * Pure-Kotlin lossless serializer for state snapshots (zero org.json / Android dependency),
 * ensuring Room persistence and JVM unit tests share identical round-trip semantics.
 */
object ConsistencySnapshotCodec {
    private const val NULL_TOKEN = "\u0000NULL\u0000"
    private const val FIELD_SEP = '\u001F' // unit separator
    private const val ROW_SEP = '\u001E'   // record separator

    private fun encStr(value: String?): String {
        if (value == null) return NULL_TOKEN
        return value
            .replace("\\", "\\\\")
            .replace("\u001F", "\\f")
            .replace("\u001E", "\\r")
            .replace("\n", "\\n")
            .replace("\r", "\\c")
    }

    private fun decStr(raw: String): String? {
        if (raw == NULL_TOKEN) return null
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (raw[i + 1]) {
                    '\\' -> { sb.append('\\'); i += 2; continue }
                    'f' -> { sb.append('\u001F'); i += 2; continue }
                    'r' -> { sb.append('\u001E'); i += 2; continue }
                    'n' -> { sb.append('\n'); i += 2; continue }
                    'c' -> { sb.append('\r'); i += 2; continue }
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    private fun packFields(fields: List<String>): String = fields.joinToString(FIELD_SEP.toString())

    private fun unpackFields(raw: String): List<String> = raw.split(FIELD_SEP)

    private fun packRows(rows: List<String>): String =
        if (rows.isEmpty()) "" else rows.joinToString(ROW_SEP.toString())

    private fun unpackRows(raw: String): List<String> =
        if (raw.isBlank() || raw == "[]") emptyList() else raw.split(ROW_SEP).filter { it.isNotEmpty() }

    fun encodeEmotion(e: CharacterEmotionEntity?): String {
        if (e == null) return ""
        return packFields(
            listOf(
                e.id.toString(),
                e.userId.toString(),
                e.characterId.toString(),
                encStr(e.moodLabel),
                e.trust.toString(),
                e.affection.toString(),
                e.irritation.toString(),
                e.fear.toString(),
                e.interest.toString(),
                e.fatigue.toString(),
                e.updatedAt.toString()
            )
        )
    }

    fun decodeEmotion(raw: String): CharacterEmotionEntity? {
        if (raw.isBlank()) return null
        val p = unpackFields(raw)
        if (p.size < 11) return null
        return runCatching {
            CharacterEmotionEntity(
                id = p[0].toLong(),
                userId = p[1].toLong(),
                characterId = p[2].toLong(),
                moodLabel = decStr(p[3]).orEmpty().ifBlank { "Спокойный" },
                trust = p[4].toInt(),
                affection = p[5].toInt(),
                irritation = p[6].toInt(),
                fear = p[7].toInt(),
                interest = p[8].toInt(),
                fatigue = p[9].toInt(),
                updatedAt = p[10].toLong()
            )
        }.getOrNull()
    }

    fun encodeRelationship(r: CharacterRelationshipEntity?): String {
        if (r == null) return ""
        return packFields(
            listOf(
                r.id.toString(),
                r.userId.toString(),
                r.characterId.toString(),
                r.relatedCharacterId.toString(),
                encStr(r.relationshipType),
                encStr(r.description),
                r.strength.toString(),
                r.createdAt.toString(),
                encStr(r.targetType),
                encStr(r.targetPersonaId?.toString()),
                r.trust.toString(),
                r.respect.toString(),
                r.affection.toString(),
                r.liking.toString(),
                r.romanticInterest.toString(),
                r.irritation.toString(),
                r.resentment.toString(),
                r.fear.toString(),
                r.safety.toString(),
                r.familiarity.toString(),
                r.loyalty.toString(),
                r.dependence.toString(),
                encStr(r.initialStateJson),
                encStr(r.historyJson),
                encStr(r.changeReasons),
                r.confidence.toString(),
                r.isManualOverride.toString(),
                encStr(r.appliedEventKeysCsv),
                r.lastEventAt.toString(),
                r.updatedAt.toString()
            )
        )
    }

    fun decodeRelationship(raw: String): CharacterRelationshipEntity? {
        if (raw.isBlank()) return null
        val p = unpackFields(raw)
        if (p.size < 30) return null
        return runCatching {
            CharacterRelationshipEntity(
                id = p[0].toLong(),
                userId = p[1].toLong(),
                characterId = p[2].toLong(),
                relatedCharacterId = p[3].toLong(),
                relationshipType = decStr(p[4]).orEmpty(),
                description = decStr(p[5]),
                strength = p[6].toInt(),
                createdAt = p[7].toLong(),
                targetType = decStr(p[8]).orEmpty().ifBlank { "character" },
                targetPersonaId = decStr(p[9])?.toLongOrNull(),
                trust = p[10].toInt(),
                respect = p[11].toInt(),
                affection = p[12].toInt(),
                liking = p[13].toInt(),
                romanticInterest = p[14].toInt(),
                irritation = p[15].toInt(),
                resentment = p[16].toInt(),
                fear = p[17].toInt(),
                safety = p[18].toInt(),
                familiarity = p[19].toInt(),
                loyalty = p[20].toInt(),
                dependence = p[21].toInt(),
                initialStateJson = decStr(p[22]).orEmpty(),
                historyJson = decStr(p[23]).orEmpty(),
                changeReasons = decStr(p[24]).orEmpty(),
                confidence = p[25].toFloat(),
                isManualOverride = p[26].toBoolean(),
                appliedEventKeysCsv = decStr(p[27]).orEmpty(),
                lastEventAt = p[28].toLong(),
                updatedAt = p[29].toLong()
            )
        }.getOrNull()
    }

    fun encodeGoals(goals: List<CharacterGoalEntity>): String = packRows(
        goals.map { g ->
            packFields(
                listOf(
                    g.id.toString(),
                    g.userId.toString(),
                    g.characterId.toString(),
                    encStr(g.title),
                    encStr(g.description),
                    encStr(g.originReason),
                    encStr(g.internalMotivation),
                    g.importance.toString(),
                    g.urgency.toString(),
                    encStr(g.timeHorizon),
                    encStr(g.achievementConditions),
                    g.progress.toString(),
                    encStr(g.dependencyGoalIdsCsv),
                    encStr(g.obstaclesJson),
                    encStr(g.requiredResourcesJson),
                    encStr(g.risksJson),
                    encStr(g.affectedParticipantsJson),
                    encStr(g.knownByParticipantsCsv),
                    encStr(g.suspectedByParticipantsCsv),
                    encStr(g.conflictsJson),
                    encStr(g.currentIntention),
                    encStr(g.strategyNotes),
                    encStr(g.secrecyLevel),
                    encStr(g.status),
                    encStr(g.epistemicOrigin),
                    encStr(g.reliability),
                    g.isManualOverride.toString(),
                    encStr(g.appliedEventKeysCsv),
                    encStr(g.historyJson),
                    encStr(g.deadlineAt?.toString()),
                    g.createdAt.toString(),
                    g.updatedAt.toString()
                )
            )
        }
    )

    fun decodeGoals(raw: String): List<CharacterGoalEntity> =
        unpackRows(raw).mapNotNull { row ->
            val p = unpackFields(row)
            if (p.size < 32) return@mapNotNull null
            runCatching {
                CharacterGoalEntity(
                    id = p[0].toLong(),
                    userId = p[1].toLong(),
                    characterId = p[2].toLong(),
                    title = decStr(p[3]).orEmpty(),
                    description = decStr(p[4]).orEmpty(),
                    originReason = decStr(p[5]).orEmpty(),
                    internalMotivation = decStr(p[6]).orEmpty(),
                    importance = p[7].toInt(),
                    urgency = p[8].toInt(),
                    timeHorizon = decStr(p[9]).orEmpty(),
                    achievementConditions = decStr(p[10]).orEmpty(),
                    progress = p[11].toInt(),
                    dependencyGoalIdsCsv = decStr(p[12]).orEmpty(),
                    obstaclesJson = decStr(p[13]).orEmpty(),
                    requiredResourcesJson = decStr(p[14]).orEmpty(),
                    risksJson = decStr(p[15]).orEmpty(),
                    affectedParticipantsJson = decStr(p[16]).orEmpty(),
                    knownByParticipantsCsv = decStr(p[17]).orEmpty(),
                    suspectedByParticipantsCsv = decStr(p[18]).orEmpty(),
                    conflictsJson = decStr(p[19]).orEmpty(),
                    currentIntention = decStr(p[20]).orEmpty(),
                    strategyNotes = decStr(p[21]).orEmpty(),
                    secrecyLevel = decStr(p[22]).orEmpty(),
                    status = decStr(p[23]).orEmpty(),
                    epistemicOrigin = decStr(p[24]).orEmpty(),
                    reliability = decStr(p[25]).orEmpty(),
                    isManualOverride = p[26].toBoolean(),
                    appliedEventKeysCsv = decStr(p[27]).orEmpty(),
                    historyJson = decStr(p[28]).orEmpty(),
                    deadlineAt = decStr(p[29])?.toLongOrNull(),
                    createdAt = p[30].toLong(),
                    updatedAt = p[31].toLong()
                )
            }.getOrNull()
        }

    fun encodeMemories(memories: List<MemoryEntity>): String = packRows(
        memories.map { m ->
            packFields(
                listOf(
                    m.id.toString(),
                    m.userId.toString(),
                    encStr(m.characterId?.toString()),
                    encStr(m.personaId?.toString()),
                    encStr(m.roomId?.toString()),
                    encStr(m.content),
                    encStr(m.memoryType),
                    encStr(m.category),
                    m.importance.toString(),
                    m.isAuto.toString(),
                    m.isPinned.toString(),
                    m.isEnabled.toString(),
                    m.accessCount.toString(),
                    m.lastAccessed.toString(),
                    m.createdAt.toString(),
                    encStr(m.embeddingJson),
                    encStr(m.contextTagsCsv),
                    encStr(m.emotionalTagsCsv),
                    encStr(m.reliability),
                    encStr(m.sourceType),
                    encStr(m.perspective),
                    encStr(m.participantsCsv),
                    m.eventDate.toString(),
                    m.isPermanent.toString(),
                    m.decayScore.toString(),
                    encStr(m.sourceEntryId?.toString()),
                    encStr(m.relatedMemoryIdsCsv),
                    encStr(m.contradictionNote),
                    encStr(m.revisionHistoryJson),
                    m.updatedAt.toString()
                )
            )
        }
    )

    fun decodeMemories(raw: String): List<MemoryEntity> =
        unpackRows(raw).mapNotNull { row ->
            val p = unpackFields(row)
            if (p.size < 30) return@mapNotNull null
            runCatching {
                MemoryEntity(
                    id = p[0].toLong(),
                    userId = p[1].toLong(),
                    characterId = decStr(p[2])?.toLongOrNull(),
                    personaId = decStr(p[3])?.toLongOrNull(),
                    roomId = decStr(p[4])?.toLongOrNull(),
                    content = decStr(p[5]).orEmpty(),
                    memoryType = decStr(p[6]).orEmpty(),
                    category = decStr(p[7]).orEmpty(),
                    importance = p[8].toFloat(),
                    isAuto = p[9].toBoolean(),
                    isPinned = p[10].toBoolean(),
                    isEnabled = p[11].toBoolean(),
                    accessCount = p[12].toInt(),
                    lastAccessed = p[13].toLong(),
                    createdAt = p[14].toLong(),
                    embeddingJson = decStr(p[15]).orEmpty(),
                    contextTagsCsv = decStr(p[16]).orEmpty(),
                    emotionalTagsCsv = decStr(p[17]).orEmpty(),
                    reliability = decStr(p[18]).orEmpty(),
                    sourceType = decStr(p[19]).orEmpty(),
                    perspective = decStr(p[20]).orEmpty(),
                    participantsCsv = decStr(p[21]).orEmpty(),
                    eventDate = p[22].toLong(),
                    isPermanent = p[23].toBoolean(),
                    decayScore = p[24].toFloat(),
                    sourceEntryId = decStr(p[25])?.toLongOrNull(),
                    relatedMemoryIdsCsv = decStr(p[26]).orEmpty(),
                    contradictionNote = decStr(p[27]),
                    revisionHistoryJson = decStr(p[28]).orEmpty(),
                    updatedAt = p[29].toLong()
                )
            }.getOrNull()
        }
}

/**
 * Pure-Kotlin DTO mirroring [ConsistencyStateSnapshotEntity] so [ConsistencyStateGuard]
 * works identically over Room on Android and over in-memory stores in JVM tests.
 */
data class PersistedConsistencySnapshot(
    val userId: Long,
    val characterId: Long,
    val entryId: Long,
    val versionId: Long = 0L,
    val recordKind: String,
    val status: String,
    val eventKey: String = "",
    val preEmotion: CharacterEmotionEntity? = null,
    val preRelationship: CharacterRelationshipEntity? = null,
    val preGoals: List<CharacterGoalEntity> = emptyList(),
    val resultEmotion: CharacterEmotionEntity? = null,
    val resultRelationship: CharacterRelationshipEntity? = null,
    val resultGoals: List<CharacterGoalEntity> = emptyList(),
    val resultMemories: List<MemoryEntity> = emptyList(),
    val pendingEmotion: CharacterEmotionEntity? = null,
    val pendingRelationship: CharacterRelationshipEntity? = null,
    val pendingGoals: List<CharacterGoalEntity> = emptyList(),
    val pendingUserMessage: String = "",
    val pendingBotResponse: String = "",
    val reportSummaryRu: String = "",
    val reportSeverity: String = "",
    val reportAction: String = "",
    val reportScore: Float = 0f,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    fun toEntity(): ConsistencyStateSnapshotEntity = ConsistencyStateSnapshotEntity(
        userId = userId,
        characterId = characterId,
        entryId = entryId,
        versionId = versionId,
        recordKind = recordKind,
        status = status,
        eventKey = eventKey,
        preEmotionJson = ConsistencySnapshotCodec.encodeEmotion(preEmotion),
        preRelationshipJson = ConsistencySnapshotCodec.encodeRelationship(preRelationship),
        preGoalsJson = ConsistencySnapshotCodec.encodeGoals(preGoals),
        resultEmotionJson = ConsistencySnapshotCodec.encodeEmotion(resultEmotion),
        resultRelationshipJson = ConsistencySnapshotCodec.encodeRelationship(resultRelationship),
        resultGoalsJson = ConsistencySnapshotCodec.encodeGoals(resultGoals),
        resultMemoriesJson = ConsistencySnapshotCodec.encodeMemories(resultMemories),
        pendingEmotionJson = ConsistencySnapshotCodec.encodeEmotion(pendingEmotion),
        pendingRelationshipJson = ConsistencySnapshotCodec.encodeRelationship(pendingRelationship),
        pendingGoalsJson = ConsistencySnapshotCodec.encodeGoals(pendingGoals),
        pendingUserMessage = pendingUserMessage,
        pendingBotResponse = pendingBotResponse,
        reportSummaryRu = reportSummaryRu,
        reportSeverity = reportSeverity,
        reportAction = reportAction,
        reportScore = reportScore,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs
    )

    fun toTurnStateSnapshot(isConfirmed: Boolean): TurnStateSnapshot {
        val report = if (reportSummaryRu.isNotBlank() || reportAction.isNotBlank()) {
            val sev = runCatching { ConsistencySeverity.valueOf(reportSeverity) }.getOrNull()
            val act = runCatching { ConsistencyAction.valueOf(reportAction) }.getOrNull()
                ?: ConsistencyAction.LEAVE_TO_USER
            ConsistencyValidationReport(
                findings = emptyList(),
                highestSeverity = sev,
                recommendedAction = act,
                score = reportScore,
                isConsistent = sev == null || sev == ConsistencySeverity.ALLOWABLE,
                summaryRu = reportSummaryRu
            )
        } else null
        return TurnStateSnapshot(
            userId = userId,
            characterId = characterId,
            entryId = entryId,
            versionId = versionId.takeIf { it > 0L },
            isConfirmed = isConfirmed,
            preEmotion = preEmotion,
            preRelationship = preRelationship,
            preGoals = preGoals,
            pendingEmotion = pendingEmotion,
            pendingRelationship = pendingRelationship,
            pendingGoals = pendingGoals,
            resultEmotion = resultEmotion,
            resultRelationship = resultRelationship,
            resultGoals = resultGoals,
            resultMemories = resultMemories,
            pendingUserMessage = pendingUserMessage,
            pendingBotResponse = pendingBotResponse,
            pendingReport = report,
            createdAtMs = createdAtMs
        )
    }

    companion object {
        fun fromEntity(e: ConsistencyStateSnapshotEntity): PersistedConsistencySnapshot =
            PersistedConsistencySnapshot(
                userId = e.userId,
                characterId = e.characterId,
                entryId = e.entryId,
                versionId = e.versionId,
                recordKind = e.recordKind,
                status = e.status,
                eventKey = e.eventKey,
                preEmotion = ConsistencySnapshotCodec.decodeEmotion(e.preEmotionJson),
                preRelationship = ConsistencySnapshotCodec.decodeRelationship(e.preRelationshipJson),
                preGoals = ConsistencySnapshotCodec.decodeGoals(e.preGoalsJson),
                resultEmotion = ConsistencySnapshotCodec.decodeEmotion(e.resultEmotionJson),
                resultRelationship = ConsistencySnapshotCodec.decodeRelationship(e.resultRelationshipJson),
                resultGoals = ConsistencySnapshotCodec.decodeGoals(e.resultGoalsJson),
                resultMemories = ConsistencySnapshotCodec.decodeMemories(e.resultMemoriesJson),
                pendingEmotion = ConsistencySnapshotCodec.decodeEmotion(e.pendingEmotionJson),
                pendingRelationship = ConsistencySnapshotCodec.decodeRelationship(e.pendingRelationshipJson),
                pendingGoals = ConsistencySnapshotCodec.decodeGoals(e.pendingGoalsJson),
                pendingUserMessage = e.pendingUserMessage,
                pendingBotResponse = e.pendingBotResponse,
                reportSummaryRu = e.reportSummaryRu,
                reportSeverity = e.reportSeverity,
                reportAction = e.reportAction,
                reportScore = e.reportScore,
                createdAtMs = e.createdAtMs,
                updatedAtMs = e.updatedAtMs
            )
    }
}

interface ConsistencySnapshotStore {
    suspend fun upsert(record: PersistedConsistencySnapshot)
    suspend fun getAll(): List<PersistedConsistencySnapshot>
    suspend fun getForUser(userId: Long): List<PersistedConsistencySnapshot>
    suspend fun getByEventKey(userId: Long, eventKey: String): PersistedConsistencySnapshot?
    suspend fun deleteByKey(userId: Long, entryId: Long, versionId: Long, recordKind: String)
    suspend fun deleteForVersion(userId: Long, entryId: Long, versionId: Long)
    suspend fun deleteForEntry(userId: Long, entryId: Long)
    suspend fun deleteForCharacter(userId: Long, characterId: Long)
    suspend fun deleteAllForUser(userId: Long)
}

class RoomConsistencySnapshotStore(
    private val dao: ConsistencyStateSnapshotDao
) : ConsistencySnapshotStore {
    override suspend fun upsert(record: PersistedConsistencySnapshot) {
        dao.upsert(record.toEntity())
    }

    override suspend fun getAll(): List<PersistedConsistencySnapshot> =
        dao.getAll().map(PersistedConsistencySnapshot::fromEntity)

    override suspend fun getForUser(userId: Long): List<PersistedConsistencySnapshot> =
        dao.getAllForUser(userId).map(PersistedConsistencySnapshot::fromEntity)

    override suspend fun getByEventKey(userId: Long, eventKey: String): PersistedConsistencySnapshot? =
        dao.getByEventKey(userId, eventKey)?.let(PersistedConsistencySnapshot::fromEntity)

    override suspend fun deleteByKey(userId: Long, entryId: Long, versionId: Long, recordKind: String) {
        dao.deleteByKey(userId, entryId, versionId, recordKind)
    }

    override suspend fun deleteForVersion(userId: Long, entryId: Long, versionId: Long) {
        dao.deleteForVersion(userId, entryId, versionId)
    }

    override suspend fun deleteForEntry(userId: Long, entryId: Long) {
        dao.deleteForEntry(userId, entryId)
    }

    override suspend fun deleteForCharacter(userId: Long, characterId: Long) {
        dao.deleteForCharacter(userId, characterId)
    }

    override suspend fun deleteAllForUser(userId: Long) {
        dao.deleteAllForUser(userId)
    }
}

/**
 * JVM-only store simulating Room durability across process restarts in unit tests.
 */
class InMemoryConsistencySnapshotStore : ConsistencySnapshotStore {
    private data class RowKey(val userId: Long, val entryId: Long, val versionId: Long, val recordKind: String)
    private val rows = ConcurrentHashMap<RowKey, PersistedConsistencySnapshot>()

    override suspend fun upsert(record: PersistedConsistencySnapshot) {
        // Round-trip through entity codec so tests also verify serialization losslessness
        val persisted = PersistedConsistencySnapshot.fromEntity(record.toEntity())
        rows[RowKey(persisted.userId, persisted.entryId, persisted.versionId, persisted.recordKind)] = persisted
    }

    override suspend fun getAll(): List<PersistedConsistencySnapshot> =
        rows.values.sortedBy { it.updatedAtMs }

    override suspend fun getForUser(userId: Long): List<PersistedConsistencySnapshot> =
        rows.values.filter { it.userId == userId }.sortedBy { it.updatedAtMs }

    override suspend fun getByEventKey(userId: Long, eventKey: String): PersistedConsistencySnapshot? =
        rows.values.firstOrNull { it.userId == userId && it.eventKey == eventKey }

    override suspend fun deleteByKey(userId: Long, entryId: Long, versionId: Long, recordKind: String) {
        rows.remove(RowKey(userId, entryId, versionId, recordKind))
    }

    override suspend fun deleteForVersion(userId: Long, entryId: Long, versionId: Long) {
        rows.keys.removeIf { it.userId == userId && it.entryId == entryId && it.versionId == versionId }
    }

    override suspend fun deleteForEntry(userId: Long, entryId: Long) {
        rows.keys.removeIf { it.userId == userId && it.entryId == entryId }
    }

    override suspend fun deleteForCharacter(userId: Long, characterId: Long) {
        rows.entries.removeIf { it.value.userId == userId && it.value.characterId == characterId }
    }

    override suspend fun deleteAllForUser(userId: Long) {
        rows.keys.removeIf { it.userId == userId }
    }
}
