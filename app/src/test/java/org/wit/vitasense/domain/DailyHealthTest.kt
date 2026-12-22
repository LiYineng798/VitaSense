package org.wit.vitasense.domain

import java.time.*
import org.junit.Assert.*
import org.junit.Test
import org.wit.vitasense.data.importer.HealthFile
import org.wit.vitasense.model.*

class DailyHealthTest {
    @Test fun nightlyRecordUsesWakeDateAndElapsedTime() {
        val day = LocalDate.parse("2025-03-09")
        val night = DailyHealth.night(day,LocalTime.of(23,0),LocalTime.of(7,0),ZoneId.of("America/New_York"))
        val data = DailyHealth.validate(ImportBundle("test","CSV","",emptyList(),listOf(night,night)))
        assertEquals(420,data.nights.single().durationMinutes)
        assertEquals(day.toString(),data.nights.single().date)
        assertEquals(1,data.skipped)
    }

    @Test fun invalidFutureAndDuplicateReadingsAreSkipped() {
        val data = DailyHealth.validate(HealthFile.parse("""
            timestamp,heartRate
            2025-01-01T08:00:00Z,70
            2025-01-01T08:00:00Z,71
            2025-01-02T08:00:00Z,0
            2099-01-01T08:00:00Z,67
        """.trimIndent()),Instant.parse("2026-01-01T00:00:00Z").toEpochMilli())
        assertEquals(70,data.pulses.single().heartRate)
        assertEquals(3,data.skipped)
    }

    @Test fun noSleepIsNotShortSleep() {
        assertFalse(RiskScorer.score(null,null,null,null,null,null,null).explanation.contains("short"))
    }
}
