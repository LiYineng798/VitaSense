package org.wit.vitasense.ui.daily

import android.widget.LinearLayout
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.wit.vitasense.db.*
import org.wit.vitasense.domain.DailyHealth

class ExperimentsFragment : DailyScreen("Experiments") {
    override suspend fun render(root: LinearLayout) {
        val list = repo.local.experiments()
        val today = LocalDate.now()
        val moods = repo.moods()
        val sleep = repo.nights()
        if (list.isEmpty()) {
            root.box().apply {
                label("Habits",18,ink,true)
                listOf("Read before bed","Take a walk","No screens after 10").forEach { name ->
                    row(name) { create(name) }
                }
            }
        }
        root.button("New experiment") { create("") }
        for (test in list) {
            val start = LocalDate.parse(test.start)
            val n = (ChronoUnit.DAYS.between(start,today).toInt() + 1).coerceIn(0,test.days)
            val schedule = (0 until test.days).map { start.plusDays(it.toLong()).toString() }
            val dates = schedule.take(n)
            val days = repo.local.days(test.id).associateBy { it.date }
            val done = days.values.filter { it.completed }.map { it.date }.toSet()
            val skipped = days.values.filterNot { it.completed }.map { it.date }.toSet()
            val previous = (1..test.days).map { start.minusDays(it.toLong()).toString() }.toSet()
            root.box(soft).apply {
                label(test.name,22,ink,true)
                label("${test.start}   ·   ${done.size} / ${test.days} completed",14,muted)
                schedule.chunked(7).forEach { week ->
                    line().apply {
                        week.forEach { date ->
                            val value = days[date]?.completed
                            val symbol = when (value) { true -> "✓"; false -> "–"; null -> LocalDate.parse(date).dayOfMonth.toString() }
                            label(symbol,17,accent,true).apply {
                                minHeight = ctx.dp(46)
                                gravity = android.view.Gravity.CENTER
                                if (value == true) round(surface)
                                contentDescription = "$date ${when(value) {true -> "done"; false -> "skipped"; null -> "unmarked"}}"
                                if (date in dates) setOnClickListener { mark(test,date) } else alpha = 0.4f
                            }
                        }
                        repeat(7-week.size) { label("") }
                    }
                }
                if (today.toString() in dates) row("Today", when (days[today.toString()]?.completed) {
                    true -> "Done  ›"; false -> "Skipped  ›"; null -> "Check in  ›"
                }) { mark(test,today.toString()) }
            }
            root.box().apply {
                fun period(title: String, range: Set<String>) {
                    label(title,16,ink,true)
                    label(DailyHealth.compare(range,sleep,moods),14,muted)
                }
                period("Previous ${test.days} days", previous)
                period("During",dates.toSet())
                if (done.isNotEmpty() && skipped.isNotEmpty()) {
                    period("Completed days",done)
                    period("Skipped days",skipped)
                }
                row("Delete experiment", "›") {
                    form("Delete ${test.name}?",ctx.column(),"Delete") {
                        save { repo.local.remove(test.id) }
                        true
                    }
                }
            }
        }
    }

    private fun mark(test: Experiment,date: String) {
        val fields = ctx.column()
        val choice = fields.options(listOf("Done","Skipped"),listOf("Done"))
        form(date,fields) {
            save { repo.local.save(ExperimentDay(test.id,date,choice().first() == "Done")) }
            true
        }
    }

    private fun create(name: String) {
        val fields = ctx.column()
        val input = fields.input("Habit",name)
        val period = fields.options(listOf("7 days","14 days","28 days"),listOf("14 days"))
        form("New experiment",fields,"Start") {
            val text = input.text.toString().trim()
            if (text.length !in 1..70) { input.error = "Enter 1–70 characters"; false }
            else {
                save { repo.local.save(Experiment(UUID.randomUUID().toString(),text,LocalDate.now().toString(),
                    period().first().substringBefore(" ").toInt())) }
                true
            }
        }
    }
}
