package org.wit.vitasense.data.repository

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import org.wit.vitasense.db.*
import org.wit.vitasense.db.entity.MoodRecordEntity
import org.wit.vitasense.domain.HealthRecomputeEngine
import org.wit.vitasense.model.MoodType
import org.wit.vitasense.model.SyncReason
import org.wit.vitasense.repository.CloudSyncRepository

class Privacy(context: Context) {
    private val options = context.getSharedPreferences("privacy", Context.MODE_PRIVATE)
    fun enabled(key: String) = options.getBoolean(key, false)
    fun set(key: String, value: Boolean) = options.edit().putBoolean(key, value).apply()
}

class DailyRepository(
    private val db: AppDatabase,
    engine: HealthRecomputeEngine,
    private val sync: CloudSyncRepository,
) {
    val intake = HealthIntake(db, engine)
    val local = db.dailyDao()
    suspend fun nights() = db.sleepRecordDao().getAllActiveForSync().filterNot { it.sourceBatchId.startsWith("demo-") }
    suspend fun moods() = db.moodRecordDao().observeFiltered(null, null, null).first()
    suspend fun summary(date: String) = db.dailySummaryDao().getByDate(date)
    suspend fun logs() = db.importLogDao().recent()
    suspend fun latest() = db.dailySummaryDao().getLatestOnce()
    suspend fun pulse() = db.heartRateRawSampleDao().getLatestOnce()
    suspend fun demo() = pulse()?.sourceBatchId?.startsWith("demo-") == true
    suspend fun coverage(start: String, end: String) = db.dailySummaryDao().getRange(start, end)

    suspend fun journal(old: MoodRecordEntity?, date: String, mood: MoodType, note: String, intensity: Int, tags: String,
        media: List<Media>? = null, place: Place? = null) {
        val group = mood.group.name.lowercase()
        val record = old ?: MoodRecordEntity(date = date, moodType = mood.name, moodGroup = group, note = null)
        db.withTransaction {
            if (old != null) check(db.moodRecordDao().getByCloudId(old.cloudId) == old)
            db.moodRecordDao().insert(record.copy(moodType = mood.name, moodGroup = group,
                note = note.trim().ifBlank { null }, updatedAt = System.currentTimeMillis()))
            local.save(JournalDetail(record.cloudId, intensity, tags))
            if (media != null) {
                local.removeMedia(record.cloudId)
                media.forEach { local.attach(Media(record.cloudId, it.id, it.kind, it.bytes)) }
                local.removePlace(record.cloudId)
                if (place != null) local.save(place.copy(cloudId = record.cloudId))
            }
        }
        sync.pushLocalSnapshot(SyncReason.MOOD_CHANGED)
    }
}
