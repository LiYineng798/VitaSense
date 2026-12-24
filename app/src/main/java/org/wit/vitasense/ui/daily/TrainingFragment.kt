package org.wit.vitasense.ui.daily

import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class NumberGrid : ViewModel() {
    var order = (1..16).shuffled()
        private set
    var next = 1
        private set
    var errors = 0
        private set
    private var start: Long? = null
    private var end: Long? = null
    val finished get() = end != null

    fun elapsed(now: Long) = start?.let { (end ?: now) - it } ?: 0L

    fun tap(number: Int, now: Long): Boolean {
        if (finished || number < next) return false
        if (number != next) {
            errors++
            return false
        }
        if (next == 1) start = now
        if (next == order.size) end = now
        next++
        return true
    }

    fun restart() {
        order = order.shuffled()
        start = null
        end = null
        next = 1
        errors = 0
    }
}

class TrainingFragment : DailyScreen("Focus training") {
    private val grid: NumberGrid by viewModels()
    private var timer: Job? = null

    override suspend fun render(root: LinearLayout) {
        timer?.cancel()
        val prefs = ctx.getSharedPreferences("training", 0)
        fun elapsed() = grid.elapsed(SystemClock.elapsedRealtime())
        fun seconds(ms: Long) = "%.1f s".format(ms / 1000.0)
        val panel = root.box()
        val reset = root.button("Shuffle") { grid.restart(); refresh() }
        val stats = panel.line()
        fun metric(title: String): TextView {
            val column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            stats.addView(column, LinearLayout.LayoutParams(0, -2, 1f))
            column.label(title, 13, muted)
            return column.label("", 19, ink, true)
        }
        val target = metric("Next")
        target.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        val time = metric("Time")
        val errors = metric("Mistakes")
        fun update() {
            target.text = if (grid.finished) "Done" else "${grid.next} / 16"
            time.text = seconds(elapsed())
            errors.text = grid.errors.toString()
            reset.text = when {
                grid.finished -> "Play again"
                grid.next > 1 -> "Restart"
                else -> "Shuffle"
            }
        }
        update()
        if (!grid.finished) timer = viewLifecycleOwner.lifecycleScope.launch {
            while (!grid.finished) {
                delay(100)
                time.text = seconds(elapsed())
            }
        }
        fun TextView.markFound() {
            round(accent, 14)
            setTextColor(ctx.tint(surface))
            isClickable = false
            isFocusable = false
        }
        for (numbers in grid.order.chunked(4)) {
            val row = panel.line()
            for (n in numbers) {
                row.label(n.toString(), 22, ink, true).apply {
                    val gap = ctx.dp(3)
                    layoutParams = LinearLayout.LayoutParams(0, ctx.dp(59), 1f).apply {
                        setMargins(gap, gap, gap, gap)
                    }
                    gravity = Gravity.CENTER
                    round(soft, 14)
                    isFocusable = true
                    setOnClickListener {
                        if (grid.tap(n, SystemClock.elapsedRealtime())) {
                            markFound()
                            if (grid.finished) {
                                if (grid.errors == 0 && elapsed() < prefs.getLong("best", Long.MAX_VALUE)) {
                                    prefs.edit().putLong("best", elapsed()).apply()
                                }
                                refresh()
                            }
                        } else {
                            alpha = 0.45f
                            animate().alpha(1f).setDuration(220).start()
                        }
                        update()
                    }
                    if (n < grid.next) markFound()
                }
            }
        }
        if (prefs.contains("best")) panel.row("Best without mistakes", seconds(prefs.getLong("best", 0L)))
    }
}
