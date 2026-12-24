package org.wit.vitasense.mobile

import android.Manifest.permission.*
import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.*
import android.location.*
import android.os.*
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import org.wit.vitasense.*
import org.wit.vitasense.db.*
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.sqrt

internal fun Context.granted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
internal fun Context.mobileNotice(target: String, channel: String, title: String, quiet: Boolean = false): NotificationCompat.Builder {
    val manager = getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel(channel, channel,
        if (quiet) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_DEFAULT))
    val open = Intent(this, MainActivity::class.java).putExtra("destination",target)
        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    return NotificationCompat.Builder(this, channel).setContentTitle(title)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setSmallIcon(R.drawable.ic_tab_home)
        .setContentIntent(PendingIntent.getActivity(this,target.hashCode(),open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
}

internal fun Context.showNotice(id: Int, builder: NotificationCompat.Builder) {
    if (Build.VERSION.SDK_INT < 33 || granted(POST_NOTIFICATIONS))
        getSystemService(NotificationManager::class.java).notify(id, builder.build())
}

internal class StepPeaks {
    private var last = -1000L
    private var armed = true
    fun sample(ms: Long, magnitude: Float): Boolean {
        if (magnitude < 10.2f) armed = true
        if (!armed || magnitude < 11.7f || ms - last < 290) return false
        last = ms
        armed = false
        return true
    }
}

data class Motion(
    val active: Boolean = false, val monitoring: Boolean = false, val today: Int = 0,
    val walk: Walk? = null, val paused: Boolean = false, val gps: Boolean = false,
    val sensor: String = "", val trace: List<Fix> = emptyList(),
)

/** Only runs after an explicit start. One listener feeds both daily and per-walk steps. */
class MotionService : Service(), SensorEventListener, LocationListener {
    companion object {
        val live = MutableStateFlow(Motion())
        private var current: MotionService? = null
        fun reset() {
            current?.let { service ->
                service.scope.cancel()
                service.stopSelf()
            }
        }
        fun send(context: Context, action: String, mood: String = "", kind: String = "", gps: Boolean = false) {
            val intent = Intent(context,MotionService::class.java).setAction(action)
                .putExtra("mood",mood).putExtra("kind",kind).putExtra("gps",gps)
            context.startForegroundService(intent)
        }
    }

    private val dao by lazy { (application as VitaSenseApplication).appContainer.daily.local }
    private val sensors by lazy { getSystemService(SensorManager::class.java) }
    private val locations by lazy { getSystemService(LocationManager::class.java) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private var state = Motion()
        set(value) { field = value; live.value = value }
    private var date = LocalDate.now().toString()
    private var lastTick = SystemClock.elapsedRealtime()
    private var lastMove = lastTick
    private var nextSave = 0L
    private var lastSteps: Int? = null
    private var lastSaved: StepDay? = null
    private val peaks = StepPeaks()
    private var breakLine = true
    private var started = false

    override fun onBind(intent: Intent?) = null
    override fun onCreate() {
        super.onCreate()
        current = this
        scope.launch {
            try {
                val day = dao.stepDays(date).find { it.date == date }
                lastSaved = day
                state = state.copy(today = day?.steps ?: 0)
                for (action in queue) action()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                android.util.Log.e("Motion","Recording stopped",e)
                stopSelf()
            }
        }
        scope.launch {
            while (isActive) {
                delay(1000)
                queue.trySend { tick() }
            }
        }
    }

    override fun onStartCommand(intent: Intent, flags: Int, startId: Int): Int {
        val geo = intent.getBooleanExtra("gps",false)
        if (!started) {
            if (intent.action !in listOf("walk","monitor")) { stopSelf(); return START_NOT_STICKY }
            if (!foreground(geo)) return START_NOT_STICKY
            started = true
        }
        queue.trySend {
            if (!state.active) listen()
            advance()
            when (intent.action) {
                "monitor" -> state = state.copy(monitoring = true)
                "off" -> state = state.copy(monitoring = false)
                "walk" -> if (state.walk == null) {
                    if (geo && !foreground(true)) return@trySend
                    val walk = Walk(System.currentTimeMillis(),intent.getStringExtra("kind").orEmpty(),
                        intent.getStringExtra("mood").orEmpty())
                    dao.begin(walk)
                    state = state.copy(walk = walk, paused = false, gps = geo, trace = emptyList())
                    lastTick = SystemClock.elapsedRealtime()
                    if (geo) locate()
                }
                "pause" -> if (state.walk != null) {
                    state = state.copy(paused = !state.paused)
                    if (state.paused) locations.removeUpdates(this@MotionService)
                    else if (state.gps) locate()
                    dao.update(state.walk!!)
                }
                "end" -> {
                    locations.removeUpdates(this@MotionService)
                    state.walk?.let { dao.update(it.copy(finished = true, afterMood = intent.getStringExtra("mood")?.ifEmpty { null })) }
                    state = state.copy(walk = null, gps = false, paused = false, trace = emptyList())
                }
            }
            persist()
            if (state.walk == null && !state.monitoring) {
                if (stopSelfResult(startId)) stopForeground(STOP_FOREGROUND_REMOVE)
            } else foreground(state.gps)
        }
        return START_NOT_STICKY
    }

    private fun notification() = mobileNotice("activity","Activity",
        state.walk?.let { it.kind + if (state.paused) " · Paused" else " · ${it.steps} steps" } ?: "Step counter",true)
        .setContentText("${state.today} steps today").setOngoing(true).setOnlyAlertOnce(true)
        .setShowWhen(false).build()

    private fun foreground(gps: Boolean): Boolean = try {
        if (Build.VERSION.SDK_INT >= 29) {
            val health = if (Build.VERSION.SDK_INT >= 34 && granted(ACTIVITY_RECOGNITION))
                ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH else 0
            val location = if (gps) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
            startForeground(670,notification(),health or location)
        } else startForeground(670,notification())
        true
    } catch (_: RuntimeException) {
        android.widget.Toast.makeText(this,"Check motion and location permissions",android.widget.Toast.LENGTH_SHORT).show()
        stopSelf()
        false
    }

    private fun listen() {
        val sensor = listOf(Sensor.TYPE_STEP_COUNTER, Sensor.TYPE_STEP_DETECTOR, Sensor.TYPE_ACCELEROMETER)
            .mapNotNull { sensors.getDefaultSensor(it) }.firstOrNull {
                runCatching { sensors.registerListener(this,it,SensorManager.SENSOR_DELAY_UI) }.getOrDefault(false)
            }
        state = state.copy(active = true, sensor = when(sensor?.type) {
            null -> "No step sensor"
            Sensor.TYPE_ACCELEROMETER -> "Estimated steps"
            else -> "Steps"
        })
    }

    private fun advance() {
        val now = SystemClock.elapsedRealtime()
        val w = state.walk
        if (w != null && !state.paused) state = state.copy(walk = w.copy(elapsed = w.elapsed + now - lastTick))
        lastTick = now
        val current = LocalDate.now().toString()
        if (current != date) {
            val prev = StepDay(date,state.today)
            queue.trySend { dao.save(prev) }
            date = current
            state = state.copy(today = 0)
        }
    }

    private suspend fun persist() {
        state.walk?.let { if (dao.update(it) == 0) { stopSelf(); return } }
        val day = StepDay(date,state.today)
        if (lastSaved != day) {
            dao.save(day)
            lastSaved = day
        }
    }

    private suspend fun tick() {
        if (!state.active) return
        advance()
        if (lastTick < nextSave) return
        nextSave = lastTick + 5000
        persist()
        if (Build.VERSION.SDK_INT < 33 || granted(POST_NOTIFICATIONS))
            getSystemService(NotificationManager::class.java).notify(670,notification())
        val minutes = getSharedPreferences("movement",0).getInt("interval",0)
        if (minutes > 0 && state.sensor != "No step sensor" && LocalTime.now().hour in 8..21 && lastTick - lastMove >= minutes * 60000L) {
            showNotice(671,mobileNotice("activity","Movement breaks","Time to move")
                .setContentText("No steps in $minutes minutes").setAutoCancel(true))
            lastMove = lastTick
        }
    }

    @SuppressLint("MissingPermission")
    private fun locate() {
        breakLine = true
        if (granted(ACCESS_FINE_LOCATION) && locations.isProviderEnabled(LocationManager.GPS_PROVIDER))
            locations.requestLocationUpdates(LocationManager.GPS_PROVIDER,2000L,3f,this)
        else state = state.copy(gps = false)
    }

    override fun onLocationChanged(loc: Location) {
        val id = state.walk?.start ?: return
        if (!state.gps || state.paused || !loc.hasAccuracy() || loc.accuracy > 50 ||
            SystemClock.elapsedRealtimeNanos() - loc.elapsedRealtimeNanos > 20_000_000_000L) return
        queue.trySend {
            val w = state.walk ?: return@trySend
            if (id != w.start || state.paused) return@trySend
            val previous = state.trace.lastOrNull()
            val point = Fix(id,loc.time,loc.latitude,loc.longitude,breakLine || previous == null || loc.time-previous.time > 90000)
            if (previous != null && point.time <= previous.time) return@trySend
            val length = FloatArray(1)
            if (!point.segment && previous != null) {
                Location.distanceBetween(previous.lat,previous.lon,point.lat,point.lon,length)
                if (length[0] < 3 || length[0] * 1000 > (loc.time-previous.time)*12) return@trySend
            }
            dao.append(point)
            breakLine = false
            state = state.copy(walk = w.copy(meters = w.meters+length[0]),trace = state.trace+point)
        }
    }
    override fun onProviderDisabled(provider: String) { breakLine = true }
    override fun onProviderEnabled(provider: String) = Unit
    @Deprecated("Legacy GPS callback")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    override fun onSensorChanged(event: SensorEvent) {
        val delta = when (event.sensor.type) {
            Sensor.TYPE_STEP_COUNTER -> {
                val n = event.values[0].toInt()
                val d = n - (lastSteps ?: n)
                lastSteps = n
                d.coerceAtLeast(0)
            }
            Sensor.TYPE_STEP_DETECTOR -> 1
            else -> {
                val (x,y,z) = event.values
                if (peaks.sample(event.timestamp/1_000_000,sqrt(x*x+y*y+z*z))) 1 else 0
            }
        }
        if (delta > 0) queue.trySend {
            lastMove = SystemClock.elapsedRealtime()
            val w = state.walk
            state = state.copy(today = state.today+delta,
                walk = if (w != null && !state.paused) w.copy(steps = w.steps+delta) else w)
        }
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    override fun onDestroy() {
        if (current === this) current = null
        sensors.unregisterListener(this)
        locations.removeUpdates(this)
        scope.cancel()
        live.value = Motion()
        super.onDestroy()
    }
}
