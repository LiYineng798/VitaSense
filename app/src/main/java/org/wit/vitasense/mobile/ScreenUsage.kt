package org.wit.vitasense.mobile

import android.app.AppOpsManager
import android.app.usage.UsageEvents.Event
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import java.time.*

internal data class Span(val start: Long, val end: Long)
internal data class Usage(
    val screen: List<Span>, val apps: Map<String,List<Span>>, val unlocks: List<Long>, val firstKnown: Long?,
) {
    // An absent initial state is not evidence that the phone was off.
    fun total(start: Long,end: Long): Long? {
        if (firstKnown == null || firstKnown >= end) return null
        return screen.overlap(start,end)
    }

    fun before(bedtime: Long): Int? {
        val start=bedtime-3600000
        if (firstKnown == null || firstKnown>start) return null
        return (screen.overlap(start,bedtime)/60000).toInt()
    }
}

internal fun List<Span>.overlap(start: Long,end: Long) =
    sumOf { (minOf(end,it.end)-maxOf(start,it.start)).coerceAtLeast(0) }

internal fun Context.usageAllowed(): Boolean {
    val ops = getSystemService(AppOpsManager::class.java)
    @Suppress("DEPRECATION")
    return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(),packageName) == AppOpsManager.MODE_ALLOWED
}

internal fun readUsage(context: Context, now: Long): Usage {
    val manager = context.getSystemService(UsageStatsManager::class.java)
    val events = manager.queryEvents(now-8*86400000L,now)
    val event = Event()
    val spans = mutableListOf<Span>()
    val apps = mutableMapOf<String,MutableList<Span>>()
    val unlocks = mutableListOf<Long>()
    var active: String? = null
    var resumed = 0L
    var since: Long? = null
    var first: Long? = null
    fun closeApp(time: Long) {
        active?.let { if (time>resumed) apps.getOrPut(it) { mutableListOf() }.add(Span(resumed,time)) }
        active=null
    }
    while (events != null && events.hasNextEvent()) {
        events.getNextEvent(event)
        val time = event.timeStamp
        when(event.eventType) {
            Event.SCREEN_INTERACTIVE -> {
                if (since==null) since=time
                if (first==null) first=time
            }
            Event.SCREEN_NON_INTERACTIVE, Event.DEVICE_SHUTDOWN -> {
                since?.let { spans.add(Span(it,time)) }
                since=null
                closeApp(time)
                if (first==null) first=time
            }
            Event.KEYGUARD_HIDDEN -> unlocks.add(time)
            Event.ACTIVITY_RESUMED -> {
                closeApp(time)
                active=event.packageName
                resumed=time
            }
            Event.ACTIVITY_PAUSED -> if (active==event.packageName) closeApp(time)
        }
    }
    closeApp(now)
    since?.let { spans.add(Span(it,now)) }
    return Usage(spans,apps,unlocks,first)
}
