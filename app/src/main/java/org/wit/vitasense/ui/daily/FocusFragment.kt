package org.wit.vitasense.ui.daily

import android.Manifest
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.*
import org.wit.vitasense.R
import org.wit.vitasense.db.FocusBlock
import org.wit.vitasense.mobile.*

class FocusFragment : DailyScreen("Focus") {
    private var timer: Job? = null
    private var breakUntil = 0L
    private val notify = registerForActivityResult(RequestPermission()) {
        if (view != null) refresh()
    }

    private fun change(block: FocusBlock) = save {
        repo.local.save(block)
        FocusAlarm.update(ctx,block)
    }

    private fun keepAwake(enabled: Boolean) {
        val window = activity?.window ?: return
        if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onDestroyView() {
        keepAwake(false)
        super.onDestroyView()
    }

    override suspend fun render(root: LinearLayout) {
        timer?.cancel()
        val blocks = repo.local.focus()
        val active = blocks.find { !it.finished }
        val now = System.currentTimeMillis()
        val today = blocks.filter { it.finished && stamp(it.start,"yyyyMMdd")==stamp(now,"yyyyMMdd") }
        keepAwake(active?.runningSince!=null)
        if (active == null && breakUntil > now) {
            root.box().apply {
                val dial = Dial(ctx)
                addView(dial,-1,ctx.dp(215))
                dial.caption.text = "Break"
                button("End break") { breakUntil=0; refresh() }
                timer = viewLifecycleOwner.lifecycleScope.launch {
                    while (isActive) {
                        val left = breakUntil-System.currentTimeMillis()
                        if (left <= 0) { refresh(); break }
                        dial.value.text=clock(left+999)
                        dial.progress=left/300000f
                        delay(300)
                    }
                }
            }
        } else if (active == null) {
            root.box().apply {
                val task = input("What are you working on?").apply { maxLines=1 }
                val dial = Dial(ctx)
                var minutes = 25L
                val choices = line().apply { setPadding(0,ctx.dp(6),0,ctx.dp(12)) }
                fun select(n: Long) {
                    minutes = n
                    dial.value.text = clock(minutes*60000)
                    for (i in 0 until choices.childCount) {
                        val cell = choices.getChildAt(i) as android.widget.TextView
                        cell.isSelected = cell.tag==n
                        cell.round(if (cell.isSelected) soft else surface, 16)
                        cell.setTextColor(ctx.tint(if (cell.isSelected) accent else muted))
                    }
                }
                listOf(5L,15L,25L,45L).forEach { n ->
                    choices.label("$n min",14,accent,true).apply {
                        tag = n
                        gravity = Gravity.CENTER
                        minHeight = ctx.dp(44)
                        isFocusable = true
                        setOnClickListener { select(n) }
                    }
                }
                select(minutes)
                addView(dial,-1,ctx.dp(185))
                dial.progress = 1f
                dial.caption.text = "Focus"
                button("Start focus") {
                    val title = task.text.toString().trim().take(90).ifEmpty { "Focus" }
                    change(FocusBlock(System.currentTimeMillis(),title,minutes*60000))
                    if (Build.VERSION.SDK_INT>=33 && !ctx.granted(Manifest.permission.POST_NOTIFICATIONS))
                        notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                row("Focus training","1 → 16") { go(R.id.trainingFragment) }
                if (today.isNotEmpty()) row("Take a break","5 min") {
                    breakUntil=System.currentTimeMillis()+300000
                    refresh()
                }
            }
        } else {
            root.box().apply {
                val dial = Dial(ctx)
                addView(dial,-1,ctx.dp(235))
                dial.caption.text = if (active.runningSince==null) "Paused" else "In focus"
                label(active.task,21,ink,true)
                val count = when(active.pauses) { 0 -> ""; 1 -> "   ·   1 pause"; else -> "   ·   ${active.pauses} pauses" }
                label(durationLabel((active.target/60000).toInt())+count,14,muted)
                if (active.runningSince != null) button("Pause") { change(active.stop(System.currentTimeMillis(),false)) }
                else button("Resume") { change(active.copy(runningSince=System.currentTimeMillis())) }
                row("End session") {
                    val sheet = ctx.column()
                    val rating = sheet.scale("Concentration",4,5)
                    form("Finish focus",sheet,"Finish") {
                        change(active.stop(System.currentTimeMillis(),true).copy(rating=rating.progress))
                        true
                    }
                }
                FocusAlarm.update(ctx,active)
                timer = viewLifecycleOwner.lifecycleScope.launch {
                    while (isActive) {
                        val spent = active.elapsed(System.currentTimeMillis())
                        dial.progress = 1f - spent.toFloat()/active.target
                        dial.value.text = clock(active.target-spent+999)
                        if (spent >= active.target) {
                            if (repo.local.completeFocus(active.start,active.runningSince ?: 0) == 1)
                                FocusAlarm.update(ctx,active.stop(System.currentTimeMillis(),true))
                            refresh()
                            break
                        }
                        if (active.runningSince == null) break
                        delay(250)
                    }
                }
            }
        }
        root.box().apply {
            metrics("Today" to clock(today.sumOf { it.spent }),"Sessions" to today.size.toString(),
                "Pauses" to today.sumOf { it.pauses }.toString())
        }
        if (blocks.any { it.finished }) root.box().apply {
            label("History",18,ink,true)
            blocks.filter { it.finished }.forEach { block ->
                row(block.task,clock(block.spent)) { detail(block) }
                label(stamp(block.start)+(block.rating?.let { "   ·   $it / 5" } ?: ""),13,muted)
            }
        }
    }

    private fun detail(block: FocusBlock) {
        val sheet = ctx.column()
        sheet.metrics("Planned" to clock(block.target),"Focused" to clock(block.spent),"Pauses" to block.pauses.toString())
        val rating = sheet.scale("Concentration",block.rating ?: 4,5)
        sheet.row("Delete session") {
            MaterialAlertDialogBuilder(ctx).setTitle("Delete this session?")
                .setNegativeButton("Cancel",null).setPositiveButton("Delete") { _,_ ->
                    closeForm()
                    save { repo.local.deleteFocus(block.start) }
                }.show()
        }
        form(block.task,sheet) {
            save { repo.local.save(block.copy(rating=rating.progress)) }
            true
        }
    }
}
