package com.example.data.ai

import com.example.data.local.CharacterEmotionEntity
import com.example.data.local.CharacterEntity
import com.example.data.local.CharacterRelationshipEntity
import com.example.data.local.MemoryEntity
import com.example.data.local.PersonaEntity
import com.example.data.local.RoomChatMessageEntity
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Semantic categories of dialogue/plot events that can meaningfully evolve a directed relationship.
 * Greetings, small talk, message counts, and generic compliments are intentionally excluded.
 */
enum class RelationshipEventType(
    val id: String,
    val labelRu: String,
    val labelEn: String
) {
    PROMISE_KEPT("promise_kept", "сдержанное обещание", "kept promise"),
    PROMISE_BROKEN("promise_broken", "нарушенное обещание", "broken promise"),
    HELP_OR_SUPPORT("help_or_support", "помощь и поддержка", "help and support"),
    BETRAYAL("betrayal", "предательство", "betrayal"),
    LIE_OR_CONCEALMENT("lie_or_concealment", "ложь или сокрытие правды", "lie or concealment"),
    ADMITTED_MISTAKE_OR_APOLOGY("admitted_mistake", "признание ошибки и извинение", "admitted mistake or apology"),
    RESPECT_SHOWN("respect_shown", "проявление уважения", "respect shown"),
    DISRESPECT_OR_INSULT("disrespect_or_insult", "неуважение или оскорбление", "disrespect or insult"),
    BOUNDARY_VIOLATION("boundary_violation", "нарушение личных границ", "boundary violation"),
    CONFLICT("conflict", "открытый конфликт", "open conflict"),
    RECONCILIATION("reconciliation", "попытка примирения", "reconciliation attempt"),
    SHARED_HARDSHIP("shared_hardship", "совместно пережитое испытание", "shared hardship"),
    VULNERABILITY_SHARED("vulnerability_shared", "искреннее признание и уязвимость", "shared vulnerability"),
    THREAT_OR_HARM("threat_or_harm", "угроза или причинение вреда", "threat or harm"),
    PROTECTION("protection", "защита в опасный момент", "protection"),
    CARE_OR_WARMTH("care_or_warmth", "забота и участие", "care and warmth"),
    REFUSAL_TO_HELP("refusal_to_help", "отказ помочь", "refusal to help"),
    CIRCUMSTANCE_CHANGE("circumstance_change", "изменение обстоятельств", "circumstance shift"),
    ROMANTIC_GESTURE("romantic_gesture", "явное романтическое проявление", "explicit romantic gesture");

    companion object {
        fun fromId(raw: String): RelationshipEventType? =
            entries.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) }
    }
}

enum class EventTense(val id: String) {
    CURRENT_SCENE("current_scene"),
    PAST_REPORT("past_report"),
    FUTURE_OR_CONDITIONAL("future_or_conditional")
}

enum class EpistemicStatus(val id: String) {
    CONFIRMED("CONFIRMED"),
    INFERRED("INFERRED"),
    AMBIGUOUS("AMBIGUOUS"),
    UNKNOWN("UNKNOWN"),
    REJECTED("REJECTED");

    companion object {
        fun fromId(raw: String?): EpistemicStatus? =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) }
    }
}

enum class WitnessPresenceStatus(val id: String) {
    ROOM_MEMBER("ROOM_MEMBER"),
    SCENE_ACTIVE("SCENE_ACTIVE"),
    CONFIRMED_WITNESS("CONFIRMED_WITNESS"),
    INFORMED_LATER("INFORMED_LATER"),
    UNKNOWN("UNKNOWN")
}

enum class EventFactuality(
    val id: String,
    val isFactual: Boolean,
    val allowsMetricMutation: Boolean
) {
    CONFIRMED_FACT("CONFIRMED_FACT", isFactual = true, allowsMetricMutation = true),
    SELF_CLAIM("SELF_CLAIM", isFactual = true, allowsMetricMutation = true),
    PAST_EVENT_REPORT("PAST_EVENT_REPORT", isFactual = false, allowsMetricMutation = false),
    ACCUSATION_UNVERIFIED("ACCUSATION_UNVERIFIED", isFactual = false, allowsMetricMutation = false),
    HEARSAY_OPINION("HEARSAY_OPINION", isFactual = false, allowsMetricMutation = false),
    HYPOTHETICAL("HYPOTHETICAL", isFactual = false, allowsMetricMutation = false),
    CONDITIONAL_INTENT("CONDITIONAL_INTENT", isFactual = false, allowsMetricMutation = false),
    QUOTED_SPEECH("QUOTED_SPEECH", isFactual = false, allowsMetricMutation = false),
    RHETORICAL_IRONY("RHETORICAL_IRONY", isFactual = false, allowsMetricMutation = false),
    NEGATED("NEGATED", isFactual = false, allowsMetricMutation = false)
}

enum class VoluntarinessStatus(val id: String, val labelRu: String) {
    VOLUNTARY("voluntary", "добровольное действие"),
    RELUCTANT("reluctant", "нехотя / без желания"),
    COERCED("coerced", "под давлением или принуждением"),
    FEAR_DRIVEN("fear_driven", "из страха последствий"),
    UNKNOWN("unknown", "добровольность не установлена");

    companion object {
        fun fromId(raw: String?): VoluntarinessStatus? =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) }
    }
}

enum class SincerityStatus(val id: String, val labelRu: String) {
    GENUINE_SINCERE("genuine_sincere", "искренне и бескорыстно"),
    CALCULATING("calculating", "из расчёта / с умыслом обязать"),
    PRAGMATIC("pragmatic", "прагматичный интерес / личная выгода"),
    UNKNOWN("unknown", "искренность не установлена");

    companion object {
        fun fromId(raw: String?): SincerityStatus? =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) }
    }
}

enum class EventMotivation(val id: String, val labelRu: String) {
    GENUINE_SINCERE("genuine_sincere", "искреннее бескорыстное действие"),
    SELF_SERVING("self_serving", "поступок из выгоды или расчёта"),
    COERCED_OR_OBLIGATED("coerced", "действие под давлением или по принуждению"),
    FEAR_DRIVEN("fear_driven", "действие из страха последствий"),
    RELUCTANT_PRAGMATIC("reluctant_pragmatic", "вынужденный, нехотя или прагматичный шаг"),
    AMBIGUOUS("ambiguous", "неясный или неустановленный мотив");

    companion object {
        fun fromId(raw: String?): EventMotivation? = when (raw?.trim()?.lowercase()) {
            "genuine_voluntary" -> GENUINE_SINCERE
            else -> entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) }
        }
    }
}

data class MotivationAssessment(
    val motivation: EventMotivation,
    val voluntariness: VoluntarinessStatus,
    val sincerity: SincerityStatus,
    val basis: String
)

enum class AddresseeStatus(val id: String) {
    EXPLICIT_SINGLE("explicit_single"),
    CONTEXTUAL_SINGLE("contextual_single"),
    GROUP_CONFIRMED("group_confirmed"),
    AMBIGUOUS("ambiguous"),
    NONE("none")
}

enum class KnowledgeBasis(val id: String) {
    DIRECT_PARTICIPANT("direct_participant"),
    CONFIRMED_WITNESS("confirmed_witness"),
    HEARSAY_REPORTED("hearsay_reported"),
    UNCONFIRMED("unconfirmed")
}

/** Level B — subjective emotional perception of an event by a specific character. */
data class CharacterEventPerception(
    val perceiverName: String,
    val emotionalImpactIntensity: Float,
    val feltThreat: Boolean = false,
    val feltCare: Boolean = false,
    val feltOffense: Boolean = false,
    val feltWarmth: Boolean = false,
    val feltVulnerability: Boolean = false,
    val perceptionSummary: String
)

/** Level C — subjective attribution of motive & sincerity by a specific character. */
data class CharacterEventInterpretation(
    val attributedMotive: EventMotivation,
    val perceivedSincerity: Float,
    val seesThreatOrCalculation: Boolean,
    val seesGenuineGoodwill: Boolean,
    val interpretationConfidence: Float,
    val uncertaintyNote: String? = null,
    val interpretationSummary: String,
    val voluntariness: VoluntarinessStatus = VoluntarinessStatus.UNKNOWN,
    val sincerityStatus: SincerityStatus = SincerityStatus.UNKNOWN
)

/** Level A — objective event candidate with contextual factuality, epistemic status, and addressee certainty. */
data class RelationshipEventCandidate(
    val eventKey: String,
    val eventType: RelationshipEventType,
    val actorName: String,
    val actorIsPersona: Boolean,
    val actorCharacterId: Long? = null,
    val targetName: String,
    val targetIsPersona: Boolean,
    val targetCharacterId: Long? = null,
    val witnessNames: Set<String> = emptySet(),
    val summary: String,
    val severity: Float = 0.6f,
    val isIntentional: Boolean = true,
    val isRomanticContextExplicit: Boolean = false,
    val reliability: MemoryReliability = MemoryReliability.EXPLICIT,
    val timestamp: Long = System.currentTimeMillis(),
    val factuality: EventFactuality = EventFactuality.CONFIRMED_FACT,
    val tense: EventTense = EventTense.CURRENT_SCENE,
    val motivation: EventMotivation = EventMotivation.AMBIGUOUS,
    val voluntariness: VoluntarinessStatus = VoluntarinessStatus.UNKNOWN,
    val sincerity: SincerityStatus = SincerityStatus.UNKNOWN,
    val addresseeStatus: AddresseeStatus = AddresseeStatus.EXPLICIT_SINGLE,
    val sourceOfInfo: String = actorName,
    val confidence: Float = 0.85f,
    val knowledgeBasis: KnowledgeBasis = KnowledgeBasis.DIRECT_PARTICIPANT,
    val contentFingerprint: String = "",
    val epistemicStatus: EpistemicStatus = EpistemicStatus.CONFIRMED,
    val classificationBasis: String = ""
)

/** Non-mutating observation (accusations, hearsay, quotes, hypotheticals, irony/sarcasm, ambiguous addressees). */
data class RelationshipObservation(
    val key: String,
    val eventType: RelationshipEventType? = null,
    val factuality: EventFactuality,
    val tense: EventTense,
    val addresseeStatus: AddresseeStatus,
    val actorName: String,
    val targetName: String?,
    val sourceOfInfo: String,
    val confidence: Float,
    val summary: String,
    val rawExcerpt: String,
    val timestamp: Long,
    val epistemicStatus: EpistemicStatus = EpistemicStatus.UNKNOWN,
    val classificationBasis: String = "",
    val literalText: String? = null,
    val suspectedMeaning: String? = null
)

/** Secondary telling: a character later informs a confirmed listener about another event/person. */
data class HearsayReport(
    val key: String,
    val informantName: String,
    val recipientName: String,
    val recipientCharacterId: Long?,
    val subjectMentioned: String,
    val reportedContent: String,
    val timestamp: Long,
    val epistemicStatus: EpistemicStatus = EpistemicStatus.INFERRED,
    val confidence: Float = 0.45f,
    val classificationBasis: String = "hearsay_telling"
)

data class RelationshipExtractionResult(
    val confirmedEvents: List<RelationshipEventCandidate>,
    val unconfirmedObservations: List<RelationshipObservation>,
    val hearsayReports: List<HearsayReport> = emptyList(),
    val addresseeStatus: AddresseeStatus = AddresseeStatus.NONE
)

data class RelationshipHistoryEntry(
    val timestamp: Long,
    val eventType: String,
    val actorName: String,
    val targetName: String,
    val reason: String,
    val deltaSummary: String,
    val witnessesCsv: String,
    val reliability: String,
    val confidence: Float,
    val factuality: String = EventFactuality.CONFIRMED_FACT.id,
    val perceptionSummary: String = "",
    val interpretationSummary: String = "",
    val knowledgeBasis: String = KnowledgeBasis.DIRECT_PARTICIPANT.id,
    val sourceOfInfo: String = actorName,
    val epistemicStatus: String = EpistemicStatus.CONFIRMED.id,
    val classificationBasis: String = "",
    val voluntariness: String = VoluntarinessStatus.UNKNOWN.id,
    val sincerity: String = SincerityStatus.UNKNOWN.id
)

data class RelationshipBaselineSnapshot(
    val relationshipType: String,
    val trust: Int,
    val respect: Int,
    val affection: Int,
    val liking: Int,
    val romanticInterest: Int,
    val irritation: Int,
    val resentment: Int,
    val fear: Int,
    val safety: Int,
    val familiarity: Int,
    val loyalty: Int,
    val dependence: Int
)

data class RelationshipUpdateOutcome(
    val updated: CharacterRelationshipEntity,
    val appliedEvents: List<RelationshipEventCandidate>,
    val wasModified: Boolean,
    val skippedManualLock: Boolean = false,
    val notableMemoryNote: String? = null,
    val lastPerception: CharacterEventPerception? = null,
    val lastInterpretation: CharacterEventInterpretation? = null
)

data class WitnessParticipantRecord(
    val participantName: String,
    val presenceStatus: WitnessPresenceStatus,
    val epistemicStatus: EpistemicStatus,
    val enteredAtMs: Long? = null,
    val classificationBasis: String
)

enum class ScenePresenceEventType(val id: String) {
    SCENE_STARTED("SCENE_STARTED"),
    ENTER("ENTER"),
    EXIT("EXIT"),
    SCENE_ENDED("SCENE_ENDED");

    companion object {
        fun fromId(raw: String?): ScenePresenceEventType? =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) }
    }
}

data class SceneBoundary(
    val sceneId: String,
    val sceneNumber: Int,
    val startedAtMs: Long,
    val endedAtMs: Long? = null,
    val isActive: Boolean = true
)

data class ScenePresenceEvent(
    val sceneId: String,
    val sequenceOrder: Int,
    val eventType: ScenePresenceEventType,
    val participantName: String = "",
    val participantCharacterId: Long? = null,
    val timestampMs: Long,
    val eventKey: String,
    val basis: String = ""
)

data class ScenePresenceState(
    val roomId: Long,
    val currentScene: SceneBoundary,
    val archivedScenes: List<SceneBoundary> = emptyList(),
    val events: List<ScenePresenceEvent> = emptyList(),
    val processedEventKeys: Set<String> = emptySet()
)

data class SceneWitnessAssessment(
    val confirmedWitnesses: Set<String>,
    val statusByName: Map<String, WitnessParticipantRecord>,
    val unknownParticipants: Set<String>,
    val departedParticipants: Set<String>,
    val sceneId: String? = null
)

/**
 * Authoritative, scene-bounded tracker of explicit scene entry, exit, temporary absence,
 * return, and scene-end boundaries.
 * Guarantees:
 * - Idempotent ENTER/EXIT processing (repeated ENTER does not create duplicate events).
 * - Ending a scene closes the previous boundary so old messages NEVER leak into a new scene.
 * - Room membership alone never grants scene presence.
 */
object ScenePresenceTracker {
    private const val MAX_EVENTS_PER_ROOM = 120
    private const val MAX_KEYS_PER_ROOM = 160

    fun startScene(
        roomId: Long,
        nowMs: Long = System.currentTimeMillis(),
        sceneNumber: Int = 1
    ): ScenePresenceState {
        val safeTs = if (nowMs > 0L) nowMs else System.currentTimeMillis()
        val sceneId = "room_${roomId}_scene_$sceneNumber"
        val boundary = SceneBoundary(
            sceneId = sceneId,
            sceneNumber = sceneNumber,
            startedAtMs = safeTs,
            endedAtMs = null,
            isActive = true
        )
        val startKey = "scene_start:$sceneId:$safeTs"
        return ScenePresenceState(
            roomId = roomId,
            currentScene = boundary,
            archivedScenes = emptyList(),
            events = listOf(
                ScenePresenceEvent(
                    sceneId = sceneId,
                    sequenceOrder = 1,
                    eventType = ScenePresenceEventType.SCENE_STARTED,
                    timestampMs = safeTs,
                    eventKey = startKey,
                    basis = "scene_created"
                )
            ),
            processedEventKeys = setOf(startKey)
        )
    }

    fun endScene(
        state: ScenePresenceState,
        nowMs: Long = System.currentTimeMillis(),
        startNextScene: Boolean = false
    ): ScenePresenceState {
        val baseEndTs = maxOf(nowMs, state.currentScene.startedAtMs)
        var updated = state
        if (state.currentScene.isActive) {
            val closed = state.currentScene.copy(endedAtMs = baseEndTs, isActive = false)
            val nextSeq = (state.events.maxOfOrNull { it.sequenceOrder } ?: 0) + 1
            val endKey = "scene_end:${closed.sceneId}:$baseEndTs"
            val endEvent = ScenePresenceEvent(
                sceneId = closed.sceneId,
                sequenceOrder = nextSeq,
                eventType = ScenePresenceEventType.SCENE_ENDED,
                timestampMs = baseEndTs,
                eventKey = endKey,
                basis = "scene_ended"
            )
            updated = state.copy(
                currentScene = closed,
                events = (state.events + endEvent).takeLast(MAX_EVENTS_PER_ROOM),
                processedEventKeys = (state.processedEventKeys + endKey).toList().takeLast(MAX_KEYS_PER_ROOM).toSet()
            )
        }
        return if (startNextScene) {
            startNewScene(updated, maxOf(nowMs, (updated.currentScene.endedAtMs ?: baseEndTs) + 1L))
        } else {
            updated
        }
    }

    fun startNewScene(
        state: ScenePresenceState,
        nowMs: Long = System.currentTimeMillis()
    ): ScenePresenceState {
        val closedState = if (state.currentScene.isActive) {
            endScene(state, nowMs, startNextScene = false)
        } else {
            state
        }
        val prevBoundary = closedState.currentScene
        val nextNum = prevBoundary.sceneNumber + 1
        val nextStartTs = maxOf(nowMs, (prevBoundary.endedAtMs ?: prevBoundary.startedAtMs) + 1L)
        val nextId = "room_${closedState.roomId}_scene_$nextNum"
        val nextBoundary = SceneBoundary(
            sceneId = nextId,
            sceneNumber = nextNum,
            startedAtMs = nextStartTs,
            endedAtMs = null,
            isActive = true
        )
        val nextSeq = (closedState.events.maxOfOrNull { it.sequenceOrder } ?: 0) + 1
        val startKey = "scene_start:$nextId:$nextStartTs"
        val startEvent = ScenePresenceEvent(
            sceneId = nextId,
            sequenceOrder = nextSeq,
            eventType = ScenePresenceEventType.SCENE_STARTED,
            timestampMs = nextStartTs,
            eventKey = startKey,
            basis = "new_scene_after_${prevBoundary.sceneId}"
        )
        return closedState.copy(
            currentScene = nextBoundary,
            archivedScenes = (closedState.archivedScenes + prevBoundary).takeLast(12),
            events = (closedState.events + startEvent).takeLast(MAX_EVENTS_PER_ROOM),
            processedEventKeys = (closedState.processedEventKeys + startKey).toList().takeLast(MAX_KEYS_PER_ROOM).toSet()
        )
    }

    fun ensureActiveScene(
        state: ScenePresenceState,
        nowMs: Long = System.currentTimeMillis()
    ): ScenePresenceState = if (state.currentScene.isActive) state else startNewScene(state, nowMs)

    fun recordEnter(
        state: ScenePresenceState,
        participantName: String,
        participantCharacterId: Long? = null,
        timestampMs: Long = System.currentTimeMillis(),
        eventKey: String? = null,
        basis: String = "explicit_scene_enter"
    ): ScenePresenceState {
        val cleanName = participantName.trim()
        if (cleanName.isEmpty()) return state
        val activeState = ensureActiveScene(state, timestampMs)
        val scene = activeState.currentScene
        val effectiveTs = maxOf(timestampMs, scene.startedAtMs)

        if (!eventKey.isNullOrBlank() && eventKey in activeState.processedEventKeys) {
            return activeState
        }

        val lastParticipantEvent = activeState.events
            .filter {
                it.sceneId == scene.sceneId &&
                    it.participantName.equals(cleanName, ignoreCase = true) &&
                    (it.eventType == ScenePresenceEventType.ENTER || it.eventType == ScenePresenceEventType.EXIT)
            }
            .maxWithOrNull(compareBy({ it.timestampMs }, { it.sequenceOrder }))

        // Strict idempotency: already ENTERED in this active scene without intervening EXIT -> never duplicate ENTER
        if (lastParticipantEvent?.eventType == ScenePresenceEventType.ENTER) {
            return if (!eventKey.isNullOrBlank()) {
                activeState.copy(
                    processedEventKeys = (activeState.processedEventKeys + eventKey).toList().takeLast(MAX_KEYS_PER_ROOM).toSet()
                )
            } else {
                activeState
            }
        }

        val nextSeq = (activeState.events.maxOfOrNull { it.sequenceOrder } ?: 0) + 1
        val finalKey = eventKey?.takeIf { it.isNotBlank() }
            ?: "enter:${scene.sceneId}:${cleanName.lowercase()}:$nextSeq"
        val ev = ScenePresenceEvent(
            sceneId = scene.sceneId,
            sequenceOrder = nextSeq,
            eventType = ScenePresenceEventType.ENTER,
            participantName = cleanName,
            participantCharacterId = participantCharacterId,
            timestampMs = effectiveTs,
            eventKey = finalKey,
            basis = basis
        )
        return activeState.copy(
            events = (activeState.events + ev).takeLast(MAX_EVENTS_PER_ROOM),
            processedEventKeys = (activeState.processedEventKeys + finalKey).toList().takeLast(MAX_KEYS_PER_ROOM).toSet()
        )
    }

    fun recordExit(
        state: ScenePresenceState,
        participantName: String,
        participantCharacterId: Long? = null,
        timestampMs: Long = System.currentTimeMillis(),
        eventKey: String? = null,
        basis: String = "explicit_scene_exit"
    ): ScenePresenceState {
        val cleanName = participantName.trim()
        if (cleanName.isEmpty() || !state.currentScene.isActive) return state
        val scene = state.currentScene
        val effectiveTs = maxOf(timestampMs, scene.startedAtMs)

        if (!eventKey.isNullOrBlank() && eventKey in state.processedEventKeys) {
            return state
        }

        val lastParticipantEvent = state.events
            .filter {
                it.sceneId == scene.sceneId &&
                    it.participantName.equals(cleanName, ignoreCase = true) &&
                    (it.eventType == ScenePresenceEventType.ENTER || it.eventType == ScenePresenceEventType.EXIT)
            }
            .maxWithOrNull(compareBy({ it.timestampMs }, { it.sequenceOrder }))

        if (lastParticipantEvent?.eventType == ScenePresenceEventType.EXIT) {
            return if (!eventKey.isNullOrBlank()) {
                state.copy(
                    processedEventKeys = (state.processedEventKeys + eventKey).toList().takeLast(MAX_KEYS_PER_ROOM).toSet()
                )
            } else {
                state
            }
        }

        val nextSeq = (state.events.maxOfOrNull { it.sequenceOrder } ?: 0) + 1
        val finalKey = eventKey?.takeIf { it.isNotBlank() }
            ?: "exit:${scene.sceneId}:${cleanName.lowercase()}:$nextSeq"
        val ev = ScenePresenceEvent(
            sceneId = scene.sceneId,
            sequenceOrder = nextSeq,
            eventType = ScenePresenceEventType.EXIT,
            participantName = cleanName,
            participantCharacterId = participantCharacterId,
            timestampMs = effectiveTs,
            eventKey = finalKey,
            basis = basis
        )
        return state.copy(
            events = (state.events + ev).takeLast(MAX_EVENTS_PER_ROOM),
            processedEventKeys = (state.processedEventKeys + finalKey).toList().takeLast(MAX_KEYS_PER_ROOM).toSet()
        )
    }

    fun isPresentAt(
        state: ScenePresenceState,
        participantName: String,
        atTimestampMs: Long = Long.MAX_VALUE,
        sceneId: String? = null
    ): Boolean {
        val targetBoundary = when {
            sceneId != null -> (listOf(state.currentScene) + state.archivedScenes).firstOrNull { it.sceneId == sceneId }
            atTimestampMs == Long.MAX_VALUE -> state.currentScene.takeIf { it.isActive }
            else -> (listOf(state.currentScene) + state.archivedScenes)
                .lastOrNull { atTimestampMs >= it.startedAtMs && (it.endedAtMs == null || atTimestampMs <= it.endedAtMs) }
        } ?: return false

        val clean = participantName.trim()
        val lastAtOrBefore = state.events
            .filter {
                it.sceneId == targetBoundary.sceneId &&
                    it.participantName.equals(clean, ignoreCase = true) &&
                    it.timestampMs <= atTimestampMs &&
                    (it.eventType == ScenePresenceEventType.ENTER || it.eventType == ScenePresenceEventType.EXIT)
            }
            .maxWithOrNull(compareBy({ it.timestampMs }, { it.sequenceOrder }))
            ?: return false

        return lastAtOrBefore.eventType == ScenePresenceEventType.ENTER
    }

    fun activeParticipants(
        state: ScenePresenceState,
        atTimestampMs: Long = Long.MAX_VALUE
    ): Set<String> {
        val scene = if (atTimestampMs == Long.MAX_VALUE) {
            state.currentScene.takeIf { it.isActive } ?: return emptySet()
        } else {
            (listOf(state.currentScene) + state.archivedScenes)
                .lastOrNull { atTimestampMs >= it.startedAtMs && (it.endedAtMs == null || atTimestampMs <= it.endedAtMs) }
                ?: return emptySet()
        }
        return state.events
            .filter { it.sceneId == scene.sceneId && it.participantName.isNotBlank() }
            .map { it.participantName }
            .distinctBy { it.lowercase() }
            .filter { name -> isPresentAt(state, name, atTimestampMs, scene.sceneId) }
            .toSet()
    }
}

/** Pure-Kotlin serializer for [ScenePresenceState] (zero org.json dependency for JVM tests). */
object ScenePresenceCodec {
    private fun esc(s: String): String =
        s.replace("\\", "\\\\").replace("|", "\\p").replace("\n", "\\n").replace("\r", "")

    private fun unesc(s: String): String {
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            if (ch == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    '\\' -> { sb.append('\\'); i += 2; continue }
                    'p' -> { sb.append('|'); i += 2; continue }
                    'n' -> { sb.append(' '); i += 2; continue }
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    private fun splitLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '\\' && i + 1 < line.length) {
                cur.append(ch).append(line[i + 1])
                i += 2
            } else if (ch == '|') {
                out += unesc(cur.toString())
                cur.clear()
                i++
            } else {
                cur.append(ch)
                i++
            }
        }
        out += unesc(cur.toString())
        return out
    }

    fun encode(state: ScenePresenceState): String = buildString {
        append("R|").append(state.roomId).append('\n')
        fun appendBoundary(tag: String, b: SceneBoundary) {
            append(tag).append('|')
                .append(esc(b.sceneId)).append('|')
                .append(b.sceneNumber).append('|')
                .append(b.startedAtMs).append('|')
                .append(b.endedAtMs?.toString() ?: "").append('|')
                .append(b.isActive).append('\n')
        }
        appendBoundary("C", state.currentScene)
        state.archivedScenes.forEach { appendBoundary("A", it) }
        state.events.forEach { e ->
            append("E|")
                .append(esc(e.sceneId)).append('|')
                .append(e.sequenceOrder).append('|')
                .append(e.eventType.id).append('|')
                .append(esc(e.participantName)).append('|')
                .append(e.participantCharacterId?.toString() ?: "").append('|')
                .append(e.timestampMs).append('|')
                .append(esc(e.eventKey)).append('|')
                .append(esc(e.basis)).append('\n')
        }
    }.trimEnd('\n')

    fun decode(raw: String?): ScenePresenceState? {
        if (raw.isNullOrBlank()) return null
        var roomId = 0L
        var current: SceneBoundary? = null
        val archived = mutableListOf<SceneBoundary>()
        val events = mutableListOf<ScenePresenceEvent>()
        val keys = mutableSetOf<String>()

        raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            val p = splitLine(line)
            when (p.firstOrNull()) {
                "R" -> roomId = p.getOrNull(1)?.toLongOrNull() ?: 0L
                "C", "A" -> if (p.size >= 6) {
                    val b = SceneBoundary(
                        sceneId = p[1],
                        sceneNumber = p[2].toIntOrNull() ?: 1,
                        startedAtMs = p[3].toLongOrNull() ?: 0L,
                        endedAtMs = p[4].toLongOrNull(),
                        isActive = p[5].toBooleanStrictOrNull() ?: (p[0] == "C")
                    )
                    if (p[0] == "C") current = b else archived += b
                }
                "E" -> if (p.size >= 9) {
                    val type = ScenePresenceEventType.fromId(p[3]) ?: return@forEach
                    val evKey = p[7]
                    val ev = ScenePresenceEvent(
                        sceneId = p[1],
                        sequenceOrder = p[2].toIntOrNull() ?: 0,
                        eventType = type,
                        participantName = p[4],
                        participantCharacterId = p[5].toLongOrNull(),
                        timestampMs = p[6].toLongOrNull() ?: 0L,
                        eventKey = evKey,
                        basis = p[8]
                    )
                    events += ev
                    if (evKey.isNotBlank()) keys += evKey
                }
            }
        }
        val activeBoundary = current ?: return null
        return ScenePresenceState(
            roomId = roomId,
            currentScene = activeBoundary,
            archivedScenes = archived,
            events = events,
            processedEventKeys = keys
        )
    }
}

/**
 * Conservative scene-witness resolver:
 * - Room membership NEVER grants witness status.
 * - Bare name mentions in dialogue NEVER imply scene presence.
 * - Another character's speech line NEVER serves as physical proof of a 3rd party's presence.
 * - Strictly isolates scenes via [ScenePresenceState] temporal & scene boundaries so old messages
 *   from ended scenes NEVER confirm presence in a new scene.
 * - Preserves EpistemicStatus.UNKNOWN when presence cannot be reliably verified.
 */
object RelationshipWitnessResolver {
    internal val departureRegex = Regex(
        "(?:^|[^\\p{L}])(?:ушёл|ушла|вышел|вышла|покинул[а]?\\s+комнат[а-яё]*|удалил[а]?сь|скрыл[а]?сь\\s+за\\s+дверь|left\\s+the\\s+room)(?=$|[^\\p{L}])",
        RegexOption.IGNORE_CASE
    )
    internal val returnRegex = Regex(
        "(?:^|[^\\p{L}])(?:вернул[а]?сь|вошёл|вошла|зашёл|зашла|пришёл|пришла|entered|came\\s+back)(?=$|[^\\p{L}])",
        RegexOption.IGNORE_CASE
    )
    private val futureOrHypotheticalClauseRegex = Regex(
        "(?:^|[^\\p{L}])(?:если|бы|когда\\s+прид|скоро|завтра|не\\s+(?:вошёл|вошла|пришёл|пришла|вернул[а]?сь))(?=$|[^\\p{L}])",
        RegexOption.IGNORE_CASE
    )

    fun isSelfDepartureMessage(content: String): Boolean {
        val strippedLow = CharacterConsistencyChecker.stripQuotedSpeech(content).lowercase()
        val hasFuture = futureOrHypotheticalClauseRegex.containsMatchIn(strippedLow)
        return !hasFuture && departureRegex.containsMatchIn(strippedLow) && !returnRegex.containsMatchIn(strippedLow)
    }

    fun isSelfReturnMessage(content: String): Boolean {
        val strippedLow = CharacterConsistencyChecker.stripQuotedSpeech(content).lowercase()
        val hasFuture = futureOrHypotheticalClauseRegex.containsMatchIn(strippedLow)
        return !hasFuture && returnRegex.containsMatchIn(strippedLow)
    }

    fun resolveScenePresence(
        actorName: String,
        recentMessages: List<RoomChatMessageEntity>,
        allRoomCharacters: List<CharacterEntity>,
        persona: PersonaEntity?,
        confirmedActiveResponders: Set<String> = emptySet(),
        eventTimestampMs: Long = Long.MAX_VALUE,
        eventMessageId: Long = Long.MAX_VALUE,
        sceneWindow: Int = 6,
        sceneState: ScenePresenceState? = null
    ): SceneWitnessAssessment {
        val confirmed = linkedSetOf<String>()
        val cleanActor = actorName.trim()
        val basisByName = linkedMapOf<String, Pair<WitnessPresenceStatus, String>>()
        val enteredAtByName = linkedMapOf<String, Long>()

        val validNames = (allRoomCharacters.map { it.name.trim() } + listOfNotNull(persona?.name?.trim()))
            .filter { it.isNotEmpty() }
            .distinct()

        fun canonicalName(raw: String): String? =
            validNames.firstOrNull { it.equals(raw.trim(), ignoreCase = true) }

        val effectiveCutoffTs = if (eventTimestampMs <= 0L) Long.MAX_VALUE else eventTimestampMs

        // Select the authoritative scene boundary if ScenePresenceState is provided
        val targetBoundary: SceneBoundary? = if (sceneState != null) {
            if (effectiveCutoffTs == Long.MAX_VALUE) {
                sceneState.currentScene.takeIf { it.isActive }
            } else {
                (listOf(sceneState.currentScene) + sceneState.archivedScenes)
                    .lastOrNull {
                        effectiveCutoffTs >= it.startedAtMs &&
                            (it.endedAtMs == null || effectiveCutoffTs <= it.endedAtMs)
                    }
                    ?: if (sceneState.currentScene.isActive && effectiveCutoffTs < sceneState.currentScene.startedAtMs) null else null
            }
        } else null

        if (cleanActor.isNotEmpty()) {
            val canon = canonicalName(cleanActor) ?: cleanActor
            confirmed += canon
            basisByName[canon] = WitnessPresenceStatus.CONFIRMED_WITNESS to "event_actor"
        }

        val leftInScene = mutableSetOf<String>()
        val enteredAfterEvent = mutableSetOf<String>()
        val latestExplicitEventTs = mutableMapOf<String, Long>()

        // 1. Apply explicit sequential ENTER/EXIT events scoped strictly to targetBoundary
        if (sceneState != null && targetBoundary != null) {
            val sceneEvents = sceneState.events
                .filter { it.sceneId == targetBoundary.sceneId && it.participantName.isNotBlank() }
                .sortedWith(compareBy({ it.timestampMs }, { it.sequenceOrder }))

            for (ev in sceneEvents) {
                val canon = canonicalName(ev.participantName) ?: ev.participantName.trim()
                if (ev.timestampMs > effectiveCutoffTs) {
                    if (ev.eventType == ScenePresenceEventType.ENTER && canon !in confirmed) {
                        enteredAfterEvent += canon
                        basisByName.putIfAbsent(canon, WitnessPresenceStatus.ROOM_MEMBER to "entered_after_event")
                    }
                    continue
                }
                latestExplicitEventTs[canon] = ev.timestampMs
                when (ev.eventType) {
                    ScenePresenceEventType.ENTER -> {
                        leftInScene -= canon
                        confirmed += canon
                        enteredAtByName[canon] = ev.timestampMs
                        basisByName[canon] = WitnessPresenceStatus.CONFIRMED_WITNESS to ev.basis.ifBlank { "explicit_scene_enter" }
                    }
                    ScenePresenceEventType.EXIT -> {
                        leftInScene += canon
                        confirmed -= canon
                        enteredAtByName.remove(canon)
                        basisByName[canon] = WitnessPresenceStatus.UNKNOWN to ev.basis.ifBlank { "exited_before_event" }
                    }
                    else -> Unit
                }
            }
        }

        // 2. Scope recentMessages strictly to the active scene boundary (ended scenes NEVER leak into new scenes!)
        val scopedMessages = when {
            sceneState == null -> recentMessages
            targetBoundary == null -> emptyList()
            else -> recentMessages.filter { msg ->
                val isAfterBoundary = if (targetBoundary.sceneNumber > 1 || sceneState.archivedScenes.isNotEmpty()) {
                    msg.timestamp > 0L && msg.timestamp >= targetBoundary.startedAtMs
                } else {
                    msg.timestamp <= 0L || msg.timestamp >= targetBoundary.startedAtMs
                }
                val isBeforeEnd = targetBoundary.endedAtMs == null || msg.timestamp <= targetBoundary.endedAtMs
                isAfterBoundary && isBeforeEnd
            }
        }

        val hasOrderedIds = eventMessageId in 1L until Long.MAX_VALUE && scopedMessages.any { it.id > 0L }
        val windowMessages = scopedMessages.takeLast(sceneWindow.coerceAtLeast(1))

        for (msg in windowMessages) {
            val isAfterById = hasOrderedIds && msg.id > eventMessageId
            val isAfterByTs = effectiveCutoffTs < Long.MAX_VALUE && msg.timestamp > 0L && msg.timestamp > effectiveCutoffTs
            val senderCanon = canonicalName(msg.senderName) ?: continue

            if (isAfterById || isAfterByTs) {
                if (senderCanon !in confirmed) {
                    enteredAfterEvent += senderCanon
                    basisByName.putIfAbsent(senderCanon, WitnessPresenceStatus.ROOM_MEMBER to "entered_after_event")
                }
                continue
            }

            // Respect chronological superiority of explicit ScenePresenceEvent over older chat messages
            val explicitTs = latestExplicitEventTs[senderCanon]
            if (explicitTs != null && msg.timestamp > 0L && explicitTs > msg.timestamp) {
                continue
            }

            // ONLY senderCanon's OWN turn or self-departure updates senderCanon's status.
            // Another character's line NEVER proves physical presence of a third party!
            val stripped = CharacterConsistencyChecker.stripQuotedSpeech(msg.content)
            val low = stripped.lowercase()
            if (departureRegex.containsMatchIn(low) && !returnRegex.containsMatchIn(low)) {
                leftInScene += senderCanon
                confirmed -= senderCanon
                enteredAtByName.remove(senderCanon)
                basisByName[senderCanon] = WitnessPresenceStatus.UNKNOWN to "departed_before_event"
            } else {
                leftInScene -= senderCanon
                confirmed += senderCanon
                enteredAtByName.putIfAbsent(senderCanon, msg.timestamp)
                basisByName[senderCanon] = WitnessPresenceStatus.CONFIRMED_WITNESS to "scene_turn_at_or_before_event"
            }
        }

        for (name in confirmedActiveResponders) {
            val clean = name.trim()
            if (clean.isEmpty()) continue
            val canon = canonicalName(clean) ?: clean
            if (canon !in leftInScene && canon !in enteredAfterEvent) {
                confirmed += canon
                basisByName[canon] = WitnessPresenceStatus.CONFIRMED_WITNESS to "confirmed_active_responder"
            }
        }

        val statusByName = linkedMapOf<String, WitnessParticipantRecord>()
        val unknownSet = linkedSetOf<String>()
        for (name in (validNames + confirmed).distinct()) {
            if (name in confirmed) {
                val (pStatus, basis) = basisByName[name]
                    ?: (WitnessPresenceStatus.CONFIRMED_WITNESS to "confirmed_scene_participant")
                statusByName[name] = WitnessParticipantRecord(
                    participantName = name,
                    presenceStatus = pStatus,
                    epistemicStatus = EpistemicStatus.CONFIRMED,
                    enteredAtMs = enteredAtByName[name],
                    classificationBasis = basis
                )
            } else {
                val (pStatus, basis) = basisByName[name]
                    ?: (WitnessPresenceStatus.UNKNOWN to "no_confirmed_scene_presence")
                unknownSet += name
                statusByName[name] = WitnessParticipantRecord(
                    participantName = name,
                    presenceStatus = pStatus,
                    epistemicStatus = EpistemicStatus.UNKNOWN,
                    enteredAtMs = null,
                    classificationBasis = basis
                )
            }
        }

        return SceneWitnessAssessment(
            confirmedWitnesses = confirmed,
            statusByName = statusByName,
            unknownParticipants = unknownSet,
            departedParticipants = leftInScene,
            sceneId = targetBoundary?.sceneId ?: sceneState?.currentScene?.sceneId
        )
    }

    fun resolveConfirmedSceneWitnesses(
        actorName: String,
        recentMessages: List<RoomChatMessageEntity>,
        allRoomCharacters: List<CharacterEntity>,
        persona: PersonaEntity?,
        confirmedActiveResponders: Set<String> = emptySet(),
        eventTimestampMs: Long = Long.MAX_VALUE,
        eventMessageId: Long = Long.MAX_VALUE,
        sceneWindow: Int = 6,
        sceneState: ScenePresenceState? = null
    ): Set<String> = resolveScenePresence(
        actorName = actorName,
        recentMessages = recentMessages,
        allRoomCharacters = allRoomCharacters,
        persona = persona,
        confirmedActiveResponders = confirmedActiveResponders,
        eventTimestampMs = eventTimestampMs,
        eventMessageId = eventMessageId,
        sceneWindow = sceneWindow,
        sceneState = sceneState
    ).confirmedWitnesses
}

/**
 * Pure-Kotlin codecs for baseline snapshot, bounded event history (with Level B/C audit),
 * deterministic turn/content fingerprints, and idempotent event keys.
 * Uses zero org.json / Android classes so all unit tests run deterministically on JVM.
 */
object RelationshipCodec {
    private const val MAX_HISTORY_ENTRIES = 24
    private const val MAX_APPLIED_KEYS = 48

    private fun escape(raw: String): String =
        raw.replace("\\", "\\\\")
            .replace("|", "\\p")
            .replace("\n", "\\n")
            .replace("\r", "")

    private fun unescape(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (raw[i + 1]) {
                    '\\' -> { sb.append('\\'); i += 2; continue }
                    'p' -> { sb.append('|'); i += 2; continue }
                    'n' -> { sb.append(' '); i += 2; continue }
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    private fun splitEscaped(line: String): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '\\' && i + 1 < line.length) {
                cur.append(ch).append(line[i + 1])
                i += 2
            } else if (ch == '|') {
                result += unescape(cur.toString())
                cur.clear()
                i++
            } else {
                cur.append(ch)
                i++
            }
        }
        result += unescape(cur.toString())
        return result
    }

    fun computeEventFingerprint(
        eventType: RelationshipEventType,
        actorName: String,
        targetName: String,
        rawText: String
    ): String {
        val normText = rawText.lowercase()
            .replace(Regex("[^\\p{L}\\p{Nd}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(120)
        val payload = "${eventType.id}|${actorName.trim().lowercase()}|${targetName.trim().lowercase()}|$normText"
        val hash = payload.hashCode().toUInt().toString(16)
        return "fp:${eventType.id}:$hash"
    }

    fun encodeInitialState(rel: CharacterRelationshipEntity): String {
        return listOf(
            rel.relationshipType.replace(";", ",").replace("=", ":"),
            rel.trust,
            rel.respect,
            rel.affection,
            rel.liking,
            rel.romanticInterest,
            rel.irritation,
            rel.resentment,
            rel.fear,
            rel.safety,
            rel.familiarity,
            rel.loyalty,
            rel.dependence
        ).joinToString(";")
    }

    fun decodeInitialState(raw: String): RelationshipBaselineSnapshot? {
        val parts = raw.trim().split(';')
        if (parts.size < 13) return null
        return runCatching {
            RelationshipBaselineSnapshot(
                relationshipType = parts[0],
                trust = parts[1].toInt(),
                respect = parts[2].toInt(),
                affection = parts[3].toInt(),
                liking = parts[4].toInt(),
                romanticInterest = parts[5].toInt(),
                irritation = parts[6].toInt(),
                resentment = parts[7].toInt(),
                fear = parts[8].toInt(),
                safety = parts[9].toInt(),
                familiarity = parts[10].toInt(),
                loyalty = parts[11].toInt(),
                dependence = parts[12].toInt()
            )
        }.getOrNull()
    }

    fun encodeHistory(entries: List<RelationshipHistoryEntry>): String =
        entries.takeLast(MAX_HISTORY_ENTRIES).joinToString("\n") { e ->
            listOf(
                e.timestamp.toString(),
                escape(e.eventType),
                escape(e.actorName),
                escape(e.targetName),
                escape(e.reason),
                escape(e.deltaSummary),
                escape(e.witnessesCsv),
                escape(e.reliability),
                ((e.confidence * 100f).roundToInt() / 100f).toString(),
                escape(e.factuality),
                escape(e.perceptionSummary),
                escape(e.interpretationSummary),
                escape(e.knowledgeBasis),
                escape(e.sourceOfInfo),
                escape(e.epistemicStatus),
                escape(e.classificationBasis),
                escape(e.voluntariness),
                escape(e.sincerity)
            ).joinToString("|")
        }

    fun decodeHistory(raw: String): List<RelationshipHistoryEntry> {
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { line ->
                val parts = splitEscaped(line)
                if (parts.size < 9) null
                else RelationshipHistoryEntry(
                    timestamp = parts[0].toLongOrNull() ?: 0L,
                    eventType = parts[1],
                    actorName = parts[2],
                    targetName = parts[3],
                    reason = parts[4],
                    deltaSummary = parts[5],
                    witnessesCsv = parts[6],
                    reliability = parts[7],
                    confidence = parts[8].toFloatOrNull() ?: 0.6f,
                    factuality = parts.getOrNull(9)?.ifBlank { EventFactuality.CONFIRMED_FACT.id }
                        ?: EventFactuality.CONFIRMED_FACT.id,
                    perceptionSummary = parts.getOrNull(10).orEmpty(),
                    interpretationSummary = parts.getOrNull(11).orEmpty(),
                    knowledgeBasis = parts.getOrNull(12)?.ifBlank { KnowledgeBasis.DIRECT_PARTICIPANT.id }
                        ?: KnowledgeBasis.DIRECT_PARTICIPANT.id,
                    sourceOfInfo = parts.getOrNull(13)?.ifBlank { parts[2] } ?: parts[2],
                    epistemicStatus = parts.getOrNull(14)?.ifBlank { EpistemicStatus.CONFIRMED.id }
                        ?: EpistemicStatus.CONFIRMED.id,
                    classificationBasis = parts.getOrNull(15).orEmpty(),
                    voluntariness = parts.getOrNull(16)?.ifBlank { VoluntarinessStatus.UNKNOWN.id }
                        ?: VoluntarinessStatus.UNKNOWN.id,
                    sincerity = parts.getOrNull(17)?.ifBlank { SincerityStatus.UNKNOWN.id }
                        ?: SincerityStatus.UNKNOWN.id
                )
            }
            .toList()
    }

    fun parseAppliedKeys(csv: String): Set<String> =
        csv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    fun appendAppliedKeys(existingCsv: String, newKeys: Collection<String>): String {
        val merged = existingCsv.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toMutableList()
        for (k in newKeys) {
            val clean = k.trim().replace(",", "_")
            if (clean.isNotEmpty() && clean !in merged) {
                merged += clean
            }
        }
        return merged.takeLast(MAX_APPLIED_KEYS).joinToString(",")
    }
}

/**
 * Core lifecycle factory and helpers for directed Character -> Character and Character -> Persona edges.
 */
object RelationshipEngine {
    const val TARGET_CHARACTER = "character"
    const val TARGET_PERSONA = "persona"

    private val romanticTypeTokens = setOf(
        "romantic", "love", "crush", "spouse", "partner",
        "романтика", "любовь", "влюблённость", "влюбленность", "пара", "супруги", "возлюбленные"
    )

    fun isRomanticRelationshipType(type: String): Boolean =
        romanticTypeTokens.any { type.trim().equals(it, ignoreCase = true) || type.lowercase().contains(it) }

    /**
     * Creates a directed relationship entity from explicit UI fields or initial character canon,
     * deriving coherent 12-dimension baseline values and locking [initialStateJson].
     */
    fun createBaseline(
        userId: Long,
        characterId: Long,
        targetType: String = TARGET_CHARACTER,
        relatedCharacterId: Long = 0L,
        targetPersonaId: Long? = null,
        relationshipType: String,
        description: String? = null,
        strength: Int = 5,
        isManualOverride: Boolean = true,
        characterUserRelationHint: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): CharacterRelationshipEntity {
        val clampedStrength = strength.coerceIn(1, 10)
        val normType = relationshipType.trim().ifBlank { "знакомые" }
        val low = normType.lowercase()
        val hintLow = characterUserRelationHint.orEmpty().lowercase()
        val combined = "$low ${description.orEmpty().lowercase()} $hintLow"

        var trust = 50
        var respect = 50
        var affection = 30
        var liking = 45
        var romantic = 0
        var irritation = 10
        var resentment = 0
        var fear = 0
        var safety = 50
        var familiarity = (clampedStrength * 8).coerceIn(15, 92)
        var loyalty = 35
        val dependence = 0 // NEVER invented without explicit dependency history

        when {
            low in setOf("enemy", "враг", "вражда") -> {
                trust = (24 - clampedStrength * 2).coerceIn(4, 25)
                respect = if (combined.contains("сильн") || combined.contains("уваж")) 60 else 28
                affection = 5
                liking = 10
                irritation = (45 + clampedStrength * 4).coerceIn(45, 90)
                resentment = (25 + clampedStrength * 4).coerceIn(25, 80)
                safety = 15
                loyalty = 5
            }
            low in setOf("rival", "соперник", "соперничество") -> {
                trust = 30
                respect = (45 + clampedStrength * 4).coerceIn(45, 90)
                affection = 15
                liking = 35
                irritation = 32
                resentment = 12
                safety = 38
                loyalty = 22
            }
            low in setOf("friend", "друг", "друзья", "дружба") -> {
                trust = (42 + clampedStrength * 5).coerceIn(45, 92)
                respect = (40 + clampedStrength * 4).coerceIn(40, 88)
                affection = (35 + clampedStrength * 5).coerceIn(35, 88)
                liking = (45 + clampedStrength * 4).coerceIn(45, 90)
                irritation = 6
                safety = (45 + clampedStrength * 4).coerceIn(45, 90)
                loyalty = (40 + clampedStrength * 5).coerceIn(40, 92)
            }
            low in setOf("ally", "союзник", "союз", "коллеги", "напарники") -> {
                trust = (35 + clampedStrength * 4).coerceIn(35, 82)
                respect = (45 + clampedStrength * 4).coerceIn(45, 90)
                affection = (20 + clampedStrength * 3).coerceIn(20, 65)
                liking = (38 + clampedStrength * 3).coerceIn(38, 75)
                irritation = 10
                safety = (40 + clampedStrength * 3).coerceIn(40, 80)
                loyalty = (38 + clampedStrength * 5).coerceIn(38, 88)
            }
            low in setOf("family", "семья", "родственники") -> {
                trust = (40 + clampedStrength * 4).coerceIn(40, 88)
                respect = (40 + clampedStrength * 4).coerceIn(40, 88)
                affection = (42 + clampedStrength * 5).coerceIn(42, 92)
                liking = (40 + clampedStrength * 4).coerceIn(40, 85)
                irritation = 12
                safety = (42 + clampedStrength * 4).coerceIn(42, 88)
                loyalty = (45 + clampedStrength * 5).coerceIn(45, 94)
            }
            low in setOf("mentor", "наставник", "учитель", "ученик") -> {
                trust = (40 + clampedStrength * 4).coerceIn(40, 84)
                respect = (52 + clampedStrength * 4).coerceIn(52, 94)
                affection = (25 + clampedStrength * 3).coerceIn(25, 70)
                liking = (40 + clampedStrength * 3).coerceIn(40, 78)
                safety = (44 + clampedStrength * 4).coerceIn(44, 86)
                loyalty = (38 + clampedStrength * 4).coerceIn(38, 84)
            }
            isRomanticRelationshipType(low) -> {
                trust = (38 + clampedStrength * 5).coerceIn(38, 92)
                respect = (40 + clampedStrength * 4).coerceIn(40, 88)
                affection = (45 + clampedStrength * 5).coerceIn(45, 95)
                liking = (50 + clampedStrength * 4).coerceIn(50, 95)
                romantic = (35 + clampedStrength * 6).coerceIn(35, 95)
                irritation = 6
                safety = (42 + clampedStrength * 4).coerceIn(42, 90)
                loyalty = (40 + clampedStrength * 5).coerceIn(40, 92)
            }
            else -> {
                // Neutral acquaintance or custom label
                trust = (34 + clampedStrength * 3).coerceIn(25, 72)
                respect = (38 + clampedStrength * 3).coerceIn(30, 75)
                affection = (18 + clampedStrength * 3).coerceIn(15, 60)
                liking = (36 + clampedStrength * 3).coerceIn(30, 72)
                familiarity = (clampedStrength * 6).coerceIn(12, 70)
                loyalty = (20 + clampedStrength * 3).coerceIn(15, 60)
            }
        }

        // Respect explicit userRelation cues when seeding a Persona baseline if not contradicted
        if (targetType == TARGET_PERSONA && hintLow.isNotBlank()) {
            if (listOf("не доверя", "подозр", "опас").any { hintLow.contains(it) }) {
                trust = minOf(trust, 28)
                safety = minOf(safety, 32)
            }
            if (listOf("боит", "боюсь", "страш", "угроз").any { hintLow.contains(it) }) {
                fear = maxOf(fear, 38)
                safety = minOf(safety, 30)
            }
            if (listOf("обид", "злит", "раздраж").any { hintLow.contains(it) }) {
                resentment = maxOf(resentment, 28)
                irritation = maxOf(irritation, 34)
            }
            if (listOf("уважа", "ценит опыт").any { hintLow.contains(it) }) {
                respect = maxOf(respect, 70)
            }
        }

        val cleanDesc = description?.trim()?.ifBlank { null }
        val base = CharacterRelationshipEntity(
            userId = userId,
            characterId = characterId,
            relatedCharacterId = if (targetType == TARGET_PERSONA) 0L else relatedCharacterId,
            relationshipType = normType,
            description = cleanDesc,
            strength = clampedStrength,
            createdAt = nowMs,
            targetType = targetType,
            targetPersonaId = if (targetType == TARGET_PERSONA) targetPersonaId else null,
            trust = trust.coerceIn(0, 100),
            respect = respect.coerceIn(0, 100),
            affection = affection.coerceIn(0, 100),
            liking = liking.coerceIn(0, 100),
            romanticInterest = romantic.coerceIn(0, 100),
            irritation = irritation.coerceIn(0, 100),
            resentment = resentment.coerceIn(0, 100),
            fear = fear.coerceIn(0, 100),
            safety = safety.coerceIn(0, 100),
            familiarity = familiarity.coerceIn(0, 100),
            loyalty = loyalty.coerceIn(0, 100),
            dependence = dependence,
            confidence = if (isManualOverride) 0.9f else 0.55f,
            isManualOverride = isManualOverride,
            lastEventAt = 0L,
            updatedAt = nowMs
        )
        return base.copy(initialStateJson = RelationshipCodec.encodeInitialState(base))
    }

    /**
     * Neutral unforced baseline created ONLY when an actual significant event occurs between
     * characters/persona that have no prior stored edge yet.
     */
    fun createOrganicNeutralBaseline(
        userId: Long,
        character: CharacterEntity,
        targetType: String,
        relatedCharacterId: Long = 0L,
        targetPersonaId: Long? = null,
        nowMs: Long = System.currentTimeMillis()
    ): CharacterRelationshipEntity {
        val hint = if (targetType == TARGET_PERSONA) character.userRelation else null
        val type = when {
            !hint.isNullOrBlank() && isRomanticRelationshipType(hint) -> "романтика"
            !hint.isNullOrBlank() && hint.lowercase().contains("враг") -> "вражда"
            !hint.isNullOrBlank() && hint.lowercase().contains("друг") -> "друг"
            !hint.isNullOrBlank() && hint.lowercase().contains("сопер") -> "соперник"
            else -> "знакомые"
        }
        return createBaseline(
            userId = userId,
            characterId = character.id,
            targetType = targetType,
            relatedCharacterId = relatedCharacterId,
            targetPersonaId = targetPersonaId,
            relationshipType = type,
            description = hint?.takeIf { it.isNotBlank() }?.take(140),
            strength = 4,
            isManualOverride = false,
            characterUserRelationHint = hint,
            nowMs = nowMs
        )
    }
}

/**
 * Context-aware detector of significant relationship events from dialogue turns.
 * Separates Level A (factual scene actions, tense, factuality, motivation, addressee certainty)
 * from quotes, negations, hypotheticals, conditional intents, unverified accusations, hearsay,
 * and retrospective past reports.
 */
object RelationshipExtractor {

    private const val WB_START = "(?:^|[^\\p{L}\\p{Nd}])"
    private const val WB_END = "(?=$|[^\\p{L}\\p{Nd}])"

    private val greetingOrSmallTalkRegex = Regex(
        "^\\s*(?:привет|здравствуй(?:те)?|доброе\\s+утро|добрый\\s+(?:день|вечер)|спокойной\\s+ночи|как\\s+дела|что\\s+нового|как\\s+ты|хорошая\\s+погода|приветствую|hi|hello|hey|good\\s+morning|how\\s+are\\s+you)[!?.…\\s]*$",
        RegexOption.IGNORE_CASE
    )

    private val casualComplimentRegex = Regex(
        "$WB_START(красив[а-яё]*|мил[а-яё]*|симпатичн[а-яё]*|крут[оа]?|молодец|умниц[а-яё]*|отлично\\s+выглядишь|классный\\s+стиль|прекрасн[а-яё]*|очаровательн[а-яё]*|you\\s+look\\s+great|you\\s+are\\s+nice)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val promiseKeptRegex = Regex(
        "$WB_START(сдержал[а]?\\s+слово|выполнил[а]?\\s+обещан[а-яё]*|как\\s+и\\s+обещал[а]?|принёс\\s+как\\s+договорил[а-яё]*|принес\\s+как\\s+договорил[а-яё]*|не\\s+подвёл|не\\s+подвел|kept\\s+(?:my|your|the)\\s+promise)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val promiseBrokenRegex = Regex(
        "$WB_START(нарушил[а]?\\s+обещан[а-яё]*|не\\s+сдержал[а]?\\s+слово|забыл[а]?\\s+про\\s+обещан[а-яё]*|нарушил[а]?\\s+договор[а-яё]*|подвёл[а]?\\s+(?:меня|тебя|нас|его|её)|подвел[а]?\\s+(?:меня|тебя|нас|его|её)|кинул[а]?|broke\\s+(?:my|your|the)\\s+promise)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val betrayalRegex = Regex(
        "$WB_START(предал[аи]?|предавал[аи]?|преда[юё]т?|предашь|предательств[а-яё]*|предатель[а-яё]*|сдал[аи]?\\s+(?:меня|тебя|нас|его|её|враг[а-яё]*)|продал[аи]?\\s+(?:меня|тебя|нас|его|её)|выдал[аи]?\\s+(?:тайну|секрет|меня|тебя|нас)|нож\\s+в\\s+спину|удар[а]?\\s+в\\s+спину|подставил[аи]?|betray(?:ed|al)?)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val lieRegex = Regex(
        "$WB_START(соврал[аи]?|лжёшь|лжешь|врёшь|врешь|лгал[аи]?|врал[аи]?|обманул[аи]?|скрыл[аи]?\\s+правд[а-яё]*|утаил[аи]?|выдумал[аи]?\\s+ложь|lied\\s+to|deceived)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val apologyRegex = Regex(
        "$WB_START(извини(?:те)?|прости(?:те)?|прошу\\s+прощен[а-яё]*|виноват[а]?|признаю\\s+(?:свою\\s+)?ошибк[а-яё]*|был[а]?\\s+неправ[а]?|каюсь|мне\\s+правда\\s+жаль|сожалею|i'?m\\s+sorry|apologize|my\\s+fault)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val reconciliationRegex = Regex(
        "$WB_START(давай\\s+помиримся|предлагаю\\s+мир|закроем\\s+ссор[а-яё]*|не\\s+хочу\\s+враждова[а-яё]*|хочу\\s+наладить|make\\s+peace|truce)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val protectionRegex = Regex(
        "$WB_START(спас[лаи]?|защитил[аи]?|прикрыл[аи]?\\s+(?:собой|меня|тебя|его|её|вас|их)|заслонил[аи]?|вытащил[аи]?\\s+из\\s+бед[а-яё]*|рискнул[аи]?\\s+жизнью\\s+ради|saved\\s+(?:me|you|him|her)|protected)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val helpSupportRegex = Regex(
        "$WB_START(помог(?:ла|ли)?(?:\\s+(?:мне|тебе|ему|ей|вам|им|с\\s+делом|в\\s+беде|выбраться))?|выручил[аи]?|поддержал[аи]?\\s+в\\s+трудн[а-яё]*|оказал[а]?\\s+помощь|встал[а]?\\s+на\\s+(?:мою|твою|его|её)\\s+сторон[а-яё]*|helped\\s+(?:me|you|him|her)|stood\\s+by)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val refusalToHelpRegex = Regex(
        "$WB_START(отказал[а]?сь\\s+помо[а-яё]*|бросил[а]?\\s+одного|не\\s+стал[а]?\\s+помога[а-яё]*|оставил[а]?\\s+в\\s+беде|сам[а]?\\s+разбирайся|мне\\s+нет\\s+дела\\s+до\\s+тебя|refused\\s+to\\s+help|abandoned)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val boundaryViolationRegex = Regex(
        "$WB_START(нарушил[а]?\\s+границ[а-яё]*|перешёл\\s+черту|перешел\\s+черту|перешла\\s+черту|полез[ла]?\\s+в\\s+(?:мои|твои|чужие)\\s+вещи|прочитал[а]?\\s+дневник|без\\s+(?:моего|твоего)\\s+согласия|принудил[а]?|заставил[а]?\\s+силой|вторгся|crossed\\s+the\\s+line)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val threatOrHarmRegex = Regex(
        "$WB_START(убью|прикончу|уничтожу|раздавлю|напал[а]?|ударил[а]?|ранил[а]?|причинил[а]?\\s+боль|угрожа[а-яё]*|пытал|сломаю\\s+тебя|threaten|attacked|hurt\\s+you)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val disrespectRegex = Regex(
        "$WB_START(ненавижу|презираю|ничтожеств[а-яё]*|жалк[иа]й\\s+трус|дурак|идиот|пошёл\\s+вон|пошел\\s+вон|пошла\\s+вон|убирайся|ты\\s+никто|грош\\s+тебе\\s+цена|hate\\s+you|pathetic|worthless)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val respectShownRegex = Regex(
        "$WB_START(уважаю|глубоко\\s+уважаю|признаю\\s+(?:твою|вашу)\\s+правот[а-яё]*|отдаю\\s+должное|снимаю\\s+шляпу|восхищаюсь\\s+стойкост[а-яё]*|достойный\\s+соперник|i\\s+respect\\s+you)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val vulnerabilityRegex = Regex(
        "$WB_START(никому\\s+(?:раньше\\s+)?не\\s+говорил[а]?|признаюсь\\s+честно|боюсь\\s+что\\s+я|мне\\s+правда\\s+тяжело|моя\\s+слабость|тайна\\s+которую|открою\\s+тебе\\s+секрет|trust\\s+you\\s+with\\s+this|never\\s+told\\s+anyone)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val careWarmthRegex = Regex(
        "$WB_START(перевязал[а]?\\s+ран[а-яё]*|позаботил[а]?сь|укрыл[а]?\\s+плед[а-яё]*|принёс\\s+лекарств[а-яё]*|принес\\s+лекарств[а-яё]*|проверил[а]?\\s+как\\s+ты|береги\\s+себя|мне\\s+важно\\s+что\\s+с\\s+тобой|took\\s+care\\s+of)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val sharedHardshipRegex = Regex(
        "$WB_START(вместе\\s+пережили|плечом\\s+к\\s+плечу|вместе\\s+выбрались|прошли\\s+через\\s+(?:ад|бурю|опасн[а-яё]*|это\\s+вместе)|survived\\s+together)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private val explicitRomanceRegex = Regex(
        "$WB_START(я\\s+люблю\\s+тебя|влюблён[а]?\\s+в\\s+тебя|влюблен[а]?\\s+в\\s+тебя|поцеловал[а]?\\s+(?:тебя|её|его)|хочу\\s+быть\\s+с\\s+тобой|ты\\s+мне\\s+дорог[а]?\\s+больше\\s+чем\\s+друг|i\\s+love\\s+you|in\\s+love\\s+with\\s+you)$WB_END",
        RegexOption.IGNORE_CASE
    )

    // Contextual nuance classifiers
    private val negationNearRegex = Regex(
        "(?:^|[\\s,;—-])(?:не|ни|никогда(?:\\s+[а-яё]+){0,2}\\s+не|никак\\s+не|вовсе\\s+не|не\\s+стал[аи]?|отрицаю\\s+что|неправда\\s+что|не\\s+было\\s+такого[,\\s]+чтобы|без|never|didn'?t|not)\\s+(?:(?:тебя|меня|его|её|их|вас|нас)\\s+)?$",
        RegexOption.IGNORE_CASE
    )
    private val hypotheticalFrameRegex = Regex(
        "$WB_START(если\\s+бы|будь\\s+(?:я|ты|он|она)|представь(?:те)?(?:,\\s*что)?|допустим|вообрази|что\\s+если|вдруг\\s+бы|на\\s+твоём\\s+месте|на\\s+моём\\s+месте|if\\s+(?:i|you|he|she)\\s+had)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val conditionalIntentRegex = Regex(
        "$WB_START([а-яё]+\\s+бы\\s*(?:,|;|и)?\\s*(?:если|кабы)|если\\s+(?:бы\\s+)?[а-яё\\s,]{1,40}(?:попросил|нужно|заплат|соглас|помогу|выручу)|помогу\\s*,?\\s*если|выручу\\s*,?\\s*если|готов[а]?\\s+помочь\\s+при\\s+условии|would\\s+help\\s+if)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val subjunctiveByRegex = Regex(
        "(?:помог(?:ла|ли)?|выручил[аи]?|спас(?:ла|ли)?|предал[аи]?|сдержал[аи]?|защитил[аи]?|соврал[аи]?|поддержал[аи]?)\\s+бы(?=$|[^\\p{L}])",
        RegexOption.IGNORE_CASE
    )
    private val pastReportMarkerRegex = Regex(
        "$WB_START(вчера|позавчера|на\\s+прошлой\\s+неделе|в\\s+прошлом\\s+(?:месяце|году)|давно|много\\s+лет\\s+назад|неделю\\s+назад|месяц\\s+назад|год\\s+назад|когда-то|раньше|в\\s+детстве|однажды\\s+в\\s+прошлом|помнишь,\\s*как|yesterday|last\\s+week|years\\s+ago)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val hearsayMarkerRegex = Regex(
        "$WB_START(все\\s+считают|все\\s+говорят|говорят[,\\s]+что|говорят\\b|ходят\\s+слухи|по\\s+слухам|слух\\s+прошёл|мне\\s+сказали|мне\\s+передали|мне\\s+рассказали|я\\s+слышал[а]?|ходят\\s+разговоры|everyone\\s+says|they\\s+say|rumor\\s+has\\s+it|i\\s+heard)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val quoteAttributionRegex = Regex(
        "$WB_START(он\\s+сказал|она\\s+сказала|они\\s+сказали|кто-то\\s+сказал|он\\s+крикнул|она\\s+крикнула|он\\s+написал|она\\s+написала|в\\s+дневнике\\s+написано|в\\s+письме\\s+написано|написано\\s*[:«\"]|процитировал[аи]?|цитирую|передал[а]?\\s+слова|he\\s+said|she\\s+said)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val selfFirstPersonRegex = Regex(
        "$WB_START(я|мы|мной|мною|мне|своё|свою|своего|my|i'm|i)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val secondPersonTargetRegex = Regex(
        "$WB_START(ты|тебя|тебе|тобой|твой|твоя|твоё|твои|вы|вас|вам|вами|you|your)$WB_END",
        RegexOption.IGNORE_CASE
    )

    // Independent Voluntariness vs Sincerity vs Coercion vs Fear vs Reluctance classifiers
    private val calculatingCueRegex = Regex(
        "$WB_START(из\\s+расч[ёе]т[а-яё]*|по\\s+расч[ёе]т[а-яё]*|чтобы\\s+(?:ты|он|она|вы|они)\\s+был[аи]?\\s+мне\\s+обязан[аы]?|был[аи]?\\s+мне\\s+обязан[аы]?|будешь\\s+мне\\s+обязан[аы]?|должок\\s+за\\s+тобой|чтобы\\s+использовать|в\\s+своих\\s+интересах|ради\\s+собственной\\s+цели|не\\s+за\\s+спасибо|чтобы\\s+манипулировать|чтобы\\s+контролировать|to\\s+owe\\s+me|self-interest|for\\s+my\\s+own\\s+gain)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val pragmaticGainCueRegex = Regex(
        "$WB_START(мне\\s+это\\s+(?:было\\s+)?выгодно|ради\\s+(?:своей\\s+)?выгод[а-яё]*|для\\s+(?:своей\\s+)?выгод[а-яё]*|потому\\s+что\\s+(?:мне\\s+)?(?:это\\s+)?(?:было\\s+)?выгодно|за\\s+плату|за\\s+награду|временно\\s+выгодно|beneficial\\s+to\\s+me)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val coercedCueRegex = Regex(
        "$WB_START(под\\s+давлением|по\\s+принуждению|меня\\s+заставили|приказали|по\\s+приказу|у\\s+меня\\s+не\\s+было\\s+выбора|нет\\s+выбора|вынужден[аы]?\\s+был[аи]?|под\\s+угрозой|шантаж[а-яё]*|under\\s+pressure|forced\\s+to|coerced)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val fearDrivenCueRegex = Regex(
        "$WB_START(боял(?:ся|ась|ись)\\s+последствий(?:\\s+отказа)?|боял(?:ся|ась|ись)\\s+отказ[а-яё]*|испугал(?:ся|ась)\\s+последствий|из\\s+страха(?:\\s+последствий|\\s+наказания|\\s+отказа)?|опасал(?:ся|ась)\\s+(?:мести|последствий|отказа)|out\\s+of\\s+fear|afraid\\s+of\\s+consequences)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val reluctantCueRegex = Regex(
        "$WB_START(хотя\\s+не\\s+хотел[аи]?|совсем\\s+не\\s+хотел[аи]?|нехотя|скрепя\\s+сердце|через\\s+силу|без\\s+(?:особого\\s+)?желания|вопреки\\s+(?:своему\\s+)?желанию|не\\s+ради\\s+тебя|reluctantly|unwillingly)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val pragmaticNeutralCueRegex = Regex(
        "$WB_START(прагматичн[а-яё]*|по\\s+необходимости|по\\s+делу|так\\s+было\\s+нужно|out\\s+of\\s+necessity|pragmatically)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val noCoercionAssertionRegex = Regex(
        "$WB_START((?:меня\\s+)?никто\\s+не\\s+заставлял|не\\s+по\\s+принуждению|без\\s+принуждения|не\\s+под\\s+давлением|nobody\\s+forced\\s+me)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val voluntaryDecisionCueRegex = Regex(
        "$WB_START(добровольно|по\\s+своей\\s+воле|по\\s+собственной\\s+воле|по\\s+собственному\\s+желанию|сам[а]?\\s+решил[а]?|сам[а]?\\s+захотел[а]?|voluntarily|of\\s+my\\s+own\\s+free\\s+will)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val genuineSincereCueRegex = Regex(
        "$WB_START(бескорыстн[а-яё]*|от\\s+чистого\\s+сердца|от\\s+всей\\s+души|от\\s+души|просто\\s+хочу\\s+помочь|просто\\s+хотел[а]?\\s+помочь|без\\s+всякой\\s+выгод[а-яё]*|без\\s+задней\\s+мысли|ничего\\s+не\\s+(?:прошу|жду)\\s+взамен|искренне\\s+ради|ради\\s+тебя\\s+самой|ради\\s+тебя\\s+самого|sincerely|selflessly|from\\s+the\\s+heart|out\\s+of\\s+goodwill)$WB_END",
        RegexOption.IGNORE_CASE
    )

    // Group & uncertainty addressee phrases
    private val groupAddressPhraseRegex = Regex(
        "$WB_START(все|всем|всех|оба|обе|обоим|обеим|обоих|обеих|ребята|друзья|вы\\s+все|вы\\s+оба|все\\s+вы|всех\\s+вас|всем\\s+вам|команда|союзники|guys|everyone|all\\s+of\\s+you)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val ambiguousChoiceCueRegex = Regex(
        "$WB_START(или|кто-то\\s+из|один\\s+из|не\\s+знаю\\s+кто|либо|either|someone\\s+among)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val secondPersonPluralRegex = Regex(
        "$WB_START(вас|вам|вами|вы\\s+все|вместе)$WB_END",
        RegexOption.IGNORE_CASE
    )
    private val tellingVerbRegex = Regex(
        "$WB_START(рассказал[аи]?|сообщил[аи]?|передал[аи]?|слышал[аи]?|знаешь|предупредил[аи]?|говорят\\s+что|оказывается|told|heard|said\\s+that)$WB_END",
        RegexOption.IGNORE_CASE
    )

    private fun isNegatedAtMatch(text: String, matchStart: Int): Boolean {
        var wordStart = matchStart
        while (wordStart < text.length && !text[wordStart].isLetterOrDigit()) {
            wordStart++
        }
        val start = (wordStart - 44).coerceAtLeast(0)
        val prefix = text.substring(start, wordStart).lowercase()
        if (negationNearRegex.containsMatchIn(prefix)) return true
        val clausePrefix = prefix.substringAfterLast(',').substringAfterLast(';').substringAfterLast('.').trim()
        return clausePrefix.startsWith("не ") ||
            clausePrefix.startsWith("ни ") ||
            clausePrefix.contains(" никогда ") ||
            clausePrefix.contains(" не ")
    }

    private fun hasUnnegated(text: String, pattern: Regex): Boolean {
        return pattern.findAll(text).any { match -> !isNegatedAtMatch(text, match.range.first) }
    }

    private data class SignalDef(
        val type: RelationshipEventType,
        val regex: Regex,
        val severity: Float,
        val accusationVulnerable: Boolean = false,
        val romanticExplicit: Boolean = false
    )

    private val orderedSignals = listOf(
        SignalDef(RelationshipEventType.BETRAYAL, betrayalRegex, 0.95f, accusationVulnerable = true),
        SignalDef(RelationshipEventType.PROMISE_BROKEN, promiseBrokenRegex, 0.78f, accusationVulnerable = true),
        SignalDef(RelationshipEventType.PROMISE_KEPT, promiseKeptRegex, 0.72f),
        SignalDef(RelationshipEventType.THREAT_OR_HARM, threatOrHarmRegex, 0.88f),
        SignalDef(RelationshipEventType.BOUNDARY_VIOLATION, boundaryViolationRegex, 0.80f, accusationVulnerable = true),
        SignalDef(RelationshipEventType.LIE_OR_CONCEALMENT, lieRegex, 0.75f, accusationVulnerable = true),
        SignalDef(RelationshipEventType.DISRESPECT_OR_INSULT, disrespectRegex, 0.72f),
        SignalDef(RelationshipEventType.REFUSAL_TO_HELP, refusalToHelpRegex, 0.68f, accusationVulnerable = true),
        SignalDef(RelationshipEventType.PROTECTION, protectionRegex, 0.90f),
        SignalDef(RelationshipEventType.HELP_OR_SUPPORT, helpSupportRegex, 0.65f),
        SignalDef(RelationshipEventType.CARE_OR_WARMTH, careWarmthRegex, 0.62f),
        SignalDef(RelationshipEventType.SHARED_HARDSHIP, sharedHardshipRegex, 0.82f),
        SignalDef(RelationshipEventType.VULNERABILITY_SHARED, vulnerabilityRegex, 0.68f),
        SignalDef(RelationshipEventType.ADMITTED_MISTAKE_OR_APOLOGY, apologyRegex, 0.64f),
        SignalDef(RelationshipEventType.RECONCILIATION, reconciliationRegex, 0.62f),
        SignalDef(RelationshipEventType.RESPECT_SHOWN, respectShownRegex, 0.58f),
        SignalDef(RelationshipEventType.ROMANTIC_GESTURE, explicitRomanceRegex, 0.60f, romanticExplicit = true)
    )

    /**
     * Evaluates voluntariness, sincerity, fear, coercion, reluctance, and overall motive independently:
     * - voluntariness != sincerity ("Я добровольно помог" -> VOLUNTARY, sincerity = UNKNOWN)
     * - absence of coercion != voluntariness ("Меня никто не заставлял" -> UNKNOWN, sincerity = UNKNOWN)
     * - absence of calculation != sincerity (plain phrase -> UNKNOWN, UNKNOWN)
     * - coercion != absence of voluntary markers (plain phrase without cues -> UNKNOWN, never COERCED)
     */
    fun detectMotivationAssessment(textLow: String): MotivationAssessment {
        val noCoercion = noCoercionAssertionRegex.containsMatchIn(textLow)
        val hasCoerced = !noCoercion && hasUnnegated(textLow, coercedCueRegex)
        val hasFear = hasUnnegated(textLow, fearDrivenCueRegex)
        val hasReluctant = reluctantCueRegex.containsMatchIn(textLow)
        val hasExplicitVoluntary = hasUnnegated(textLow, voluntaryDecisionCueRegex)
        val hasCalculating = hasUnnegated(textLow, calculatingCueRegex)
        val hasPragmaticGain = hasUnnegated(textLow, pragmaticGainCueRegex)
        val hasPragmaticNeutral = hasUnnegated(textLow, pragmaticNeutralCueRegex)
        val hasGenuineSincere = hasUnnegated(textLow, genuineSincereCueRegex) &&
            !hasCalculating && !hasPragmaticGain && !hasCoerced && !hasFear && !hasReluctant

        val voluntariness = when {
            hasCoerced -> VoluntarinessStatus.COERCED
            hasFear -> VoluntarinessStatus.FEAR_DRIVEN
            hasReluctant -> VoluntarinessStatus.RELUCTANT
            hasExplicitVoluntary -> VoluntarinessStatus.VOLUNTARY
            hasGenuineSincere -> VoluntarinessStatus.VOLUNTARY
            else -> VoluntarinessStatus.UNKNOWN
        }

        val sincerity = when {
            hasCalculating -> SincerityStatus.CALCULATING
            hasPragmaticGain || hasPragmaticNeutral -> SincerityStatus.PRAGMATIC
            hasGenuineSincere -> SincerityStatus.GENUINE_SINCERE
            else -> SincerityStatus.UNKNOWN
        }

        val motivation = when {
            hasCoerced -> EventMotivation.COERCED_OR_OBLIGATED
            hasFear -> EventMotivation.FEAR_DRIVEN
            hasCalculating || hasPragmaticGain -> EventMotivation.SELF_SERVING
            hasReluctant || hasPragmaticNeutral -> EventMotivation.RELUCTANT_PRAGMATIC
            hasGenuineSincere -> EventMotivation.GENUINE_SINCERE
            else -> EventMotivation.AMBIGUOUS
        }

        val basis = buildString {
            append("vol=${voluntariness.id};sinc=${sincerity.id}")
            if (noCoercion) append(";no_coercion_assertion")
        }
        return MotivationAssessment(
            motivation = motivation,
            voluntariness = voluntariness,
            sincerity = sincerity,
            basis = basis
        )
    }

    fun detectMotivation(textLow: String): EventMotivation = detectMotivationAssessment(textLow).motivation

    /**
     * Checks whether [name] is mentioned in [textLow], supporting Russian case inflections
     * (e.g. Алиса/Алисе/Алису, Борис/Бориса/Борису) while avoiding substring hits inside longer words.
     */
    internal fun matchesNameInText(textLow: String, name: String): Boolean {
        val clean = name.trim().lowercase()
        if (clean.length < 2) return false
        val exact = Regex("$WB_START${Regex.escape(clean)}$WB_END", RegexOption.IGNORE_CASE)
        if (exact.containsMatchIn(textLow)) return true
        if (clean.length >= 4) {
            val stem = clean.trimEnd('а', 'я', 'й', 'ь', 'о', 'е', 'у', 'ю', 'ы', 'и')
            if (stem.length >= 3) {
                val inflected = Regex("$WB_START${Regex.escape(stem)}[а-яё]{0,3}$WB_END", RegexOption.IGNORE_CASE)
                if (inflected.containsMatchIn(textLow)) return true
            }
        }
        return false
    }

    private data class ClauseAnalysis(
        val rawClause: String,
        val factuality: EventFactuality,
        val tense: EventTense,
        val motivation: EventMotivation,
        val voluntariness: VoluntarinessStatus,
        val sincerity: SincerityStatus,
        val isQuotedOnly: Boolean
    )

    private fun analyzeClauseContext(
        rawMessage: String,
        clause: String,
        clauseInQuotes: Boolean
    ): ClauseAnalysis {
        val low = clause.lowercase()
        val has3rdPartyQuoteAttr = quoteAttributionRegex.containsMatchIn(rawMessage.lowercase()) ||
            quoteAttributionRegex.containsMatchIn(low)
        val hasExplicitQuotes = Regex("«[^»]*»|\"[^\"]*\"|“[^”]*”").containsMatchIn(rawMessage)
        val hasNegation = negationNearRegex.containsMatchIn(low) ||
            Regex("$WB_START(никогда\\s+не|никто\\s+не|неправда|отрицаю)$WB_END", RegexOption.IGNORE_CASE).containsMatchIn(low)
        val hasHearsay = hearsayMarkerRegex.containsMatchIn(low) || hearsayMarkerRegex.containsMatchIn(rawMessage.lowercase())
        val hasConditionalIntent = conditionalIntentRegex.containsMatchIn(low) ||
            (subjunctiveByRegex.containsMatchIn(low) && Regex("$WB_START(если|кабы|ради\\s+чего|при\\s+условии)$WB_END", RegexOption.IGNORE_CASE).containsMatchIn(low))
        val hasHypothetical = hypotheticalFrameRegex.containsMatchIn(low) ||
            (subjunctiveByRegex.containsMatchIn(low) && !hasConditionalIntent)
        val hasPastReport = pastReportMarkerRegex.containsMatchIn(low)

        val assessment = detectMotivationAssessment(low)

        val (factuality, tense) = when {
            clauseInQuotes || (has3rdPartyQuoteAttr && hasExplicitQuotes) ->
                EventFactuality.QUOTED_SPEECH to EventTense.PAST_REPORT
            hasHearsay ->
                EventFactuality.HEARSAY_OPINION to EventTense.PAST_REPORT
            hasConditionalIntent ->
                EventFactuality.CONDITIONAL_INTENT to EventTense.FUTURE_OR_CONDITIONAL
            hasHypothetical ->
                EventFactuality.HYPOTHETICAL to EventTense.FUTURE_OR_CONDITIONAL
            hasPastReport ->
                EventFactuality.PAST_EVENT_REPORT to EventTense.PAST_REPORT
            hasNegation ->
                EventFactuality.NEGATED to EventTense.CURRENT_SCENE
            else ->
                EventFactuality.CONFIRMED_FACT to EventTense.CURRENT_SCENE
        }
        return ClauseAnalysis(
            rawClause = clause,
            factuality = factuality,
            tense = tense,
            motivation = assessment.motivation,
            voluntariness = assessment.voluntariness,
            sincerity = assessment.sincerity,
            isQuotedOnly = clauseInQuotes
        )
    }

    /**
     * Classifies whether a concrete regex match inside [clause] is an unverified 2nd-person accusation
     * (`"Ты меня предал"`), a 1st-person confession/action (`"Я предал его"` -> `SELF_CLAIM`),
     * or inherits [baseFactuality].
     */
    private fun refineFactualityForMatch(
        clause: String,
        signal: SignalDef,
        baseFactuality: EventFactuality
    ): EventFactuality {
        if (!baseFactuality.allowsMetricMutation) return baseFactuality
        val low = clause.lowercase()
        val match = signal.regex.find(low) ?: return baseFactuality
        if (isNegatedAtMatch(low, match.range.first)) return EventFactuality.NEGATED

        if (signal.accusationVulnerable) {
            val prefixWindow = low.substring((match.range.first - 32).coerceAtLeast(0), match.range.first)
            val fullClauseHasSelf = selfFirstPersonRegex.containsMatchIn(
                low.substring((match.range.first - 28).coerceAtLeast(0), (match.range.last + 18).coerceAtMost(low.length))
            )
            val has2ndPersonBeforeVerb = Regex("$WB_START(ты|вы|это\\s+ты|ты\\s+же)$WB_END", RegexOption.IGNORE_CASE)
                .containsMatchIn(prefixWindow) ||
                Regex("^(?:[а-яё]+,\\s*)?(?:ты|вы)\\s", RegexOption.IGNORE_CASE).containsMatchIn(low.trim())
            val has3rdPersonSubject = Regex("$WB_START(он|она|они)$WB_END", RegexOption.IGNORE_CASE)
                .containsMatchIn(prefixWindow)

            // "Я предал тебя" -> SELF_CLAIM (factual); "Ты меня предал" -> ACCUSATION_UNVERIFIED (non-mutating)!
            val selfVerbForm = Regex("$WB_START(я|мы)\\s+(?:[а-яё]+\\s+){0,2}${signal.regex.pattern}", RegexOption.IGNORE_CASE)
            return when {
                has2ndPersonBeforeVerb && !selfVerbForm.containsMatchIn(low) -> EventFactuality.ACCUSATION_UNVERIFIED
                has3rdPersonSubject && !fullClauseHasSelf -> EventFactuality.ACCUSATION_UNVERIFIED
                fullClauseHasSelf -> EventFactuality.SELF_CLAIM
                else -> EventFactuality.CONFIRMED_FACT
            }
        }
        return if (selfFirstPersonRegex.containsMatchIn(low)) EventFactuality.SELF_CLAIM else baseFactuality
    }

    /**
     * Rich extraction entry point for 1:1 Chat turns: separates factual confirmed events
     * from non-mutating contextual observations (negations, quotes, accusations, hearsay, hypotheticals, past reports).
     */
    fun extractDetailedFromChatTurn(
        entryId: Long,
        userMessage: String,
        botResponse: String,
        character: CharacterEntity,
        persona: PersonaEntity?,
        recentContext: List<String> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ): RelationshipExtractionResult {
        val personaName = persona?.name?.takeIf { it.isNotBlank() } ?: "Игрок"
        val pragUser = EmotionPersonalityDynamics.analyzePragmatics(
            userMessage = userMessage,
            characterName = character.name,
            recentContext = recentContext,
            otherCharacterNames = emptyList(),
            isGroupContext = false
        )
        val rawTrimmed = userMessage.trim()
        val uDirect = pragUser.directText.trim()
        val uLow = uDirect.lowercase()

        val confirmed = mutableListOf<RelationshipEventCandidate>()
        val observations = mutableListOf<RelationshipObservation>()
        val witnesses = setOf(character.name, personaName)

        // Detect any quoted passages first as QUOTED_SPEECH observations
        val quotedPassages = CharacterConsistencyChecker.extractQuotedSpeech(rawTrimmed)
        if (quotedPassages.isNotEmpty() && quoteAttributionRegex.containsMatchIn(rawTrimmed.lowercase()) ||
            (quotedPassages.isNotEmpty() && uDirect.isNotBlank())
        ) {
            for ((idx, q) in quotedPassages.withIndex()) {
                val qLow = q.lowercase()
                orderedSignals.firstOrNull { it.regex.containsMatchIn(qLow) }?.let { sig ->
                    observations += RelationshipObservation(
                        key = "obs:chat:$entryId:q:$idx:${sig.type.id}",
                        eventType = sig.type,
                        factuality = EventFactuality.QUOTED_SPEECH,
                        tense = EventTense.PAST_REPORT,
                        addresseeStatus = AddresseeStatus.EXPLICIT_SINGLE,
                        actorName = personaName,
                        targetName = character.name,
                        sourceOfInfo = rawTrimmed.take(40),
                        confidence = 0.25f,
                        summary = "Цитата/чужие слова (${sig.type.labelRu}): «${q.take(80)}»",
                        rawExcerpt = q.take(120),
                        timestamp = nowMs,
                        epistemicStatus = EpistemicStatus.INFERRED,
                        classificationBasis = "quoted_speech_attribution",
                        literalText = q.take(120)
                    )
                }
            }
        }

        val isCasualOnly = uLow.isBlank() ||
            greetingOrSmallTalkRegex.matches(uLow) ||
            pragUser.isFormalOnly ||
            (!pragUser.isSarcastic && !pragUser.hasAmbiguousIronyCue &&
                casualComplimentRegex.containsMatchIn(uLow) &&
                orderedSignals.none { hasUnnegated(uLow, it.regex) })

        if (!isCasualOnly && !pragUser.isJoking && uDirect.isNotBlank()) {
            analyzeSegmentSignals(
                rawFullText = rawTrimmed,
                directSegment = uDirect,
                isSarcastic = pragUser.isSarcastic,
                hasAmbiguousIronyCue = pragUser.hasAmbiguousIronyCue,
                sarcasmBasis = pragUser.sarcasmBasis,
                keyPrefix = "chat:$entryId:u",
                actorName = personaName,
                actorIsPersona = true,
                actorCharacterId = null,
                targetName = character.name,
                targetIsPersona = false,
                targetCharacterId = character.id,
                witnesses = witnesses,
                addresseeStatus = AddresseeStatus.EXPLICIT_SINGLE,
                knowledgeBasis = KnowledgeBasis.DIRECT_PARTICIPANT,
                timestamp = nowMs,
                confirmedOut = confirmed,
                observationsOut = observations
            )
        }

        // Character's own response signals (own disclosures / admissions)
        val botNarrationAndSpeech = botResponse.trim()
        val botDirect = CharacterConsistencyChecker.stripQuotedSpeech(botNarrationAndSpeech)
        val botLow = botDirect.lowercase() +
            " " + CharacterConsistencyChecker.extractQuotedSpeech(botNarrationAndSpeech).joinToString(" ").lowercase()

        if (botNarrationAndSpeech.isNotBlank() && !quoteAttributionRegex.containsMatchIn(botDirect.lowercase())) {
            detectBotReciprocalSignals(
                botLow = botLow,
                botRaw = botNarrationAndSpeech,
                keyPrefix = "chat:$entryId:b",
                character = character,
                personaName = personaName,
                witnesses = witnesses,
                timestamp = nowMs,
                out = confirmed
            )
        }

        return RelationshipExtractionResult(
            confirmedEvents = confirmed.distinctBy { it.eventKey },
            unconfirmedObservations = observations.distinctBy { it.key },
            addresseeStatus = AddresseeStatus.EXPLICIT_SINGLE
        )
    }

    /**
     * Backward-compatible 1:1 chat extractor returning ONLY confirmed factual events.
     */
    fun extractFromChatTurn(
        entryId: Long,
        userMessage: String,
        botResponse: String,
        character: CharacterEntity,
        persona: PersonaEntity?,
        recentContext: List<String> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ): List<RelationshipEventCandidate> = extractDetailedFromChatTurn(
        entryId = entryId,
        userMessage = userMessage,
        botResponse = botResponse,
        character = character,
        persona = persona,
        recentContext = recentContext,
        nowMs = nowMs
    ).confirmedEvents

    /**
     * Rich Group Room extractor with strict 5-way addressee resolution, conservative witness scoping,
     * contextual factuality filtering, and hearsay extraction for non-witness listeners.
     */
    fun extractDetailedFromRoomTurn(
        messageId: Long,
        actorName: String,
        actorIsPersona: Boolean,
        actorCharacterId: Long?,
        allRoomCharacters: List<CharacterEntity>,
        persona: PersonaEntity?,
        messageText: String,
        recentContext: List<String>,
        lastSpeakerName: String? = null,
        presentParticipantNames: Set<String>,
        nowMs: Long = System.currentTimeMillis()
    ): RelationshipExtractionResult {
        val clean = messageText.trim()
        if (clean.isBlank()) {
            return RelationshipExtractionResult(emptyList(), emptyList(), addresseeStatus = AddresseeStatus.NONE)
        }
        val otherNames = allRoomCharacters.filter { it.name != actorName }.map { it.name }
        val prag = EmotionPersonalityDynamics.analyzePragmatics(
            userMessage = clean,
            characterName = actorName,
            recentContext = recentContext,
            otherCharacterNames = otherNames,
            isGroupContext = true
        )
        val direct = prag.directText.trim()
        val low = direct.lowercase()

        if (low.isBlank() || greetingOrSmallTalkRegex.matches(low) || prag.isFormalOnly || prag.isJoking) {
            return RelationshipExtractionResult(emptyList(), emptyList(), addresseeStatus = AddresseeStatus.NONE)
        }
        val bareCompliment = !prag.isSarcastic && !prag.hasAmbiguousIronyCue &&
            casualComplimentRegex.containsMatchIn(low) &&
            orderedSignals.none { hasUnnegated(low, it.regex) }
        if (bareCompliment) {
            return RelationshipExtractionResult(emptyList(), emptyList(), addresseeStatus = AddresseeStatus.NONE)
        }

        val presentLowSet = presentParticipantNames.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val confirmedWitnesses = buildSet {
            add(actorName.trim())
            allRoomCharacters.forEach { ch ->
                if (ch.name.trim().lowercase() in presentLowSet) add(ch.name.trim())
            }
            persona?.name?.trim()?.takeIf { it.isNotEmpty() && it.lowercase() in presentLowSet }?.let { add(it) }
        }

        val personaName = persona?.name?.takeIf { it.isNotBlank() }

        // Confirmed present peers (excluding actor)
        data class PeerTarget(val name: String, val isPersona: Boolean, val charId: Long?, val isPresent: Boolean)
        val allPeers = buildList {
            allRoomCharacters.filter { it.name != actorName }.forEach { ch ->
                add(PeerTarget(ch.name, false, ch.id, ch.name.trim().lowercase() in presentLowSet))
            }
            if (!actorIsPersona && personaName != null) {
                add(PeerTarget(personaName, true, null, personaName.lowercase() in presentLowSet))
            }
        }
        val presentPeers = allPeers.filter { it.isPresent }

        // Identify all explicitly mentioned peers in the direct utterance
        val explicitlyMentionedAll = allPeers.filter { peer -> matchesNameInText(low, peer.name) }
        val explicitlyMentionedPresent = explicitlyMentionedAll.filter { it.isPresent }

        val hasExplicitGroupPhrase = groupAddressPhraseRegex.containsMatchIn(low) ||
            (explicitlyMentionedPresent.size >= 2 && secondPersonPluralRegex.containsMatchIn(low))
        val hasAmbiguousChoice = ambiguousChoiceCueRegex.containsMatchIn(low)
        val hasSecondPerson = secondPersonTargetRegex.containsMatchIn(low)

        val (addresseeStatus, resolvedTargets) = when {
            hasAmbiguousChoice && explicitlyMentionedAll.size >= 2 ->
                AddresseeStatus.AMBIGUOUS to emptyList()
            hasAmbiguousChoice && explicitlyMentionedAll.isEmpty() ->
                AddresseeStatus.AMBIGUOUS to emptyList()
            hasExplicitGroupPhrase ->
                AddresseeStatus.GROUP_CONFIRMED to presentPeers
            explicitlyMentionedAll.size >= 2 ->
                // Multiple names without clear group phrasing -> ambiguous! Never pick randomly.
                AddresseeStatus.AMBIGUOUS to emptyList()
            explicitlyMentionedAll.size == 1 -> {
                val single = explicitlyMentionedAll.first()
                if (single.isPresent) {
                    AddresseeStatus.EXPLICIT_SINGLE to listOf(single)
                } else {
                    // Mentioned character is NOT confirmed present in the scene -> never invent presence/interaction!
                    AddresseeStatus.NONE to emptyList()
                }
            }
            else -> {
                // No explicit name: ONLY allow contextual single target if 2nd person cue matches strictly 1 confirmed peer or confirmed lastSpeaker
                val lastConfirmedPeer = lastSpeakerName?.let { last ->
                    presentPeers.firstOrNull { it.name.equals(last.trim(), ignoreCase = true) }
                }
                when {
                    !hasSecondPerson ->
                        AddresseeStatus.NONE to emptyList()
                    presentPeers.size == 1 ->
                        AddresseeStatus.CONTEXTUAL_SINGLE to presentPeers
                    lastConfirmedPeer != null && presentPeers.size >= 2 && hasSecondPerson ->
                        // Direct 2nd-person reply in an active turn exchange to confirmed last speaker
                        AddresseeStatus.CONTEXTUAL_SINGLE to listOf(lastConfirmedPeer)
                    else ->
                        AddresseeStatus.AMBIGUOUS to emptyList()
                }
            }
        }

        val confirmed = mutableListOf<RelationshipEventCandidate>()
        val observations = mutableListOf<RelationshipObservation>()

        if (addresseeStatus == AddresseeStatus.AMBIGUOUS || addresseeStatus == AddresseeStatus.NONE || resolvedTargets.isEmpty()) {
            // Record non-mutating observation when significant event phrasing occurred without confirmed addressee
            orderedSignals.firstOrNull { it.regex.containsMatchIn(low) }?.let { sig ->
                val obsEpistemic = if (addresseeStatus == AddresseeStatus.AMBIGUOUS) EpistemicStatus.AMBIGUOUS else EpistemicStatus.UNKNOWN
                observations += RelationshipObservation(
                    key = "obs:room:$messageId:${sig.type.id}:${addresseeStatus.id}",
                    eventType = sig.type,
                    factuality = if (addresseeStatus == AddresseeStatus.AMBIGUOUS) EventFactuality.ACCUSATION_UNVERIFIED else analyzeClauseContext(clean, direct, false).factuality,
                    tense = EventTense.CURRENT_SCENE,
                    addresseeStatus = addresseeStatus,
                    actorName = actorName,
                    targetName = null,
                    sourceOfInfo = actorName,
                    confidence = 0.20f,
                    summary = "Неподтверждённый адресат (${addresseeStatus.id}): ${sig.type.labelRu} — «${direct.take(90)}»",
                    rawExcerpt = direct.take(120),
                    timestamp = nowMs,
                    epistemicStatus = obsEpistemic,
                    classificationBasis = "unresolved_addressee_${addresseeStatus.id}"
                )
            }
        } else {
            for (target in resolvedTargets) {
                analyzeSegmentSignals(
                    rawFullText = clean,
                    directSegment = direct,
                    isSarcastic = prag.isSarcastic,
                    hasAmbiguousIronyCue = prag.hasAmbiguousIronyCue,
                    sarcasmBasis = prag.sarcasmBasis,
                    keyPrefix = "room:$messageId:${actorName.take(12)}:${target.name.take(12)}",
                    actorName = actorName,
                    actorIsPersona = actorIsPersona,
                    actorCharacterId = actorCharacterId,
                    targetName = target.name,
                    targetIsPersona = target.isPersona,
                    targetCharacterId = target.charId,
                    witnesses = confirmedWitnesses,
                    addresseeStatus = addresseeStatus,
                    knowledgeBasis = if (target.name in confirmedWitnesses) KnowledgeBasis.DIRECT_PARTICIPANT else KnowledgeBasis.CONFIRMED_WITNESS,
                    timestamp = nowMs,
                    confirmedOut = confirmed,
                    observationsOut = observations
                )
            }
        }

        // Hearsay extraction: if the actor tells confirmed present character listeners about an event involving a 3rd party
        val hearsay = extractHearsayReports(
            messageId = messageId,
            actorName = actorName,
            cleanMessage = clean,
            directLow = low,
            allRoomCharacters = allRoomCharacters,
            presentCharacterListeners = allRoomCharacters.filter {
                it.name != actorName && it.name.trim().lowercase() in presentLowSet
            },
            nowMs = nowMs
        )

        return RelationshipExtractionResult(
            confirmedEvents = confirmed.distinctBy { it.eventKey },
            unconfirmedObservations = observations.distinctBy { it.key },
            hearsayReports = hearsay,
            addresseeStatus = addresseeStatus
        )
    }

    /**
     * Backward-compatible Room turn extractor returning ONLY confirmed factual events.
     * Note: callers must pass conservative [presentParticipantNames]; defaults strictly to ONLY actor + lastSpeaker.
     */
    fun extractFromRoomTurn(
        messageId: Long,
        actorName: String,
        actorIsPersona: Boolean,
        actorCharacterId: Long?,
        allRoomCharacters: List<CharacterEntity>,
        persona: PersonaEntity?,
        messageText: String,
        recentContext: List<String>,
        lastSpeakerName: String? = null,
        presentParticipantNames: Set<String> = setOfNotNull(actorName, lastSpeakerName),
        nowMs: Long = System.currentTimeMillis()
    ): List<RelationshipEventCandidate> = extractDetailedFromRoomTurn(
        messageId = messageId,
        actorName = actorName,
        actorIsPersona = actorIsPersona,
        actorCharacterId = actorCharacterId,
        allRoomCharacters = allRoomCharacters,
        persona = persona,
        messageText = messageText,
        recentContext = recentContext,
        lastSpeakerName = lastSpeakerName,
        presentParticipantNames = presentParticipantNames,
        nowMs = nowMs
    ).confirmedEvents

    private fun extractHearsayReports(
        messageId: Long,
        actorName: String,
        cleanMessage: String,
        directLow: String,
        allRoomCharacters: List<CharacterEntity>,
        presentCharacterListeners: List<CharacterEntity>,
        nowMs: Long
    ): List<HearsayReport> {
        if (presentCharacterListeners.isEmpty()) return emptyList()
        val hasTellingOrHearsay = tellingVerbRegex.containsMatchIn(directLow) ||
            hearsayMarkerRegex.containsMatchIn(directLow) ||
            pastReportMarkerRegex.containsMatchIn(directLow)

        val presentIds = presentCharacterListeners.map { it.id }.toSet()
        val hasSignal = orderedSignals.any { it.regex.containsMatchIn(directLow) }
        if (!hasSignal) return emptyList()

        val aboutSubject = allRoomCharacters.firstOrNull { ch ->
            ch.name != actorName &&
                matchesNameInText(directLow, ch.name) &&
                (hasTellingOrHearsay || ch.id !in presentIds)
        } ?: return emptyList()

        // Only present character listeners who are NOT the 3rd-party subject hear the rumor/telling
        val listeners = presentCharacterListeners.filter { it.id != aboutSubject.id }
        val basis = if (hasTellingOrHearsay) "hearsay_telling_explicit_cue" else "hearsay_telling_absent_subject"
        return listeners.map { listener ->
            HearsayReport(
                key = "hearsay:$messageId:${actorName.take(10)}:${listener.id}:${aboutSubject.id}",
                informantName = actorName,
                recipientName = listener.name,
                recipientCharacterId = listener.id,
                subjectMentioned = aboutSubject.name,
                reportedContent = cleanMessage.take(160),
                timestamp = nowMs,
                epistemicStatus = EpistemicStatus.INFERRED,
                confidence = 0.45f,
                classificationBasis = basis
            )
        }
    }

    private fun analyzeSegmentSignals(
        rawFullText: String,
        directSegment: String,
        isSarcastic: Boolean,
        hasAmbiguousIronyCue: Boolean = false,
        sarcasmBasis: String = "",
        keyPrefix: String,
        actorName: String,
        actorIsPersona: Boolean,
        actorCharacterId: Long?,
        targetName: String,
        targetIsPersona: Boolean,
        targetCharacterId: Long?,
        witnesses: Set<String>,
        addresseeStatus: AddresseeStatus,
        knowledgeBasis: KnowledgeBasis,
        timestamp: Long,
        confirmedOut: MutableList<RelationshipEventCandidate>,
        observationsOut: MutableList<RelationshipObservation>
    ) {
        val clauses = directSegment.split(Regex("[.!?;\n]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf(directSegment) }

        if (isSarcastic || hasAmbiguousIronyCue) {
            val status = if (isSarcastic) EpistemicStatus.INFERRED else EpistemicStatus.AMBIGUOUS
            val basis = sarcasmBasis.ifBlank {
                if (isSarcastic) "contextual_irony_inferred" else "ambiguous_ironic_phrasing"
            }
            val suspected = if (isSarcastic) {
                "предполагаемый сарказм по контексту/маркеру, без подтверждённого оскорбления"
            } else {
                "возможная ирония; буквально — позитивная или неоднозначная реплика, враждебность не доказана"
            }
            observationsOut += RelationshipObservation(
                key = "obs:$keyPrefix:irony:${status.id}",
                eventType = null,
                factuality = EventFactuality.RHETORICAL_IRONY,
                tense = EventTense.CURRENT_SCENE,
                addresseeStatus = addresseeStatus,
                actorName = actorName,
                targetName = targetName,
                sourceOfInfo = actorName,
                confidence = if (isSarcastic) 0.52f else 0.28f,
                summary = "Буквально: «${directSegment.take(80)}»; предполагаемый смысл (${status.id}): $suspected",
                rawExcerpt = directSegment.take(120),
                timestamp = timestamp,
                epistemicStatus = status,
                classificationBasis = basis,
                literalText = directSegment.take(120),
                suspectedMeaning = suspected
            )
            // Sarcasm or ironic phrasing NEVER creates DISRESPECT_OR_INSULT as CONFIRMED_FACT!
            // Return without emitting confirmed events so relationship metrics remain untouched unless a separate explicit factual act occurred.
            return
        }

        for ((cIdx, clause) in clauses.withIndex()) {
            val ctx = analyzeClauseContext(rawFullText, clause, clauseInQuotes = false)
            val lowClause = clause.lowercase()
            val snippet = clause.take(110)

            for (sig in orderedSignals) {
                if (!sig.regex.containsMatchIn(lowClause)) continue
                val refinedFactuality = refineFactualityForMatch(clause, sig, ctx.factuality)

                if (!refinedFactuality.allowsMetricMutation) {
                    val obsEpistemic = when (refinedFactuality) {
                        EventFactuality.NEGATED -> EpistemicStatus.REJECTED
                        EventFactuality.ACCUSATION_UNVERIFIED,
                        EventFactuality.HEARSAY_OPINION,
                        EventFactuality.QUOTED_SPEECH,
                        EventFactuality.PAST_EVENT_REPORT,
                        EventFactuality.CONDITIONAL_INTENT,
                        EventFactuality.HYPOTHETICAL -> EpistemicStatus.INFERRED
                        else -> EpistemicStatus.AMBIGUOUS
                    }
                    observationsOut += RelationshipObservation(
                        key = "obs:$keyPrefix:$cIdx:${sig.type.id}:${refinedFactuality.id}",
                        eventType = sig.type,
                        factuality = refinedFactuality,
                        tense = ctx.tense,
                        addresseeStatus = addresseeStatus,
                        actorName = actorName,
                        targetName = targetName,
                        sourceOfInfo = actorName,
                        confidence = 0.30f,
                        summary = "${refinedFactuality.id}: ${sig.type.labelRu} — «$snippet»",
                        rawExcerpt = snippet,
                        timestamp = timestamp,
                        epistemicStatus = obsEpistemic,
                        classificationBasis = "factuality_${refinedFactuality.id}",
                        literalText = snippet
                    )
                    continue
                }

                val fp = RelationshipCodec.computeEventFingerprint(sig.type, actorName, targetName, clause)
                val confidence = when {
                    refinedFactuality == EventFactuality.SELF_CLAIM -> 0.88f
                    ctx.sincerity == SincerityStatus.GENUINE_SINCERE -> 0.85f
                    else -> 0.78f
                }
                confirmedOut += RelationshipEventCandidate(
                    eventKey = "$keyPrefix:${sig.type.id}",
                    eventType = sig.type,
                    actorName = actorName,
                    actorIsPersona = actorIsPersona,
                    actorCharacterId = actorCharacterId,
                    targetName = targetName,
                    targetIsPersona = targetIsPersona,
                    targetCharacterId = targetCharacterId,
                    witnessNames = witnesses,
                    summary = "${sig.type.labelRu} ($actorName -> $targetName): «$snippet»",
                    severity = sig.severity,
                    isRomanticContextExplicit = sig.romanticExplicit,
                    reliability = MemoryReliability.EXPLICIT,
                    timestamp = timestamp,
                    factuality = refinedFactuality,
                    tense = ctx.tense,
                    motivation = ctx.motivation,
                    voluntariness = ctx.voluntariness,
                    sincerity = ctx.sincerity,
                    addresseeStatus = addresseeStatus,
                    sourceOfInfo = actorName,
                    confidence = confidence,
                    knowledgeBasis = knowledgeBasis,
                    contentFingerprint = fp,
                    epistemicStatus = EpistemicStatus.CONFIRMED,
                    classificationBasis = "${refinedFactuality.id}:motivation_${ctx.motivation.id}:vol_${ctx.voluntariness.id}:sinc_${ctx.sincerity.id}"
                )
            }
        }
    }

    private fun detectBotReciprocalSignals(
        botLow: String,
        botRaw: String,
        keyPrefix: String,
        character: CharacterEntity,
        personaName: String,
        witnesses: Set<String>,
        timestamp: Long,
        out: MutableList<RelationshipEventCandidate>
    ) {
        val snippet = botRaw.take(110)
        val ctx = analyzeClauseContext(botRaw, botRaw, clauseInQuotes = false)
        if (!ctx.factuality.allowsMetricMutation) return

        if (hasUnnegated(botLow, vulnerabilityRegex)) {
            out += RelationshipEventCandidate(
                eventKey = "$keyPrefix:${RelationshipEventType.VULNERABILITY_SHARED.id}",
                eventType = RelationshipEventType.VULNERABILITY_SHARED,
                actorName = character.name,
                actorIsPersona = false,
                actorCharacterId = character.id,
                targetName = personaName,
                targetIsPersona = true,
                witnessNames = witnesses,
                summary = "${character.name} поделился личной уязвимостью: «$snippet»",
                severity = 0.55f,
                factuality = EventFactuality.SELF_CLAIM,
                tense = EventTense.CURRENT_SCENE,
                motivation = ctx.motivation,
                voluntariness = ctx.voluntariness,
                sincerity = ctx.sincerity,
                addresseeStatus = AddresseeStatus.EXPLICIT_SINGLE,
                sourceOfInfo = character.name,
                confidence = 0.80f,
                knowledgeBasis = KnowledgeBasis.DIRECT_PARTICIPANT,
                contentFingerprint = RelationshipCodec.computeEventFingerprint(
                    RelationshipEventType.VULNERABILITY_SHARED,
                    character.name,
                    personaName,
                    botRaw
                ),
                timestamp = timestamp,
                epistemicStatus = EpistemicStatus.CONFIRMED,
                classificationBasis = "SELF_CLAIM:motivation_${ctx.motivation.id}:vol_${ctx.voluntariness.id}:sinc_${ctx.sincerity.id}"
            )
        }
        if (hasUnnegated(botLow, apologyRegex)) {
            out += RelationshipEventCandidate(
                eventKey = "$keyPrefix:${RelationshipEventType.ADMITTED_MISTAKE_OR_APOLOGY.id}",
                eventType = RelationshipEventType.ADMITTED_MISTAKE_OR_APOLOGY,
                actorName = character.name,
                actorIsPersona = false,
                actorCharacterId = character.id,
                targetName = personaName,
                targetIsPersona = true,
                witnessNames = witnesses,
                summary = "${character.name} признал ошибку: «$snippet»",
                severity = 0.52f,
                factuality = EventFactuality.SELF_CLAIM,
                tense = EventTense.CURRENT_SCENE,
                motivation = ctx.motivation,
                voluntariness = ctx.voluntariness,
                sincerity = ctx.sincerity,
                addresseeStatus = AddresseeStatus.EXPLICIT_SINGLE,
                sourceOfInfo = character.name,
                confidence = 0.80f,
                knowledgeBasis = KnowledgeBasis.DIRECT_PARTICIPANT,
                contentFingerprint = RelationshipCodec.computeEventFingerprint(
                    RelationshipEventType.ADMITTED_MISTAKE_OR_APOLOGY,
                    character.name,
                    personaName,
                    botRaw
                ),
                timestamp = timestamp,
                epistemicStatus = EpistemicStatus.CONFIRMED,
                classificationBasis = "SELF_CLAIM:motivation_${ctx.motivation.id}:vol_${ctx.voluntariness.id}:sinc_${ctx.sincerity.id}"
            )
        }
    }
}

/**
 * Applies extracted events to a single directed relationship edge ([subject] -> Target)
 * through strict 3-level evaluation:
 * - Level A: Factual event, tense, motivation, certainty & addressee verification
 * - Level B: [CharacterEventPerception] (subjective emotional response via [CharacterCoreProfile])
 * - Level C: [CharacterEventInterpretation] (attributed motive & sincerity via [CharacterCoreProfile])
 * Preserves Principle of Uncertainty, selective dimension deltas, manual lock, and double idempotency.
 */
object RelationshipUpdater {

    private val nonRomanticCharacterMarkers = listOf(
        "асексуал", "аромант", "без романтики", "не интересуется романтикой", "не влюбляется",
        "только дружба", "строго деловые", "ненавидит флирт", "верна супругу", "верен супруге",
        "давал обет безбрачия", "дала обет безбрачия", "asexual", "aromantic", "strictly platonic", "only friends", "no romance"
    )

    /** Stance read strictly from [CharacterCoreProfile] — zero duplicate keyword marker tables! */
    private data class CoreEvaluationStance(
        val isDistrustful: Boolean,
        val isWarm: Boolean,
        val isPrincipledOrStrictBoundary: Boolean,
        val isCalculatingOrPragmatic: Boolean,
        val isFierceOrGrudgeHolding: Boolean,
        val isStoicOrCalm: Boolean,
        val despisesWeakness: Boolean,
        val isEmotionallySensitive: Boolean,
        val trustGainScale: Float,
        val trustLossScale: Float,
        val resentmentScale: Float,
        val irritationScale: Float
    )

    private fun readCoreStance(core: CharacterCoreProfile): CoreEvaluationStance {
        val distrustLow = core.distrustStyle.orEmpty().lowercase()
        val affectionLow = core.affectionStyle.orEmpty().lowercase()
        val decisionLow = core.decisionStyle.orEmpty().lowercase()
        val conflictLow = core.conflictBehavior.orEmpty().lowercase()
        val sensLow = core.emotionalSensitivity.orEmpty().lowercase()
        val stressLow = core.stressReaction.orEmpty().lowercase()
        val limitsJoined = core.personalLimits.joinToString(" ").lowercase()

        val isDistrustful = distrustLow.contains("не торопится верить") || distrustLow.contains("насторож")
        val isWarm = affectionLow.contains("открыто выражает тепло") || decisionLow.contains("благополучие других")
        val isPrincipled = decisionLow.contains("убеждения и принципы") || core.personalLimits.isNotEmpty()
        val isCalculating = decisionLow.contains("риск, цену и личные интересы") ||
            core.thinkingStyle.orEmpty().lowercase().contains("практичность")
        val isGrudgeHolding = conflictLow.contains("жёстко и прямо") || limitsJoined.contains("не проща")
        val isStoic = sensLow.contains("сдержанная эмоциональная") || stressLow.contains("самообладание") ||
            conflictLow.contains("сохраняет дистанцию")
        val despisesWeakness = limitsJoined.contains("слабост") || (isCalculating && isGrudgeHolding && !isWarm)
        val isSensitive = sensLow.contains("повышенная эмоциональная восприимчивость")

        return CoreEvaluationStance(
            isDistrustful = isDistrustful,
            isWarm = isWarm,
            isPrincipledOrStrictBoundary = isPrincipled,
            isCalculatingOrPragmatic = isCalculating,
            isFierceOrGrudgeHolding = isGrudgeHolding,
            isStoicOrCalm = isStoic,
            despisesWeakness = despisesWeakness,
            isEmotionallySensitive = isSensitive,
            trustGainScale = if (isDistrustful || isCalculating) 0.6f else if (isWarm) 1.2f else 1.0f,
            trustLossScale = if (isDistrustful) 1.35f else if (isStoic) 0.9f else 1.0f,
            resentmentScale = if (isGrudgeHolding) 1.35f else if (isWarm) 0.8f else 1.0f,
            irritationScale = if (isStoic) 0.7f else if (isPrincipled) 1.25f else 1.0f
        )
    }

    fun isRomanceAllowedForCharacter(
        subject: CharacterEntity,
        core: CharacterCoreProfile,
        current: CharacterRelationshipEntity
    ): Boolean {
        val canonCorpus = listOf(
            subject.personality.orEmpty(),
            subject.fearsAndSecrets.orEmpty(),
            subject.userRelation.orEmpty(),
            subject.keyTraits.orEmpty(),
            core.personalLimits.joinToString(" "),
            core.relationshipStance.orEmpty()
        ).joinToString(" ").lowercase()
        if (nonRomanticCharacterMarkers.any { canonCorpus.contains(it) }) {
            return false
        }
        return current.familiarity >= 35 &&
            current.trust >= 45 &&
            current.liking >= 50 &&
            current.resentment < 35
    }

    private fun evaluatePerception(
        subject: CharacterEntity,
        stance: CoreEvaluationStance,
        current: CharacterRelationshipEntity,
        ev: RelationshipEventCandidate,
        emotion: CharacterEmotionEntity?
    ): CharacterEventPerception {
        val baseIntensity = ev.severity.coerceIn(0.25f, 1.0f)
        val sensBoost = when {
            stance.isEmotionallySensitive -> 1.2f
            stance.isStoicOrCalm -> 0.75f
            else -> 1.0f
        }
        val intensity = (baseIntensity * sensBoost).coerceIn(0.2f, 1.0f)

        return when (ev.eventType) {
            RelationshipEventType.THREAT_OR_HARM -> CharacterEventPerception(
                perceiverName = subject.name,
                emotionalImpactIntensity = intensity,
                feltThreat = true,
                feltOffense = true,
                perceptionSummary = if (stance.isStoicOrCalm) "фиксирует угрозу без паники" else "ощущает прямую угрозу безопасности"
            )
            RelationshipEventType.BETRAYAL,
            RelationshipEventType.PROMISE_BROKEN,
            RelationshipEventType.LIE_OR_CONCEALMENT -> CharacterEventPerception(
                perceiverName = subject.name,
                emotionalImpactIntensity = intensity,
                feltOffense = true,
                feltThreat = current.safety < 45,
                perceptionSummary = "воспринимает как серьёзный удар по доверию"
            )
            RelationshipEventType.DISRESPECT_OR_INSULT,
            RelationshipEventType.BOUNDARY_VIOLATION,
            RelationshipEventType.CONFLICT -> CharacterEventPerception(
                perceiverName = subject.name,
                emotionalImpactIntensity = intensity,
                feltOffense = true,
                perceptionSummary = if (stance.isPrincipledOrStrictBoundary) "остро воспринимает нарушение личных границ" else "чувствует раздражение и недовольство"
            )
            RelationshipEventType.HELP_OR_SUPPORT,
            RelationshipEventType.CARE_OR_WARMTH,
            RelationshipEventType.PROTECTION -> {
                val isVerifiedSincere = ev.sincerity == SincerityStatus.GENUINE_SINCERE &&
                    ev.motivation == EventMotivation.GENUINE_SINCERE
                CharacterEventPerception(
                    perceiverName = subject.name,
                    emotionalImpactIntensity = intensity,
                    feltCare = isVerifiedSincere && stance.isWarm,
                    feltWarmth = isVerifiedSincere && !stance.isCalculatingOrPragmatic,
                    perceptionSummary = when {
                        ev.motivation == EventMotivation.SELF_SERVING || ev.sincerity == SincerityStatus.CALCULATING || ev.sincerity == SincerityStatus.PRAGMATIC ->
                            "замечает действие, но не чувствует искреннего тепла"
                        ev.motivation == EventMotivation.COERCED_OR_OBLIGATED || ev.motivation == EventMotivation.FEAR_DRIVEN || ev.voluntariness == VoluntarinessStatus.COERCED || ev.voluntariness == VoluntarinessStatus.FEAR_DRIVEN ->
                            "понимает вынужденный характер поступка"
                        ev.sincerity != SincerityStatus.GENUINE_SINCERE ->
                            if (stance.isWarm) "отмечает фактическую поддержку без уверенности в искренности" else "сдержанно фиксирует практический факт без оценки искренности"
                        else ->
                            if (stance.isWarm) "эмоционально откликается на искреннюю поддержку" else "сдержанно фиксирует практическую помощь"
                    }
                )
            }
            RelationshipEventType.VULNERABILITY_SHARED -> CharacterEventPerception(
                perceiverName = subject.name,
                emotionalImpactIntensity = intensity,
                feltWarmth = stance.isWarm && !stance.despisesWeakness,
                feltVulnerability = true,
                perceptionSummary = when {
                    stance.despisesWeakness && !stance.isWarm -> "воспринимает откровенность как проявление слабости"
                    stance.isDistrustful -> "слышит признание, но остаётся настороже"
                    else -> "воспринимает откровенность с сочувствием"
                }
            )
            RelationshipEventType.ADMITTED_MISTAKE_OR_APOLOGY,
            RelationshipEventType.RECONCILIATION -> CharacterEventPerception(
                perceiverName = subject.name,
                emotionalImpactIntensity = intensity,
                feltOffense = current.resentment >= 25 || (emotion?.irritation ?: 0) >= 45,
                perceptionSummary = "слышит извинение, но сохраняет память о прежней напряжённости"
            )
            else -> CharacterEventPerception(
                perceiverName = subject.name,
                emotionalImpactIntensity = intensity,
                perceptionSummary = "фиксирует поступок (${ev.eventType.labelRu})"
            )
        }
    }

    private fun evaluateInterpretation(
        stance: CoreEvaluationStance,
        current: CharacterRelationshipEntity,
        ev: RelationshipEventCandidate,
        hasPastBetrayal: Boolean
    ): CharacterEventInterpretation {
        val motive = ev.motivation
        val isPositiveAct = ev.eventType in setOf(
            RelationshipEventType.HELP_OR_SUPPORT,
            RelationshipEventType.PROMISE_KEPT,
            RelationshipEventType.CARE_OR_WARMTH,
            RelationshipEventType.PROTECTION,
            RelationshipEventType.ADMITTED_MISTAKE_OR_APOLOGY,
            RelationshipEventType.RECONCILIATION
        )

        return when {
            motive == EventMotivation.SELF_SERVING || ev.sincerity == SincerityStatus.CALCULATING -> CharacterEventInterpretation(
                attributedMotive = EventMotivation.SELF_SERVING,
                perceivedSincerity = if (ev.sincerity == SincerityStatus.CALCULATING) 0.15f else 0.25f,
                seesThreatOrCalculation = true,
                seesGenuineGoodwill = false,
                interpretationConfidence = 0.85f,
                interpretationSummary = "считает поступок продиктованным личной выгодой или расчётом",
                voluntariness = ev.voluntariness,
                sincerityStatus = if (ev.sincerity == SincerityStatus.UNKNOWN) SincerityStatus.PRAGMATIC else ev.sincerity
            )
            motive == EventMotivation.COERCED_OR_OBLIGATED || ev.voluntariness == VoluntarinessStatus.COERCED -> CharacterEventInterpretation(
                attributedMotive = EventMotivation.COERCED_OR_OBLIGATED,
                perceivedSincerity = 0.30f,
                seesThreatOrCalculation = false,
                seesGenuineGoodwill = false,
                interpretationConfidence = 0.80f,
                interpretationSummary = "видит действие как вынужденное под давлением, без личной преданности",
                voluntariness = VoluntarinessStatus.COERCED,
                sincerityStatus = ev.sincerity
            )
            motive == EventMotivation.FEAR_DRIVEN || ev.voluntariness == VoluntarinessStatus.FEAR_DRIVEN -> CharacterEventInterpretation(
                attributedMotive = EventMotivation.FEAR_DRIVEN,
                perceivedSincerity = 0.25f,
                seesThreatOrCalculation = false,
                seesGenuineGoodwill = false,
                interpretationConfidence = 0.80f,
                interpretationSummary = "видит поступок как продиктованный страхом последствий",
                voluntariness = VoluntarinessStatus.FEAR_DRIVEN,
                sincerityStatus = ev.sincerity
            )
            motive == EventMotivation.RELUCTANT_PRAGMATIC || ev.voluntariness == VoluntarinessStatus.RELUCTANT || ev.sincerity == SincerityStatus.PRAGMATIC -> CharacterEventInterpretation(
                attributedMotive = EventMotivation.RELUCTANT_PRAGMATIC,
                perceivedSincerity = 0.42f,
                seesThreatOrCalculation = isPositiveAct && stance.isDistrustful,
                seesGenuineGoodwill = false,
                interpretationConfidence = 0.78f,
                interpretationSummary = "оценивает шаг как прагматичный или сделанный нехотя",
                voluntariness = ev.voluntariness,
                sincerityStatus = ev.sincerity
            )
            motive == EventMotivation.AMBIGUOUS || ev.sincerity != SincerityStatus.GENUINE_SINCERE -> CharacterEventInterpretation(
                attributedMotive = EventMotivation.AMBIGUOUS,
                perceivedSincerity = if (stance.isDistrustful || hasPastBetrayal || current.trust < 30) 0.35f else 0.50f,
                seesThreatOrCalculation = stance.isDistrustful && current.trust < 35,
                seesGenuineGoodwill = false, // Voluntary != sincere, and unknown motive NEVER grants genuine goodwill bonus!
                interpretationConfidence = 0.55f,
                uncertaintyNote = if (ev.voluntariness == VoluntarinessStatus.VOLUNTARY) {
                    "действие добровольное, но искренность мотива не установлена"
                } else {
                    "мотив поступка достоверно не установлен"
                },
                interpretationSummary = when {
                    ev.voluntariness == VoluntarinessStatus.VOLUNTARY ->
                        "фиксирует добровольный шаг, но без подтверждённой искренности"
                    stance.isDistrustful || hasPastBetrayal ->
                        "фиксирует факт действия с осторожностью: мотив неизвестен"
                    else ->
                        "фиксирует объективный поступок без домысливания скрытого мотива"
                },
                voluntariness = ev.voluntariness,
                sincerityStatus = ev.sincerity
            )
            // GENUINE_SINCERE (explicitly established sincere motive), still checked by character stance
            isPositiveAct && (stance.isDistrustful || hasPastBetrayal || current.trust < 30) -> CharacterEventInterpretation(
                attributedMotive = EventMotivation.AMBIGUOUS,
                perceivedSincerity = if (hasPastBetrayal || stance.isDistrustful) 0.40f else 0.50f,
                seesThreatOrCalculation = stance.isDistrustful && current.trust < 35,
                seesGenuineGoodwill = false,
                interpretationConfidence = 0.65f,
                uncertaintyNote = if (hasPastBetrayal) "помнит прошлое нарушение доверия" else "скептично проверяет заявленную искренность",
                interpretationSummary = "не торопится верить в бескорыстие и проверяет намерения",
                voluntariness = ev.voluntariness,
                sincerityStatus = ev.sincerity
            )
            else -> CharacterEventInterpretation(
                attributedMotive = EventMotivation.GENUINE_SINCERE,
                perceivedSincerity = if (stance.isWarm) 0.90f else 0.78f,
                seesThreatOrCalculation = false,
                seesGenuineGoodwill = isPositiveAct,
                interpretationConfidence = ev.confidence,
                interpretationSummary = if (isPositiveAct) "воспринимает шаг как искренний и добровольный" else "воспринимает действие буквально",
                voluntariness = ev.voluntariness,
                sincerityStatus = ev.sincerity
            )
        }
    }

    fun applyEvents(
        current: CharacterRelationshipEntity,
        subject: CharacterEntity,
        core: CharacterCoreProfile,
        emotion: CharacterEmotionEntity? = null,
        events: List<RelationshipEventCandidate>,
        targetName: String,
        nowMs: Long = System.currentTimeMillis()
    ): RelationshipUpdateOutcome {
        if (events.isEmpty()) {
            return RelationshipUpdateOutcome(current, emptyList(), wasModified = false)
        }

        val alreadyApplied = RelationshipCodec.parseAppliedKeys(current.appliedEventKeysCsv)
        val seenInBatch = mutableSetOf<String>()

        // Unified Epistemic Gate: only CONFIRMED + factual + resolved addressee + verified knowledge may mutate metrics.
        // INFERRED, AMBIGUOUS, UNKNOWN, REJECTED can NEVER promote or mutate relationship parameters.
        val freshEvents = events.filter { ev ->
            val fp = ev.contentFingerprint
            val validFactual = ev.epistemicStatus == EpistemicStatus.CONFIRMED &&
                ev.factuality.allowsMetricMutation &&
                ev.addresseeStatus != AddresseeStatus.NONE &&
                ev.addresseeStatus != AddresseeStatus.AMBIGUOUS &&
                ev.knowledgeBasis != KnowledgeBasis.UNCONFIRMED &&
                ev.knowledgeBasis != KnowledgeBasis.HEARSAY_REPORTED &&
                ev.confidence >= 0.45f
            val notDuplicate = ev.eventKey.isNotBlank() &&
                ev.eventKey !in alreadyApplied &&
                seenInBatch.add(ev.eventKey) &&
                (fp.isBlank() || (fp !in alreadyApplied && seenInBatch.add(fp)))
            validFactual && notDuplicate
        }
        if (freshEvents.isEmpty()) {
            return RelationshipUpdateOutcome(current, emptyList(), wasModified = false)
        }

        // Manual edit priority: never overwrite user's manual relationship type, description, strength, or stance!
        if (current.isManualOverride) {
            val existingHistory = RelationshipCodec.decodeHistory(current.historyJson).toMutableList()
            for (ev in freshEvents) {
                existingHistory += RelationshipHistoryEntry(
                    timestamp = ev.timestamp,
                    eventType = ev.eventType.id,
                    actorName = ev.actorName,
                    targetName = ev.targetName,
                    reason = "${ev.summary} [ручная настройка сохранена]",
                    deltaSummary = "ручной приоритет (параметры не перезаписаны)",
                    witnessesCsv = ev.witnessNames.joinToString(","),
                    reliability = ev.reliability.id,
                    confidence = current.confidence,
                    factuality = ev.factuality.id,
                    knowledgeBasis = ev.knowledgeBasis.id,
                    sourceOfInfo = ev.sourceOfInfo,
                    epistemicStatus = ev.epistemicStatus.id,
                    classificationBasis = ev.classificationBasis,
                    voluntariness = ev.voluntariness.id,
                    sincerity = ev.sincerity.id
                )
            }
            val newKeys = freshEvents.flatMap { listOfNotNull(it.eventKey, it.contentFingerprint.takeIf { fp -> fp.isNotBlank() }) }
            val updated = current.copy(
                historyJson = RelationshipCodec.encodeHistory(existingHistory),
                appliedEventKeysCsv = RelationshipCodec.appendAppliedKeys(current.appliedEventKeysCsv, newKeys),
                lastEventAt = freshEvents.maxOf { it.timestamp },
                updatedAt = nowMs
            )
            return RelationshipUpdateOutcome(
                updated = updated,
                appliedEvents = freshEvents,
                wasModified = true,
                skippedManualLock = true
            )
        }

        val stance = readCoreStance(core)

        var trust = current.trust
        var respect = current.respect
        var affection = current.affection
        var liking = current.liking
        var romantic = current.romanticInterest
        var irritation = current.irritation
        var resentment = current.resentment
        var fear = current.fear
        var safety = current.safety
        var familiarity = current.familiarity
        var loyalty = current.loyalty
        var dependence = current.dependence

        val history = RelationshipCodec.decodeHistory(current.historyJson).toMutableList()
        val hasPastBetrayal = history.any {
            it.eventType == RelationshipEventType.BETRAYAL.id ||
                it.eventType == RelationshipEventType.PROMISE_BROKEN.id ||
                it.eventType == RelationshipEventType.LIE_OR_CONCEALMENT.id
        }

        val initialSnapshot = current.initialStateJson.ifBlank {
            RelationshipCodec.encodeInitialState(current)
        }

        val appliedList = mutableListOf<RelationshipEventCandidate>()
        val notableNotes = mutableListOf<String>()
        var lastPerception: CharacterEventPerception? = null
        var lastInterpretation: CharacterEventInterpretation? = null

        for (ev in freshEvents) {
            val sev = ev.severity.coerceIn(0.25f, 1.0f)
            val before = intArrayOf(trust, respect, affection, liking, romantic, irritation, resentment, fear, safety, familiarity, loyalty, dependence)

            val perception = evaluatePerception(subject, stance, current, ev, emotion)
            val interpretation = evaluateInterpretation(stance, current, ev, hasPastBetrayal)
            lastPerception = perception
            lastInterpretation = interpretation

            val actorIsSubject = !ev.actorIsPersona && (ev.actorCharacterId == subject.id || ev.actorName == subject.name)
            val sincerity = interpretation.perceivedSincerity

            when (ev.eventType) {
                RelationshipEventType.PROMISE_KEPT -> {
                    // Keeping a promise builds reliability & trust — NEVER invents affection or romance!
                    when (interpretation.attributedMotive) {
                        EventMotivation.SELF_SERVING -> {
                            familiarity += 2
                            respect += 2
                        }
                        EventMotivation.AMBIGUOUS,
                        EventMotivation.COERCED_OR_OBLIGATED,
                        EventMotivation.FEAR_DRIVEN,
                        EventMotivation.RELUCTANT_PRAGMATIC -> {
                            trust += (5 * sev * stance.trustGainScale).roundToInt().coerceAtLeast(2)
                            respect += (4 * sev).roundToInt().coerceAtLeast(2)
                            safety += (3 * sev).roundToInt().coerceAtLeast(1)
                            loyalty += 2
                            familiarity += 2
                        }
                        EventMotivation.GENUINE_SINCERE -> {
                            trust += (8 * sev * stance.trustGainScale * sincerity).roundToInt().coerceAtLeast(3)
                            respect += (6 * sev).roundToInt().coerceAtLeast(2)
                            safety += (5 * sev).roundToInt().coerceAtLeast(2)
                            loyalty += (5 * sev * sincerity).roundToInt().coerceAtLeast(2)
                            familiarity += 3
                            resentment = (resentment - 2).coerceAtLeast(0)
                        }
                    }
                }
                RelationshipEventType.PROMISE_BROKEN -> {
                    trust -= (16 * sev * stance.trustLossScale).roundToInt().coerceAtLeast(6)
                    respect -= (6 * sev).roundToInt().coerceAtLeast(2)
                    safety -= (10 * sev).roundToInt().coerceAtLeast(4)
                    loyalty -= (10 * sev).roundToInt().coerceAtLeast(4)
                    resentment += (14 * sev * stance.resentmentScale).roundToInt().coerceAtLeast(6)
                    irritation += (10 * sev * stance.irritationScale).roundToInt().coerceAtLeast(4)
                    familiarity += 2
                }
                RelationshipEventType.BETRAYAL -> {
                    val trustDrop = maxOf(
                        (30 * sev * stance.trustLossScale).roundToInt(),
                        (trust * 0.56f * sev).roundToInt()
                    ).coerceAtLeast(18)
                    trust -= trustDrop
                    safety -= maxOf((24 * sev).roundToInt(), (safety * 0.45f * sev).roundToInt()).coerceAtLeast(14)
                    loyalty -= maxOf((24 * sev).roundToInt(), (loyalty * 0.45f * sev).roundToInt()).coerceAtLeast(14)
                    affection -= (10 * sev).roundToInt().coerceAtLeast(5)
                    liking -= (16 * sev).roundToInt().coerceAtLeast(8)
                    resentment += (28 * sev * stance.resentmentScale).roundToInt().coerceAtLeast(16)
                    irritation += (16 * sev * stance.irritationScale).roundToInt().coerceAtLeast(8)
                    familiarity += 4
                    if (!stance.isPrincipledOrStrictBoundary) {
                        respect -= 4
                    }
                    romantic = (romantic - 20).coerceAtLeast(0)
                }
                RelationshipEventType.LIE_OR_CONCEALMENT -> {
                    val honestyPenalty = if (stance.isPrincipledOrStrictBoundary) 1.3f else 1.0f
                    trust -= (16 * sev * stance.trustLossScale * honestyPenalty).roundToInt().coerceAtLeast(8)
                    safety -= (10 * sev).roundToInt().coerceAtLeast(4)
                    resentment += (12 * sev * stance.resentmentScale).roundToInt().coerceAtLeast(5)
                    irritation += (9 * sev * stance.irritationScale).roundToInt().coerceAtLeast(4)
                    respect -= (4 * sev).roundToInt().coerceAtLeast(1)
                    familiarity += 2
                }
                RelationshipEventType.HELP_OR_SUPPORT -> {
                    // Self-serving, coerced, fear-driven, or unknown/unverified sincerity NEVER auto-raises affection!
                    when (interpretation.attributedMotive) {
                        EventMotivation.SELF_SERVING -> {
                            familiarity += 2
                            respect += 1
                            if (stance.isPrincipledOrStrictBoundary || stance.isDistrustful) {
                                irritation += 2
                            }
                        }
                        EventMotivation.COERCED_OR_OBLIGATED,
                        EventMotivation.FEAR_DRIVEN -> {
                            familiarity += 2
                            safety += 1
                        }
                        EventMotivation.RELUCTANT_PRAGMATIC -> {
                            familiarity += 3
                            respect += 2
                            irritation = (irritation - 1).coerceAtLeast(0)
                        }
                        EventMotivation.AMBIGUOUS -> {
                            // Factual help with unestablished sincerity/motive: modest reliability/safety recognition only, ZERO automatic affection!
                            trust += (2 * sev * stance.trustGainScale).roundToInt().coerceAtLeast(1)
                            respect += (2 * sev).roundToInt().coerceAtLeast(1)
                            safety += (2 * sev).roundToInt().coerceAtLeast(1)
                            familiarity += 3
                        }
                        EventMotivation.GENUINE_SINCERE -> {
                            trust += (5 * sev * stance.trustGainScale * sincerity).roundToInt().coerceAtLeast(2)
                            if (perception.feltWarmth || perception.feltCare) {
                                affection += (5 * sev * if (stance.isWarm) 1.2f else 0.9f).roundToInt().coerceAtLeast(2)
                            } else if (sincerity >= 0.7f) {
                                affection += (3 * sev).roundToInt().coerceAtLeast(1)
                            }
                            liking += (5 * sev * sincerity).roundToInt().coerceAtLeast(2)
                            respect += (4 * sev).roundToInt().coerceAtLeast(2)
                            safety += (5 * sev).roundToInt().coerceAtLeast(2)
                            loyalty += (4 * sev * sincerity).roundToInt().coerceAtLeast(1)
                            familiarity += 4
                            irritation = (irritation - 4).coerceAtLeast(0)
                        }
                    }
                }
                RelationshipEventType.PROTECTION -> {
                    when (interpretation.attributedMotive) {
                        EventMotivation.SELF_SERVING -> {
                            safety += (6 * sev).roundToInt().coerceAtLeast(3)
                            respect += 2
                            familiarity += 3
                        }
                        EventMotivation.AMBIGUOUS,
                        EventMotivation.COERCED_OR_OBLIGATED,
                        EventMotivation.FEAR_DRIVEN,
                        EventMotivation.RELUCTANT_PRAGMATIC -> {
                            trust += (5 * sev * stance.trustGainScale).roundToInt().coerceAtLeast(2)
                            respect += (5 * sev).roundToInt().coerceAtLeast(2)
                            safety += (8 * sev).roundToInt().coerceAtLeast(4)
                            loyalty += 4
                            fear = (fear - 4).coerceAtLeast(0)
                            familiarity += 4
                        }
                        EventMotivation.GENUINE_SINCERE -> {
                            trust += (10 * sev * stance.trustGainScale * sincerity).roundToInt().coerceAtLeast(4)
                            respect += (9 * sev).roundToInt().coerceAtLeast(4)
                            safety += (14 * sev).roundToInt().coerceAtLeast(7)
                            loyalty += (11 * sev * sincerity).roundToInt().coerceAtLeast(4)
                            if (perception.feltWarmth || stance.isWarm) {
                                affection += (6 * sev).roundToInt().coerceAtLeast(2)
                            }
                            fear = (fear - 6).coerceAtLeast(0)
                            familiarity += 5
                            if (current.fear >= 35 || emotion?.fear ?: 0 >= 45) {
                                dependence = (dependence + 4).coerceAtMost(30)
                            }
                        }
                    }
                }
                RelationshipEventType.CARE_OR_WARMTH -> {
                    when (interpretation.attributedMotive) {
                        EventMotivation.SELF_SERVING -> {
                            familiarity += 2
                        }
                        EventMotivation.AMBIGUOUS,
                        EventMotivation.COERCED_OR_OBLIGATED,
                        EventMotivation.FEAR_DRIVEN,
                        EventMotivation.RELUCTANT_PRAGMATIC -> {
                            safety += (2 * sev).roundToInt().coerceAtLeast(1)
                            familiarity += 2
                            irritation = (irritation - 2).coerceAtLeast(0)
                        }
                        EventMotivation.GENUINE_SINCERE -> {
                            affection += (5 * sev * if (stance.isWarm) 1.25f else 0.85f * sincerity).roundToInt().coerceAtLeast(2)
                            liking += (4 * sev * sincerity).roundToInt().coerceAtLeast(1)
                            safety += (4 * sev).roundToInt().coerceAtLeast(2)
                            irritation = (irritation - 5).coerceAtLeast(0)
                            familiarity += 3
                            if (resentment > 15) resentment = (resentment - 1).coerceAtLeast(0)
                        }
                    }
                }
                RelationshipEventType.SHARED_HARDSHIP -> {
                    trust += (7 * sev * stance.trustGainScale).roundToInt().coerceAtLeast(3)
                    respect += (7 * sev).roundToInt().coerceAtLeast(3)
                    loyalty += (8 * sev).roundToInt().coerceAtLeast(4)
                    familiarity += 6
                    safety += (4 * sev).roundToInt().coerceAtLeast(2)
                }
                RelationshipEventType.VULNERABILITY_SHARED -> {
                    if (actorIsSubject) {
                        familiarity += 4
                        if (safety >= 50) trust += 2
                    } else {
                        familiarity += 3
                        when {
                            stance.despisesWeakness && !stance.isWarm -> {
                                respect -= (5 * sev).roundToInt().coerceAtLeast(2)
                                irritation += (4 * sev).roundToInt().coerceAtLeast(2)
                            }
                            stance.isDistrustful -> {
                                trust += 1
                            }
                            else -> {
                                trust += (4 * sev * stance.trustGainScale).roundToInt().coerceAtLeast(2)
                                affection += (5 * sev).roundToInt().coerceAtLeast(2)
                                safety += (4 * sev).roundToInt().coerceAtLeast(2)
                            }
                        }
                    }
                }
                RelationshipEventType.ADMITTED_MISTAKE_OR_APOLOGY,
                RelationshipEventType.RECONCILIATION -> {
                    // Apology NEVER snaps trust back or erases resentment overnight!
                    irritation = (irritation - (9 * sev).roundToInt().coerceAtLeast(3)).coerceAtLeast(0)
                    val resReduction = when {
                        stance.isFierceOrGrudgeHolding -> 2
                        hasPastBetrayal -> 3
                        else -> (6 * sev).roundToInt().coerceAtLeast(2)
                    }
                    resentment = (resentment - resReduction).coerceAtLeast(0)
                    respect += 2
                    val maxTrustCapAfterRupture = if (hasPastBetrayal || current.resentment >= 20) 48 else 85
                    val trustStep = if (hasPastBetrayal) 2 else (4 * sev * stance.trustGainScale).roundToInt().coerceAtLeast(1)
                    trust = (trust + trustStep).coerceAtMost(maxOf(current.trust, maxTrustCapAfterRupture))
                    safety = (safety + 3).coerceAtMost(if (hasPastBetrayal) maxOf(current.safety, 52) else 95)
                    familiarity += 2
                }
                RelationshipEventType.RESPECT_SHOWN -> {
                    respect += (7 * sev).roundToInt().coerceAtLeast(3)
                    liking += (3 * sev).roundToInt().coerceAtLeast(1)
                    irritation = (irritation - 2).coerceAtLeast(0)
                }
                RelationshipEventType.DISRESPECT_OR_INSULT,
                RelationshipEventType.CONFLICT -> {
                    val honorScale = if (stance.isPrincipledOrStrictBoundary) 1.3f else 1.0f
                    irritation += (12 * sev * stance.irritationScale * honorScale).roundToInt().coerceAtLeast(5)
                    resentment += (9 * sev * stance.resentmentScale).roundToInt().coerceAtLeast(4)
                    trust -= (6 * sev * stance.trustLossScale).roundToInt().coerceAtLeast(3)
                    liking -= (8 * sev).roundToInt().coerceAtLeast(3)
                    respect -= (5 * sev).roundToInt().coerceAtLeast(2)
                    safety -= (6 * sev).roundToInt().coerceAtLeast(2)
                    familiarity += 2
                }
                RelationshipEventType.BOUNDARY_VIOLATION -> {
                    val boundScale = if (stance.isPrincipledOrStrictBoundary || stance.isDistrustful) 1.35f else 1.0f
                    irritation += (15 * sev * stance.irritationScale * boundScale).roundToInt().coerceAtLeast(6)
                    resentment += (11 * sev * stance.resentmentScale).roundToInt().coerceAtLeast(5)
                    trust -= (11 * sev * stance.trustLossScale).roundToInt().coerceAtLeast(5)
                    safety -= (12 * sev).roundToInt().coerceAtLeast(5)
                    liking -= (7 * sev).roundToInt().coerceAtLeast(3)
                    familiarity += 1
                }
                RelationshipEventType.THREAT_OR_HARM -> {
                    val fearScale = if (stance.isStoicOrCalm) 0.65f else 1.15f
                    fear += (18 * sev * fearScale).roundToInt().coerceAtLeast(6)
                    safety -= (20 * sev).roundToInt().coerceAtLeast(8)
                    trust -= (14 * sev * stance.trustLossScale).roundToInt().coerceAtLeast(6)
                    resentment += (14 * sev * stance.resentmentScale).roundToInt().coerceAtLeast(6)
                    irritation += (10 * sev * stance.irritationScale).roundToInt().coerceAtLeast(4)
                    liking -= (12 * sev).roundToInt().coerceAtLeast(5)
                    romantic = (romantic - 15).coerceAtLeast(0)
                }
                RelationshipEventType.REFUSAL_TO_HELP -> {
                    if (ev.motivation != EventMotivation.SELF_SERVING) {
                        // Refusal without proven selfish malice adjusts reliability ONLY — never drops liking or invents hostility!
                        trust -= 3
                        loyalty -= 2
                        familiarity += 1
                    } else {
                        trust -= (8 * sev * stance.trustLossScale).roundToInt().coerceAtLeast(3)
                        loyalty -= (8 * sev).roundToInt().coerceAtLeast(3)
                        resentment += (7 * sev * stance.resentmentScale).roundToInt().coerceAtLeast(3)
                        irritation += (5 * sev).roundToInt().coerceAtLeast(2)
                        safety -= (4 * sev).roundToInt().coerceAtLeast(2)
                    }
                }
                RelationshipEventType.CIRCUMSTANCE_CHANGE -> {
                    familiarity += 2
                }
                RelationshipEventType.ROMANTIC_GESTURE -> {
                    if (ev.isRomanticContextExplicit && isRomanceAllowedForCharacter(subject, core, current.copy(
                            familiarity = familiarity.coerceIn(0, 100),
                            trust = trust.coerceIn(0, 100),
                            liking = liking.coerceIn(0, 100),
                            resentment = resentment.coerceIn(0, 100)
                        ))
                    ) {
                        romantic += (6 * sev).roundToInt().coerceAtLeast(2)
                        affection += (4 * sev).roundToInt().coerceAtLeast(2)
                        familiarity += 2
                    } else if (trust < 35 || resentment >= 30) {
                        irritation += 5
                        safety = (safety - 3).coerceAtLeast(0)
                    }
                }
            }

            trust = trust.coerceIn(0, 100)
            respect = respect.coerceIn(0, 100)
            affection = affection.coerceIn(0, 100)
            liking = liking.coerceIn(0, 100)
            romantic = romantic.coerceIn(0, 100)
            irritation = irritation.coerceIn(0, 100)
            resentment = resentment.coerceIn(0, 100)
            fear = fear.coerceIn(0, 100)
            safety = safety.coerceIn(0, 100)
            familiarity = familiarity.coerceIn(0, 100)
            loyalty = loyalty.coerceIn(0, 100)
            dependence = dependence.coerceIn(0, 100)

            val deltaStr = formatDeltaSummary(
                before,
                intArrayOf(trust, respect, affection, liking, romantic, irritation, resentment, fear, safety, familiarity, loyalty, dependence)
            )
            history += RelationshipHistoryEntry(
                timestamp = ev.timestamp,
                eventType = ev.eventType.id,
                actorName = ev.actorName,
                targetName = ev.targetName,
                reason = ev.summary,
                deltaSummary = deltaStr,
                witnessesCsv = ev.witnessNames.joinToString(","),
                reliability = ev.reliability.id,
                confidence = ((current.confidence + 0.04f).coerceIn(0.35f, 0.98f)),
                factuality = ev.factuality.id,
                perceptionSummary = perception.perceptionSummary,
                interpretationSummary = interpretation.interpretationSummary,
                knowledgeBasis = ev.knowledgeBasis.id,
                sourceOfInfo = ev.sourceOfInfo,
                epistemicStatus = ev.epistemicStatus.id,
                classificationBasis = ev.classificationBasis,
                voluntariness = ev.voluntariness.id,
                sincerity = ev.sincerity.id
            )
            appliedList += ev
            if (ev.severity >= 0.72f || abs(trust - before[0]) >= 8 || abs(resentment - before[6]) >= 10 || abs(fear - before[7]) >= 10) {
                notableNotes += "${ev.summary} [$deltaStr]"
            }
        }

        val evolvedType = inferDynamicRelationshipType(
            previousType = current.relationshipType,
            trust = trust,
            respect = respect,
            affection = affection,
            liking = liking,
            romantic = romantic,
            irritation = irritation,
            resentment = resentment,
            fear = fear,
            familiarity = familiarity,
            loyalty = loyalty
        )
        val evolvedStrength = computeCoherentStrength(
            trust = trust,
            respect = respect,
            affection = affection,
            resentment = resentment,
            irritation = irritation,
            fear = fear,
            familiarity = familiarity,
            loyalty = loyalty
        )
        val recentReasons = history.takeLast(3).joinToString(" • ") { it.reason.take(90) }
        val newConfidence = (current.confidence + appliedList.size * 0.03f).coerceIn(0.35f, 0.98f)
        val appliedTokens = appliedList.flatMap {
            listOfNotNull(it.eventKey, it.contentFingerprint.takeIf { fp -> fp.isNotBlank() })
        }

        val updated = current.copy(
            relationshipType = evolvedType,
            strength = evolvedStrength,
            trust = trust,
            respect = respect,
            affection = affection,
            liking = liking,
            romanticInterest = romantic,
            irritation = irritation,
            resentment = resentment,
            fear = fear,
            safety = safety,
            familiarity = familiarity,
            loyalty = loyalty,
            dependence = dependence,
            initialStateJson = initialSnapshot,
            historyJson = RelationshipCodec.encodeHistory(history),
            changeReasons = recentReasons,
            confidence = newConfidence,
            appliedEventKeysCsv = RelationshipCodec.appendAppliedKeys(
                current.appliedEventKeysCsv,
                appliedTokens
            ),
            lastEventAt = appliedList.maxOf { it.timestamp },
            updatedAt = nowMs
        )

        val summaryMemory = notableNotes.takeIf { it.isNotEmpty() }?.let { notes ->
            "Сдвиг отношения ${subject.name} -> $targetName ($evolvedType): ${notes.joinToString("; ")}"
        }
        return RelationshipUpdateOutcome(
            updated = updated,
            appliedEvents = appliedList,
            wasModified = true,
            notableMemoryNote = summaryMemory,
            lastPerception = lastPerception,
            lastInterpretation = lastInterpretation
        )
    }

    private fun formatDeltaSummary(before: IntArray, after: IntArray): String {
        val names = listOf(
            "доверие", "уважение", "привязанность", "симпатия", "романтика",
            "раздражение", "обида", "страх", "безопасность", "близость", "лояльность", "зависимость"
        )
        val parts = mutableListOf<String>()
        for (i in before.indices) {
            val d = after[i] - before[i]
            if (d != 0) {
                val sign = if (d > 0) "+$d" else "$d"
                parts += "${names[i]} $sign"
            }
        }
        return if (parts.isEmpty()) "без числовых сдвигов" else parts.joinToString(", ")
    }

    private fun inferDynamicRelationshipType(
        previousType: String,
        trust: Int,
        respect: Int,
        affection: Int,
        liking: Int,
        romantic: Int,
        irritation: Int,
        resentment: Int,
        fear: Int,
        familiarity: Int,
        loyalty: Int
    ): String {
        return when {
            fear >= 55 && trust < 30 -> "опасается"
            resentment >= 55 && trust < 25 -> "враг"
            trust < 30 && respect >= 60 -> "сложное уважение без доверия"
            affection >= 55 && resentment >= 35 -> "привязанность с обидой"
            romantic >= 50 && trust >= 50 -> "романтика"
            resentment >= 35 && irritation >= 40 -> "напряжение / конфликт"
            respect >= 60 && liking < 45 -> "соперник"
            trust >= 70 && loyalty >= 65 && familiarity >= 55 -> "близкий союзник"
            trust >= 58 && liking >= 58 && familiarity >= 45 -> "друг"
            familiarity < 28 && previousType.isBlank() -> "знакомые"
            else -> previousType.ifBlank { "знакомые" }
        }
    }

    private fun computeCoherentStrength(
        trust: Int,
        respect: Int,
        affection: Int,
        resentment: Int,
        irritation: Int,
        fear: Int,
        familiarity: Int,
        loyalty: Int
    ): Int {
        val positiveIntensity = (trust + respect + affection + loyalty + familiarity) / 5.0
        val negativeIntensity = (resentment + irritation + fear) / 3.0
        val raw = (positiveIntensity * 0.65 + negativeIntensity * 0.35) / 10.0
        return raw.roundToInt().coerceIn(1, 10)
    }
}

/**
 * Formats speaker-scoped relationship context into natural internal attitudes for LLM prompts
 * and provides strict witness/hearsay epistemic isolation in group rooms & worlds.
 */
object RelationshipPromptFormatter {

    fun buildChatRelationContext(
        character: CharacterEntity,
        persona: PersonaEntity?,
        relationship: CharacterRelationshipEntity?,
        compactForLocal: Boolean = false
    ): String {
        val targetName = persona?.name?.takeIf { it.isNotBlank() } ?: "собеседник"
        if (relationship == null) {
            val hint = character.userRelation?.takeIf { it.isNotBlank() }
            return if (hint != null) {
                "ОТНОШЕНИЕ К СОБЕСЕДНИКУ ($targetName): по описанию персонажа — $hint. Не форсируй искусственную близость или романтику сверх естественного хода событий."
            } else {
                ""
            }
        }
        return formatDirectedEdgeForPrompt(
            rel = relationship,
            targetName = targetName,
            compactForLocal = compactForLocal
        )
    }

    /**
     * Builds strictly isolated relationship context for [speaker] inside a Group Room:
     * 1) Speaker's OWN directed attitudes ([rel.characterId == speaker.id]) toward other room participants & active persona.
     * 2) Third-party tensions (A -> B where A != speaker && B != speaker) ONLY when:
     *    - [speaker] was directly listed as a confirmed witness in `entry.witnessesCsv`, OR
     *    - a strictly scoped memory in [visibleRoomMemories] documents what [speaker] saw or heard via hearsay, OR
     *    - an open scene message occurred WHILE [speaker] was confirmed present in that scene window.
     * Never grants hidden details or direct certainty to hearsay or unconfirmed bystanders.
     */
    fun buildRoomRelationHintsForSpeaker(
        speaker: CharacterEntity,
        otherCharacters: List<CharacterEntity>,
        persona: PersonaEntity?,
        allRelationships: List<CharacterRelationshipEntity>,
        visibleRoomMemories: List<MemoryEntity> = emptyList(),
        recentMessages: List<RoomChatMessageEntity> = emptyList(),
        compactForLocal: Boolean = false,
        sceneState: ScenePresenceState? = null
    ): List<String> {
        val otherMap = otherCharacters.associateBy { it.id }
        val otherIds = otherMap.keys
        val lines = mutableListOf<String>()

        // 1. Speaker's OWN outgoing directed edges
        val outgoing = allRelationships.filter { rel ->
            rel.characterId == speaker.id && (
                (rel.targetType == RelationshipEngine.TARGET_CHARACTER && rel.relatedCharacterId in otherIds) ||
                    (rel.targetType == RelationshipEngine.TARGET_PERSONA && (persona == null || rel.targetPersonaId == persona.id))
                )
        }
        for (rel in outgoing) {
            val targetName = if (rel.targetType == RelationshipEngine.TARGET_PERSONA) {
                persona?.name ?: "игрок"
            } else {
                otherMap[rel.relatedCharacterId]?.name ?: continue
            }
            lines += formatDirectedEdgeForPrompt(
                rel = rel,
                targetName = targetName,
                compactForLocal = compactForLocal
            )
        }

        // 2. Confirmed witness / hearsay-scoped third-party context
        val speakerLow = speaker.name.trim().lowercase()
        val activeMessages = if (sceneState != null) {
            val startMs = sceneState.currentScene.startedAtMs
            val endMs = sceneState.currentScene.endedAtMs
            if (!sceneState.currentScene.isActive) emptyList()
            else recentMessages.filter {
                it.timestamp > 0L && it.timestamp >= startMs && (endMs == null || it.timestamp <= endMs)
            }
        } else {
            recentMessages
        }

        val thirdPartyRels = allRelationships.filter { rel ->
            rel.characterId != speaker.id &&
                rel.characterId in otherIds &&
                rel.targetType == RelationshipEngine.TARGET_CHARACTER &&
                rel.relatedCharacterId != speaker.id &&
                rel.relatedCharacterId in otherIds
        }
        for (rel in thirdPartyRels) {
            val actor = otherMap[rel.characterId] ?: continue
            val target = otherMap[rel.relatedCharacterId] ?: continue
            val witnessedEntries = RelationshipCodec.decodeHistory(rel.historyJson).filter { entry ->
                val witnesses = entry.witnessesCsv.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
                speakerLow in witnesses
            }
            val visibleMem = visibleRoomMemories.firstOrNull { mem ->
                val low = mem.content.lowercase()
                low.contains(actor.name.lowercase()) && low.contains(target.name.lowercase()) &&
                    MemoryRetriever.isWitnessOfMemory(mem, speaker.id, speaker.name)
            }
            val openSceneWitnessed = activeMessages.takeLast(6).any { msg ->
                val low = msg.content.lowercase()
                val matchesConflictMsg = (msg.characterId == actor.id || msg.senderName == actor.name) &&
                    RelationshipExtractor.matchesNameInText(low, target.name) &&
                    (rel.resentment >= 35 || rel.irritation >= 45 || rel.fear >= 45)
                if (!matchesConflictMsg) false
                else {
                    val presence = RelationshipWitnessResolver.resolveScenePresence(
                        actorName = actor.name,
                        recentMessages = activeMessages,
                        allRoomCharacters = otherCharacters + speaker,
                        persona = persona,
                        eventTimestampMs = msg.timestamp,
                        eventMessageId = if (msg.id > 0L) msg.id else Long.MAX_VALUE,
                        sceneState = sceneState
                    )
                    speaker.name in presence.confirmedWitnesses
                }
            }

            if (witnessedEntries.isNotEmpty()) {
                val cue = witnessedEntries.last().reason.take(90)
                lines += "Внешнее наблюдение (ты был свидетелем): между ${actor.name} и ${target.name} заметно напряжение (${rel.relationshipType}) — $cue."
            } else if (visibleMem != null) {
                val isHearsay = visibleMem.sourceType == "hearsay" || visibleMem.reliability == MemoryReliability.UNCERTAIN.id
                if (isHearsay) {
                    lines += "Переданное сведение (со слов другого, лично не наблюдалось): ${visibleMem.content.take(140)}"
                } else {
                    lines += "Внешнее наблюдение (ты был свидетелем): между ${actor.name} и ${target.name} — ${visibleMem.content.take(110)}."
                }
            } else if (openSceneWitnessed) {
                lines += "Внешнее наблюдение (открытая сцена при тебе): между ${actor.name} и ${target.name} чувствуется напряжение."
            }
        }

        return lines
    }

    fun formatDirectedEdgeForPrompt(
        rel: CharacterRelationshipEntity,
        targetName: String,
        compactForLocal: Boolean = false
    ): String {
        val contradictions = detectContradictions(rel)
        val feelings = qualitativeFeelings(rel)
        val history = RelationshipCodec.decodeHistory(rel.historyJson)
        val lastEntry = history.lastOrNull()
        val interpHint = lastEntry?.interpretationSummary?.takeIf { it.isNotBlank() }

        if (compactForLocal) {
            val conflictPart = if (contradictions.isNotEmpty()) "; противоречие: ${contradictions.first()}" else ""
            val reasonPart = lastEntry?.reason?.take(80)?.let { "; помнит: $it" }
                ?: rel.description?.takeIf { it.isNotBlank() }?.take(80)?.let { "; контекст: $it" }
                ?: ""
            val interpPart = interpHint?.take(70)?.let { "; оценка: $it" } ?: ""
            return "К $targetName (${rel.relationshipType}): ${feelings.joinToString(", ")}$conflictPart$reasonPart$interpPart."
        }

        return buildString {
            append("Твоё отношение к $targetName (${rel.relationshipType}): ")
            append(feelings.joinToString(", "))
            if (!rel.description.isNullOrBlank()) {
                append(". Контекст: ${rel.description.take(140)}")
            }
            if (contradictions.isNotEmpty()) {
                append(". Внутреннее противоречие: ${contradictions.joinToString("; ")}")
            }
            if (interpHint != null) {
                append(". Личное восприятие: $interpHint")
            }
            if (history.isNotEmpty()) {
                val keyEvents = history.takeLast(2).joinToString("; ") { it.reason.take(90) }
                append(". Память об отношениях: $keyEvents")
            }
            if (rel.resentment >= 30 || rel.fear >= 40) {
                append(". Границы: держи эмоциональную осторожность и не забывай причину напряжения")
            }
            append(". (Не называй числовые шкалы отношений вслух — передавай через тон и поступки.)")
        }
    }

    fun detectContradictions(rel: CharacterRelationshipEntity): List<String> {
        val list = mutableListOf<String>()
        if (rel.respect >= 60 && rel.trust < 35) {
            list += "уважаешь сильные стороны, но не доверяешь"
        }
        if (rel.affection >= 50 && rel.resentment >= 30) {
            list += "чувствуешь привязанность, но обида всё ещё не прошла"
        }
        if (rel.fear >= 40 && (rel.loyalty >= 40 || rel.respect >= 55)) {
            list += "опасаешься, но продолжаешь считаться и взаимодействовать"
        }
        if (rel.liking >= 55 && rel.safety < 35) {
            list += "испытываешь симпатию, но не чувствуешь себя в безопасности"
        }
        return list
    }

    fun qualitativeFeelings(rel: CharacterRelationshipEntity): List<String> {
        val out = mutableListOf<String>()
        when {
            rel.trust >= 70 -> out += "высокое доверие"
            rel.trust <= 25 -> out += "глубокое недоверие"
            rel.trust < 42 -> out += "настороженность"
        }
        if (rel.respect >= 68) out += "сильное уважение"
        else if (rel.respect <= 28) out += "низкое уважение"

        if (rel.affection >= 65) out += "тепло и привязанность"
        if (rel.romanticInterest >= 45) out += "романтический интерес"
        if (rel.resentment >= 35) out += "ощутимая обида"
        if (rel.irritation >= 45) out += "раздражение"
        if (rel.fear >= 40) out += "страх/опасение"
        if (rel.loyalty >= 68) out += "верность"
        if (rel.dependence >= 35) out += "эмоциональная или практическая зависимость"
        if (out.isEmpty()) out += "ровная сдержанная позиция"
        return out
    }

    fun summarizeForUi(rel: CharacterRelationshipEntity, lang: String): String {
        val contradictions = detectContradictions(rel)
        return if (lang == "en") {
            val tags = buildList {
                if (rel.trust >= 70) add("high trust")
                else if (rel.trust <= 28) add("distrust")
                if (rel.respect >= 65) add("respect")
                if (rel.affection >= 60) add("warmth")
                if (rel.resentment >= 30) add("resentment")
                if (rel.fear >= 35) add("fear")
                if (rel.romanticInterest >= 40) add("romantic")
            }
            if (tags.isEmpty()) "neutral stance" else tags.joinToString(" • ")
        } else {
            val tags = qualitativeFeelings(rel) + contradictions
            tags.distinct().take(4).joinToString(" • ")
        }
    }
}
