package org.wit.vitasense.data.importer

import java.time.*
import org.wit.vitasense.model.*
import org.wit.vitasense.util.DateUtils

object HealthFile {
    fun parse(text: String): ImportBundle {
        val raw = text.trim().removePrefix("\uFEFF").trim()
        val key = "file-" + DateUtils.checksum(raw)
        if (raw.startsWith("{")) return ImportBundleParser.parse(raw).copy(batchId = key, sourceType = "JSON")
        val lines = raw.lineSequence().filter { it.isNotBlank() }.iterator()
        fun String.fields() = split(',').map { it.trim().trim('"') }
        val header = lines.next().fields().map { it.lowercase() }
        val pulses = mutableListOf<ImportHeartRateSample>()
        val sleep = mutableListOf<ImportSleepRecord>()
        for (line in lines) {
            val fields = line.fields()
            require(fields.size == header.size)
            val row = header.zip(fields).toMap()
            if (!row["timestamp"].isNullOrBlank()) pulses.add(ImportHeartRateSample(row.getValue("timestamp"), row.getValue("heartrate").toInt()))
            else sleep.add(ImportSleepRecord(row.getValue("date"), row.getValue("startat"), row.getValue("endat")))
        }
        return ImportBundle(key, "CSV", Instant.now().toString(), pulses, sleep)
    }
}
