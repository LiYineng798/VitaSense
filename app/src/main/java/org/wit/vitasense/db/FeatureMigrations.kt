package org.wit.vitasense.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object FeatureMigrations {
    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE step_days (date TEXT NOT NULL PRIMARY KEY, steps INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE walks (start INTEGER NOT NULL PRIMARY KEY, kind TEXT NOT NULL, beforeMood TEXT NOT NULL, afterMood TEXT, elapsed INTEGER NOT NULL, steps INTEGER NOT NULL, meters REAL NOT NULL, finished INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE fixes (walk INTEGER NOT NULL, time INTEGER NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL, segment INTEGER NOT NULL, PRIMARY KEY(walk,time), FOREIGN KEY(walk) REFERENCES walks(start) ON DELETE CASCADE)")
            db.execSQL("CREATE TABLE places (cloudId TEXT NOT NULL PRIMARY KEY, lat REAL NOT NULL, lon REAL NOT NULL)")
            db.execSQL("CREATE TABLE media (cloudId TEXT NOT NULL, id TEXT NOT NULL, kind TEXT NOT NULL, bytes BLOB NOT NULL, PRIMARY KEY(cloudId,id))")
            db.execSQL("CREATE TABLE focus_blocks (start INTEGER NOT NULL PRIMARY KEY, task TEXT NOT NULL, target INTEGER NOT NULL, spent INTEGER NOT NULL, runningSince INTEGER, finished INTEGER NOT NULL, pauses INTEGER NOT NULL, rating INTEGER)")
            db.execSQL("CREATE TABLE screen_nights (date TEXT NOT NULL PRIMARY KEY, bedtime INTEGER NOT NULL, minutes INTEGER NOT NULL)")
        }
    }

    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS journal_details (cloudId TEXT NOT NULL PRIMARY KEY, intensity INTEGER NOT NULL, tags TEXT NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS sleep_details (cloudId TEXT NOT NULL PRIMARY KEY, quality INTEGER NOT NULL, routine TEXT NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS calm_sessions (time INTEGER NOT NULL PRIMARY KEY, practice TEXT NOT NULL, seconds INTEGER NOT NULL, `before` INTEGER NOT NULL, `after` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS experiments (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, start TEXT NOT NULL, days INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS experiment_days (experimentId TEXT NOT NULL, date TEXT NOT NULL, completed INTEGER NOT NULL, PRIMARY KEY(experimentId, date))")
        }
    }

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
