package org.wit.vitasense.ui.daily

import android.os.Build
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.lifecycle.lifecycleScope
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*
import org.wit.vitasense.R
import org.wit.vitasense.data.importer.*
import org.wit.vitasense.domain.DailyHealth
import org.wit.vitasense.model.*

class HealthDataFragment : DailyScreen("Health data") {
    private val heart = "android.permission.health.READ_HEART_RATE"
    private val sleep = "android.permission.health.READ_SLEEP"
    private val request = registerForActivityResult(RequestMultiplePermissions()) { grants ->
        val application = ctx.applicationContext
        if (Build.VERSION.SDK_INT >= 34 && grants.values.any { it }) load {
            HealthConnectReader(application).load(grants[heart] == true, grants[sleep] == true)
        } else message("Health access unavailable")
    }
    private val file = registerForActivityResult(OpenDocument()) { uri ->
        if (uri != null) {
            val resolver = ctx.contentResolver
            load {
                val data = requireNotNull(resolver.openInputStream(uri)).use { stream ->
                    val buffer = ByteArray(4096)
                    val out = java.io.ByteArrayOutputStream()
                    while (true) {
                        val n = stream.read(buffer)
                        if (n < 0) break
                        require(out.size() + n <= 4_000_000)
                        out.write(buffer,0,n)
                    }
                    out.toString("UTF-8")
                }
                HealthFile.parse(data)
            }
        }
    }

    private fun load(read: suspend () -> ImportBundle) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val (bundle, data) = withContext(Dispatchers.IO) {
                    val bundle = read()
                    bundle to DailyHealth.validate(bundle)
                }
                if (data.nights.isEmpty() && data.pulses.isEmpty()) return@launch message("No valid readings")
                val preview = ctx.column()
                if (data.pulses.isNotEmpty()) preview.row("Heart rate", data.pulses.size.toString())
                if (data.nights.isNotEmpty()) preview.row("Sleep", data.nights.size.toString())
                if (data.skipped > 0) preview.row("Skipped", data.skipped.toString())
                preview.label(if (bundle.batchId.startsWith("connect-")) "Local · One reading per minute" else "Existing readings are kept.", 14, muted)
                form(bundle.sourceType, preview, "Import") {
                    save { message(repo.intake.save(bundle).message) }
                    true
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message("Cannot read data. Check access or file format.") }
        }
    }

    override suspend fun render(root: LinearLayout) {
        val now = LocalDate.now()
        val week = repo.coverage(now.minusDays(6).toString(), now.toString())
        val pulse = repo.pulse()
        val latest = repo.latest()
        root.box(soft).apply {
            label(if (repo.demo()) "Sample data" else "Reading coverage", 15, accent, true)
            label("${week.size} / 7 days", 32, ink, true)
            line().apply {
                repeat(7) { index ->
                    val day = now.minusDays(6L - index)
                    val present = week.any { it.date == day.toString() }
                    label(day.format(DateTimeFormatter.ofPattern("EEEEE", java.util.Locale.ENGLISH)), 14, if (present) ink else muted, present).apply {
                        gravity = android.view.Gravity.CENTER
                        if (present) round(surface, 12)
                    }
                }
            }
            if (latest != null) label("Latest   ${latest.date}",14,muted)
        }
        root.box().apply {
            row("Heart rate", if (pulse == null) "Add  +" else "${pulse.heartRate} bpm   +") { addPulse() }
            row("Sleep") { go(R.id.sleepFragment) }
            row("Estimated HRV", latest?.rmssd?.let { "%.1f ms".format(it) } ?: "—")
            row("Assessment") { go(R.id.assessmentFragment) }
        }
        root.box().apply {
            if (Build.VERSION.SDK_INT >= 34 && ctx.getSystemService(android.content.Context.HEALTHCONNECT_SERVICE) != null)
                row("Health Connect", "7 days  ›") { request.launch(arrayOf(heart,sleep)) }
            row("Import file", "CSV / JSON  ›") { file.launch(arrayOf("*/*")) }
            row("File format") {
                form("File format", ctx.column().apply {
                    label("CSV · up to 4 MB",16,ink,true)
                    label("timestamp,heartRate\n2026-01-01T08:00:00Z,72\n\ndate,startAt,endAt\n2026-01-02,2026-01-01T23:00:00Z,2026-01-02T07:00:00Z",14).setTextIsSelectable(true)
                    label("JSON · VitaSense bundle",16,ink,true)
                    label("batchId, generatedAt, sourceType, heartRateSamples, sleepRecords",14)
                }, "Choose file") { file.launch(arrayOf("*/*")); true }
            }
        }
        val logs = repo.logs()
        if (logs.isNotEmpty()) root.box().apply {
            label("Recent imports",17,ink,true)
            logs.forEach {
                val date = Instant.ofEpochMilli(it.importedAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, HH:mm", java.util.Locale.ENGLISH))
                row(if (it.sourceType == "mock_json") "Sample" else it.sourceType, "$date   ·   ${it.insertedCount}")
            }
        }
    }

    private fun addPulse() {
        val box = ctx.column()
        var day = LocalDate.now()
        lateinit var value: android.widget.TextView
        value = box.row("Date", day.toString()) {
            ctx.pick(day) { day = it; value.text = it.toString() }
        }.getChildAt(1) as android.widget.TextView
        val time = box.time("Time", LocalTime.now())
        val bpm = box.input("Heart rate · bpm")
        bpm.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        form("Heart rate", box) {
            val n = bpm.text.toString().toIntOrNull()
            val at = day.atTime(time()).atZone(ZoneId.systemDefault())
            if (n == null || n !in 35..220) { bpm.error = "35–220 bpm"; false }
            else if (at.toInstant().isAfter(Instant.now())) { message("Choose a past time"); false }
            else {
                save { message(repo.intake.manual(pulse = ImportHeartRateSample(at.toOffsetDateTime().toString(), n)).message) }
                true
            }
        }
    }
}
