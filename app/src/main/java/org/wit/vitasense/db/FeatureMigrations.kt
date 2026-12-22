package org.wit.vitasense.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object FeatureMigrations {
    // Version 4 added AI chat storage; all version-3 tables remain unchanged.
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `ai_chat_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `isCurrent` INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_chat_sessions_updatedAt` ON `ai_chat_sessions` (`updatedAt`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `ai_chat_messages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` INTEGER NOT NULL, `role` TEXT NOT NULL, `content` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `status` TEXT NOT NULL, `errorMessage` TEXT, FOREIGN KEY(`sessionId`) REFERENCES `ai_chat_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_chat_messages_sessionId` ON `ai_chat_messages` (`sessionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_chat_messages_createdAt` ON `ai_chat_messages` (`createdAt`)")
        }
    }
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `trusted_contacts` (`id` TEXT NOT NULL, `displayName` TEXT NOT NULL, `relationship` TEXT NOT NULL, `phone` TEXT NOT NULL, `email` TEXT, `isPrimary` INTEGER NOT NULL, `consentConfirmed` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        }
    }
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `reminder_schedules` (`kind` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `minuteOfDay` INTEGER NOT NULL, `repeatDays` INTEGER NOT NULL, `description` TEXT NOT NULL, `quietStart` INTEGER, `quietEnd` INTEGER, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`kind`))")
        }
    }
}
