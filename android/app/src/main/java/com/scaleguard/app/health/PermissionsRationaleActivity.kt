package com.scaleguard.app.health

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

// Required by Health Connect on Android 14+: the system links here from the
// Health Connect permissions screen so the user can see why ScaleGuard reads
// step/exercise/calorie data.
// https://developer.android.com/health-and-fitness/guides/health-connect/migrate/migrate-from-android-13-to-14
class PermissionsRationaleActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(
            TextView(this).apply {
                text = "ScaleGuard, aktivite panelini doldurmak için Health Connect'ten " +
                    "adım, egzersiz ve kalori verisini okur. Bu veri sadece kendi " +
                    "Firestore projene yazılır, başka kimseyle paylaşılmaz."
                setPadding(48, 48, 48, 48)
            }
        )
    }
}
