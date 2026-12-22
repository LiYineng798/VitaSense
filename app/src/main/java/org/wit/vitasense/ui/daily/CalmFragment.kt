package org.wit.vitasense.ui.daily

import android.media.*
import android.os.SystemClock
import android.view.*
import android.widget.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlin.math.*
import org.wit.vitasense.R
import org.wit.vitasense.db.CalmSession

class CalmFragment : DailyScreen("Calm space") {
    private var timer: Job? = null
    private var paused = false
    private var audio: AudioTrack? = null
    private var pauseAction: (() -> Unit)? = null

    override suspend fun render(root: LinearLayout) {
        val box = root.box()
        val before = box.scale("Tension")
        val minutes = box.options(listOf("1 min","3 min","5 min"),listOf("1 min"))
        val sound = androidx.appcompat.widget.SwitchCompat(ctx).apply {
            text = "Soft noise"
            minimumHeight = ctx.dp(48)
        }
        box.addView(sound,-1,-2)
        fun seconds() = minutes().first().substringBefore(" ").toInt() * 60
        root.button("Breathe") { begin(before.progress, seconds(), sound.isChecked) }
        root.box().apply {
            row("Five senses") { senses(before.progress) }
            row("AI chat") { go(R.id.aiChatFragment) }
            row("Trusted contacts") { go(R.id.familySafetyFragment) }
        }
        val history = repo.local.sessions()
        if (history.isNotEmpty()) root.box().apply {
            label("Recent sessions",17,ink,true)
            history.forEach {
                val date = Instant.ofEpochMilli(it.time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d", java.util.Locale.ENGLISH))
                row("$date  ·  ${it.practice}", "${it.before} → ${it.after}")
            }
        }
    }

    private fun stage() = content.run { removeAllViews(); box() }

    private fun begin(before: Int, seconds: Int, sound: Boolean) {
        val panel = stage()
        val ring = FrameLayout(ctx)
        val circle = View(ctx).apply { round(soft,120) }
        panel.addView(ring,-1,ctx.dp(226))
        ring.addView(circle,FrameLayout.LayoutParams(ctx.dp(220),ctx.dp(220),Gravity.CENTER))
        val cue = TextView(ctx).apply {
            gravity = Gravity.CENTER
            textSize = 23f
            setTextColor(ctx.tint(accent))
        }
        ring.addView(cue,-1,-1)
        cue.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        val remaining = panel.label("",30,ink,true).apply { gravity = Gravity.CENTER }
        paused = false
        if (sound) audio = runCatching { noise().also { it.play() } }.getOrNull()
        val pause = panel.button("Pause") { pauseAction?.invoke() }
        pauseAction = {
            paused = !paused
            pause.text = if (paused) "Resume" else "Pause"
            if (paused) audio?.pause() else audio?.play()
        }
        panel.row("End session") { stop(); refresh() }
        timer = viewLifecycleOwner.lifecycleScope.launch {
            var elapsed = 0L
            var last = SystemClock.elapsedRealtime()
            while (elapsed < seconds * 1000L) {
                val now = SystemClock.elapsedRealtime()
                if (!paused) elapsed += now - last
                last = now
                val t = (elapsed % 10000L) / 1000f
                val fraction = if (t < 4) t / 4 else (10-t) / 6
                val scale = 0.63f + 0.37f * (1 - cos(PI * fraction).toFloat()) / 2
                circle.scaleX = scale
                circle.scaleY = scale
                if (android.animation.ValueAnimator.areAnimatorsEnabled().not()) {
                    circle.scaleX = 1f; circle.scaleY = 1f
                }
                val phase = if (paused) "Paused" else if (t < 4) "Inhale" else "Exhale"
                if (cue.text != phase) cue.text = phase
                val left = (seconds - elapsed.toInt()/1000).coerceAtLeast(0)
                val time = "%d:%02d".format(left/60,left%60)
                if (remaining.text != time) remaining.text = time
                delay(32)
            }
            stop()
            finish("Breathing", before, seconds)
        }
    }

    private fun noise(): AudioTrack {
        val rate = 16000
        var sample = 0.0
        val data = ShortArray(rate * 4) { i ->
            sample = sample * 0.94 + kotlin.random.Random.nextDouble(-1.0,1.0)
            (sample * 280 * min(1.0, min(i,rate * 4 - i) / 400.0)).toInt().toShort()
        }
        return AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(data.size * 2).build().apply {
                write(data,0,data.size)
                setLoopPoints(0,data.size,-1)
            }
    }

    private fun senses(before: Int) {
        val cues = listOf("Things you see","Things you can touch","Sounds you hear","Scents you notice","Taste you notice")
        val panel = stage()
        val count = panel.label("5",54,accent,true)
        val cue = panel.label(cues.first(),22,ink,true)
        var index = 0
        val start = SystemClock.elapsedRealtime()
        panel.button("Next") {
            index++
            if (index == cues.size) finish("Senses",before,((SystemClock.elapsedRealtime()-start)/1000).toInt())
            else {
                count.text = (5-index).toString()
                cue.text = cues[index]
            }
        }
        panel.row("End session") { refresh() }
    }

    private fun finish(name: String, before: Int, seconds: Int) {
        val panel = stage()
        panel.label("Before   $before / 10",16,muted)
        val after = panel.scale("Tension now",before)
        panel.button("Save session") {
            save { repo.local.save(CalmSession(System.currentTimeMillis(),name,seconds,before,after.progress)) }
        }
        panel.row("Discard") { refresh() }
    }

    private fun stop() {
        timer?.cancel()
        timer = null
        audio?.release()
        audio = null
        pauseAction = null
    }

    override fun onPause() {
        if (!paused) pauseAction?.invoke()
        super.onPause()
    }

    override fun onDestroyView() {
        stop()
        super.onDestroyView()
    }
}
