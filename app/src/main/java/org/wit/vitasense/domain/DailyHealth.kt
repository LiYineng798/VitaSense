package org.wit.vitasense.domain

import java.time.*
import org.wit.vitasense.db.entity.*
import org.wit.vitasense.model.*
import org.wit.vitasense.util.DateUtils

data class Readings(
    val pulses: List<HeartRateRawSampleEntity>,
    val nights: List<SleepRecordEntity>,
    val skipped: Int,
)

object DailyHealth {
    fun duration(minutes: Int) = if (minutes % 60 == 0) "${minutes / 60}h" else "${minutes / 60}h ${minutes % 60}m"

    fun night(date: LocalDate, bed: LocalTime, wake: LocalTime, zone: ZoneId = ZoneId.systemDefault()): ImportSleepRecord {
        val start = (if (bed >= wake) date.minusDays(1) else date).atTime(bed).atZone(zone)
        val end = date.atTime(wake).atZone(zone)
        require(start.toLocalTime() == bed && end.toLocalTime() == wake)
        return ImportSleepRecord(date.toString(), start.toOffsetDateTime().toString(), end.toOffsetDateTime().toString())
    }

    fun validate(bundle: ImportBundle, now: Long = System.currentTimeMillis()): Readings {
        val pulses = bundle.heartRateSamples.mapNotNull { sample ->
            val time = runCatching { DateUtils.parseOffsetDateTime(sample.timestamp) }.getOrNull()
            if (time == null || time !in 1..now || sample.heartRate !in 35..220) null
            else HeartRateRawSampleEntity(sampleTimestamp = time, date = DateUtils.formatDate(time),
                heartRate = sample.heartRate, sourceBatchId = bundle.batchId)
        }.distinctBy { it.sampleTimestamp }.sortedBy { it.sampleTimestamp }
        val nights = bundle.sleepRecords.mapNotNull { row ->
            runCatching {
                val start = DateUtils.parseOffsetDateTime(row.startAt)
                val end = DateUtils.parseOffsetDateTime(row.endAt)
                require(start in 1 until end && end <= now && end - start in 3600000L..54000000L)
                require(OffsetDateTime.parse(row.endAt).toLocalDate().toString() == row.date)
                SleepRecordEntity(date = row.date, startAt = start, endAt = end,
                    durationMinutes = ((end - start) / 60000).toInt(), sourceBatchId = bundle.batchId)
            }.getOrNull()
        }.sortedByDescending { it.durationMinutes }.distinctBy { it.date }
        return Readings(pulses, nights, bundle.sleepRecords.size + bundle.heartRateSamples.size - pulses.size - nights.size)
    }

    fun compare(dates: Set<String>, nights: List<SleepRecordEntity>, moods: List<MoodRecordEntity>): String {
        val sleep = nights.filter { it.date in dates }.map { it.durationMinutes }
        val mood = moods.filter { it.date in dates && it.deletedAt == null }.groupBy { it.date }.values
            .map { day -> day.count { it.moodGroup.equals("positive", true) }.toDouble() / day.size }
        val hours = if (sleep.isEmpty()) "—" else duration(sleep.average().toInt())
        val positive = if (mood.isEmpty()) "—" else "${(100 * mood.average()).toInt()}%"
        return "Sleep  $hours  ·  ${sleep.size} ${if (sleep.size == 1) "night" else "nights"}\nPositive mood  $positive  ·  ${mood.size} ${if (mood.size == 1) "day" else "days"}"
    }
}
