package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Character Development profile holding the protected baseline core snapshot
 * and user-configurable automation settings. One row per (userId, characterId).
 */
@Entity(
    tableName = "character_development_profiles",
    foreignKeys = [
        ForeignKey(
            entity = CharacterEntity::class,
            parentColumns = ["id"],
            childColumns = ["characterId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["userId", "characterId"], unique = true),
        Index(value = ["characterId"])
    ]
)
data class CharacterDevelopmentProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: Long,
    val characterId: Long,
    val coreSnapshotEncoded: String = "",
    val automationMode: String = "auto_protected",
    val autoDevelopmentEnabled: Boolean = true,
    val eventSensitivity: Float = 0.55f,
    val consolidationSpeed: Float = 0.45f,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

@Entity(
    tableName = "character_beliefs",
    foreignKeys = [
        ForeignKey(
            entity = CharacterEntity::class,
            parentColumns = ["id"],
            childColumns = ["characterId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["userId", "characterId", "branchId"]),
        Index(value = ["userId", "characterId", "branchId", "topicKey"]),
        Index(value = ["characterId"])
    ]
)
data class CharacterBeliefEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val domain: String,
    val topicKey: String,
    val content: String,
    val priorContent: String? = null,
    val strength: Int = 50,
    val confidence: Float = 0.6f,
    val source: String = "direct_experience",
    val changeState: String = "forming",
    val isBaseline: Boolean = false,
    val isLocked: Boolean = false,
    val isContradictoryActive: Boolean = false,
    val contradictoryWithId: Long? = null,
    val sourceEventKeysCsv: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

@Entity(
    tableName = "character_values",
    foreignKeys = [
        ForeignKey(
            entity = CharacterEntity::class,
            parentColumns = ["id"],
            childColumns = ["characterId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["userId", "characterId", "branchId"]),
        Index(value = ["userId", "characterId", "branchId", "topicKey"]),
        Index(value = ["characterId"])
    ]
)
data class CharacterValueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val category: String,
    val topicKey: String,
    val title: String,
    val description: String = "",
    val priority: Int = 50,
    val baselinePriority: Int = 50,
    val isBaseline: Boolean = false,
    val isLocked: Boolean = false,
    val conflictNote: String = "",
    val sourceEventKeysCsv: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

@Entity(
    tableName = "character_habits",
    foreignKeys = [
        ForeignKey(
            entity = CharacterEntity::class,
            parentColumns = ["id"],
            childColumns = ["characterId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["userId", "characterId", "branchId"]),
        Index(value = ["userId", "characterId", "branchId", "topicKey"]),
        Index(value = ["characterId"])
    ]
)
data class CharacterHabitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val kind: String,
    val topicKey: String,
    val description: String,
    val strength: Int = 25,
    val reinforcementCount: Int = 1,
    val status: String = "forming",
    val isBaseline: Boolean = false,
    val isLocked: Boolean = false,
    val sourceEventKeysCsv: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

@Entity(
    tableName = "character_skills",
    foreignKeys = [
        ForeignKey(
            entity = CharacterEntity::class,
            parentColumns = ["id"],
            childColumns = ["characterId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["userId", "characterId", "branchId"]),
        Index(value = ["userId", "characterId", "branchId", "topicKey"]),
        Index(value = ["characterId"])
    ]
)
data class CharacterSkillEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val domain: String,
    val topicKey: String,
    val name: String,
    val description: String = "",
    val proficiency: Int = 15,
    val experienceCount: Int = 1,
    val acquiredReason: String = "",
    val isBaseline: Boolean = false,
    val isLocked: Boolean = false,
    val sourceEventKeysCsv: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

@Entity(
    tableName = "character_internal_conflicts",
    foreignKeys = [
        ForeignKey(
            entity = CharacterEntity::class,
            parentColumns = ["id"],
            childColumns = ["characterId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["userId", "characterId", "branchId"]),
        Index(value = ["characterId"])
    ]
)
data class CharacterInternalConflictEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val kind: String,
    val topicKey: String,
    val title: String,
    val sideA: String,
    val sideB: String,
    val tension: Int = 50,
    val isResolved: Boolean = false,
    val resolutionNote: String = "",
    val isLocked: Boolean = false,
    val sourceEventKeysCsv: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

@Entity(
    tableName = "character_development_events",
    foreignKeys = [
        ForeignKey(
            entity = CharacterEntity::class,
            parentColumns = ["id"],
            childColumns = ["characterId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["userId", "characterId", "branchId", "eventKey"], unique = true),
        Index(value = ["userId", "characterId", "branchId", "entryId"]),
        Index(value = ["characterId"])
    ]
)
data class CharacterDevelopmentEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val entryId: Long? = null,
    val versionId: Long? = null,
    val eventKey: String,
    val sourceType: String,
    val content: String,
    val significanceLevel: Int,
    val compositeScore: Float,
    val reliability: Float,
    val emotionalSignificance: Float,
    val personalSignificance: Float,
    val reasoningRu: String,
    val linkedBeliefIdsCsv: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "character_development_history",
    foreignKeys = [
        ForeignKey(
            entity = CharacterEntity::class,
            parentColumns = ["id"],
            childColumns = ["characterId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["userId", "characterId", "branchId", "timestampMs"]),
        Index(value = ["userId", "characterId", "branchId", "entryId"]),
        Index(value = ["characterId"])
    ]
)
data class CharacterDevelopmentHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val entryId: Long? = null,
    val versionId: Long? = null,
    val eventKey: String = "",
    val category: String,
    val elementId: Long? = null,
    val elementLabel: String,
    val changeState: String,
    val significanceLevel: Int = 1,
    val beforeSummary: String = "",
    val afterSummary: String = "",
    val reason: String,
    val sourceType: String = "dialogue",
    val appliedAutomatically: Boolean = true,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "character_development_proposals",
    foreignKeys = [
        ForeignKey(
            entity = CharacterEntity::class,
            parentColumns = ["id"],
            childColumns = ["characterId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["userId", "characterId", "branchId", "status"]),
        Index(value = ["characterId"])
    ]
)
data class CharacterDevelopmentProposalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val entryId: Long? = null,
    val versionId: Long? = null,
    val eventKey: String,
    val category: String,
    val changeState: String,
    val significanceLevel: Int,
    val targetTopicKey: String,
    val targetTitle: String,
    val proposedContent: String,
    val proposedDelta: Int = 0,
    val justification: String,
    val sourceType: String,
    val domainOrKind: String = "",
    val status: String = "pending",
    val createdAt: Long = System.currentTimeMillis(),
    val decidedAt: Long? = null
)
