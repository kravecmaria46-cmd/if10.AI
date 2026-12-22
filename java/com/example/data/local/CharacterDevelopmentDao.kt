package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CharacterDevelopmentDao {
    // --- Profiles ---
    @Query("SELECT * FROM character_development_profiles WHERE userId = :userId AND characterId = :characterId LIMIT 1")
    fun observeProfile(userId: Long, characterId: Long): Flow<CharacterDevelopmentProfileEntity?>

    @Query("SELECT * FROM character_development_profiles WHERE userId = :userId AND characterId = :characterId LIMIT 1")
    suspend fun getProfile(userId: Long, characterId: Long): CharacterDevelopmentProfileEntity?

    @Query("SELECT * FROM character_development_profiles WHERE userId = :userId")
    suspend fun getAllProfilesForUser(userId: Long): List<CharacterDevelopmentProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: CharacterDevelopmentProfileEntity): Long

    // --- Beliefs ---
    @Query("SELECT * FROM character_beliefs WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY isBaseline DESC, updatedAt DESC")
    fun observeBeliefs(userId: Long, characterId: Long, branchId: Long): Flow<List<CharacterBeliefEntity>>

    @Query("SELECT * FROM character_beliefs WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY isBaseline DESC, updatedAt DESC")
    suspend fun getBeliefs(userId: Long, characterId: Long, branchId: Long): List<CharacterBeliefEntity>

    @Query("SELECT * FROM character_beliefs WHERE userId = :userId")
    suspend fun getAllBeliefsForUser(userId: Long): List<CharacterBeliefEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBelief(entity: CharacterBeliefEntity): Long

    @Update
    suspend fun updateBelief(entity: CharacterBeliefEntity)

    @Query("DELETE FROM character_beliefs WHERE id = :id AND userId = :userId")
    suspend fun deleteBelief(id: Long, userId: Long)

    // --- Values ---
    @Query("SELECT * FROM character_values WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY priority DESC, updatedAt DESC")
    fun observeValues(userId: Long, characterId: Long, branchId: Long): Flow<List<CharacterValueEntity>>

    @Query("SELECT * FROM character_values WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY priority DESC, updatedAt DESC")
    suspend fun getValues(userId: Long, characterId: Long, branchId: Long): List<CharacterValueEntity>

    @Query("SELECT * FROM character_values WHERE userId = :userId")
    suspend fun getAllValuesForUser(userId: Long): List<CharacterValueEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertValue(entity: CharacterValueEntity): Long

    @Update
    suspend fun updateValue(entity: CharacterValueEntity)

    @Query("DELETE FROM character_values WHERE id = :id AND userId = :userId")
    suspend fun deleteValue(id: Long, userId: Long)

    // --- Habits ---
    @Query("SELECT * FROM character_habits WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY strength DESC, updatedAt DESC")
    fun observeHabits(userId: Long, characterId: Long, branchId: Long): Flow<List<CharacterHabitEntity>>

    @Query("SELECT * FROM character_habits WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY strength DESC, updatedAt DESC")
    suspend fun getHabits(userId: Long, characterId: Long, branchId: Long): List<CharacterHabitEntity>

    @Query("SELECT * FROM character_habits WHERE userId = :userId")
    suspend fun getAllHabitsForUser(userId: Long): List<CharacterHabitEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHabit(entity: CharacterHabitEntity): Long

    @Update
    suspend fun updateHabit(entity: CharacterHabitEntity)

    @Query("DELETE FROM character_habits WHERE id = :id AND userId = :userId")
    suspend fun deleteHabit(id: Long, userId: Long)

    // --- Skills ---
    @Query("SELECT * FROM character_skills WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY proficiency DESC, updatedAt DESC")
    fun observeSkills(userId: Long, characterId: Long, branchId: Long): Flow<List<CharacterSkillEntity>>

    @Query("SELECT * FROM character_skills WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY proficiency DESC, updatedAt DESC")
    suspend fun getSkills(userId: Long, characterId: Long, branchId: Long): List<CharacterSkillEntity>

    @Query("SELECT * FROM character_skills WHERE userId = :userId")
    suspend fun getAllSkillsForUser(userId: Long): List<CharacterSkillEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSkill(entity: CharacterSkillEntity): Long

    @Update
    suspend fun updateSkill(entity: CharacterSkillEntity)

    @Query("DELETE FROM character_skills WHERE id = :id AND userId = :userId")
    suspend fun deleteSkill(id: Long, userId: Long)

    // --- Internal Conflicts ---
    @Query("SELECT * FROM character_internal_conflicts WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY isResolved ASC, tension DESC, updatedAt DESC")
    fun observeConflicts(userId: Long, characterId: Long, branchId: Long): Flow<List<CharacterInternalConflictEntity>>

    @Query("SELECT * FROM character_internal_conflicts WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY isResolved ASC, tension DESC, updatedAt DESC")
    suspend fun getConflicts(userId: Long, characterId: Long, branchId: Long): List<CharacterInternalConflictEntity>

    @Query("SELECT * FROM character_internal_conflicts WHERE userId = :userId")
    suspend fun getAllConflictsForUser(userId: Long): List<CharacterInternalConflictEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConflict(entity: CharacterInternalConflictEntity): Long

    @Update
    suspend fun updateConflict(entity: CharacterInternalConflictEntity)

    @Query("DELETE FROM character_internal_conflicts WHERE id = :id AND userId = :userId")
    suspend fun deleteConflict(id: Long, userId: Long)

    // --- Events ---
    @Query("SELECT * FROM character_development_events WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY createdAt DESC")
    suspend fun getEvents(userId: Long, characterId: Long, branchId: Long): List<CharacterDevelopmentEventEntity>

    @Query("SELECT eventKey FROM character_development_events WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId")
    suspend fun getAppliedEventKeys(userId: Long, characterId: Long, branchId: Long): List<String>

    @Query("SELECT * FROM character_development_events WHERE userId = :userId")
    suspend fun getAllEventsForUser(userId: Long): List<CharacterDevelopmentEventEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEvent(entity: CharacterDevelopmentEventEntity): Long

    // --- History ---
    @Query("SELECT * FROM character_development_history WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY timestampMs DESC, id DESC")
    fun observeHistory(userId: Long, characterId: Long, branchId: Long): Flow<List<CharacterDevelopmentHistoryEntity>>

    @Query("SELECT * FROM character_development_history WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY timestampMs DESC, id DESC")
    suspend fun getHistory(userId: Long, characterId: Long, branchId: Long): List<CharacterDevelopmentHistoryEntity>

    @Query("SELECT * FROM character_development_history WHERE userId = :userId")
    suspend fun getAllHistoryForUser(userId: Long): List<CharacterDevelopmentHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entity: CharacterDevelopmentHistoryEntity): Long

    // --- Proposals ---
    @Query("SELECT * FROM character_development_proposals WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY status ASC, createdAt DESC")
    fun observeProposals(userId: Long, characterId: Long, branchId: Long): Flow<List<CharacterDevelopmentProposalEntity>>

    @Query("SELECT * FROM character_development_proposals WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId ORDER BY status ASC, createdAt DESC")
    suspend fun getProposals(userId: Long, characterId: Long, branchId: Long): List<CharacterDevelopmentProposalEntity>

    @Query("SELECT * FROM character_development_proposals WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getProposalById(id: Long, userId: Long): CharacterDevelopmentProposalEntity?

    @Query("SELECT * FROM character_development_proposals WHERE userId = :userId")
    suspend fun getAllProposalsForUser(userId: Long): List<CharacterDevelopmentProposalEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProposal(entity: CharacterDevelopmentProposalEntity): Long

    @Update
    suspend fun updateProposal(entity: CharacterDevelopmentProposalEntity)

    // --- Branch / Character / Entry / User cleanup ---
    @Query("DELETE FROM character_beliefs WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId")
    suspend fun clearBeliefsForBranch(userId: Long, characterId: Long, branchId: Long)

    @Query("DELETE FROM character_values WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId")
    suspend fun clearValuesForBranch(userId: Long, characterId: Long, branchId: Long)

    @Query("DELETE FROM character_habits WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId")
    suspend fun clearHabitsForBranch(userId: Long, characterId: Long, branchId: Long)

    @Query("DELETE FROM character_skills WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId")
    suspend fun clearSkillsForBranch(userId: Long, characterId: Long, branchId: Long)

    @Query("DELETE FROM character_internal_conflicts WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId")
    suspend fun clearConflictsForBranch(userId: Long, characterId: Long, branchId: Long)

    @Query("DELETE FROM character_development_events WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId")
    suspend fun clearEventsForBranch(userId: Long, characterId: Long, branchId: Long)

    @Query("DELETE FROM character_development_history WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId")
    suspend fun clearHistoryForBranch(userId: Long, characterId: Long, branchId: Long)

    @Query("DELETE FROM character_development_proposals WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId")
    suspend fun clearProposalsForBranch(userId: Long, characterId: Long, branchId: Long)

    @Query("DELETE FROM character_development_events WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId AND entryId = :entryId")
    suspend fun deleteEventsForEntry(userId: Long, characterId: Long, branchId: Long, entryId: Long)

    @Query("DELETE FROM character_development_history WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId AND entryId = :entryId")
    suspend fun deleteHistoryForEntry(userId: Long, characterId: Long, branchId: Long, entryId: Long)

    @Query("DELETE FROM character_development_proposals WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId AND entryId = :entryId")
    suspend fun deleteProposalsForEntry(userId: Long, characterId: Long, branchId: Long, entryId: Long)

    @Query("DELETE FROM character_development_events WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId AND entryId > :afterEntryId")
    suspend fun deleteEventsAfterEntry(userId: Long, characterId: Long, branchId: Long, afterEntryId: Long)

    @Query("DELETE FROM character_development_history WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId AND entryId > :afterEntryId")
    suspend fun deleteHistoryAfterEntry(userId: Long, characterId: Long, branchId: Long, afterEntryId: Long)

    @Query("DELETE FROM character_development_proposals WHERE userId = :userId AND characterId = :characterId AND branchId = :branchId AND entryId > :afterEntryId")
    suspend fun deleteProposalsAfterEntry(userId: Long, characterId: Long, branchId: Long, afterEntryId: Long)

    @Query("DELETE FROM character_development_profiles WHERE userId = :userId")
    suspend fun deleteAllProfilesForUser(userId: Long)

    @Query("DELETE FROM character_beliefs WHERE userId = :userId")
    suspend fun deleteAllBeliefsForUser(userId: Long)

    @Query("DELETE FROM character_values WHERE userId = :userId")
    suspend fun deleteAllValuesForUser(userId: Long)

    @Query("DELETE FROM character_habits WHERE userId = :userId")
    suspend fun deleteAllHabitsForUser(userId: Long)

    @Query("DELETE FROM character_skills WHERE userId = :userId")
    suspend fun deleteAllSkillsForUser(userId: Long)

    @Query("DELETE FROM character_internal_conflicts WHERE userId = :userId")
    suspend fun deleteAllConflictsForUser(userId: Long)

    @Query("DELETE FROM character_development_events WHERE userId = :userId")
    suspend fun deleteAllEventsForUser(userId: Long)

    @Query("DELETE FROM character_development_history WHERE userId = :userId")
    suspend fun deleteAllHistoryForUser(userId: Long)

    @Query("DELETE FROM character_development_proposals WHERE userId = :userId")
    suspend fun deleteAllProposalsForUser(userId: Long)
}
