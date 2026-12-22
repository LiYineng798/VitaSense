package org.wit.vitasense.data.importer

import android.content.Context
import android.health.connect.*
import android.health.connect.datatypes.*
import android.health.connect.datatypes.Record
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import java.time.*
import java.util.UUID
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import org.wit.vitasense.model.*

@RequiresApi(34)
class HealthConnectReader(private val context: Context) {
    private val manager = requireNotNull(context.getSystemService(HealthConnectManager::class.java))
    private val now = Instant.now()
    private val range = TimeInstantRangeFilter.Builder().setStartTime(now.minus(Duration.ofDays(7))).setEndTime(now).build()

    private suspend fun <T: Record> read(type: Class<T>, consume: (T) -> Unit) {
        var token = -1L
        do {
            val request = ReadRecordsRequestUsingFilters.Builder(type).setTimeRangeFilter(range)
                .apply { if (token != -1L) setPageToken(token) }.build()
            val page = suspendCancellableCoroutine { continuation ->
                manager.readRecords(request, context.mainExecutor,
                    object : OutcomeReceiver<ReadRecordsResponse<T>, HealthConnectException> {
                        override fun onResult(result: ReadRecordsResponse<T>) = continuation.resume(result)
                        override fun onError(error: HealthConnectException) = continuation.resumeWithException(error)
                    })
            }
            page.records.forEach(consume)
            token = page.nextPageToken
        } while (token != -1L)
    }

    suspend fun load(heart: Boolean, sleep: Boolean): ImportBundle {
        val samples = mutableMapOf<Long, ImportHeartRateSample>()
        val nights = mutableListOf<ImportSleepRecord>()
        if (heart) read(HeartRateRecord::class.java) { record ->
            record.samples.forEach {
                samples.putIfAbsent(it.time.epochSecond / 60, ImportHeartRateSample(it.time.toString(), it.beatsPerMinute.toInt()))
            }
        }
        if (sleep) read(SleepSessionRecord::class.java) {
            val end = it.endTime.atZone(ZoneId.systemDefault()).toOffsetDateTime()
            nights += ImportSleepRecord(end.toLocalDate().toString(), it.startTime.toString(), end.toString())
        }
        return ImportBundle("connect-" + UUID.randomUUID(), "Health Connect", now.toString(), samples.values.toList(), nights)
    }
}
