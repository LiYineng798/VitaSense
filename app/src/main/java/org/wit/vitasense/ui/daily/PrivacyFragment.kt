package org.wit.vitasense.ui.daily

import android.app.KeyguardManager
import android.view.WindowManager
import android.widget.LinearLayout
import com.google.android.material.materialswitch.MaterialSwitch

class PrivacyFragment : DailyScreen("Privacy") {
    override suspend fun render(root: LinearLayout) {
        val privacy = app.privacy
        fun LinearLayout.toggle(title: String,key: String, update: (Boolean) -> Unit = {}): MaterialSwitch {
            val switch = MaterialSwitch(ctx).apply {
                text = title
                textSize = 16f
                setTextColor(ctx.tint(ink))
                minimumHeight = ctx.dp(56)
                isChecked = privacy.enabled(key)
                setOnCheckedChangeListener { _, on ->
                    if (on && key == "lock" && !ctx.getSystemService(KeyguardManager::class.java).isDeviceSecure) {
                        message("Set a device screen lock first")
                        isChecked = false
                    }
                    privacy.set(key,isChecked)
                    update(isChecked)
                }
            }
            addView(switch,-1,-2)
            return switch
        }
        root.box().apply {
            toggle("Lock on return","lock")
            toggle("Block screenshots","secure") { on ->
                val window = requireActivity().window
                val flag = WindowManager.LayoutParams.FLAG_SECURE
                if (on) window.addFlags(flag) else window.clearFlags(flag)
            }
        }
        root.box().apply {
            label("AI chat",18,ink,true)
            toggle("Health summary","chatHealth")
            lateinit var notes: MaterialSwitch
            val mood = toggle("Mood","chatMood") { on ->
                notes.isEnabled = on
                if (!on) notes.isChecked = false
            }
            notes = toggle("Journal notes","chatNotes")
            notes.isEnabled = mood.isChecked
            label("Selected data goes to the AI provider with each message.",14,muted)
        }
        root.box().apply {
            label("Cloud sync",18,ink,true)
            toggle("Include journal notes","cloudNotes")
            label("Sync includes mood, sleep and heart rate. Health Connect and practice logs are excluded.",14,muted)
        }
    }
}
