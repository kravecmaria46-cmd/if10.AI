package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Query("SELECT * FROM users WHERE username = :username LIMIT 1")
    suspend fun getByUsername(username: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<UserEntity?>

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): UserEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(user: UserEntity): Long

    @Update
    suspend fun update(user: UserEntity)

    @Query("DELETE FROM users WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface WorldDao {
    @Query("SELECT * FROM worlds WHERE userId = :userId ORDER BY updatedAt DESC")
    fun observeAll(userId: Long): Flow<List<WorldEntity>>

    @Query("SELECT * FROM worlds WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getById(id: Long, userId: Long): WorldEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(world: WorldEntity): Long

    @Update
    suspend fun update(world: WorldEntity)

    @Query("DELETE FROM worlds WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: Long, userId: Long)

    @Query("DELETE FROM worlds WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface RoomDao {
    @Query("SELECT * FROM rooms WHERE ownerId = :userId ORDER BY updatedAt DESC")
    fun observeAll(userId: Long): Flow<List<RoomEntity>>

    @Query("SELECT * FROM rooms WHERE id = :id AND ownerId = :userId LIMIT 1")
    suspend fun getById(id: Long, userId: Long): RoomEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(room: RoomEntity): Long

    @Update
    suspend fun update(room: RoomEntity)

    @Query("UPDATE rooms SET worldId = NULL WHERE worldId = :worldId AND ownerId = :userId")
    suspend fun clearWorldAssignments(worldId: Long, userId: Long)

    @Query("DELETE FROM rooms WHERE id = :id AND ownerId = :userId")
    suspend fun deleteById(id: Long, userId: Long)

    @Query("DELETE FROM rooms WHERE ownerId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface CharacterDao {
    @Query("SELECT * FROM characters WHERE userId = :userId ORDER BY updatedAt DESC")
    fun observeAll(userId: Long): Flow<List<CharacterEntity>>

    @Query("SELECT * FROM characters WHERE userId = :userId ORDER BY name ASC")
    suspend fun getAllForUser(userId: Long): List<CharacterEntity>

    @Query("SELECT * FROM characters WHERE userId = :userId AND roomId = :roomId ORDER BY name ASC")
    fun observeByRoom(userId: Long, roomId: Long): Flow<List<CharacterEntity>>

    @Query("SELECT * FROM characters WHERE userId = :userId AND roomId = :roomId ORDER BY name ASC")
    suspend fun getByRoom(userId: Long, roomId: Long): List<CharacterEntity>

    @Query("SELECT * FROM characters WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getById(id: Long, userId: Long): CharacterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(character: CharacterEntity): Long

    @Update
    suspend fun update(character: CharacterEntity)

    @Query("UPDATE characters SET roomId = :roomId WHERE id = :characterId AND userId = :userId")
    suspend fun setRoom(characterId: Long, userId: Long, roomId: Long?)

    @Query("UPDATE characters SET worldId = :worldId WHERE id = :characterId AND userId = :userId")
    suspend fun setWorld(characterId: Long, userId: Long, worldId: Long?)

    @Query("UPDATE characters SET roomId = NULL WHERE roomId = :roomId AND userId = :userId")
    suspend fun clearRoomAssignments(roomId: Long, userId: Long)

    @Query("UPDATE characters SET worldId = NULL WHERE worldId = :worldId AND userId = :userId")
    suspend fun clearWorldAssignments(worldId: Long, userId: Long)

    @Query("DELETE FROM characters WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: Long, userId: Long)

    @Query("DELETE FROM characters WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface RelationshipDao {
    @Query("SELECT * FROM character_relationships WHERE userId = :userId AND characterId = :characterId")
    fun observeForCharacter(userId: Long, characterId: Long): Flow<List<CharacterRelationshipEntity>>

    @Query("SELECT * FROM character_relationships WHERE userId = :userId")
    fun observeAllForUser(userId: Long): Flow<List<CharacterRelationshipEntity>>

    @Query("SELECT * FROM character_relationships WHERE userId = :userId AND (characterId = :characterId OR relatedCharacterId = :characterId)")
    suspend fun getForCharacter(userId: Long, characterId: Long): List<CharacterRelationshipEntity>

    @Query("SELECT * FROM character_relationships WHERE userId = :userId AND characterId = :characterId")
    suspend fun getDirectedForCharacter(userId: Long, characterId: Long): List<CharacterRelationshipEntity>

    @Query("SELECT * FROM character_relationships WHERE userId = :userId AND characterId = :characterId AND targetType = 'character' AND relatedCharacterId = :relatedCharacterId LIMIT 1")
    suspend fun getDirectedToCharacter(userId: Long, characterId: Long, relatedCharacterId: Long): CharacterRelationshipEntity?

    @Query("SELECT * FROM character_relationships WHERE userId = :userId AND characterId = :characterId AND targetType = 'persona' AND targetPersonaId = :personaId LIMIT 1")
    suspend fun getDirectedToPersona(userId: Long, characterId: Long, personaId: Long): CharacterRelationshipEntity?

    @Query("SELECT * FROM character_relationships WHERE userId = :userId")
    suspend fun getAllForUser(userId: Long): List<CharacterRelationshipEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCharacterRel(rel: CharacterRelationshipEntity): Long

    @Update
    suspend fun updateCharacterRel(rel: CharacterRelationshipEntity)

    @Query("DELETE FROM character_relationships WHERE id = :id AND userId = :userId")
    suspend fun deleteCharacterRel(id: Long, userId: Long)

    @Query("DELETE FROM character_relationships WHERE (characterId = :charId OR (targetType = 'character' AND relatedCharacterId = :charId)) AND userId = :userId")
    suspend fun deleteAllForCharacter(charId: Long, userId: Long)

    @Query("DELETE FROM character_relationships WHERE targetType = 'persona' AND targetPersonaId = :personaId AND userId = :userId")
    suspend fun deleteAllForPersona(personaId: Long, userId: Long)

    @Query("DELETE FROM character_relationships WHERE userId = :userId")
    suspend fun deleteAllCharRelsForUser(userId: Long)
}

@Dao
interface PersonaDao {
    @Query("SELECT * FROM personas WHERE userId = :userId ORDER BY isActive DESC, updatedAt DESC")
    fun observeAll(userId: Long): Flow<List<PersonaEntity>>

    @Query("SELECT * FROM personas WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getById(id: Long, userId: Long): PersonaEntity?

    @Query("SELECT * FROM personas WHERE userId = :userId AND isActive = 1 LIMIT 1")
    suspend fun getActive(userId: Long): PersonaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(persona: PersonaEntity): Long

    @Update
    suspend fun update(persona: PersonaEntity)

    @Query("UPDATE personas SET isActive = (id = :personaId) WHERE userId = :userId")
    suspend fun activate(userId: Long, personaId: Long)

    @Query("DELETE FROM personas WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: Long, userId: Long)

    @Query("DELETE FROM personas WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories WHERE userId = :userId ORDER BY isPinned DESC, importance DESC, createdAt DESC")
    fun observeAll(userId: Long): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE userId = :userId AND (characterId IS NULL OR characterId = :characterId) AND roomId IS NULL ORDER BY isPinned DESC, importance DESC, lastAccessed DESC")
    suspend fun getForCharacter(userId: Long, characterId: Long): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE userId = :userId AND roomId = :roomId ORDER BY isPinned DESC, importance DESC, createdAt DESC")
    suspend fun getForRoom(userId: Long, roomId: Long): List<MemoryEntity>

    @Query("DELETE FROM memories WHERE roomId = :roomId AND userId = :userId")
    suspend fun deleteForRoom(roomId: Long, userId: Long)

    @Query("SELECT * FROM memories WHERE userId = :userId")
    suspend fun getAllForUser(userId: Long): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE userId = :userId AND characterId = :characterId")
    suspend fun getExactForCharacter(userId: Long, characterId: Long): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getById(id: Long, userId: Long): MemoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(memory: MemoryEntity): Long

    @Update
    suspend fun update(memory: MemoryEntity)

    @Query("DELETE FROM memories WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: Long, userId: Long)

    @Query("DELETE FROM memories WHERE characterId = :characterId AND userId = :userId")
    suspend fun deleteForCharacter(characterId: Long, userId: Long)

    @Query("DELETE FROM memories WHERE sourceEntryId = :entryId AND isPinned = 0 AND isAuto = 1 AND userId = :userId")
    suspend fun deleteAutoForEntry(entryId: Long, userId: Long)

    @Query("DELETE FROM memories WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface ResponseVersionDao {
    @Query("SELECT * FROM response_versions WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY entryId ASC, versionNumber ASC")
    fun observeForCharacterBranch(userId: Long, characterId: Long, branchId: Long): Flow<List<ResponseVersionEntity>>

    @Query("SELECT * FROM response_versions WHERE entryId = :entryId AND userId = :userId ORDER BY versionNumber ASC")
    suspend fun getForEntry(entryId: Long, userId: Long): List<ResponseVersionEntity>

    @Query("SELECT * FROM response_versions WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getById(id: Long, userId: Long): ResponseVersionEntity?

    @Query("SELECT COALESCE(MAX(versionNumber), 0) FROM response_versions WHERE entryId = :entryId AND userId = :userId")
    suspend fun getMaxVersionNumber(entryId: Long, userId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(version: ResponseVersionEntity): Long

    @Query("UPDATE response_versions SET isActive = (id = :activeId) WHERE entryId = :entryId AND userId = :userId")
    suspend fun setActiveVersion(entryId: Long, userId: Long, activeId: Long)

    @Query("UPDATE response_versions SET content = :newContent WHERE id = :id AND userId = :userId")
    suspend fun updateContent(id: Long, userId: Long, newContent: String)

    @Query("DELETE FROM response_versions WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: Long, userId: Long)

    @Query("DELETE FROM response_versions WHERE entryId = :entryId AND userId = :userId")
    suspend fun deleteForEntry(entryId: Long, userId: Long)

    @Query("DELETE FROM response_versions WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId")
    suspend fun deleteForBranch(userId: Long, characterId: Long, branchId: Long)

    @Query("DELETE FROM response_versions WHERE userId = :userId AND characterId = :characterId")
    suspend fun deleteForCharacter(userId: Long, characterId: Long)

    @Query("SELECT * FROM response_versions WHERE userId = :userId ORDER BY entryId ASC, versionNumber ASC")
    suspend fun getAllForUser(userId: Long): List<ResponseVersionEntity>

    @Query("DELETE FROM response_versions WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface RepetitionHistoryDao {
    @Query("SELECT * FROM repetition_history WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY createdAt DESC, id DESC LIMIT :limit")
    suspend fun getRecent(userId: Long, characterId: Long, branchId: Long, limit: Int = 20): List<RepetitionHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: RepetitionHistoryEntity): Long

    @Query("DELETE FROM repetition_history WHERE entryId = :entryId AND userId = :userId")
    suspend fun deleteForEntry(entryId: Long, userId: Long)

    @Query("DELETE FROM repetition_history WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId")
    suspend fun deleteForBranch(userId: Long, characterId: Long, branchId: Long)

    @Query("DELETE FROM repetition_history WHERE userId = :userId AND characterId = :characterId")
    suspend fun deleteForCharacter(userId: Long, characterId: Long)

    @Query("DELETE FROM repetition_history WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId AND id NOT IN (SELECT id FROM repetition_history WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY createdAt DESC, id DESC LIMIT :keepCount)")
    suspend fun pruneOld(userId: Long, characterId: Long, branchId: Long, keepCount: Int = 40)

    @Query("SELECT * FROM repetition_history WHERE userId = :userId ORDER BY createdAt ASC, id ASC")
    suspend fun getAllForUser(userId: Long): List<RepetitionHistoryEntity>

    @Query("DELETE FROM repetition_history WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface EmotionDao {
    @Query("SELECT * FROM character_emotions WHERE userId = :userId ORDER BY updatedAt DESC")
    fun observeAllForUser(userId: Long): Flow<List<CharacterEmotionEntity>>

    @Query("SELECT * FROM character_emotions WHERE userId = :userId AND characterId = :characterId LIMIT 1")
    fun observeForCharacter(userId: Long, characterId: Long): Flow<CharacterEmotionEntity?>

    @Query("SELECT * FROM character_emotions WHERE userId = :userId AND characterId = :characterId LIMIT 1")
    suspend fun getForCharacter(userId: Long, characterId: Long): CharacterEmotionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(emotion: CharacterEmotionEntity): Long

    @Query("DELETE FROM character_emotions WHERE characterId = :characterId AND userId = :userId")
    suspend fun deleteForCharacter(characterId: Long, userId: Long)

    @Query("SELECT * FROM character_emotions WHERE userId = :userId ORDER BY updatedAt DESC")
    suspend fun getAllForUser(userId: Long): List<CharacterEmotionEntity>

    @Query("DELETE FROM character_emotions WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface LlmProviderDao {
    @Query("SELECT * FROM llm_providers WHERE userId = :userId ORDER BY isDefault DESC, updatedAt DESC")
    fun observeAll(userId: Long): Flow<List<LlmProviderEntity>>

    @Query("SELECT * FROM llm_providers WHERE userId = :userId ORDER BY isDefault DESC, updatedAt DESC")
    suspend fun getAll(userId: Long): List<LlmProviderEntity>

    @Query("SELECT * FROM llm_providers WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getById(id: Long, userId: Long): LlmProviderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(provider: LlmProviderEntity): Long

    @Update
    suspend fun update(provider: LlmProviderEntity)

    @Query("UPDATE llm_providers SET isDefault = (id = :providerId) WHERE userId = :userId")
    suspend fun setDefault(userId: Long, providerId: Long)

    @Query("DELETE FROM llm_providers WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: Long, userId: Long)

    @Query("DELETE FROM llm_providers WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface LlmTaskRouteDao {
    @Query("SELECT * FROM llm_task_routes WHERE userId = :userId")
    fun observeAll(userId: Long): Flow<List<LlmTaskRouteEntity>>

    @Query("SELECT * FROM llm_task_routes WHERE userId = :userId")
    suspend fun getAll(userId: Long): List<LlmTaskRouteEntity>

    @Query("SELECT * FROM llm_task_routes WHERE userId = :userId AND taskType = :taskType LIMIT 1")
    suspend fun getForTask(userId: Long, taskType: String): LlmTaskRouteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(route: LlmTaskRouteEntity): Long

    @Query("DELETE FROM llm_task_routes WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface LlmUsageDao {
    @Query("SELECT * FROM llm_usage_logs WHERE userId = :userId ORDER BY createdAt DESC LIMIT 250")
    fun observeRecent(userId: Long): Flow<List<LlmUsageLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: LlmUsageLogEntity): Long

    @Query("DELETE FROM llm_usage_logs WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_histories WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY timestamp ASC, id ASC")
    fun observeHistory(userId: Long, characterId: Long, branchId: Long = 0L): Flow<List<ChatHistoryEntity>>

    @Query("SELECT * FROM chat_histories WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY timestamp ASC, id ASC")
    suspend fun getHistory(userId: Long, characterId: Long, branchId: Long = 0L): List<ChatHistoryEntity>

    @Query("SELECT * FROM chat_histories WHERE userId = :userId ORDER BY timestamp DESC")
    fun observeAllForUser(userId: Long): Flow<List<ChatHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ChatHistoryEntity): Long

    @Update
    suspend fun update(entry: ChatHistoryEntity)

    @Query("SELECT * FROM chat_histories WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getById(id: Long, userId: Long): ChatHistoryEntity?

    @Query("DELETE FROM chat_histories WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId AND id > :entryId")
    suspend fun rewindAfter(userId: Long, characterId: Long, branchId: Long, entryId: Long)

    @Query("DELETE FROM chat_histories WHERE characterId = :characterId AND userId = :userId AND branchId = :branchId")
    suspend fun clearBranch(characterId: Long, userId: Long, branchId: Long)

    @Query("DELETE FROM chat_histories WHERE characterId = :characterId AND userId = :userId")
    suspend fun clearForCharacter(characterId: Long, userId: Long)

    @Query("DELETE FROM chat_histories WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: Long, userId: Long)

    @Query("DELETE FROM chat_histories WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)

    @Query("SELECT * FROM saved_chat_archives WHERE userId = :userId AND characterId = :characterId ORDER BY createdAt DESC")
    fun observeArchives(userId: Long, characterId: Long): Flow<List<SavedChatArchiveEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertArchive(archive: SavedChatArchiveEntity): Long

    @Query("DELETE FROM saved_chat_archives WHERE id = :id AND userId = :userId")
    suspend fun deleteArchive(id: Long, userId: Long)

    @Query("DELETE FROM saved_chat_archives WHERE characterId = :characterId AND userId = :userId")
    suspend fun deleteAllArchivesForCharacter(characterId: Long, userId: Long)

    @Query("SELECT * FROM chat_histories WHERE userId = :userId ORDER BY timestamp ASC, id ASC")
    suspend fun getAllForUser(userId: Long): List<ChatHistoryEntity>

    @Query("SELECT * FROM saved_chat_archives WHERE userId = :userId ORDER BY createdAt ASC, id ASC")
    suspend fun getAllArchivesForUser(userId: Long): List<SavedChatArchiveEntity>

    @Query("DELETE FROM saved_chat_archives WHERE userId = :userId")
    suspend fun deleteAllArchivesForUser(userId: Long)
}

@Dao
interface LoreDao {
    @Query("SELECT * FROM lore_entries WHERE userId = :userId ORDER BY updatedAt DESC")
    fun observeAll(userId: Long): Flow<List<LoreEntryEntity>>

    @Query("SELECT * FROM lore_entries WHERE userId = :userId")
    suspend fun getAll(userId: Long): List<LoreEntryEntity>

    @Query("SELECT * FROM lore_entries WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getById(id: Long, userId: Long): LoreEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: LoreEntryEntity): Long

    @Update
    suspend fun update(entry: LoreEntryEntity)

    @Query("UPDATE lore_entries SET parentId = NULL WHERE parentId = :parentId AND userId = :userId")
    suspend fun clearParentRefs(parentId: Long, userId: Long)

    @Query("DELETE FROM lore_entries WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: Long, userId: Long)

    @Query("DELETE FROM lore_entries WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface RoomChatDao {
    @Query("SELECT * FROM room_chat_messages WHERE roomId = :roomId AND userId = :userId ORDER BY timestamp ASC")
    fun observeMessages(roomId: Long, userId: Long): Flow<List<RoomChatMessageEntity>>

    @Query("SELECT * FROM room_chat_messages WHERE roomId = :roomId AND userId = :userId ORDER BY timestamp DESC LIMIT 20")
    suspend fun getRecentMessages(roomId: Long, userId: Long): List<RoomChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(msg: RoomChatMessageEntity): Long

    @Query("DELETE FROM room_chat_messages WHERE roomId = :roomId AND userId = :userId")
    suspend fun clearForRoom(roomId: Long, userId: Long)

    @Query("DELETE FROM room_chat_messages WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: Long, userId: Long)

    @Query("SELECT * FROM room_chat_messages WHERE userId = :userId ORDER BY timestamp ASC, id ASC")
    suspend fun getAllForUser(userId: Long): List<RoomChatMessageEntity>

    @Query("DELETE FROM room_chat_messages WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface ChatThemeDao {
    @Query("SELECT * FROM chat_themes WHERE userId = :userId AND targetType = :targetType AND targetId = :targetId LIMIT 1")
    fun observeTheme(userId: Long, targetType: String, targetId: Long): Flow<ChatThemeEntity?>

    @Query("SELECT * FROM chat_themes WHERE userId = :userId AND targetType = :targetType AND targetId = :targetId LIMIT 1")
    suspend fun getTheme(userId: Long, targetType: String, targetId: Long): ChatThemeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(theme: ChatThemeEntity): Long

    @Update
    suspend fun update(theme: ChatThemeEntity)

    @Query("DELETE FROM chat_themes WHERE userId = :userId AND targetType = :targetType AND targetId = :targetId")
    suspend fun deleteTheme(userId: Long, targetType: String, targetId: Long)

    @Query("SELECT * FROM chat_themes WHERE userId = :userId")
    suspend fun getAllForUser(userId: Long): List<ChatThemeEntity>

    @Query("DELETE FROM chat_themes WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface HomeCustomizationDao {
    @Query("SELECT * FROM home_customizations WHERE userId = :userId LIMIT 1")
    fun observe(userId: Long): Flow<HomeCustomizationEntity?>

    @Query("SELECT * FROM home_customizations WHERE userId = :userId LIMIT 1")
    suspend fun get(userId: Long): HomeCustomizationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(customization: HomeCustomizationEntity)

    @Query("DELETE FROM home_customizations WHERE userId = :userId")
    suspend fun deleteForUser(userId: Long)
}

@Dao
interface LoreLinkDao {
    @Query("SELECT * FROM lore_links WHERE userId = :userId AND (sourceLoreId = :loreId OR targetLoreId = :loreId)")
    fun observeForLore(userId: Long, loreId: Long): Flow<List<LoreLinkEntity>>

    @Query("SELECT * FROM lore_links WHERE userId = :userId")
    fun observeAll(userId: Long): Flow<List<LoreLinkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(link: LoreLinkEntity): Long

    @Query("DELETE FROM lore_links WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: Long, userId: Long)

    @Query("DELETE FROM lore_links WHERE (sourceLoreId = :loreId OR targetLoreId = :loreId) AND userId = :userId")
    suspend fun deleteForLore(loreId: Long, userId: Long)

    @Query("SELECT * FROM lore_links WHERE userId = :userId")
    suspend fun getAllForUser(userId: Long): List<LoreLinkEntity>

    @Query("DELETE FROM lore_links WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface ChatBranchDao {
    @Query("SELECT * FROM chat_branches WHERE userId = :userId AND characterId = :characterId ORDER BY createdAt ASC")
    fun observeForCharacter(userId: Long, characterId: Long): Flow<List<ChatBranchEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(branch: ChatBranchEntity): Long

    @Query("DELETE FROM chat_branches WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: Long, userId: Long)

    @Query("DELETE FROM chat_branches WHERE characterId = :characterId AND userId = :userId")
    suspend fun deleteForCharacter(characterId: Long, userId: Long)

    @Query("SELECT * FROM chat_branches WHERE userId = :userId ORDER BY createdAt ASC, id ASC")
    suspend fun getAllForUser(userId: Long): List<ChatBranchEntity>

    @Query("SELECT * FROM chat_branches WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getById(id: Long, userId: Long): ChatBranchEntity?

    @Update
    suspend fun update(branch: ChatBranchEntity)

    @Query("DELETE FROM chat_branches WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface ChatTriggerDao {
    @Query("SELECT * FROM chat_triggers WHERE userId = :userId ORDER BY createdAt DESC")
    fun observeAll(userId: Long): Flow<List<ChatTriggerEntity>>

    @Query("SELECT * FROM chat_triggers WHERE userId = :userId AND (characterId IS NULL OR characterId = :characterId)")
    suspend fun getApplicable(userId: Long, characterId: Long): List<ChatTriggerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(trigger: ChatTriggerEntity): Long

    @Query("DELETE FROM chat_triggers WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: Long, userId: Long)

    @Query("SELECT * FROM chat_triggers WHERE userId = :userId ORDER BY createdAt ASC, id ASC")
    suspend fun getAllForUser(userId: Long): List<ChatTriggerEntity>

    @Query("DELETE FROM chat_triggers WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface ArtGenerationDao {
    @Query("SELECT * FROM art_generations WHERE userId = :userId ORDER BY createdAt DESC")
    fun observeAll(userId: Long): Flow<List<ArtGenerationEntity>>

    @Query("SELECT * FROM art_generations WHERE userId = :userId AND characterId = :characterId ORDER BY createdAt DESC")
    fun observeForCharacter(userId: Long, characterId: Long): Flow<List<ArtGenerationEntity>>

    @Query("SELECT * FROM art_generations WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getById(id: Long, userId: Long): ArtGenerationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(art: ArtGenerationEntity): Long

    @Query("DELETE FROM art_generations WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: Long, userId: Long)

    @Query("DELETE FROM art_generations WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface ImageProviderConfigDao {
    @Query("SELECT * FROM image_provider_configs WHERE userId = :userId LIMIT 1")
    fun observe(userId: Long): Flow<ImageProviderConfigEntity?>

    @Query("SELECT * FROM image_provider_configs WHERE userId = :userId LIMIT 1")
    suspend fun get(userId: Long): ImageProviderConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(config: ImageProviderConfigEntity)

    @Query("DELETE FROM image_provider_configs WHERE userId = :userId")
    suspend fun deleteForUser(userId: Long)
}

@Dao
interface VoiceProviderConfigDao {
    @Query("SELECT * FROM voice_provider_configs WHERE userId = :userId LIMIT 1")
    fun observe(userId: Long): Flow<VoiceProviderConfigEntity?>

    @Query("SELECT * FROM voice_provider_configs WHERE userId = :userId LIMIT 1")
    suspend fun get(userId: Long): VoiceProviderConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(config: VoiceProviderConfigEntity)

    @Query("DELETE FROM voice_provider_configs WHERE userId = :userId")
    suspend fun deleteForUser(userId: Long)
}

@Dao
interface LocalModelDao {
    @Query("SELECT * FROM local_models ORDER BY category ASC, sizeBytes ASC")
    fun observeAll(): Flow<List<LocalModelEntity>>

    @Query("SELECT * FROM local_models ORDER BY category ASC, sizeBytes ASC")
    suspend fun getAll(): List<LocalModelEntity>

    @Query("SELECT * FROM local_models WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): LocalModelEntity?

    @Query("SELECT * FROM local_models WHERE category = :category AND isActive = 1 AND status = 'installed' LIMIT 1")
    suspend fun getActiveForCategory(category: String): LocalModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(model: LocalModelEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(models: List<LocalModelEntity>)

    @Query("UPDATE local_models SET isActive = (id = :modelId) WHERE category = :category")
    suspend fun setActiveForCategory(category: String, modelId: String)

    @Query("UPDATE local_models SET isActive = 0 WHERE category = :category")
    suspend fun clearActiveForCategory(category: String)

    @Query("DELETE FROM local_models WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface CharacterGoalDao {
    @Query("SELECT * FROM character_goals WHERE userId = :userId AND characterId = :characterId ORDER BY importance DESC, urgency DESC, updatedAt DESC")
    fun observeForCharacter(userId: Long, characterId: Long): Flow<List<CharacterGoalEntity>>

    @Query("SELECT * FROM character_goals WHERE userId = :userId ORDER BY importance DESC, urgency DESC, updatedAt DESC")
    fun observeAllForUser(userId: Long): Flow<List<CharacterGoalEntity>>

    @Query("SELECT * FROM character_goals WHERE userId = :userId AND characterId = :characterId ORDER BY importance DESC, urgency DESC, updatedAt DESC")
    suspend fun getForCharacter(userId: Long, characterId: Long): List<CharacterGoalEntity>

    @Query("SELECT * FROM character_goals WHERE userId = :userId ORDER BY id ASC")
    suspend fun getAllForUser(userId: Long): List<CharacterGoalEntity>

    @Query("SELECT * FROM character_goals WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getById(id: Long, userId: Long): CharacterGoalEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(goal: CharacterGoalEntity): Long

    @Update
    suspend fun update(goal: CharacterGoalEntity)

    @Query("DELETE FROM character_goals WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: Long, userId: Long)

    @Query("DELETE FROM character_goals WHERE characterId = :characterId AND userId = :userId")
    suspend fun deleteForCharacter(characterId: Long, userId: Long)

    @Query("DELETE FROM character_goals WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}

@Dao
interface ConsistencyStateSnapshotDao {
    @Query("SELECT * FROM consistency_state_snapshots ORDER BY updatedAtMs ASC, id ASC")
    suspend fun getAll(): List<ConsistencyStateSnapshotEntity>

    @Query("SELECT * FROM consistency_state_snapshots WHERE userId = :userId ORDER BY updatedAtMs ASC, id ASC")
    suspend fun getAllForUser(userId: Long): List<ConsistencyStateSnapshotEntity>

    @Query("SELECT * FROM consistency_state_snapshots WHERE userId = :userId AND characterId = :characterId AND entryId = :entryId ORDER BY updatedAtMs ASC, id ASC")
    suspend fun getForEntry(userId: Long, characterId: Long, entryId: Long): List<ConsistencyStateSnapshotEntity>

    @Query("SELECT * FROM consistency_state_snapshots WHERE userId = :userId AND entryId = :entryId AND versionId = :versionId AND recordKind = :recordKind LIMIT 1")
    suspend fun getByKey(userId: Long, entryId: Long, versionId: Long, recordKind: String): ConsistencyStateSnapshotEntity?

    @Query("SELECT * FROM consistency_state_snapshots WHERE userId = :userId AND eventKey = :eventKey LIMIT 1")
    suspend fun getByEventKey(userId: Long, eventKey: String): ConsistencyStateSnapshotEntity?

    @Query("SELECT * FROM consistency_state_snapshots WHERE userId = :userId AND recordKind = 'PENDING' AND status = 'PENDING'")
    suspend fun getPendingForUser(userId: Long): List<ConsistencyStateSnapshotEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(snapshot: ConsistencyStateSnapshotEntity): Long

    @Query("DELETE FROM consistency_state_snapshots WHERE userId = :userId AND entryId = :entryId AND versionId = :versionId AND recordKind = :recordKind")
    suspend fun deleteByKey(userId: Long, entryId: Long, versionId: Long, recordKind: String)

    @Query("DELETE FROM consistency_state_snapshots WHERE userId = :userId AND entryId = :entryId AND versionId = :versionId")
    suspend fun deleteForVersion(userId: Long, entryId: Long, versionId: Long)

    @Query("DELETE FROM consistency_state_snapshots WHERE userId = :userId AND entryId = :entryId")
    suspend fun deleteForEntry(userId: Long, entryId: Long)

    @Query("DELETE FROM consistency_state_snapshots WHERE userId = :userId AND characterId = :characterId")
    suspend fun deleteForCharacter(userId: Long, characterId: Long)

    @Query("DELETE FROM consistency_state_snapshots WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: Long)
}


