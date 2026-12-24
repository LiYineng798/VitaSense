package org.wit.vitasense.ui.daily

import android.content.Context
import android.graphics.*
import android.view.Gravity
import android.view.View
import android.widget.*
import org.wit.vitasense.R
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun stamp(time: Long, pattern: String = "MMM d, HH:mm"): String =
    Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))

internal fun durationLabel(min: Int) = if (min < 60) "$min min" else "${min / 60}h ${min % 60}m"
internal fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return (if (s >= 3600) "%d:".format(s/3600) else "") + "%02d:%02d".format(s/60%60,s%60)
}

internal fun dailyTools(row: LinearLayout, open: (Int) -> Unit) {
    row.round(soft, 20)
    val tools = listOf("Activity" to R.id.activityFragment, "Focus" to R.id.focusFragment,
        "Screen" to R.id.screenTimeFragment, "Journal" to R.id.journalFragment)
    tools.forEachIndexed { i, (text, page) ->
        val cell = LinearLayout(row.context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isFocusable = true
            contentDescription = if (i == 2) "Screen time" else text
            setPadding(0,context.dp(11),0,context.dp(6))
            setOnClickListener { open(page) }
            val icon = object : View(context) {
                val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = context.tint(accent)
                    style = Paint.Style.STROKE
                    strokeWidth = 1.8f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                override fun onDraw(c: Canvas) {
                    c.scale(width/24f,height/24f)
                    when(i) {
                        0 -> c.drawPath(Path().apply {
                            moveTo(1f,13f); lineTo(6f,13f); lineTo(10f,4f); lineTo(14f,20f); lineTo(18f,11f); lineTo(23f,11f)
                        },pen)
                        1 -> {
                            c.drawCircle(12f,13f,8f,pen)
                            c.drawLine(10f,2f,14f,2f,pen)
                            c.drawLine(12f,13f,15f,9f,pen)
                        }
                        2 -> {
                            c.drawRoundRect(5f,2f,19f,22f,3f,3f,pen)
                            c.drawLine(10f,18f,14f,18f,pen)
                        }
                        else -> {
                            c.drawRoundRect(4f,3f,20f,21f,3f,3f,pen)
                            c.drawLine(8f,3f,8f,21f,pen)
                            c.drawLine(11f,8f,16f,8f,pen)
                        }
                    }
                }
            }
            addView(icon,context.dp(23),context.dp(23))
            label(text,13,accent,true).gravity = Gravity.CENTER
        }
        row.addView(cell,LinearLayout.LayoutParams(0,-2,1f))
    }
}

internal fun LinearLayout.metrics(vararg items: Pair<String,String>) = line().apply {
    for ((title,value) in items) {
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        addView(col,LinearLayout.LayoutParams(0,-2,1f))
        col.label(title,13,muted)
        col.label(value,19,ink,true)
    }
}

internal class Dial(ctx: Context) : FrameLayout(ctx) {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = ctx.dp(9).toFloat()
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    var progress = 0f
        set(value) { field = value.coerceIn(0f,1f); invalidate() }
    private val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    val value = body.label("",34,ink,true).apply { gravity = Gravity.CENTER }
    val caption = body.label("",14,muted).apply { gravity = Gravity.CENTER }
    init {
        setWillNotDraw(false)
        addView(body,LayoutParams(-1,-2,Gravity.CENTER))
    }
    override fun onDraw(canvas: Canvas) {
        val radius = minOf(width,height)/2f - pen.strokeWidth
        val rect = RectF(-radius,-radius,radius,radius)
        canvas.save()
        canvas.translate(width/2f,height/2f)
        pen.color = context.tint(soft)
        canvas.drawOval(rect,pen)
        pen.color = context.tint(accent)
        canvas.drawArc(rect,-90f,360f*progress,false,pen)
        canvas.restore()
    }
}

internal fun LinearLayout.bars(data: List<Pair<String,Int?>>, unit: String, selected: Int = data.lastIndex, select: ((Int) -> Unit)? = null) {
    val peak = data.maxOfOrNull { it.second ?: 0 }?.coerceAtLeast(1) ?: 1
    line().apply {
        data.forEachIndexed { index, (title, n) ->
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                contentDescription = title + " " + (n?.let { "$it $unit" } ?: "No data")
                if (select != null) { isFocusable = true; setOnClickListener { select(index) } }
            }
            addView(col,LinearLayout.LayoutParams(0,context.dp(108),1f))
            val bar = View(context)
            bar.round(if (index == selected) accent else R.attr.vsColorSecondaryAccent,5)
            bar.alpha = if (n == null) .18f else .92f
            col.addView(bar,context.dp(if(data.size > 10) 6 else 18), context.dp(2 + (n ?: 0) * 67 / peak))
            col.label(title,12,muted).gravity = Gravity.CENTER
        }
    }
}
