package org.wit.vitasense.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.wit.vitasense.db.entity.AppSettingEntity
import org.wit.vitasense.db.entity.MoodRecordEntity

@RunWith(AndroidJUnit4::class)
class FeatureMigrationTest {
    @Test fun migrationFromThreePreservesExistingData() = verifyMigration(3)

    @Test fun migrationFromFourPreservesExistingData() = verifyMigration(4)

    private fun verifyMigration(fromVersion: Int) = runBlocking {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="migration-${java.util.UUID.randomUUID()}.db"
        var db=Room.databaseBuilder(context,AppDatabase::class.java,name).build()
        try {
            db.appSettingDao().upsert(AppSettingEntity("preserved","yes"))
            db.moodRecordDao().insert(MoodRecordEntity(date="2026-11-05",moodType="CALM",moodGroup="positive",note="private journal"))
            db.close()
            SQLiteDatabase.openDatabase(context.getDatabasePath(name).path,null,SQLiteDatabase.OPEN_READWRITE).use { sqlite ->
                sqlite.execSQL("DROP TABLE trusted_contacts"); sqlite.execSQL("DROP TABLE reminder_schedules")
                if (fromVersion == 3) {
                    sqlite.execSQL("DROP TABLE ai_chat_messages")
                    sqlite.execSQL("DROP TABLE ai_chat_sessions")
                }
                sqlite.version=fromVersion
            }
            db=Room.databaseBuilder(context,AppDatabase::class.java,name).addMigrations(FeatureMigrations.MIGRATION_3_4,FeatureMigrations.MIGRATION_4_5,FeatureMigrations.MIGRATION_5_6).build()
            assertEquals("yes",db.appSettingDao().get("preserved")?.value)
            assertEquals("private journal",db.moodRecordDao().getLatestForDate("2026-11-05")?.note)
            assertTrue(db.reminderScheduleDao().all().isEmpty())
            assertNull(db.trustedContactDao().primary())
            assertNull(db.aiChatSessionDao().getCurrent())
            assertTrue(db.aiChatMessageDao().getForSession(1).isEmpty())
        } finally { db.close(); context.deleteDatabase(name) }
        Unit
    }
}
