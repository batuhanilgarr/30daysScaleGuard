package com.scaleguard.app.firestore

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.scaleguard.app.health.ActivitySnapshot
import com.scaleguard.app.health.VitalsSnapshot

class ActivityWriter(private val firestore: FirebaseFirestore) {

    companion object {
        private const val TAG = "ActivityWriter"
    }

    fun recordActivity(
        dateStr: String,
        snapshot: ActivitySnapshot,
        vitals: VitalsSnapshot,
        syncedAt: Long
    ) {
        val activityRef = firestore.collection("activity").document(dateStr)
        val data = buildMap<String, Any> {
            put("steps", snapshot.steps)
            put("exerciseMinutes", snapshot.exerciseMinutes)
            put("calories", snapshot.calories)
            put("syncedAt", syncedAt)
            vitals.avgHeartRate?.let { put("avgHeartRate", it) }
            vitals.sleepMinutes?.let { put("sleepMinutes", it) }
            vitals.bloodPressureSystolic?.let { put("bloodPressureSystolic", it) }
            vitals.bloodPressureDiastolic?.let { put("bloodPressureDiastolic", it) }
        }
        activityRef.set(data).addOnFailureListener { e ->
            Log.e(TAG, "Failed to write activity/$dateStr document", e)
        }
    }
}
