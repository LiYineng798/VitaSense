package org.wit.vitasense.ui.daily

import android.os.Bundle
import android.view.Gravity
import android.widget.*
import java.time.*
import java.time.format.DateTimeFormatter
import org.wit.vitasense.R
import org.wit.vitasense.db.JournalDetail
import org.wit.vitasense.db.entity.MoodRecordEntity
import org.wit.vitasense.domain.DailyHealth
import org.wit.vitasense.model.MoodType

class JournalFragment : DailyScreen("Journal") {
    private var day = LocalDate.now()
    private var details = emptyMap<String, JournalDetail>()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        (state?.getString("date") ?: arguments?.getString("date"))?.let { day = LocalDate.parse(it) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("date", day.toString())
    }

    override suspend fun render(root: LinearLayout) {
        val month = YearMonth.from(day)
        val moods = repo.moods().filter { it.date.startsWith(month.toString()) }
        details = repo.local.journal().associateBy { it.cloudId }
        val byDay = moods.groupBy { it.date }
        val today = LocalDate.now()
        root.box(inset = 10).apply {
            line().apply {
                fun arrow(step: Long) {
                    val enabled = step < 0 || YearMonth.from(today) > month
                    label(if (!enabled) "" else if (step < 0) "‹" else "›",26,accent).apply {
                        layoutParams = LinearLayout.LayoutParams(ctx.dp(44),ctx.dp(48))
                        gravity = Gravity.CENTER
                        contentDescription = if (step < 0) "Previous month" else "Next month"
                        if (enabled) setOnClickListener { day = month.plusMonths(step).atDay(1); refresh() }
                    }
                }
                arrow(-1)
                label(day.format(DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.ENGLISH)),18,ink,true).apply {
                    gravity = Gravity.CENTER
                    setOnClickListener { ctx.pick(day) { day = it; refresh() } }
                }
                arrow(1)
            }
            line().apply { "MTWTFSS".forEach { label(it.toString(),13,muted).gravity = Gravity.CENTER } }
            val offset = month.atDay(1).dayOfWeek.value - 1
            repeat((offset + month.lengthOfMonth() + 6) / 7) { row ->
                line().apply {
                    repeat(7) { col ->
                        val num = row * 7 + col - offset + 1
                        if (num !in 1..month.lengthOfMonth()) label("")
                        else {
                            val date = month.atDay(num)
                            val entry = byDay[date.toString()]?.firstOrNull()
                            val selected = date == day
                            val symbol = when (entry?.moodGroup?.lowercase()) {
                                "positive" -> " •"
                                "negative" -> " ◦"
                                else -> ""
                            }
                            label("$num$symbol",14, if (entry != null) accent else ink, entry != null || selected).apply {
                                gravity = Gravity.CENTER
                                minHeight = ctx.dp(42)
                                if (selected) round(soft,14)
                                if (date > today) alpha = 0.32f else {
                                    isFocusable = true
                                    contentDescription = "$date ${entry?.moodType.orEmpty()}"
                                    setOnClickListener { day = date; refresh() }
                                }
                            }
                        }
                    }
                }
            }
        }
        val summary = if (repo.demo()) null else repo.summary(day.toString())
        root.box().apply {
            row(day.format(DateTimeFormatter.ofPattern("EEEE, MMM d", java.util.Locale.ENGLISH)), "+ Entry") { edit(null) }
            val stats = listOfNotNull(summary?.sleepDurationMinutes?.let { DailyHealth.duration(it) + " sleep" },
                summary?.avgHeartRate?.let { "${it.toInt()} bpm" })
            if (stats.isNotEmpty()) label(stats.joinToString("   ·   "),14,muted)
            byDay[day.toString()].orEmpty().forEach { item ->
                val detail = details[item.cloudId]
                val mood = item.moodType.lowercase().replaceFirstChar { it.uppercase() }
                row(mood + (detail?.let { "  ${it.intensity}/10" } ?: ""), "Edit") { edit(item) }
                detail?.tags?.takeIf { it.isNotBlank() }?.let { label(it,14,accent) }
                item.note?.let { label(it) }
            }
        }
        val factors = moods.flatMap { item ->
            details[item.cloudId]?.tags.orEmpty().split(", ").filter { it.isNotBlank() }.map { it to item }
        }.groupBy({ it.first }, { it.second })
        if (factors.isNotEmpty()) root.box().apply {
            label("This month",17,ink,true)
            factors.entries.sortedByDescending { it.value.size }.forEach { (name, records) ->
                val positive = records.count { it.moodGroup.equals("positive",true) }
                row(name,"$positive / ${records.size} positive")
            }
        }
        root.box().row("Calm space") { go(R.id.calmFragment) }
    }

    private fun edit(old: MoodRecordEntity?) {
        val detail = details[old?.cloudId]
        val fields = ctx.column()
        val types = MoodType.entries
        val mood = fields.options(types.map { it.displayName }, listOf(types.firstOrNull { it.name == old?.moodType }?.displayName ?: "Calm"))
        val note = fields.input("Note", old?.note.orEmpty(),2)
        val intensity = fields.scale("Intensity", detail?.intensity ?: 5)
        val tags = fields.options(listOf("Work","Study","Family","Friends","Sleep","Exercise","Weather","Health"),
            detail?.tags?.split(", ").orEmpty(),false)
        form(day.toString(),fields) {
            val type = types.first { it.displayName == mood().first() }
            save { repo.journal(old, day.toString(), type, note.text.toString(), intensity.progress, tags().joinToString(", ")) }
            true
        }
    }
}
