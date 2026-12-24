package org.wit.vitasense.mobile

import android.app.*
import android.content.*
import kotlinx.coroutines.*
import org.wit.vitasense.VitaSenseApplication
import org.wit.vitasense.db.FocusBlock

/** The deadline, rather than the notification delivery time, determines focus time. */
class FocusAlarm : BroadcastReceiver() {
    companion object {
        fun cancel(ctx: Context) {
            val op = PendingIntent.getBroadcast(ctx,681,Intent(ctx,FocusAlarm::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)
            if (op!=null) ctx.getSystemService(AlarmManager::class.java).cancel(op)
            val manager = ctx.getSystemService(NotificationManager::class.java)
            listOf(670,671,681,682).forEach { manager.cancel(it) }
        }
        fun update(ctx: Context, block: FocusBlock) {
            val manager = ctx.getSystemService(AlarmManager::class.java)
            val receiver = PendingIntent.getBroadcast(ctx,681,Intent(ctx,FocusAlarm::class.java)
                .putExtra("start",block.start),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            manager.cancel(receiver)
            val since = block.runningSince
            if (since == null) {
                ctx.getSystemService(NotificationManager::class.java).cancel(681)
                if (block.finished && block.spent == block.target) {
                    ctx.showNotice(682,ctx.mobileNotice("focus","Focus complete","Session complete").setAutoCancel(true))
                }
                return
            }
            val at = since + block.target - block.spent
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,receiver)
            ctx.showNotice(681,ctx.mobileNotice("focus","Focus","Focus",true)
                .setUsesChronometer(true).setChronometerCountDown(true).setWhen(at)
                .setOnlyAlertOnce(true).setOngoing(true))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val token = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = (context.applicationContext as VitaSenseApplication).appContainer.daily.local
                val b = dao.focus().firstOrNull { it.start==intent.getLongExtra("start",0) && it.runningSince!=null }
                if (b == null) context.getSystemService(NotificationManager::class.java).cancel(681)
                else {
                    val end = b.stop(System.currentTimeMillis(),true)
                    if (end.spent < b.target) update(context,b)
                    else if (dao.completeFocus(b.start,b.runningSince!!) == 1) update(context,end)
                }
            } finally { token.finish() }
        }
    }
}
