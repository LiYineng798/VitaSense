package org.wit.vitasense

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import kotlinx.coroutines.runBlocking
import org.wit.vitasense.data.repository.AiChatHealthContextBuilder
import org.wit.vitasense.data.importer.DemoImportProvider
import org.wit.vitasense.data.repository.DefaultAiAdviceRepository
import org.wit.vitasense.data.repository.DefaultAiChatRemoteDataSource
import org.wit.vitasense.data.repository.DefaultAiChatRepository
import org.wit.vitasense.data.repository.DefaultAuthRepository
import org.wit.vitasense.data.repository.DefaultCloudSyncRepository
import org.wit.vitasense.data.repository.DefaultFamilyRepository
import org.wit.vitasense.data.repository.DefaultHealthRepository
import org.wit.vitasense.data.repository.DefaultMoodRepository
import org.wit.vitasense.data.repository.DefaultSettingsRepository
import org.wit.vitasense.db.AppDatabase
import org.wit.vitasense.domain.DerivedContentSync
import org.wit.vitasense.domain.HealthRecomputeEngine
import org.wit.vitasense.repository.AiChatRepository
import org.wit.vitasense.repository.AiAdviceRepository
import org.wit.vitasense.repository.AuthRepository
import org.wit.vitasense.repository.CloudSyncRepository
import org.wit.vitasense.repository.FamilyRepository
import org.wit.vitasense.repository.HealthRepository
import org.wit.vitasense.repository.MoodRepository
import org.wit.vitasense.repository.SettingsRepository

class AppContainer(
    val context: Context,
) {
    private companion object {
        const val DEFAULT_AUTH_BASE_URL = BuildConfig.BACKEND_BASE_URL
        const val DEFAULT_AI_PROXY_BASE_URL = BuildConfig.BACKEND_BASE_URL
    }

    private val database: AppDatabase by lazy {
        Room.databaseBuilder(context, AppDatabase::class.java, "vitasense.db")
            .addMigrations(org.wit.vitasense.db.FeatureMigrations.MIGRATION_3_4, org.wit.vitasense.db.FeatureMigrations.MIGRATION_4_5, org.wit.vitasense.db.FeatureMigrations.MIGRATION_5_6, org.wit.vitasense.db.FeatureMigrations.MIGRATION_6_7, org.wit.vitasense.db.FeatureMigrations.MIGRATION_7_8)
            .build().also { org.wit.vitasense.widget.WidgetUpdates.observe(context, it) }
    }

    private val demoImportProvider: DemoImportProvider by lazy {
        DemoImportProvider()
    }

    private suspend fun resetActivities() = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
        org.wit.vitasense.mobile.MotionService.reset()
        org.wit.vitasense.mobile.FocusAlarm.cancel(context)
        context.getSharedPreferences("training", 0).edit().remove("best").apply()
    }

    private val recomputeEngine: HealthRecomputeEngine by lazy {
        HealthRecomputeEngine(
            heartRateDao = database.heartRateRawSampleDao(),
            sleepRecordDao = database.sleepRecordDao(),
            dailySummaryDao = database.dailySummaryDao(),
            riskAssessmentDao = database.riskAssessmentDao(),
        )
    }

    val derivedContentSync: DerivedContentSync by lazy {
        DerivedContentSync(
            appSettingDao = database.appSettingDao(),
            recompute = { database.withTransaction { recomputeEngine.recomputeAllDates() } },
        )
    }

    val settingsRepository: SettingsRepository by lazy {
        DefaultSettingsRepository(
            appSettingDao = database.appSettingDao(),
            cloudSyncRepositoryProvider = { cloudSyncRepository },
        )
            .also { repository ->
                runBlocking {
                    if (repository.getAuthBaseUrl().isBlank()) {
                        repository.setAuthBaseUrl(DEFAULT_AUTH_BASE_URL)
                    }
                }
            }
    }

    val authRepository: AuthRepository by lazy {
        DefaultAuthRepository(
            settingsRepository = settingsRepository,
            cloudSyncRepository = cloudSyncRepository,
        )
    }

    val cloudSyncRepository: CloudSyncRepository by lazy {
        DefaultCloudSyncRepository(
            resetActivities = ::resetActivities,
            baseUrl = DEFAULT_AUTH_BASE_URL,
            shareNotes = { privacy.enabled("cloudNotes") },
            settingsRepository = settingsRepository,
            database = database,
            moodRecordDao = database.moodRecordDao(),
            heartRateDao = database.heartRateRawSampleDao(),
            sleepRecordDao = database.sleepRecordDao(),
            dailySummaryDao = database.dailySummaryDao(),
            riskAssessmentDao = database.riskAssessmentDao(),
            importLogDao = database.importLogDao(),
            recomputeEngine = recomputeEngine,
        )
    }

    val privacy by lazy { org.wit.vitasense.data.repository.Privacy(context) }
    val daily by lazy { org.wit.vitasense.data.repository.DailyRepository(database, recomputeEngine, cloudSyncRepository) }

    val remindersRepository by lazy { org.wit.vitasense.data.repository.RemindersRepository(database) }
    val reminderScheduler by lazy { org.wit.vitasense.background.ReminderScheduler(context) }

    val familySafetyRepository by lazy {
        org.wit.vitasense.data.repository.FamilySafetyRepository(database, settingsRepository, familyRepository)
    }

    val weeklyReportsRepository by lazy { org.wit.vitasense.data.repository.WeeklyReportsRepository(healthInsightsRepository) }

    val healthInsightsRepository by lazy {
        org.wit.vitasense.data.repository.HealthInsightsRepository(database, settingsRepository,
            DefaultAiChatRemoteDataSource(proxyBaseUrl = DEFAULT_AI_PROXY_BASE_URL))
    }

    val aiAdviceRepository: AiAdviceRepository by lazy {
        DefaultAiAdviceRepository(proxyBaseUrl = DEFAULT_AI_PROXY_BASE_URL)
    }

    val aiChatRepository: AiChatRepository by lazy {
        DefaultAiChatRepository(
            sessionDao = database.aiChatSessionDao(),
            messageDao = database.aiChatMessageDao(),
            settingsRepository = settingsRepository,
            remoteDataSource = DefaultAiChatRemoteDataSource(proxyBaseUrl = DEFAULT_AI_PROXY_BASE_URL),
            healthContextBuilder =
                AiChatHealthContextBuilder(
                    healthRepository = healthRepository,
                    moodRepository = moodRepository,
                    allowed = privacy::enabled,
                ),
        )
    }

    val familyRepository: FamilyRepository by lazy {
        DefaultFamilyRepository(
            baseUrlProvider = { settingsRepository.getAuthBaseUrl().ifBlank { DEFAULT_AUTH_BASE_URL } },
            tokenProvider = { settingsRepository.getAuthToken() },
        )
    }

    val healthRepository: HealthRepository by lazy {
        DefaultHealthRepository(
            resetActivities = ::resetActivities,
            database = database,
            heartRateDao = database.heartRateRawSampleDao(),
            sleepRecordDao = database.sleepRecordDao(),
            dailySummaryDao = database.dailySummaryDao(),
            riskAssessmentDao = database.riskAssessmentDao(),
            moodRecordDao = database.moodRecordDao(),
            importLogDao = database.importLogDao(),
            demoImportProvider = demoImportProvider,
            recomputeEngine = recomputeEngine,
            cloudSyncRepositoryProvider = { cloudSyncRepository },
        )
    }

    val moodRepository: MoodRepository by lazy {
        DefaultMoodRepository(
            moodRecordDao = database.moodRecordDao(),
            cloudSyncRepositoryProvider = { cloudSyncRepository },
        )
    }
    suspend fun widgetSnapshot(): org.wit.vitasense.widget.WidgetSnapshot {
        val summary = database.dailySummaryDao().getAllSorted().lastOrNull { it.rmssd != null }
        val risk = database.riskAssessmentDao().getLatestOnce()?.takeIf { it.date == java.time.LocalDate.now().toString() }
        val sleep = database.sleepRecordDao().getAllActiveForSync().maxByOrNull { it.date }
        val mood = database.moodRecordDao().getAllForSync().filter { it.deletedAt == null }.maxWithOrNull(compareBy({ it.date }, { it.createdAt }))
        return org.wit.vitasense.widget.WidgetSnapshot(risk?.totalScore,sleep?.durationMinutes,summary?.rmssd,mood?.moodType,
            "Sleep ${sleep?.date ?: "—"}; HRV ${summary?.date ?: "—"}; mood ${mood?.date ?: "—"}")
    }
}
