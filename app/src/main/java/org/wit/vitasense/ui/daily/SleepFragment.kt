package org.wit.vitasense.ui.daily

import android.widget.*
import java.time.*
import java.time.format.DateTimeFormatter
import org.wit.vitasense.db.SleepDetail
import org.wit.vitasense.db.entity.SleepRecordEntity
import org.wit.vitasense.domain.DailyHealth
import org.wit.vitasense.domain.DailyHealth.duration

class SleepFragment : DailyScreen("Sleep") {
    private fun local(time: Long) = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalTime().withSecond(0).withNano(0)
    private val nights = mutableMapOf<String, SleepRecordEntity>()
    private var details = emptyMap<String, SleepDetail>()

    override suspend fun render(root: LinearLayout) {
        nights.clear()
        nights.putAll(repo.nights().associateBy { it.date })
        details = repo.local.sleep().associateBy { it.cloudId }
        val today = LocalDate.now()
        val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
        val times = week.mapNotNull { nights[it.toString()]?.durationMinutes }
        root.box(soft).apply {
            label("7-day average",15,accent,true)
            label(if (times.isEmpty()) "—" else duration(times.average().toInt()),32,ink,true)
            val bars = line().apply { gravity = android.view.Gravity.BOTTOM }
            week.forEach { date ->
                val minutes = nights[date.toString()]?.durationMinutes
                val col = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = android.view.Gravity.CENTER
                    contentDescription = "$date · ${minutes?.let(::duration) ?: "Add"}"
                    isFocusable = true
                    setOnClickListener { edit(date) }
                }
                bars.addView(col, LinearLayout.LayoutParams(0,-2,1f))
                col.addView(android.view.View(ctx).apply { round(if (minutes == null) surface else accent, 8) },
                    ctx.dp(14), ctx.dp(minutes?.let { it / 7 } ?: 4))
                col.label(date.format(DateTimeFormatter.ofPattern("EEEEE", java.util.Locale.ENGLISH)),13,muted).gravity = android.view.Gravity.CENTER
            }
        }
        root.button("Log sleep") { ctx.pick(today, ::edit) }
        val recent = nights.values.sortedByDescending { it.date }.take(30)
        if (recent.isEmpty()) return
        root.box().apply {
            recent.forEach { n ->
                val d = details[n.cloudId]
                val date = LocalDate.parse(n.date)
                val info = listOfNotNull("${local(n.startAt)} – ${local(n.endAt)}",
                    d?.let { "${it.quality}/5" },d?.routine?.ifBlank { null }).joinToString("  ·  ")
                val group = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    val p = ctx.dp(6)
                    setPadding(0,p,0,p)
                    isFocusable = true
                    setOnClickListener { edit(date) }
                }
                addView(group, -1,-2)
                group.line().apply {
                    label(date.format(DateTimeFormatter.ofPattern("MMM d, EEE", java.util.Locale.ENGLISH)),16,ink,true)
                    label(duration(n.durationMinutes) + "  ›",16,accent).gravity = android.view.Gravity.END
                }
                group.label(info,14,muted)
            }
        }
    }

    private fun edit(date: LocalDate) {
        val old = nights[date.toString()]
        val detail = details[old?.cloudId]
        val fields = ctx.column()
        val bed = fields.time("Bedtime", old?.let { local(it.startAt) } ?: LocalTime.of(23,0))
        val wake = fields.time("Wake time", old?.let { local(it.endAt) } ?: LocalTime.of(7,0))
        val quality = fields.scale("Quality", detail?.quality ?: 3,5)
        val routine = fields.options(listOf("Reading","Screens","Music","Caffeine","Exercise"),
            detail?.routine?.split(", ").orEmpty(),false)
        form("Wake date · $date", fields, if (old == null) "Save" else "Update") {
            val night = runCatching { DailyHealth.night(date,bed(),wake()) }.getOrNull()
            if (night == null || OffsetDateTime.parse(night.endAt).toInstant().isAfter(Instant.now())) {
                message("Check wake time"); false
            } else if (Duration.between(OffsetDateTime.parse(night.startAt),OffsetDateTime.parse(night.endAt)).toMinutes() !in 60..900) {
                message("Choose 1–15 hours"); false
            } else {
                save { message(repo.intake.manual(night = night, edit = old?.cloudId, quality = quality.progress,
                    routine = routine().joinToString(", ")).message) }
                true
            }
        }
    }
}
