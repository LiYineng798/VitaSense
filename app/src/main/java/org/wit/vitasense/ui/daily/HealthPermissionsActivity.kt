package org.wit.vitasense.ui.daily

class HealthPermissionsActivity : androidx.appcompat.app.AppCompatActivity() {
    override fun onCreate(state: android.os.Bundle?) {
        super.onCreate(state)
        setContentView(column().apply {
            label("Health Connect",24,ink,true)
            label("VitaSense reads the past seven days of sleep and heart rate when you choose Import. Readings are stored on this device and excluded from account sync. Summaries can be shared with AI or family if you enable sharing.")
            label("Clear local readings in Settings. Revoke access in Health Connect.")
            button("Done") { finish() }
        })
    }
}
