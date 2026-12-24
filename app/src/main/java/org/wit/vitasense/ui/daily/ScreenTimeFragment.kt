package org.wit.vitasense.ui.daily

import android.content.Intent
import android.provider.Settings
import android.widget.LinearLayout
import kotlinx.coroutines.*
import org.wit.vitasense.db.ScreenNight
import org.wit.vitasense.domain.HealthCorrelationAnalyzer
import org.wit.vitasense.mobile.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

class ScreenTimeFragment : DailyScreen("Screen time") {
    private var day = LocalDate.now()
    private var returning = false

    override fun onResume() {
        super.onResume()
        if (returning) refresh()
        returning = false
    }

    override fun onPause() {
        returning = true
        super.onPause()
    }

    private fun settings() {
        runCatching { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            .onFailure { message("Usage access unavailable") }
    }

    override suspend fun render(root: LinearLayout) {
        val context = ctx.applicationContext
        if (!context.usageAllowed()) {
            root.box().apply {
                label("Usage access",18,ink,true)
                label("Screen time and app usage stay on this device.",15,muted)
                button("Open settings") { settings() }
            }
            return
        }
        val now = System.currentTimeMillis()
        val data = withContext(Dispatchers.IO) { readUsage(context,now) }
        val today = LocalDate.now()
        val dates = (6L downTo 0L).map(today::minusDays)
        if (day !in dates) day=today
        fun start(date: LocalDate) = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val a = start(day)
        val b = minOf(start(day.plusDays(1)),now)
        val minutes = data.total(a,b)?.div(60000)?.toInt()
        root.box().apply {
            val title = if (day==today) "Today" else day.format(DateTimeFormatter.ofPattern("EEE, MMM d",Locale.ENGLISH))
            label(title,15,muted)
            label(minutes?.let(::durationLabel) ?: "No screen events",if (minutes == null) 21 else 34,ink,true)
            bars(dates.map { date ->
                val amount = data.total(start(date),minOf(start(date.plusDays(1)),now))
                date.dayOfWeek.name.take(1) to amount?.div(60000)?.toInt()
            },"minutes",dates.indexOf(day)) { day=dates[it]; refresh() }
            val unlocks=data.unlocks.count { it in a until b }
            if (unlocks>0) row("Unlocks",unlocks.toString())
        }
        val nights = repo.nights().filter { it.date>=today.minusDays(29).toString() && it.endAt<=now }
        val history = repo.local.nightsWithScreen().associateBy { it.date }.toMutableMap()
        for (night in nights) {
            val count = data.before(night.startAt) ?: continue
            val match = ScreenNight(night.date,night.startAt,count)
            if (history[night.date]!=match) {
                repo.local.save(match)
                history[night.date]=match
            }
        }
        val pairs = nights.sortedByDescending { it.date }.mapNotNull { n ->
            val saved = history[n.date]?.takeIf { it.bedtime==n.startAt } ?: return@mapNotNull null
            Triple(n.date,saved.minutes,n.durationMinutes)
        }
        val result = HealthCorrelationAnalyzer.analyze("Screen time",pairs.map { it.second.toDouble() to it.third.toDouble() })
        root.box().apply {
            label("Screen time & sleep",18,ink,true)
            val r = result.coefficient
            if (r != null) {
                label("ρ  %+.2f".format(Locale.US,r),28,accent,true)
                label("${pairs.size} nights · ${result.description}",14,muted)
            } else label(if (pairs.size<10) "${pairs.size} / 10 paired nights" else result.description,15,muted)
            if (pairs.isNotEmpty()) {
                label("Hour before bed   /   Sleep duration",13,muted)
                pairs.take(7).forEach { (date,mins,sleep) ->
                    row(date.takeLast(5),"$mins min   /   "+durationLabel(sleep))
                }
            }
            row("Sleep log") { go(org.wit.vitasense.R.id.sleepFragment) }
        }
        val ranking = withContext(Dispatchers.IO) {
            data.apps.mapValues { it.value.overlap(a,b) }.filterValues { it>0 }
                .entries.sortedByDescending { it.value }.take(8).map { (name,time) ->
                    val pm=context.packageManager
                    val title = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(name,0)).toString() }
                        .getOrElse { name.substringAfterLast('.') }
                    title to time
                }
        }
        if (ranking.isNotEmpty()) root.box().apply {
            label("Most used",18,ink,true)
            ranking.forEach { (name,value) ->
                row(name,if (value<60000) "< 1 min" else durationLabel((value/60000).toInt()))
            }
        }
        root.box().row("Usage access") { settings() }
    }
}
