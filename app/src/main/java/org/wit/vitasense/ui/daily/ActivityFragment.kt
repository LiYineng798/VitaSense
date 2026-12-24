package org.wit.vitasense.ui.daily

import android.Manifest.permission.*
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.*
import org.wit.vitasense.R
import org.wit.vitasense.db.Walk
import org.wit.vitasense.mobile.*
import org.wit.vitasense.model.*
import java.time.LocalDate
import java.util.Locale

private fun km(w: Walk) = String.format(Locale.US,"%.2f km",w.meters/1000)
private val moods = MoodType.entries.map { it.displayName }

class ActivityFragment : DailyScreen("Activity") {
    private var dial: Dial? = null
    private var elapsed: TextView? = null
    private var info: TextView? = null
    private var track: TrailMap? = null
    private var pending = ""
    private var kind = "Walk"
    private var before = "Calm"
    private var gps = false
    private val prefs get() = ctx.getSharedPreferences("movement",0)

    private val permissions = registerForActivityResult(RequestMultiplePermissions()) {
        if (pending.isNotEmpty()) launch()
    }

    private fun request(action: String) {
        pending = action
        val need = buildList {
            if (Build.VERSION.SDK_INT >= 29 && !ctx.granted(ACTIVITY_RECOGNITION)) add(ACTIVITY_RECOGNITION)
            if (Build.VERSION.SDK_INT >= 33 && !ctx.granted(POST_NOTIFICATIONS)) add(POST_NOTIFICATIONS)
            if (action == "walk" && gps && !ctx.granted(ACCESS_FINE_LOCATION)) {
                add(ACCESS_COARSE_LOCATION)
                add(ACCESS_FINE_LOCATION)
            }
        }
        if (need.isEmpty()) launch() else permissions.launch(need.toTypedArray())
    }

    private fun launch() {
        val action = pending
        pending = ""
        if (Build.VERSION.SDK_INT >= 29 && !ctx.granted(ACTIVITY_RECOGNITION))
            return message("Allow physical activity to count steps")
        if (action == "walk" && gps) {
            if (!ctx.granted(ACCESS_FINE_LOCATION)) return message("Allow precise location or turn off GPS")
            if (!ctx.getSystemService(LocationManager::class.java).isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                MaterialAlertDialogBuilder(ctx).setTitle("GPS is off")
                    .setPositiveButton("Settings") { _,_ -> startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                    .setNegativeButton("Cancel",null).show()
                return
            }
        }
        MotionService.send(ctx,action,before,kind,action == "walk" && gps)
    }

    private fun start() {
        val sheet = ctx.column()
        val activity = sheet.options(listOf("Walk","Run"),listOf(kind))
        val toggle = SwitchCompat(ctx).apply { text="GPS route"; isChecked=true; minimumHeight=ctx.dp(54) }
        sheet.addView(toggle,-1,-2)
        sheet.label("Mood before",16,ink,true)
        val mood = sheet.options(moods,listOf(before))
        form("New activity",sheet,"Start") {
            gps=toggle.isChecked
            kind=activity().single()
            before=mood().single()
            request("walk")
            true
        }
    }

    private fun finish() {
        val sheet = ctx.column()
        val after = sheet.options(moods,listOf("Relaxed"))
        form("Mood after",sheet,"Finish") {
            MotionService.send(ctx,"end",after().single())
            true
        }
    }

    private fun update(s: Motion) {
        if (s.active) dial?.apply {
            value.text = "%,d".format(s.today)
            progress = s.today.toFloat()/prefs.getInt("goal",6000)
        }
        val walk = s.walk ?: return
        elapsed?.text = clock(walk.elapsed)
        val distance = if (s.gps && s.trace.isEmpty()) "Finding GPS" else if (s.gps) km(walk) else walk.kind
        info?.text = "$distance     ·     ${walk.steps} steps"
        track?.display(s.trace)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view,savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            var prev = MotionService.live.value
            MotionService.live.collect { s ->
                if (prev.active != s.active || prev.walk?.start != s.walk?.start ||
                    prev.paused != s.paused || prev.monitoring != s.monitoring || prev.gps != s.gps) refresh()
                prev = s
                update(s)
            }
        }
    }

    override suspend fun render(root: LinearLayout) {
        dial=null; track=null; elapsed=null; info=null
        val s = MotionService.live.value
        val today = LocalDate.now()
        val days = repo.local.stepDays(today.minusDays(6).toString()).associateBy { it.date }
        val goal = prefs.getInt("goal",6000)
        if (s.walk != null) {
            root.box().apply {
                if (s.gps) track = mapView(190)
                elapsed=label("",34,ink,true)
                info=label("",16,muted)
                button(if (s.paused) "Resume" else "Pause") { MotionService.send(ctx,"pause") }
                row("End ${s.walk.kind.lowercase()}") { finish() }
            }
        } else {
            root.box().apply {
                dial = Dial(ctx).also { ring ->
                    val n = days[today.toString()]?.steps ?: 0
                    ring.progress = n.toFloat()/goal
                    ring.value.text = "%,d".format(n)
                    ring.caption.text = if (s.sensor == "No step sensor") s.sensor else
                        (if (s.sensor == "Estimated steps") "Est. steps" else "Steps") + " / " + "%,d".format(goal)
                    addView(ring,-1,ctx.dp(182))
                }
                button("Start activity") { start() }
                row("Mood map") { go(R.id.moodMapFragment) }
            }
        }
        update(MotionService.live.value)
        root.box().apply {
            row("Step counter",if (s.monitoring) "Stop" else "Start") {
                if (s.monitoring) MotionService.send(ctx,"off") else request("monitor")
            }
            val interval = prefs.getInt("interval",0)
            row("Move reminder",if (interval == 0) "Off" else "$interval min") {
                val sheet = ctx.column()
                val choice = sheet.options(listOf("Off","30 min","45 min","60 min","90 min"),
                    listOf(if (interval==0) "Off" else "$interval min"))
                sheet.label("While counting · 08:00–22:00",14,muted)
                form("Time without steps",sheet) {
                    val minutes = choice().single().substringBefore(" ").toIntOrNull() ?: 0
                    prefs.edit().putInt("interval",minutes).apply()
                    if (minutes>0 && !s.monitoring) request("monitor")
                    refresh()
                    true
                }
            }
            row("Daily goal","%,d".format(goal)) {
                val sheet = ctx.column()
                val number = sheet.input("Steps",goal.toString()).apply { inputType=2 }
                form("Daily goal",sheet) {
                    val n = number.text.toString().toIntOrNull()
                    if (n==null || n !in 100..100000) { number.error="100 – 100,000"; false }
                    else { prefs.edit().putInt("goal",n).apply(); refresh(); true }
                }
            }
            if (s.active && !ctx.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled())
                row("Notifications","Off") {
                    startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,ctx.packageName))
                }
        }
        if (days.isNotEmpty()) root.box().apply {
            val total = days.values.sumOf { it.steps }
            val headline = label("7 days   ·   ${"%,d".format(total)} steps",16,ink,true)
            val dates = (6L downTo 0L).map(today::minusDays)
            bars(dates.map { it.dayOfWeek.name.take(1) to days[it.toString()]?.steps },"steps") { i ->
                val key = dates[i].toString()
                headline.text = "$key   ·   ${days[key]?.steps ?: "—"} steps"
            }
        }
        val history = repo.local.walks().filter { it.start != s.walk?.start }
        if (history.isNotEmpty()) root.box().apply {
            label("History",18,ink,true)
            history.forEach { w ->
                val status = if (w.finished) w.kind else "Interrupted"
                row(status+" · "+stamp(w.start,"MMM d"), if (w.meters>0) km(w) else clock(w.elapsed)) {
                    findNavController().navigate(R.id.walkFragment,Bundle().apply { putLong("walk",w.start) })
                }
            }
        }
    }
    override fun onDestroyView() {
        dial=null; track=null; elapsed=null; info=null
        super.onDestroyView()
    }
}

class WalkFragment : DailyScreen("Activity details") {
    private var playback: Job? = null
    override suspend fun render(root: LinearLayout) {
        val w = repo.local.walks().find { it.start == arguments?.getLong("walk") } ?: return
        val path = repo.local.route(w.start)
        root.box().apply {
            label(w.kind+"  ·  "+stamp(w.start),15,muted)
            if (path.isNotEmpty()) {
                val map = mapView()
                map.display(path)
                if (path.size>1) row("Replay route") {
                    playback?.cancel()
                    playback = viewLifecycleOwner.lifecycleScope.launch {
                        repeat(101) { map.fraction=it/100f; delay(40) }
                    }
                }
            }
            metrics("Time" to clock(w.elapsed),"Steps" to w.steps.toString(),
                "Distance" to if (path.isEmpty()) "—" else km(w))
            if (w.meters>0) row("Avg. pace",clock((w.elapsed*1000/w.meters).toLong())+" / km")
        }
        root.box().apply {
            metrics("Before" to w.beforeMood,"After" to (w.afterMood ?: "—"))
            if (path.isNotEmpty()) row("Mood map") { go(R.id.moodMapFragment) }
            row("Delete activity") {
                MaterialAlertDialogBuilder(ctx).setTitle("Delete activity and route?")
                    .setNegativeButton("Cancel",null).setPositiveButton("Delete") { _,_ ->
                        viewLifecycleOwner.lifecycleScope.launch { repo.local.deleteWalk(w.start); findNavController().navigateUp() }
                    }.show()
            }
        }
    }
}

class MoodMapFragment : DailyScreen("Mood map") {
    private var filter = "All"
    override suspend fun render(root: LinearLayout) {
        val places = repo.local.places().associateBy { it.cloudId }
        val entries = repo.moods().mapNotNull { m ->
            val p = places[m.cloudId] ?: return@mapNotNull null
            val type = MoodType.entries.firstOrNull { it.name==m.moodType } ?: return@mapNotNull null
            val pin = Pin(p.lat,p.lon,type.displayName,type.group==MoodGroup.POSITIVE)
            Triple(pin,m.date) { findNavController().navigate(R.id.journalFragment,Bundle().apply { putString("date",m.date) }) }
        }
        val ends = repo.local.endpoints().associateBy { it.walk }
        val activities = repo.local.walks().mapNotNull { w ->
            val p = ends[w.start] ?: return@mapNotNull null
            val mood = MoodType.entries.find { it.displayName==w.afterMood } ?: return@mapNotNull null
            val pin = Pin(p.lat,p.lon,w.kind+" · "+mood.displayName,mood.group==MoodGroup.POSITIVE)
            Triple(pin,stamp(w.start,"MMM d")) { findNavController().navigate(R.id.walkFragment,Bundle().apply { putLong("walk",w.start) }) }
        }
        val list = (entries+activities).filter { filter=="All" || it.first.positive==(filter=="Positive") }
        root.box().apply {
            line().apply {
                listOf("All","Positive","Negative").forEach { name ->
                    label(name,14,if (filter==name) accent else muted,true).apply {
                        gravity=android.view.Gravity.CENTER
                        minHeight=ctx.dp(44)
                        if (filter==name) round(soft,14)
                        setOnClickListener { filter=name; refresh() }
                    }
                }
            }
            if (list.isNotEmpty()) {
                val map = mapView(255)
                (map.layoutParams as LinearLayout.LayoutParams).topMargin=ctx.dp(10)
                map.display(emptyList(),list.map { it.first }) { list[it].third() }
            } else label("No locations",16,muted)
        }
        if (list.isNotEmpty()) root.box().apply {
            list.forEachIndexed { i, (pin,date,open) -> row("${i+1}    ${pin.text}",date,open) }
        }
        root.button("New journal entry") { go(R.id.entryFragment) }
    }
}
