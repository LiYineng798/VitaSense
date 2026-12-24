package org.wit.vitasense.ui.daily

import android.content.Context
import android.graphics.*
import android.view.*
import android.widget.LinearLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.*
import org.wit.vitasense.R
import org.wit.vitasense.db.Fix
import java.io.File
import java.net.URL
import java.util.Locale
import kotlin.math.*

internal data class Pin(val lat: Double, val lon: Double, val text: String, val positive: Boolean = true)

/** The plot uses Web Mercator even without street tiles. Map requests are opt-in per view. */
internal class TrailMap(ctx: Context) : View(ctx) {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap=Paint.Cap.ROUND; strokeJoin=Paint.Join.ROUND }
    private val d = resources.displayMetrics.density
    private val primary = ctx.tint(accent)
    private val paper = ctx.tint(surface)
    private val secondary = ctx.tint(R.attr.vsColorWeekSignalHeartRate)
    private val hits = mutableListOf<PointF>()
    private var route = emptyList<Fix>()
    private var coords = emptyList<Pair<Double,Double>>()
    private var pins = emptyList<Pin>()
    private var cx = .5
    private var cy = .5
    private var zoom = 15
    private var auto = true
    private var streets = false
    var fraction = 1f
        set(value) { field=value; invalidate() }
    private var pick: ((Int)->Unit)? = null
    private val tiles = mutableMapOf<String,Bitmap?>()
    private val job = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val scale get() = (1 shl zoom) * 256.0 * d
    private fun project(lat: Double,lon: Double) =
        (lon+180)/360 to (1-asinh(tan(Math.toRadians(lat.coerceIn(-85.05,85.05))))/PI)/2

    private fun xy(i: Int) = PointF((width/2.0 + (coords[i].first-cx)*scale).toFloat(),
        (height/2.0 + (coords[i].second-cy)*scale).toFloat())

    init { round(soft,16); clipToOutline=true; isClickable=true }

    fun display(path: List<Fix>, markers: List<Pin> = emptyList(), onPin: ((Int)->Unit)? = null) {
        if (route === path && pins == markers) return
        route = path
        pins = markers
        pick = onPin
        coords = route.map { project(it.lat,it.lon) } + pins.map { project(it.lat,it.lon) }
        contentDescription = if (pins.isNotEmpty()) "Map of ${pins.size} entries" else "Route with ${route.size} GPS points"
        if (auto) fit()
        invalidate()
    }
    override fun onSizeChanged(w: Int,h: Int,oldw: Int,oldh: Int) { if (auto) fit() }
    fun fit() {
        if (coords.isEmpty() || width == 0) return
        auto = true
        val x = coords.minOf { it.first }..coords.maxOf { it.first }
        val y = coords.minOf { it.second }..coords.maxOf { it.second }
        cx = (x.start+x.endInclusive)/2
        cy = (y.start+y.endInclusive)/2
        zoom = 17
        while (zoom>1 && ((x.endInclusive-x.start)*scale>width-76*d || (y.endInclusive-y.start)*scale>height-88*d)) zoom--
        invalidate()
    }
    fun zoomBy(delta: Int) { auto=false; zoom=(zoom+delta).coerceIn(1,18); invalidate() }
    fun layers() {
        if (streets) { streets=false; invalidate(); return }
        MaterialAlertDialogBuilder(context).setTitle("Show streets?")
            .setMessage("OpenStreetMap will receive the visible map area.")
            .setPositiveButton("Show") { _,_ -> streets=true; tiles.clear(); invalidate() }
            .setNegativeButton("Cancel",null).show()
    }
    private val gestures = GestureDetector(ctx,object : GestureDetector.SimpleOnGestureListener(){
        override fun onDown(e: MotionEvent) = true
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            auto=false
            cx=(cx+dx/scale).coerceIn(0.0,1.0)
            cy=(cy+dy/scale).coerceIn(0.0,1.0)
            invalidate()
            return true
        }
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val hit = hits.indices.map { i ->
                val p = hits[i]
                i to hypot(p.x-e.x,p.y-e.y)
            }.minByOrNull { it.second }
            if (hit != null && hit.second < 32*d) pick?.invoke(hit.first)
            return performClick()
        }
    })
    override fun performClick(): Boolean { super.performClick(); return true }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        parent.requestDisallowInterceptTouchEvent(e.action != MotionEvent.ACTION_UP && e.action != MotionEvent.ACTION_CANCEL)
        return gestures.onTouchEvent(e)
    }

    private fun load(key: String, x: Int, y: Int, z: Int) {
        tiles[key] = null
        job.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.cacheDir,"street").apply { mkdirs() }
                    val f = File(dir,key)
                    if (!f.exists() || System.currentTimeMillis()-f.lastModified() > 7*86400000L) {
                        val conn = URL("https://tile.openstreetmap.org/$z/$x/$y.png").openConnection()
                        conn.setRequestProperty("User-Agent","VitaSenseAndroid/1.0 (org.wit.vitasense)")
                        conn.connectTimeout=5000
                        conn.readTimeout=7000
                        val bytes = conn.getInputStream().use { it.readBytes() }
                        if (bytes.size < 600000) f.writeBytes(bytes)
                    }
                    BitmapFactory.decodeFile(f.path)
                }.getOrNull()
            }
            if (tiles.size>64) tiles.remove(tiles.keys.first())
            tiles[key] = bitmap
            invalidate()
        }
    }

    private fun streets(c: Canvas) {
        val tile = 256*d
        val n = 1 shl zoom
        val left = cx*n-width/(2*tile)
        val top = cy*n-height/(2*tile)
        for (i in floor(left).toInt()..floor(left+width/tile).toInt()) {
            for (j in floor(top).toInt()..floor(top+height/tile).toInt()) {
                if (i !in 0 until n || j !in 0 until n) continue
                val key = "$zoom-$i-$j"
                if (key !in tiles) load(key,i,j,zoom)
                val a = ((i-left)*tile).toFloat()
                val b = ((j-top)*tile).toFloat()
                tiles[key]?.let { c.drawBitmap(it,null,RectF(a,b,a+tile,b+tile),tilePaint) }
            }
        }
    }
    private val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        hits.clear()
        pen.style = Paint.Style.FILL
        pen.color = primary
        pen.alpha = 24
        pen.strokeWidth = d
        val step = 32*d
        var x = ((width*.5-cx*scale)%step).toFloat()
        var y = ((height*.5-cy*scale)%step).toFloat()
        while (x < width) { c.drawLine(x,0f,x,height.toFloat(),pen); x+=step }
        while (y < height) { c.drawLine(0f,y,width.toFloat(),y,pen); y+=step }
        if (coords.isEmpty()) return
        if (streets) streets(c)
        fun dot(p: PointF, color: Int, size: Float) {
            pen.style = Paint.Style.FILL
            pen.color = paper
            c.drawCircle(p.x,p.y,(size+2)*d,pen)
            pen.color = color
            c.drawCircle(p.x,p.y,size*d,pen)
        }
        if (route.isNotEmpty()) {
            val lines = Path()
            val end = (route.lastIndex*fraction).toInt().coerceIn(route.indices)
            for (i in 0..end) {
                val p = xy(i)
                if (i==0 || route[i].segment) lines.moveTo(p.x,p.y) else lines.lineTo(p.x,p.y)
            }
            pen.style=Paint.Style.STROKE
            pen.color=paper
            pen.strokeWidth=8*d
            c.drawPath(lines,pen)
            pen.color=primary
            pen.strokeWidth=4*d
            c.drawPath(lines,pen)
            dot(xy(0),secondary,6f)
            dot(xy(end),primary,8f)
        }
        pins.forEachIndexed { i,pin ->
            val anchor = xy(i+route.size)
            var pos = anchor
            var n=0
            while (n<24 && hits.any { hypot(it.x-pos.x,it.y-pos.y)<29*d }) {
                val distance=(1+n/8)*30*d
                pos=PointF(anchor.x+cos(n*PI/4).toFloat()*distance,anchor.y+sin(n*PI/4).toFloat()*distance)
                n++
            }
            hits.add(pos)
            val color=if (pin.positive) primary else secondary
            if (n>0) {
                pen.color=color
                pen.strokeWidth=d
                c.drawLine(anchor.x,anchor.y,pos.x,pos.y,pen)
            }
            dot(pos,color,12f)
            pen.color=if (androidx.core.graphics.ColorUtils.calculateLuminance(color) > 0.18) Color.BLACK else Color.WHITE
            pen.textSize=12*d
            pen.textAlign=Paint.Align.CENTER
            c.drawText((i+1).toString(),pos.x,pos.y+4*d,pen)
        }
        val caption = if (streets) "© OpenStreetMap contributors" else String.format(Locale.US,"%.4f°, %.4f°",
            Math.toDegrees(atan(sinh(PI*(1-2*cy)))),cx*360-180)
        pen.textAlign=Paint.Align.RIGHT
        pen.textSize=11*d
        pen.color=paper
        c.drawRoundRect(width-pen.measureText(caption)-17*d,height-22*d,width.toFloat(),height.toFloat(),6*d,6*d,pen)
        pen.color=primary
        c.drawText(caption,width-8*d,height-7*d,pen)
    }
    override fun onDetachedFromWindow() { job.cancel(); super.onDetachedFromWindow() }
}

internal fun LinearLayout.mapView(height: Int = 225): TrailMap {
    val map = TrailMap(context)
    addView(map,-1,context.dp(height))
    line().apply {
        listOf("−" to { map.zoomBy(-1) }, "+" to { map.zoomBy(1) },
            "Fit" to { map.fit() }, "Streets" to { map.layers() }).forEach { (text,action) ->
            label(text,if (text.length==1) 21 else 14,accent,true).apply {
                gravity = Gravity.CENTER
                minHeight = context.dp(44)
                isFocusable = true
                setOnClickListener { action() }
            }
        }
    }
    return map
}
