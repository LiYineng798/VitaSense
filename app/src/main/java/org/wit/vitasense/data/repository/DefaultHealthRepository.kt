package org.wit.vitasense.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.wit.vitasense.data.importer.DemoImportProvider
import org.wit.vitasense.data.importer.ImportBundleParser
import org.wit.vitasense.db.AppDatabase
import org.wit.vitasense.db.dao.DailySummaryDao
import org.wit.vitasense.db.dao.HeartRateRawSampleDao
import org.wit.vitasense.db.dao.ImportLogDao
import org.wit.vitasense.db.dao.MoodRecordDao
import org.wit.vitasense.db.dao.RiskAssessmentDao
import org.wit.vitasense.db.dao.SleepRecordDao
import org.wit.vitasense.domain.HealthRecomputeEngine
import org.wit.vitasense.model.DemoBundleInfo
import org.wit.vitasense.repository.CloudSyncRepository
import org.wit.vitasense.repository.HealthRepository
import org.wit.vitasense.util.DateUtils

class DefaultHealthRepository(
    private val database: AppDatabase,
    private val heartRateDao: HeartRateRawSampleDao,
    private val sleepRecordDao: SleepRecordDao,
    private val dailySummaryDao: DailySummaryDao,
    private val riskAssessmentDao: RiskAssessmentDao,
    private val moodRecordDao: MoodRecordDao,
    private val importLogDao: ImportLogDao,
    private val demoImportProvider: DemoImportProvider,
    private val recomputeEngine: HealthRecomputeEngine,
    private val cloudSyncRepositoryProvider: (() -> CloudSyncRepository?)? = null,
    private val resetActivities: suspend () -> Unit = {},
) : HealthRepository {
    override fun observeLatestHeartRate() = heartRateDao.observeLatest()

    override fun observeLatestSummary() = dailySummaryDao.observeLatest()

    override fun observeLatestRisk() = riskAssessmentDao.observeLatest()

    override fun observeSummaries(days: Int): Flow<List<org.wit.vitasense.db.entity.DailyPhysiologySummaryEntity>> {
        return dailySummaryDao.observeLatest().map { latest ->
            val end = latest?.date ?: return@map emptyList()
            val start = DateUtils.parseDate(end).minusDays((days - 1).toLong()).toString()
            dailySummaryDao.getRange(start, end)
        }
    }

    override fun observeRisks(days: Int): Flow<List<org.wit.vitasense.db.entity.RiskAssessmentRecordEntity>> {
        return dailySummaryDao.observeLatest().map { latest ->
            val end = latest?.date ?: return@map emptyList()
            val start = DateUtils.parseDate(end).minusDays((days - 1).toLong()).toString()
            riskAssessmentDao.getRange(start, end)
        }
    }

    override suspend fun getAvailableDemoBundles(): List<DemoBundleInfo> = demoImportProvider.availableBundles()

    private val intake = HealthIntake(database, recomputeEngine)

    override suspend fun importDemoBundle(bundleId: String) =
        intake.save(ImportBundleParser.parse(demoImportProvider.rawBundle(bundleId)))

    override suspend fun importRawJson(raw: String, sourceName: String) =
        intake.save(org.wit.vitasense.data.importer.HealthFile.parse(raw))

    override suspend fun clearAllData() =
        withContext(Dispatchers.IO) {
            resetActivities()
            database.withTransaction {
                database.dailyDao().clear()
                database.dailyDao().clearAdvice()
                moodRecordDao.clear()
                riskAssessmentDao.clear()
                dailySummaryDao.clear()
                sleepRecordDao.clear()
                heartRateDao.clear()
                importLogDao.clear()
            }
        }
}
