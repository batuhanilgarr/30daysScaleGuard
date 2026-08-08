// android/app/src/main/java/com/scaleguard/app/MainActivity.kt
package com.scaleguard.app

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.health.connect.client.PermissionController
import com.scaleguard.app.health.ActivitySyncWorker
import com.scaleguard.app.health.HealthConnectPermissions

class MainActivity : AppCompatActivity() {

    private val requestHealthConnectPermissions =
        registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
            if (granted.containsAll(HealthConnectPermissions.REQUIRED)) {
                ActivitySyncWorker.runOnce(applicationContext)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        layout.addView(TextView(this).apply { text = "30daysScaleGuard" })
        layout.addView(Button(this).apply {
            text = "Bildirim İzni Ayarlarını Aç"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        })
        layout.addView(Button(this).apply {
            text = "Health Connect İzinlerini İste"
            setOnClickListener {
                requestHealthConnectPermissions.launch(HealthConnectPermissions.REQUIRED)
            }
        })
        setContentView(layout)
    }
}
