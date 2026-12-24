package org.wit.vitasense.domain

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.wit.vitasense.db.*
import org.wit.vitasense.db.entity.MoodRecordEntity
import org.wit.vitasense.mobile.*
import org.wit.vitasense.ui.daily.NumberGrid

@RunWith(AndroidJUnit4::class)
class MobileFlowTest {
    @Test fun trainingCountsMistakesAndFreezesAtSixteen() {
        val grid = NumberGrid()
        assertEquals((1..16).toList(), grid.order.sorted())
        assertTrue(grid.tap(1, 500))
        assertFalse(grid.tap(3, 600))
        assertEquals(1, grid.errors)
        assertEquals(2, grid.next)
        for (n in 2..16) assertTrue(grid.tap(n, n * 500L))
        assertTrue(grid.finished)
        assertEquals(7500L, grid.elapsed(9000))
        grid.restart()
        assertEquals(0L, grid.elapsed(10000))
        assertEquals(0, grid.errors)
    }

    @Test fun focusPauseAndSleepBoundary() {
        val b = FocusBlock(100,"Read",9000).stop(1100,false)
        assertEquals(1000L,b.elapsed(5000))
        assertEquals(1,b.pauses)
        assertEquals(9000L,b.copy(runningSince=5000).stop(16000,true).spent)
        val usage = Usage(listOf(Span(0,1800000),Span(3700000,6000000)), emptyMap(), emptyList(),0)
        assertNull(usage.before(1800000))
        assertEquals(30,usage.before(3600000))
        assertEquals(28,usage.before(3720000))
        val peaks = StepPeaks()
        assertTrue(peaks.sample(0,13f))
        assertFalse(peaks.sample(320,13f))
        assertFalse(peaks.sample(350,9f))
        assertTrue(peaks.sample(500,12f))
    }

    @Test fun journalAndActivityDeletion() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),AppDatabase::class.java).build()
        try {
            val local=db.dailyDao()
            val entry=MoodRecordEntity(date="2026-12-01",moodType="CALM",moodGroup="positive",note=null)
            val id=db.moodRecordDao().insert(entry)
            local.save(Place(entry.cloudId,1.0,2.0))
            local.attach(Media(entry.cloudId,"a","photo",byteArrayOf(1,2,3)))
            assertEquals(1,local.media(entry.cloudId).size)
            db.moodRecordDao().markDeleted(id,123)
            assertTrue(local.media(entry.cloudId).isEmpty())
            assertTrue(local.places().isEmpty())
            local.begin(Walk(1,"Walk","Calm"))
            local.append(Fix(1,2,3.0,4.0,true))
            local.deleteWalk(1)
            assertTrue(local.route(1).isEmpty())
        } finally { db.close() }
    }
}
