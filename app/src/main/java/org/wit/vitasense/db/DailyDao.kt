package org.wit.vitasense.db

import androidx.room.*

@Entity(tableName = "journal_details")
data class JournalDetail(@PrimaryKey val cloudId: String, val intensity: Int, val tags: String)

@Entity(tableName = "sleep_details")
data class SleepDetail(@PrimaryKey val cloudId: String, val quality: Int, val routine: String)

@Entity(tableName = "calm_sessions")
data class CalmSession(@PrimaryKey val time: Long, val practice: String, val seconds: Int, val before: Int, val after: Int)

@Entity(tableName = "experiments")
data class Experiment(@PrimaryKey val id: String, val name: String, val start: String, val days: Int)

@Entity(tableName = "experiment_days", primaryKeys = ["experimentId", "date"])
data class ExperimentDay(val experimentId: String, val date: String, val completed: Boolean)

@Dao
interface DailyDao : MobileRecords {
    @Upsert suspend fun save(value: JournalDetail)
    @Upsert suspend fun save(value: SleepDetail)
    @Insert suspend fun save(value: CalmSession)
    @Insert suspend fun save(value: Experiment)
    @Upsert suspend fun save(value: ExperimentDay)

    @Query("SELECT * FROM journal_details")
    suspend fun journal(): List<JournalDetail>
    @Query("SELECT * FROM sleep_details")
    suspend fun sleep(): List<SleepDetail>
    @Query("SELECT * FROM calm_sessions ORDER BY time DESC LIMIT 10")
    suspend fun sessions(): List<CalmSession>
    @Query("SELECT * FROM experiments ORDER BY start DESC, rowid DESC")
    suspend fun experiments(): List<Experiment>
    @Query("SELECT * FROM experiment_days WHERE experimentId = :id")
    suspend fun days(id: String): List<ExperimentDay>
    @Query("DELETE FROM experiment_days WHERE experimentId = :id")
    suspend fun deleteDays(id: String)
    @Query("DELETE FROM experiments WHERE id = :id")
    suspend fun deleteExperiment(id: String)

    @Transaction
    suspend fun remove(id: String) {
        deleteDays(id)
        deleteExperiment(id)
    }

    @Query("DELETE FROM app_settings WHERE `key` IN ('ai_latest_advice_json','ai_latest_advice_generated_at')")
    suspend fun clearAdvice()

    @Query("DELETE FROM journal_details") suspend fun clearJournal()
    @Query("DELETE FROM sleep_details") suspend fun clearSleep()
    @Query("DELETE FROM calm_sessions") suspend fun clearSessions()
    @Query("DELETE FROM experiment_days") suspend fun clearDays()
    @Query("DELETE FROM experiments") suspend fun clearExperiments()

    @Transaction
    suspend fun clear() {
        clearUsage()
        clearWalks()
        clearSteps()
        clearFocus()
        clearPlaces()
        clearMedia()
        clearJournal()
        clearSleep()
        clearSessions()
        clearDays()
        clearExperiments()
    }
}
