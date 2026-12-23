package org.wit.vitasense.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.wit.vitasense.db.*
import org.wit.vitasense.db.entity.ImportLogEntity
import org.wit.vitasense.domain.*
import org.wit.vitasense.model.*
import java.util.UUID

internal suspend fun AppDatabase.clearSamples() {
    heartRateRawSampleDao().clearDemo()
    sleepRecordDao().clearDemo()
    importLogDao().clearDemo()
}

class HealthIntake(private val db: AppDatabase, private val engine: HealthRecomputeEngine) {
    suspend fun save(bundle: ImportBundle, edit: String? = null, quality: Int = 0, routine: String = "") =
        withContext(Dispatchers.IO) {
            val data = DailyHealth.validate(bundle)
            val count = data.nights.size + data.pulses.size + data.skipped
            fun failure(reason: String) = ImportOperationResult(ImportStatus.FAILED, reason, count, 0, 0, data.skipped)
            db.withTransaction {
                val hr = db.heartRateRawSampleDao()
                val sleep = db.sleepRecordDao()
                val demo = bundle.batchId.startsWith("demo-")
                if (data.pulses.isEmpty() && data.nights.isEmpty()) return@withTransaction failure("No valid readings. Check times and dates.")
                if (demo && (hr.hasPersonal() || sleep.getAllActiveForSync().any { !it.sourceBatchId.startsWith("demo-") })) {
                    return@withTransaction failure("Sample unavailable while personal readings are stored.")
                }
                if (!demo && db.importLogDao().getByBatchId(bundle.batchId) != null) return@withTransaction failure("Already imported.")
                db.clearSamples()
                val known = if (data.pulses.isEmpty()) emptySet() else
                    hr.timestamps(data.pulses.first().sampleTimestamp, data.pulses.last().sampleTimestamp).toSet()
                var added = hr.insertAll(data.pulses.filterNot { it.sampleTimestamp in known }).count { it != -1L }
                for (night in data.nights) {
                    val old = sleep.getAnyByDate(night.date)
                    if (old != null && old.cloudId != edit) continue
                    val saved = night.copy(id = old?.id ?: 0L, cloudId = old?.cloudId ?: night.cloudId, updatedAt = System.currentTimeMillis())
                    sleep.insert(saved)
                    if (quality > 0) db.dailyDao().save(SleepDetail(saved.cloudId, quality, routine))
                    added++
                }
                if (added == 0) return@withTransaction failure("Already recorded.")
                db.dailyDao().clearAdvice()
                engine.recomputeAllDates()
                val duplicates = count - added - data.skipped
                val status = if (added == count) ImportStatus.SUCCESS else ImportStatus.PARTIAL_FAILED
                val message = if (added == count) "Saved $added" else "Saved $added · Skipped ${count - added}"
                db.importLogDao().insert(ImportLogEntity(batchId = bundle.batchId, sourceType = bundle.sourceType,
                    sourceName = bundle.sourceType, status = status.name.lowercase(), message = message, rawCount = count,
                    insertedCount = added, duplicateCount = duplicates, invalidCount = data.skipped, checksum = bundle.batchId))
                ImportOperationResult(status, message, count, added, duplicates, data.skipped)
            }
        }

    suspend fun manual(pulse: ImportHeartRateSample? = null, night: ImportSleepRecord? = null,
                       edit: String? = null, quality: Int = 0, routine: String = "") =
        save(ImportBundle("manual-" + UUID.randomUUID(), "Manual", "", listOfNotNull(pulse), listOfNotNull(night)), edit, quality, routine)
}
