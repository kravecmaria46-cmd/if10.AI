package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.DevelopmentAutomationMode
import com.example.data.ai.DevelopmentEventInput
import com.example.data.ai.EventSourceType
import com.example.data.ai.NarrativeSettings
import com.example.data.backup.BackupRestoreMode
import com.example.data.backup.BackupSecretGuard
import com.example.data.backup.BackupSettingsSnapshot
import com.example.data.backup.UserDataBackupManager
import com.example.data.local.AppDatabase
import com.example.data.local.ChatBranchEntity
import com.example.data.local.CharacterEntity
import com.example.data.local.UserEntity
import com.example.data.repository.CharacterDevelopmentRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Robolectric integration tests covering scenarios 18, 19, and 20:
 * - Room persistence across database restart
 * - Additive Room migration 12 -> 13 correctness & FK cascade
 * - Backup v5 export/restore round-trip with ID remapping & SKIP_DUPLICATES idempotency
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CharacterDevelopmentRobolectricTest {

    // 18. Persistence across DB close/reopen (app restart)
    @Test
    fun scenario18_developmentStatePersistsAcrossDatabaseRestart() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val dbFile = File(context.cacheDir, "char_dev_restart_test_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        try {
            val db1 = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                .allowMainThreadQueries()
                .build()
            val userId = db1.userDao().insert(
                UserEntity(username = "restart_user", passwordHash = "h", passwordSalt = "s", displayName = "Restart")
            )
            val charId = db1.characterDao().insert(
                CharacterEntity(
                    userId = userId,
                    name = "Виктор",
                    personality = "Недоверчивый и принципиальный",
                    keyTraits = "осторожность, честь"
                )
            )
            val character = db1.characterDao().getById(charId, userId)!!
            val repo1 = CharacterDevelopmentRepository(db1)
            val seeded = repo1.getOrSeedState(userId, character, branchId = 0L)
            repo1.updateSettings(
                userId,
                character,
                seeded.settings.copy(automationMode = DevelopmentAutomationMode.FULLY_AUTO)
            )
            val res = repo1.processConfirmedEvent(
                userId,
                character,
                DevelopmentEventInput(
                    userId = userId,
                    characterId = charId,
                    branchId = 0L,
                    eventKey = "ev_persist_skill",
                    content = "Долго тренировал первую помощь и успешно перевязал рану",
                    sourceType = EventSourceType.DIRECT_EXPERIENCE,
                    hasExplicitTrainingOrPractice = true
                )
            )
            assertTrue(res.updatedState.skills.isNotEmpty())
            db1.close()

            // Reopen database from disk simulating process restart
            val db2 = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                .allowMainThreadQueries()
                .build()
            val repo2 = CharacterDevelopmentRepository(db2)
            val loaded = repo2.loadState(userId, charId, branchId = 0L)!!
            assertEquals(DevelopmentAutomationMode.FULLY_AUTO, loaded.settings.automationMode)
            assertTrue(loaded.beliefs.isNotEmpty())
            assertTrue(loaded.skills.any { it.name == "Первая помощь" })
            assertTrue("ev_persist_skill" in loaded.appliedEventKeys)
            assertTrue(loaded.history.isNotEmpty())
            db2.close()
        } finally {
            dbFile.delete()
        }
    }

    // 19. Room migration 12 -> 13 correctness (all 9 tables, indexes, existing data preserved, FK cascade)
    @Test
    fun scenario19_roomMigration12To13CreatesAllTablesAndPreservesData() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val dbName = "char_dev_mig_12_13_${System.nanoTime()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(12) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `characters` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                `userId` INTEGER NOT NULL,
                                `name` TEXT NOT NULL
                            )
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        try {
            val sqlDb = helper.writableDatabase
            sqlDb.execSQL("PRAGMA foreign_keys=ON")
            sqlDb.execSQL("INSERT INTO `characters` (`id`, `userId`, `name`) VALUES (7, 1, 'Аня')")

            AppDatabase.MIGRATION_12_13.migrate(sqlDb)

            val expectedTables = listOf(
                "character_development_profiles",
                "character_beliefs",
                "character_values",
                "character_habits",
                "character_skills",
                "character_internal_conflicts",
                "character_development_events",
                "character_development_history",
                "character_development_proposals"
            )
            for (table in expectedTables) {
                sqlDb.query("SELECT name FROM sqlite_master WHERE type='table' AND name='$table'").use { cursor ->
                    assertTrue("Missing migrated table $table", cursor.moveToFirst())
                }
            }

            // Existing character row is preserved untouched
            sqlDb.query("SELECT name FROM `characters` WHERE id = 7").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Аня", cursor.getString(0))
            }

            // Verify FK cascade cleans up development profile when character is deleted
            sqlDb.execSQL(
                """
                INSERT INTO `character_development_profiles`
                (`userId`, `characterId`, `coreSnapshotEncoded`, `automationMode`, `autoDevelopmentEnabled`, `eventSensitivity`, `consolidationSpeed`, `createdAt`, `updatedAt`)
                VALUES (1, 7, '', 'auto_protected', 1, 0.55, 0.45, 100, 100)
                """.trimIndent()
            )
            sqlDb.execSQL("DELETE FROM `characters` WHERE id = 7")
            sqlDb.query("SELECT COUNT(*) FROM `character_development_profiles`").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }

    // 20. Backup export & restore round-trip (v5) + SKIP_DUPLICATES idempotency
    @Test
    fun scenario20_backupV5ExportsAndRestoresCharacterDevelopment() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val backupManager = UserDataBackupManager(db)
            val srcUser = db.userDao().insert(
                UserEntity(username = "dev_owner", passwordHash = "h", passwordSalt = "s", displayName = "Owner")
            )
            val charId = db.characterDao().insert(
                CharacterEntity(
                    userId = srcUser,
                    name = "Лина",
                    personality = "Сдержанная, ценит справедливость и долг",
                    keyTraits = "честность, осторожность"
                )
            )
            val branchId = db.chatBranchDao().insert(
                ChatBranchEntity(userId = srcUser, characterId = charId, name = "Альт-ветка")
            )
            val character = db.characterDao().getById(charId, srcUser)!!
            val devRepo = CharacterDevelopmentRepository(db)
            val seeded = devRepo.getOrSeedState(srcUser, character, branchId = 0L)
            devRepo.updateSettings(
                srcUser,
                character,
                seeded.settings.copy(automationMode = DevelopmentAutomationMode.FULLY_AUTO)
            )
            devRepo.processConfirmedEvent(
                srcUser,
                character,
                DevelopmentEventInput(
                    userId = srcUser,
                    characterId = charId,
                    branchId = 0L,
                    eventKey = "ev_bkp_skill",
                    content = "Практиковала переговоры и убедила стражу пропустить нас",
                    sourceType = EventSourceType.DIRECT_EXPERIENCE,
                    hasExplicitTrainingOrPractice = true
                )
            )
            devRepo.cloneBranchState(srcUser, charId, fromBranchId = 0L, toBranchId = branchId)

            val settings = BackupSettingsSnapshot(
                appLanguage = "ru",
                nsfwEnabled = false,
                autoMemoryEnabled = true,
                memoryContextLimit = 8,
                emotionEngineEnabled = true,
                narrativeSettings = NarrativeSettings()
            )
            val (json, exportSummary) = backupManager.exportToJson(srcUser, settings, ownerUsername = "dev_owner")
            assertEquals(BackupSecretGuard.FORMAT_VERSION, exportSummary.formatVersion)
            assertEquals(1, exportSummary.developmentProfilesCount)
            assertTrue(exportSummary.developmentItemsCount > 0)

            // Restore into clean target account with same owner username
            val dstUser = db.userDao().insert(
                UserEntity(username = "dev_owner_restored", passwordHash = "h2", passwordSalt = "s2", displayName = "Restored")
            )
            val restoreSummary = backupManager.restoreFromJson(
                targetUserId = dstUser,
                rawJson = json,
                mode = BackupRestoreMode.SKIP_DUPLICATES,
                targetUsername = "dev_owner",
                applySettings = {}
            )
            assertEquals(1, restoreSummary.developmentProfilesCount)
            assertTrue(restoreSummary.developmentItemsCount > 0)

            val restoredChar = db.characterDao().getAllForUser(dstUser).single()
            val restoredState = devRepo.loadState(dstUser, restoredChar.id, branchId = 0L)!!
            assertTrue(restoredState.skills.any { it.name == "Переговоры" })
            assertTrue(restoredState.values.isNotEmpty())
            assertTrue("ev_bkp_skill" in restoredState.appliedEventKeys)

            val restoredBranch = db.chatBranchDao().getAllForUser(dstUser).single()
            val restoredAltState = devRepo.loadState(dstUser, restoredChar.id, branchId = restoredBranch.id)!!
            assertTrue(restoredAltState.skills.any { it.name == "Переговоры" })

            // Second restore with SKIP_DUPLICATES skips all already-imported development records
            val secondSummary = backupManager.restoreFromJson(
                targetUserId = dstUser,
                rawJson = json,
                mode = BackupRestoreMode.SKIP_DUPLICATES,
                targetUsername = "dev_owner",
                applySettings = {}
            )
            assertEquals(0, secondSummary.developmentProfilesCount)
            assertEquals(0, secondSummary.developmentItemsCount)
            assertTrue(secondSummary.skippedDuplicatesCount > 0)
        } finally {
            db.close()
        }
    }
}
