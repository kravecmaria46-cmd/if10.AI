package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val username: String,
    val passwordHash: String,
    val passwordSalt: String,
    val displayName: String,
    val bio: String = "",
    val avatar: String? = null,
    val polzaApiKey: String = "",
    val polzaModel: String = "deepseek/deepseek-chat",
    val activePersonaId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "worlds")
data class WorldEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val name: String,
    val worldMode: String = "sandbox", // "sandbox", "story", "scenario"
    val description: String? = null,
    val genre: String? = null,
    val setting: String? = null,
    val rules: String? = null,
    val storyPremise: String? = null,
    val milestonesJson: String = "[]",
    val geography: String? = null,
    val worldHistory: String? = null,
    val organizations: String? = null,
    val npcsSummary: String? = null,
    val playerConsequences: String? = null,
    val avatar: String? = null,
    val isPublic: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "rooms")
data class RoomEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ownerId: Long,
    val name: String,
    val description: String? = null,
    val worldId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "characters")
data class CharacterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val name: String,
    val role: String? = null,
    val description: String? = null,
    val personality: String? = null,
    val temperament: String? = null,
    val backstory: String? = null,
    val appearance: String? = null,
    val voice: String? = null,
    val speechStyle: String? = null,
    val goals: String? = null,
    val fearsAndSecrets: String? = null,
    val userRelation: String? = null,
    val greeting: String? = null,
    val keyTraits: String? = null,
    val avatar: String? = null,
    val isPublic: Boolean = false,
    val autonomousEnabled: Boolean = true,
    val worldId: Long? = null,
    val roomId: Long? = null,
    // Visual Profile (for Art Engine consistency)
    val faceHairEyes: String? = null,
    val bodyBuild: String? = null,
    val distinguishingFeatures: String? = null,
    val baseOutfit: String? = null,
    val referenceImagesJson: String = "[]",
    // Voice Engine Profile
    val voiceEnabled: Boolean = true,
    val voiceProviderType: String = "system", // "system" or "cloud"
    val voiceId: String = "",
    val voiceName: String = "Системный голос",
    val voicePitch: Float = 1.0f,
    val voiceRate: Float = 1.0f,
    val voiceIntonation: String = "natural", // natural, calm, energetic, dramatic, whisper
    val voiceEmotionalColoring: Float = 0.7f,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "character_emotions")
data class CharacterEmotionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val characterId: Long,
    val moodLabel: String = "Спокойный",
    val trust: Int = 50,
    val affection: Int = 40,
    val irritation: Int = 10,
    val fear: Int = 10,
    val interest: Int = 60,
    val fatigue: Int = 15,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "character_relationships",
    indices = [
        Index(value = ["userId", "characterId"]),
        Index(value = ["userId", "targetPersonaId"])
    ]
)
data class CharacterRelationshipEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val characterId: Long,
    val relatedCharacterId: Long,
    val relationshipType: String,
    val description: String? = null,
    val strength: Int = 5,
    val createdAt: Long = System.currentTimeMillis(),
    // Relationship Engine 2.0 directed target & 12 dimensions (0..100)
    val targetType: String = "character", // "character" | "persona"
    val targetPersonaId: Long? = null,
    val trust: Int = 50,
    val respect: Int = 50,
    val affection: Int = 35,
    val liking: Int = 45,
    val romanticInterest: Int = 0,
    val irritation: Int = 10,
    val resentment: Int = 0,
    val fear: Int = 0,
    val safety: Int = 50,
    val familiarity: Int = 20,
    val loyalty: Int = 35,
    val dependence: Int = 0,
    // Evolution auditability & manual lock protection
    val initialStateJson: String = "",
    val historyJson: String = "",
    val changeReasons: String = "",
    val confidence: Float = 0.5f,
    val isManualOverride: Boolean = false,
    val appliedEventKeysCsv: String = "",
    val lastEventAt: Long = 0L,
    val updatedAt: Long = 0L
)

@Entity(
    tableName = "character_goals",
    indices = [
        Index(value = ["userId", "characterId"]),
        Index(value = ["userId", "characterId", "status"])
    ]
)
data class CharacterGoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val characterId: Long,
    val title: String,
    val description: String = "",
    val originReason: String = "",
    val internalMotivation: String = "",
    val importance: Int = 5, // 1..10
    val urgency: Int = 5,    // 1..10
    val timeHorizon: String = "MEDIUM_TERM", // SHORT_TERM | MEDIUM_TERM | LONG_TERM
    val achievementConditions: String = "",
    val progress: Int = 0,   // 0..100
    val dependencyGoalIdsCsv: String = "",
    val obstaclesJson: String = "[]",
    val requiredResourcesJson: String = "[]",
    val risksJson: String = "[]",
    val affectedParticipantsJson: String = "[]",
    val knownByParticipantsCsv: String = "",
    val suspectedByParticipantsCsv: String = "",
    val conflictsJson: String = "[]",
    val currentIntention: String = "",
    val strategyNotes: String = "",
    val secrecyLevel: String = "SECRET", // SECRET | PRIVATE_SHARED | KNOWN_IN_GROUP | PUBLIC
    val status: String = "ACTIVE",       // ACTIVE | PAUSED | COMPLETED | FAILED | ABANDONED | BLOCKED
    val epistemicOrigin: String = "CHARACTER_CORE", // CHARACTER_CORE | USER_DEFINED | EXPERIENCE | CONFIRMED_EVENT | GROUP_INTERACTION | INFERRED
    val reliability: String = "CONFIRMED", // EXPLICIT | CONFIRMED | INFERRED | UNCERTAIN
    val isManualOverride: Boolean = false,
    val appliedEventKeysCsv: String = "",
    val historyJson: String = "[]",
    val deadlineAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "personas")
data class PersonaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val name: String,
    val age: Int? = null,
    val appearance: String? = null,
    val personality: String? = null,
    val backstory: String? = null,
    val skills: String? = null,
    val goal: String? = null,
    val avatar: String? = null,
    val isActive: Boolean = false,
    val worldId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "memories",
    indices = [
        Index(value = ["userId", "characterId"]),
        Index(value = ["userId", "roomId"]),
        Index(value = ["sourceEntryId"])
    ]
)
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val characterId: Long? = null,
    val personaId: Long? = null,
    val roomId: Long? = null,
    val content: String,
    val memoryType: String = "EPISODIC", // EPISODIC, SEMANTIC, RELATIONAL, EMOTIONAL, PROCEDURAL, PROSPECTIVE, IDENTITY (legacy values mapped automatically)
    val category: String = "general",
    val importance: Float = 0.6f, // 0..1 normalized in Memory Engine 2.0 (legacy 0..2 values handled cleanly)
    val isAuto: Boolean = false,
    val isPinned: Boolean = false,
    val isEnabled: Boolean = true,
    val accessCount: Int = 0,
    val lastAccessed: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val embeddingJson: String = "",
    // Memory Engine 2.0 additive fields
    val contextTagsCsv: String = "",
    val emotionalTagsCsv: String = "",
    val reliability: String = "EXPLICIT", // EXPLICIT, CONFIRMED, INFERRED, UNCERTAIN, CONTRADICTED
    val sourceType: String = "user_message", // user_message, character_experience, observation, manual, summary, inferred
    val perspective: String = "shared", // character, shared, observed, user_told
    val participantsCsv: String = "",
    val eventDate: Long = 0L,
    val isPermanent: Boolean = false,
    val decayScore: Float = 1.0f,
    val sourceEntryId: Long? = null,
    val relatedMemoryIdsCsv: String = "",
    val contradictionNote: String? = null,
    val revisionHistoryJson: String = "[]",
    val updatedAt: Long = 0L
)

@Entity(
    tableName = "response_versions",
    foreignKeys = [
        ForeignKey(
            entity = ChatHistoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["entryId", "versionNumber"], unique = true),
        Index(value = ["userId", "characterId", "branchId"]),
        Index(value = ["entryId", "isActive"])
    ]
)
data class ResponseVersionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entryId: Long,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val versionNumber: Int,
    val content: String,
    val isActive: Boolean = false,
    val repetitionScore: Float = 0f,
    val modelInfo: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "repetition_history",
    indices = [
        Index(value = ["userId", "characterId", "branchId", "createdAt"]),
        Index(value = ["entryId"])
    ]
)
data class RepetitionHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val characterId: Long,
    val branchId: Long = 0L,
    val entryId: Long? = null,
    val responseText: String,
    val sentencesJson: String = "[]",
    val actionsJson: String = "[]",
    val emotionsJson: String = "[]",
    val openingsJson: String = "[]",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_histories")
data class ChatHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val characterId: Long,
    val personaId: Long? = null,
    val userMessage: String,
    val botResponse: String,
    val timestamp: Long = System.currentTimeMillis(),
    val branchId: Long = 0L
)

@Entity(tableName = "saved_chat_archives")
data class SavedChatArchiveEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val characterId: Long,
    val title: String,
    val messagesJson: String,
    val messageCount: Int,
    val preview: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "lore_entries")
data class LoreEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val title: String,
    val content: String,
    val category: String = "general",
    val loreType: String = "general",
    val subcategory: String? = null,
    val tagsCsv: String = "",
    val importance: Int = 3,
    val timelineDate: String? = null,
    val location: String? = null,
    val isSecret: Boolean = false,
    val characterId: Long? = null,
    val worldId: Long? = null,
    val roomId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val parentId: Long? = null
)

@Entity(tableName = "room_chat_messages")
data class RoomChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val roomId: Long,
    val userId: Long,
    val characterId: Long? = null,
    val senderType: String, // "user" or "character"
    val senderName: String,
    val avatar: String? = null,
    val content: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_themes")
data class ChatThemeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val targetType: String, // "character" or "room"
    val targetId: Long,
    val chatBgHex: String? = null,
    val chatBgImage: String? = null,
    val bgOverlayAlpha: Float = 0.45f,
    val botBubbleBgHex: String? = null,
    val botTextHex: String? = null,
    val userBubbleBgHex: String? = null,
    val userTextHex: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    val fontSizeSp: Float = 15f
)

@Entity(tableName = "home_customizations")
data class HomeCustomizationEntity(
    @PrimaryKey val userId: Long,
    val heroTitle: String = "IF10",
    val heroSubtitle: String = "IF10.ai • Локальное пространство историй",
    val heroBannerImage: String? = null,
    val pageBgHex: String? = null,
    val pageBgImage: String? = null,
    val pageOverlayAlpha: Float = 0.45f,
    val accentHex: String? = null,
    val textHex: String? = null,
    val showLogoInHero: Boolean = true,
    val showStats: Boolean = true,
    val showQuickActions: Boolean = true,
    val showCharacters: Boolean = true,
    val showRecentChats: Boolean = false,
    val charactersLayout: String = "grid", // "grid" or "list"
    val updatedAt: Long = System.currentTimeMillis(),
    val fontScale: Float = 1.0f
)

@Entity(tableName = "lore_links")
data class LoreLinkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val sourceLoreId: Long,
    val targetLoreId: Long,
    val linkType: String = "related",
    val note: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_branches")
data class ChatBranchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val characterId: Long,
    val name: String,
    val parentBranchId: Long = 0L,
    val forkedFromEntryId: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_triggers")
data class ChatTriggerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val characterId: Long? = null, // null = applies to all chats
    val word: String,
    val action: String = "block", // "block", "warn", "replace"
    val replacement: String = "***",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "llm_providers")
data class LlmProviderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val name: String,
    val apiUrl: String,
    val defaultModel: String,
    val topP: Float = 0.95f,
    val timeoutSec: Int = 60,
    val streamingEnabled: Boolean = true,
    val inputPricePer1M: Double = 0.30,
    val outputPricePer1M: Double = 1.00,
    val isDefault: Boolean = false,
    val lastTestStatus: String? = null,
    val lastTestedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "llm_task_routes")
data class LlmTaskRouteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val taskType: String, // LlmTaskType.id
    val providerId: Long? = null,
    val modelName: String = "",
    val topP: Float = 0.95f,
    val timeoutSec: Int = 60,
    val streamingEnabled: Boolean = true,
    val fallbackProviderId: Long? = null,
    val fallbackModel: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "llm_usage_logs")
data class LlmUsageLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val providerId: Long? = null,
    val providerName: String,
    val modelName: String,
    val taskType: String,
    val promptTokens: Int,
    val completionTokens: Int,
    val totalTokens: Int,
    val estimatedCostUsd: Double,
    val durationMs: Long,
    val isSuccess: Boolean = true,
    val usedFallback: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "art_generations")
data class ArtGenerationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val characterId: Long? = null,
    val roomId: Long? = null,
    val characterName: String = "",
    val engineMode: String = "cloud", // "cloud", "local_litert", "local_qnn"
    val providerName: String = "",
    val modelName: String = "",
    val scenePrompt: String = "",
    val extraPrompt: String = "",
    val fullPrompt: String = "",
    val styleVersion: String = "IF10-Anime-v1",
    val imagePath: String = "",
    val referencesJson: String = "[]",
    val status: String = "success", // "success", "error"
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "image_provider_configs")
data class ImageProviderConfigEntity(
    @PrimaryKey val userId: Long,
    val engineMode: String = "cloud", // "cloud", "local_litert", "local_qnn"
    val providerName: String = "OpenAI Images",
    val apiUrl: String = "https://api.openai.com/v1/images/generations",
    val modelName: String = "gpt-image-1",
    val imageSize: String = "1024x1024",
    val supportsReferences: Boolean = false,
    val timeoutSec: Int = 60,
    val lastTestStatus: String? = null,
    val lastTestedAt: Long? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "voice_provider_configs")
data class VoiceProviderConfigEntity(
    @PrimaryKey val userId: Long,
    val providerName: String = "OpenAI TTS",
    val apiUrl: String = "https://api.openai.com/v1/audio/speech",
    val modelName: String = "tts-1",
    val defaultVoiceId: String = "alloy",
    val timeoutSec: Int = 45,
    val lastTestStatus: String? = null,
    val lastTestedAt: Long? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "local_models")
data class LocalModelEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val category: String, // "text" or "art"
    val backendType: String, // "llama_gguf", "sd_gguf"
    val repoId: String = "",
    val quantization: String = "Q4_K_M",
    val format: String = "gguf",
    val tagsCsv: String = "",
    val sizeBytes: Long,
    val minRamGb: Float,
    val requiresNpu: Boolean = false,
    val assetPackName: String = "",
    val downloadUrl: String,
    val expectedSha256: String = "",
    val actualSha256: String = "",
    val localFilePath: String = "",
    val downloadedBytes: Long = 0L,
    val status: String = "not_installed", // not_installed, downloading, paused, installed, error
    val isActive: Boolean = false,
    val errorMessage: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "consistency_state_snapshots",
    indices = [
        Index(value = ["userId", "characterId", "entryId"]),
        Index(value = ["userId", "entryId", "versionId", "recordKind"], unique = true),
        Index(value = ["userId", "eventKey"])
    ]
)
data class ConsistencyStateSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val characterId: Long,
    val entryId: Long,
    val versionId: Long = 0L,
    val recordKind: String, // "TURN_BASELINE" | "PENDING" | "VERSION_STATE" | "APPLIED_EVENT"
    val status: String,     // "BASELINE" | "PENDING" | "CONFIRMED" | "APPLIED" | "REJECTED"
    val eventKey: String = "",
    val preEmotionJson: String = "",
    val preRelationshipJson: String = "",
    val preGoalsJson: String = "[]",
    val resultEmotionJson: String = "",
    val resultRelationshipJson: String = "",
    val resultGoalsJson: String = "[]",
    val resultMemoriesJson: String = "[]",
    val pendingEmotionJson: String = "",
    val pendingRelationshipJson: String = "",
    val pendingGoalsJson: String = "[]",
    val pendingUserMessage: String = "",
    val pendingBotResponse: String = "",
    val reportSummaryRu: String = "",
    val reportSeverity: String = "",
    val reportAction: String = "",
    val reportScore: Float = 0f,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)


