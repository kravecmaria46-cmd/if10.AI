package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        UserEntity::class,
        WorldEntity::class,
        RoomEntity::class,
        CharacterEntity::class,
        CharacterRelationshipEntity::class,
        CharacterGoalEntity::class,
        PersonaEntity::class,
        MemoryEntity::class,
        ChatHistoryEntity::class,
        SavedChatArchiveEntity::class,
        LoreEntryEntity::class,
        RoomChatMessageEntity::class,
        ChatThemeEntity::class,
        HomeCustomizationEntity::class,
        LoreLinkEntity::class,
        ChatBranchEntity::class,
        ChatTriggerEntity::class,
        CharacterEmotionEntity::class,
        LlmProviderEntity::class,
        LlmTaskRouteEntity::class,
        LlmUsageLogEntity::class,
        ArtGenerationEntity::class,
        ImageProviderConfigEntity::class,
        VoiceProviderConfigEntity::class,
        LocalModelEntity::class,
        ResponseVersionEntity::class,
        RepetitionHistoryEntity::class,
        ConsistencyStateSnapshotEntity::class,
        CharacterDevelopmentProfileEntity::class,
        CharacterBeliefEntity::class,
        CharacterValueEntity::class,
        CharacterHabitEntity::class,
        CharacterSkillEntity::class,
        CharacterInternalConflictEntity::class,
        CharacterDevelopmentEventEntity::class,
        CharacterDevelopmentHistoryEntity::class,
        CharacterDevelopmentProposalEntity::class
    ],
    version = 13,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun worldDao(): WorldDao
    abstract fun roomDao(): RoomDao
    abstract fun characterDao(): CharacterDao
    abstract fun relationshipDao(): RelationshipDao
    abstract fun goalDao(): CharacterGoalDao
    abstract fun personaDao(): PersonaDao
    abstract fun memoryDao(): MemoryDao
    abstract fun chatDao(): ChatDao
    abstract fun loreDao(): LoreDao
    abstract fun roomChatDao(): RoomChatDao
    abstract fun chatThemeDao(): ChatThemeDao
    abstract fun homeCustomizationDao(): HomeCustomizationDao
    abstract fun loreLinkDao(): LoreLinkDao
    abstract fun chatBranchDao(): ChatBranchDao
    abstract fun chatTriggerDao(): ChatTriggerDao
    abstract fun emotionDao(): EmotionDao
    abstract fun llmProviderDao(): LlmProviderDao
    abstract fun llmTaskRouteDao(): LlmTaskRouteDao
    abstract fun llmUsageDao(): LlmUsageDao
    abstract fun artGenerationDao(): ArtGenerationDao
    abstract fun imageProviderConfigDao(): ImageProviderConfigDao
    abstract fun voiceProviderConfigDao(): VoiceProviderConfigDao
    abstract fun localModelDao(): LocalModelDao
    abstract fun responseVersionDao(): ResponseVersionDao
    abstract fun repetitionHistoryDao(): RepetitionHistoryDao
    abstract fun consistencySnapshotDao(): ConsistencyStateSnapshotDao
    abstract fun characterDevelopmentDao(): CharacterDevelopmentDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chat_themes` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `targetType` TEXT NOT NULL,
                        `targetId` INTEGER NOT NULL,
                        `chatBgHex` TEXT,
                        `chatBgImage` TEXT,
                        `bgOverlayAlpha` REAL NOT NULL,
                        `botBubbleBgHex` TEXT,
                        `botTextHex` TEXT,
                        `userBubbleBgHex` TEXT,
                        `userTextHex` TEXT,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `home_customizations` (
                        `userId` INTEGER NOT NULL,
                        `heroTitle` TEXT NOT NULL,
                        `heroSubtitle` TEXT NOT NULL,
                        `heroBannerImage` TEXT,
                        `pageBgHex` TEXT,
                        `pageBgImage` TEXT,
                        `pageOverlayAlpha` REAL NOT NULL,
                        `accentHex` TEXT,
                        `textHex` TEXT,
                        `showLogoInHero` INTEGER NOT NULL,
                        `showStats` INTEGER NOT NULL,
                        `showQuickActions` INTEGER NOT NULL,
                        `showCharacters` INTEGER NOT NULL,
                        `showRecentChats` INTEGER NOT NULL,
                        `charactersLayout` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`userId`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `embeddingJson` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `chat_histories` ADD COLUMN `branchId` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `lore_entries` ADD COLUMN `parentId` INTEGER")
                db.execSQL("ALTER TABLE `chat_themes` ADD COLUMN `fontSizeSp` REAL NOT NULL DEFAULT 15.0")
                db.execSQL("ALTER TABLE `home_customizations` ADD COLUMN `fontScale` REAL NOT NULL DEFAULT 1.0")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `lore_links` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `sourceLoreId` INTEGER NOT NULL,
                        `targetLoreId` INTEGER NOT NULL,
                        `linkType` TEXT NOT NULL,
                        `note` TEXT,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chat_branches` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `parentBranchId` INTEGER NOT NULL,
                        `forkedFromEntryId` INTEGER,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chat_triggers` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER,
                        `word` TEXT NOT NULL,
                        `action` TEXT NOT NULL,
                        `replacement` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `generated_arts` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER,
                        `roomId` INTEGER,
                        `title` TEXT NOT NULL,
                        `prompt` TEXT NOT NULL,
                        `style` TEXT NOT NULL,
                        `imagePath` TEXT NOT NULL,
                        `isSample` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `isPinned` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `isEnabled` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("DROP TABLE IF EXISTS `generated_arts`")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `worlds` ADD COLUMN `worldMode` TEXT NOT NULL DEFAULT 'sandbox'")
                db.execSQL("ALTER TABLE `worlds` ADD COLUMN `storyPremise` TEXT")
                db.execSQL("ALTER TABLE `worlds` ADD COLUMN `milestonesJson` TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("DROP TABLE IF EXISTS `factions`")
                db.execSQL("DROP TABLE IF EXISTS `faction_relationships`")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `characters_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `role` TEXT,
                        `description` TEXT,
                        `personality` TEXT,
                        `backstory` TEXT,
                        `appearance` TEXT,
                        `greeting` TEXT,
                        `keyTraits` TEXT,
                        `avatar` TEXT,
                        `isPublic` INTEGER NOT NULL,
                        `worldId` INTEGER,
                        `roomId` INTEGER,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `characters_new` (
                        `id`, `userId`, `name`, `role`, `description`, `personality`,
                        `backstory`, `appearance`, `greeting`, `keyTraits`, `avatar`,
                        `isPublic`, `worldId`, `roomId`, `createdAt`, `updatedAt`
                    )
                    SELECT
                        `id`, `userId`, `name`, `role`, `description`, `personality`,
                        `backstory`, `appearance`, `greeting`, `keyTraits`, `avatar`,
                        `isPublic`, `worldId`, `roomId`, `createdAt`, `updatedAt`
                    FROM `characters`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `characters`")
                db.execSQL("ALTER TABLE `characters_new` RENAME TO `characters`")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Advanced Character Creator & Autonomous flag
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `temperament` TEXT")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `voice` TEXT")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `speechStyle` TEXT")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `goals` TEXT")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `fearsAndSecrets` TEXT")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `userRelation` TEXT")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `autonomousEnabled` INTEGER NOT NULL DEFAULT 1")

                // World Engine fields
                db.execSQL("ALTER TABLE `worlds` ADD COLUMN `geography` TEXT")
                db.execSQL("ALTER TABLE `worlds` ADD COLUMN `worldHistory` TEXT")
                db.execSQL("ALTER TABLE `worlds` ADD COLUMN `organizations` TEXT")
                db.execSQL("ALTER TABLE `worlds` ADD COLUMN `npcsSummary` TEXT")
                db.execSQL("ALTER TABLE `worlds` ADD COLUMN `playerConsequences` TEXT")

                // Shared room memories
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `roomId` INTEGER")

                // Emotion Engine
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `character_emotions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER NOT NULL,
                        `moodLabel` TEXT NOT NULL,
                        `trust` INTEGER NOT NULL,
                        `affection` INTEGER NOT NULL,
                        `irritation` INTEGER NOT NULL,
                        `fear` INTEGER NOT NULL,
                        `interest` INTEGER NOT NULL,
                        `fatigue` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                // Multi-Provider LLM Router & Usage Tracking
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `llm_providers` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `apiUrl` TEXT NOT NULL,
                        `defaultModel` TEXT NOT NULL,
                        `topP` REAL NOT NULL,
                        `timeoutSec` INTEGER NOT NULL,
                        `streamingEnabled` INTEGER NOT NULL,
                        `inputPricePer1M` REAL NOT NULL,
                        `outputPricePer1M` REAL NOT NULL,
                        `isDefault` INTEGER NOT NULL,
                        `lastTestStatus` TEXT,
                        `lastTestedAt` INTEGER,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `llm_task_routes` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `taskType` TEXT NOT NULL,
                        `providerId` INTEGER,
                        `modelName` TEXT NOT NULL,
                        `topP` REAL NOT NULL,
                        `timeoutSec` INTEGER NOT NULL,
                        `streamingEnabled` INTEGER NOT NULL,
                        `fallbackProviderId` INTEGER,
                        `fallbackModel` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `llm_usage_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `providerId` INTEGER,
                        `providerName` TEXT NOT NULL,
                        `modelName` TEXT NOT NULL,
                        `taskType` TEXT NOT NULL,
                        `promptTokens` INTEGER NOT NULL,
                        `completionTokens` INTEGER NOT NULL,
                        `totalTokens` INTEGER NOT NULL,
                        `estimatedCostUsd` REAL NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `isSuccess` INTEGER NOT NULL,
                        `usedFallback` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Visual Profile columns on characters
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `faceHairEyes` TEXT")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `bodyBuild` TEXT")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `distinguishingFeatures` TEXT")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `baseOutfit` TEXT")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `referenceImagesJson` TEXT NOT NULL DEFAULT '[]'")

                // Voice Engine columns on characters
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `voiceEnabled` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `voiceProviderType` TEXT NOT NULL DEFAULT 'system'")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `voiceId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `voiceName` TEXT NOT NULL DEFAULT 'Системный голос'")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `voicePitch` REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `voiceRate` REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `voiceIntonation` TEXT NOT NULL DEFAULT 'natural'")
                db.execSQL("ALTER TABLE `characters` ADD COLUMN `voiceEmotionalColoring` REAL NOT NULL DEFAULT 0.7")

                // Art Generations Gallery
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `art_generations` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER,
                        `roomId` INTEGER,
                        `characterName` TEXT NOT NULL,
                        `engineMode` TEXT NOT NULL,
                        `providerName` TEXT NOT NULL,
                        `modelName` TEXT NOT NULL,
                        `scenePrompt` TEXT NOT NULL,
                        `extraPrompt` TEXT NOT NULL,
                        `fullPrompt` TEXT NOT NULL,
                        `styleVersion` TEXT NOT NULL,
                        `imagePath` TEXT NOT NULL,
                        `referencesJson` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `errorMessage` TEXT,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                // Image Provider Config
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `image_provider_configs` (
                        `userId` INTEGER NOT NULL,
                        `engineMode` TEXT NOT NULL,
                        `providerName` TEXT NOT NULL,
                        `apiUrl` TEXT NOT NULL,
                        `modelName` TEXT NOT NULL,
                        `imageSize` TEXT NOT NULL,
                        `supportsReferences` INTEGER NOT NULL,
                        `timeoutSec` INTEGER NOT NULL,
                        `lastTestStatus` TEXT,
                        `lastTestedAt` INTEGER,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`userId`)
                    )
                    """.trimIndent()
                )

                // Voice Provider Config
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `voice_provider_configs` (
                        `userId` INTEGER NOT NULL,
                        `providerName` TEXT NOT NULL,
                        `apiUrl` TEXT NOT NULL,
                        `modelName` TEXT NOT NULL,
                        `defaultVoiceId` TEXT NOT NULL,
                        `timeoutSec` INTEGER NOT NULL,
                        `lastTestStatus` TEXT,
                        `lastTestedAt` INTEGER,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`userId`)
                    )
                    """.trimIndent()
                )

                // Local Models Registry
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_models` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `backendType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `minRamGb` REAL NOT NULL,
                        `requiresNpu` INTEGER NOT NULL,
                        `assetPackName` TEXT NOT NULL,
                        `downloadUrl` TEXT NOT NULL,
                        `expectedSha256` TEXT NOT NULL,
                        `actualSha256` TEXT NOT NULL,
                        `localFilePath` TEXT NOT NULL,
                        `downloadedBytes` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `errorMessage` TEXT,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `local_models` ADD COLUMN `repoId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `local_models` ADD COLUMN `quantization` TEXT NOT NULL DEFAULT 'Q4_K_M'")
                db.execSQL("ALTER TABLE `local_models` ADD COLUMN `format` TEXT NOT NULL DEFAULT 'gguf'")
                db.execSQL("ALTER TABLE `local_models` ADD COLUMN `tagsCsv` TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Memory Engine 2.0 additive columns (existing user memories preserved)
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `contextTagsCsv` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `emotionalTagsCsv` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `reliability` TEXT NOT NULL DEFAULT 'EXPLICIT'")
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `sourceType` TEXT NOT NULL DEFAULT 'user_message'")
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `perspective` TEXT NOT NULL DEFAULT 'shared'")
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `participantsCsv` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `eventDate` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `isPermanent` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `decayScore` REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `sourceEntryId` INTEGER")
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `relatedMemoryIdsCsv` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `contradictionNote` TEXT")
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `revisionHistoryJson` TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE `memories` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")

                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memories_userId_characterId` ON `memories` (`userId`, `characterId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memories_userId_roomId` ON `memories` (`userId`, `roomId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memories_sourceEntryId` ON `memories` (`sourceEntryId`)")

                // Normalize legacy memory types/importances gently without losing text
                db.execSQL("UPDATE `memories` SET `eventDate` = `createdAt` WHERE `eventDate` = 0")
                db.execSQL("UPDATE `memories` SET `updatedAt` = `createdAt` WHERE `updatedAt` = 0")
                db.execSQL("UPDATE `memories` SET `isPermanent` = 1 WHERE `isPinned` = 1")

                // Response Versioning table
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `response_versions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `entryId` INTEGER NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER NOT NULL,
                        `branchId` INTEGER NOT NULL,
                        `versionNumber` INTEGER NOT NULL,
                        `content` TEXT NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `repetitionScore` REAL NOT NULL,
                        `modelInfo` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`entryId`) REFERENCES `chat_histories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_response_versions_entryId_versionNumber` ON `response_versions` (`entryId`, `versionNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_response_versions_userId_characterId_branchId` ON `response_versions` (`userId`, `characterId`, `branchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_response_versions_entryId_isActive` ON `response_versions` (`entryId`, `isActive`)")

                // Backfill existing bot responses as version 1 so zero history is lost
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `response_versions`
                        (`entryId`, `userId`, `characterId`, `branchId`, `versionNumber`, `content`, `isActive`, `repetitionScore`, `modelInfo`, `createdAt`)
                    SELECT
                        `id`, `userId`, `characterId`, `branchId`, 1, `botResponse`, 1, 0.0, 'legacy', `timestamp`
                    FROM `chat_histories`
                    WHERE `botResponse` != ''
                    """.trimIndent()
                )

                // Repetition History table
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `repetition_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER NOT NULL,
                        `branchId` INTEGER NOT NULL,
                        `entryId` INTEGER,
                        `responseText` TEXT NOT NULL,
                        `sentencesJson` TEXT NOT NULL,
                        `actionsJson` TEXT NOT NULL,
                        `emotionsJson` TEXT NOT NULL,
                        `openingsJson` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_repetition_history_userId_characterId_branchId_createdAt` ON `repetition_history` (`userId`, `characterId`, `branchId`, `createdAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_repetition_history_entryId` ON `repetition_history` (`entryId`)")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `targetType` TEXT NOT NULL DEFAULT 'character'")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `targetPersonaId` INTEGER")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `trust` INTEGER NOT NULL DEFAULT 50")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `respect` INTEGER NOT NULL DEFAULT 50")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `affection` INTEGER NOT NULL DEFAULT 35")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `liking` INTEGER NOT NULL DEFAULT 45")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `romanticInterest` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `irritation` INTEGER NOT NULL DEFAULT 10")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `resentment` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `fear` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `safety` INTEGER NOT NULL DEFAULT 50")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `familiarity` INTEGER NOT NULL DEFAULT 20")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `loyalty` INTEGER NOT NULL DEFAULT 35")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `dependence` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `initialStateJson` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `historyJson` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `changeReasons` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `confidence` REAL NOT NULL DEFAULT 0.5")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `isManualOverride` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `appliedEventKeysCsv` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `lastEventAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `character_relationships` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")

                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_relationships_userId_characterId` ON `character_relationships` (`userId`, `characterId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_relationships_userId_targetPersonaId` ON `character_relationships` (`userId`, `targetPersonaId`)")

                // Preserve existing v9 user-created relationships cleanly as manual baseline records.
                db.execSQL("UPDATE `character_relationships` SET `updatedAt` = `createdAt` WHERE `updatedAt` = 0")
                db.execSQL("UPDATE `character_relationships` SET `isManualOverride` = 1, `confidence` = 0.85")
                db.execSQL(
                    """
                    UPDATE `character_relationships`
                    SET
                        `familiarity` = MIN(100, MAX(15, `strength` * 9)),
                        `trust` = CASE
                            WHEN LOWER(`relationshipType`) IN ('enemy', 'враг', 'вражда') THEN MAX(5, 25 - `strength` * 2)
                            WHEN LOWER(`relationshipType`) IN ('rival', 'соперник', 'соперничество') THEN 32
                            WHEN LOWER(`relationshipType`) IN ('friend', 'друг', 'друзья', 'ally', 'союзник', 'family', 'семья') THEN MIN(95, 40 + `strength` * 5)
                            ELSE MIN(85, 30 + `strength` * 4)
                        END,
                        `respect` = CASE
                            WHEN LOWER(`relationshipType`) IN ('enemy', 'враг', 'вражда') THEN 30
                            WHEN LOWER(`relationshipType`) IN ('rival', 'соперник', 'соперничество') THEN MIN(90, 45 + `strength` * 4)
                            ELSE MIN(95, 35 + `strength` * 5)
                        END,
                        `affection` = CASE
                            WHEN LOWER(`relationshipType`) IN ('enemy', 'враг', 'вражда', 'rival', 'соперник', 'соперничество') THEN 10
                            ELSE MIN(90, 20 + `strength` * 6)
                        END,
                        `liking` = CASE
                            WHEN LOWER(`relationshipType`) IN ('enemy', 'враг', 'вражда') THEN 10
                            WHEN LOWER(`relationshipType`) IN ('rival', 'соперник', 'соперничество') THEN 35
                            ELSE MIN(90, 30 + `strength` * 5)
                        END,
                        `romanticInterest` = CASE
                            WHEN LOWER(`relationshipType`) IN ('romantic', 'love', 'романтика', 'любовь', 'влюблённость', 'пара') THEN MIN(90, 35 + `strength` * 5)
                            ELSE 0
                        END,
                        `irritation` = CASE
                            WHEN LOWER(`relationshipType`) IN ('enemy', 'враг', 'вражда') THEN MIN(90, 45 + `strength` * 4)
                            WHEN LOWER(`relationshipType`) IN ('rival', 'соперник', 'соперничество') THEN 35
                            ELSE 10
                        END,
                        `safety` = CASE
                            WHEN LOWER(`relationshipType`) IN ('enemy', 'враг', 'вражда') THEN 15
                            WHEN LOWER(`relationshipType`) IN ('rival', 'соперник', 'соперничество') THEN 35
                            ELSE MIN(95, 35 + `strength` * 5)
                        END,
                        `loyalty` = CASE
                            WHEN LOWER(`relationshipType`) IN ('enemy', 'враг', 'вражда') THEN 5
                            WHEN LOWER(`relationshipType`) IN ('rival', 'соперник', 'соперничество') THEN 25
                            ELSE MIN(95, 25 + `strength` * 6)
                        END
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `character_goals` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `originReason` TEXT NOT NULL,
                        `internalMotivation` TEXT NOT NULL,
                        `importance` INTEGER NOT NULL,
                        `urgency` INTEGER NOT NULL,
                        `timeHorizon` TEXT NOT NULL,
                        `achievementConditions` TEXT NOT NULL,
                        `progress` INTEGER NOT NULL,
                        `dependencyGoalIdsCsv` TEXT NOT NULL,
                        `obstaclesJson` TEXT NOT NULL,
                        `requiredResourcesJson` TEXT NOT NULL,
                        `risksJson` TEXT NOT NULL,
                        `affectedParticipantsJson` TEXT NOT NULL,
                        `knownByParticipantsCsv` TEXT NOT NULL,
                        `suspectedByParticipantsCsv` TEXT NOT NULL,
                        `conflictsJson` TEXT NOT NULL,
                        `currentIntention` TEXT NOT NULL,
                        `strategyNotes` TEXT NOT NULL,
                        `secrecyLevel` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `epistemicOrigin` TEXT NOT NULL,
                        `reliability` TEXT NOT NULL,
                        `isManualOverride` INTEGER NOT NULL,
                        `appliedEventKeysCsv` TEXT NOT NULL,
                        `historyJson` TEXT NOT NULL,
                        `deadlineAt` INTEGER,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_goals_userId_characterId` ON `character_goals` (`userId`, `characterId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_goals_userId_characterId_status` ON `character_goals` (`userId`, `characterId`, `status`)")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `consistency_state_snapshots` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER NOT NULL,
                        `entryId` INTEGER NOT NULL,
                        `versionId` INTEGER NOT NULL,
                        `recordKind` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `eventKey` TEXT NOT NULL,
                        `preEmotionJson` TEXT NOT NULL,
                        `preRelationshipJson` TEXT NOT NULL,
                        `preGoalsJson` TEXT NOT NULL,
                        `resultEmotionJson` TEXT NOT NULL,
                        `resultRelationshipJson` TEXT NOT NULL,
                        `resultGoalsJson` TEXT NOT NULL,
                        `resultMemoriesJson` TEXT NOT NULL,
                        `pendingEmotionJson` TEXT NOT NULL,
                        `pendingRelationshipJson` TEXT NOT NULL,
                        `pendingGoalsJson` TEXT NOT NULL,
                        `pendingUserMessage` TEXT NOT NULL,
                        `pendingBotResponse` TEXT NOT NULL,
                        `reportSummaryRu` TEXT NOT NULL,
                        `reportSeverity` TEXT NOT NULL,
                        `reportAction` TEXT NOT NULL,
                        `reportScore` REAL NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_consistency_state_snapshots_userId_characterId_entryId` ON `consistency_state_snapshots` (`userId`, `characterId`, `entryId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_consistency_state_snapshots_userId_entryId_versionId_recordKind` ON `consistency_state_snapshots` (`userId`, `entryId`, `versionId`, `recordKind`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_consistency_state_snapshots_userId_eventKey` ON `consistency_state_snapshots` (`userId`, `eventKey`)")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `character_development_profiles` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER NOT NULL,
                        `coreSnapshotEncoded` TEXT NOT NULL,
                        `automationMode` TEXT NOT NULL,
                        `autoDevelopmentEnabled` INTEGER NOT NULL,
                        `eventSensitivity` REAL NOT NULL,
                        `consolidationSpeed` REAL NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`characterId`) REFERENCES `characters`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_character_development_profiles_userId_characterId` ON `character_development_profiles` (`userId`, `characterId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_development_profiles_characterId` ON `character_development_profiles` (`characterId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `character_beliefs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER NOT NULL,
                        `branchId` INTEGER NOT NULL,
                        `domain` TEXT NOT NULL,
                        `topicKey` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `priorContent` TEXT,
                        `strength` INTEGER NOT NULL,
                        `confidence` REAL NOT NULL,
                        `source` TEXT NOT NULL,
                        `changeState` TEXT NOT NULL,
                        `isBaseline` INTEGER NOT NULL,
                        `isLocked` INTEGER NOT NULL,
                        `isContradictoryActive` INTEGER NOT NULL,
                        `contradictoryWithId` INTEGER,
                        `sourceEventKeysCsv` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`characterId`) REFERENCES `characters`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_beliefs_userId_characterId_branchId` ON `character_beliefs` (`userId`, `characterId`, `branchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_beliefs_userId_characterId_branchId_topicKey` ON `character_beliefs` (`userId`, `characterId`, `branchId`, `topicKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_beliefs_characterId` ON `character_beliefs` (`characterId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `character_values` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER NOT NULL,
                        `branchId` INTEGER NOT NULL,
                        `category` TEXT NOT NULL,
                        `topicKey` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `priority` INTEGER NOT NULL,
                        `baselinePriority` INTEGER NOT NULL,
                        `isBaseline` INTEGER NOT NULL,
                        `isLocked` INTEGER NOT NULL,
                        `conflictNote` TEXT NOT NULL,
                        `sourceEventKeysCsv` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`characterId`) REFERENCES `characters`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_values_userId_characterId_branchId` ON `character_values` (`userId`, `characterId`, `branchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_values_userId_characterId_branchId_topicKey` ON `character_values` (`userId`, `characterId`, `branchId`, `topicKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_values_characterId` ON `character_values` (`characterId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `character_habits` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER NOT NULL,
                        `branchId` INTEGER NOT NULL,
                        `kind` TEXT NOT NULL,
                        `topicKey` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `strength` INTEGER NOT NULL,
                        `reinforcementCount` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `isBaseline` INTEGER NOT NULL,
                        `isLocked` INTEGER NOT NULL,
                        `sourceEventKeysCsv` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`characterId`) REFERENCES `characters`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_habits_userId_characterId_branchId` ON `character_habits` (`userId`, `characterId`, `branchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_habits_userId_characterId_branchId_topicKey` ON `character_habits` (`userId`, `characterId`, `branchId`, `topicKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_habits_characterId` ON `character_habits` (`characterId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `character_skills` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER NOT NULL,
                        `branchId` INTEGER NOT NULL,
                        `domain` TEXT NOT NULL,
                        `topicKey` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `proficiency` INTEGER NOT NULL,
                        `experienceCount` INTEGER NOT NULL,
                        `acquiredReason` TEXT NOT NULL,
                        `isBaseline` INTEGER NOT NULL,
                        `isLocked` INTEGER NOT NULL,
                        `sourceEventKeysCsv` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`characterId`) REFERENCES `characters`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_skills_userId_characterId_branchId` ON `character_skills` (`userId`, `characterId`, `branchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_skills_userId_characterId_branchId_topicKey` ON `character_skills` (`userId`, `characterId`, `branchId`, `topicKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_skills_characterId` ON `character_skills` (`characterId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `character_internal_conflicts` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER NOT NULL,
                        `branchId` INTEGER NOT NULL,
                        `kind` TEXT NOT NULL,
                        `topicKey` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `sideA` TEXT NOT NULL,
                        `sideB` TEXT NOT NULL,
                        `tension` INTEGER NOT NULL,
                        `isResolved` INTEGER NOT NULL,
                        `resolutionNote` TEXT NOT NULL,
                        `isLocked` INTEGER NOT NULL,
                        `sourceEventKeysCsv` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`characterId`) REFERENCES `characters`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_internal_conflicts_userId_characterId_branchId` ON `character_internal_conflicts` (`userId`, `characterId`, `branchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_internal_conflicts_characterId` ON `character_internal_conflicts` (`characterId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `character_development_events` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER NOT NULL,
                        `branchId` INTEGER NOT NULL,
                        `entryId` INTEGER,
                        `versionId` INTEGER,
                        `eventKey` TEXT NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `significanceLevel` INTEGER NOT NULL,
                        `compositeScore` REAL NOT NULL,
                        `reliability` REAL NOT NULL,
                        `emotionalSignificance` REAL NOT NULL,
                        `personalSignificance` REAL NOT NULL,
                        `reasoningRu` TEXT NOT NULL,
                        `linkedBeliefIdsCsv` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`characterId`) REFERENCES `characters`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_character_development_events_userId_characterId_branchId_eventKey` ON `character_development_events` (`userId`, `characterId`, `branchId`, `eventKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_development_events_userId_characterId_branchId_entryId` ON `character_development_events` (`userId`, `characterId`, `branchId`, `entryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_development_events_characterId` ON `character_development_events` (`characterId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `character_development_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER NOT NULL,
                        `branchId` INTEGER NOT NULL,
                        `entryId` INTEGER,
                        `versionId` INTEGER,
                        `eventKey` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `elementId` INTEGER,
                        `elementLabel` TEXT NOT NULL,
                        `changeState` TEXT NOT NULL,
                        `significanceLevel` INTEGER NOT NULL,
                        `beforeSummary` TEXT NOT NULL,
                        `afterSummary` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `appliedAutomatically` INTEGER NOT NULL,
                        `timestampMs` INTEGER NOT NULL,
                        FOREIGN KEY(`characterId`) REFERENCES `characters`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_development_history_userId_characterId_branchId_timestampMs` ON `character_development_history` (`userId`, `characterId`, `branchId`, `timestampMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_development_history_userId_characterId_branchId_entryId` ON `character_development_history` (`userId`, `characterId`, `branchId`, `entryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_development_history_characterId` ON `character_development_history` (`characterId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `character_development_proposals` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `characterId` INTEGER NOT NULL,
                        `branchId` INTEGER NOT NULL,
                        `entryId` INTEGER,
                        `versionId` INTEGER,
                        `eventKey` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `changeState` TEXT NOT NULL,
                        `significanceLevel` INTEGER NOT NULL,
                        `targetTopicKey` TEXT NOT NULL,
                        `targetTitle` TEXT NOT NULL,
                        `proposedContent` TEXT NOT NULL,
                        `proposedDelta` INTEGER NOT NULL,
                        `justification` TEXT NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `domainOrKind` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `decidedAt` INTEGER,
                        FOREIGN KEY(`characterId`) REFERENCES `characters`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_development_proposals_userId_characterId_branchId_status` ON `character_development_proposals` (`userId`, `characterId`, `branchId`, `status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_development_proposals_characterId` ON `character_development_proposals` (`characterId`)")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "hyg_portal.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
