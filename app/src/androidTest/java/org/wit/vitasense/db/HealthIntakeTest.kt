package org.wit.vitasense.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.wit.vitasense.data.importer.*
import org.wit.vitasense.data.repository.HealthIntake
import org.wit.vitasense.domain.HealthRecomputeEngine
import org.wit.vitasense.model.*

@RunWith(AndroidJUnit4::class)
class HealthIntakeTest {
    @Test fun personalReadingsSurviveDemoAndDuplicateImports() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),AppDatabase::class.java).build()
        try {
            val repo = HealthIntake(db,HealthRecomputeEngine(db.heartRateRawSampleDao(), db.sleepRecordDao(),
                db.dailySummaryDao(), db.riskAssessmentDao()))
            val demo = ImportBundleParser.parse(DemoImportProvider().rawBundle("normal"))
            assertTrue(repo.save(demo).insertedCount > 0)
            assertNotNull(db.riskAssessmentDao().getLatestOnce())
            val pulse = ImportHeartRateSample("2025-01-01T08:00:00Z",72)
            assertEquals(1,repo.manual(pulse).insertedCount)
            assertEquals(0,repo.manual(pulse).insertedCount)
            assertNull(db.riskAssessmentDao().getLatestOnce())
            assertEquals(ImportStatus.FAILED,repo.save(demo).status)
            assertEquals(72,db.heartRateRawSampleDao().getAllForSync().single().heartRate)
            val night = ImportSleepRecord("2025-01-02","2025-01-01T23:00:00Z","2025-01-02T07:00:00Z")
            repo.manual(night=night, quality=4)
            val old = db.sleepRecordDao().getByDate(night.date)!!
            repo.manual(night=night.copy(endAt="2025-01-02T06:00:00Z"),edit=old.cloudId,quality=3)
            assertEquals(420,db.dailySummaryDao().getByDate(night.date)?.sleepDurationMinutes)
            assertEquals(3,db.dailyDao().sleep().single().quality)
        } finally { db.close() }
    }
}
