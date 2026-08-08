package com.scaleguard.app.firestore

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.scaleguard.app.health.ActivitySnapshot

class ActivityWriter(private val firestore: FirebaseFirestore) {

    companion object {
        private const val TAG = "ActivityWriter"
    }

    fun recordActivity(dateStr: String, snapshot: ActivitySnapshot, syncedAt: Long) {
        val activityRef = firestore.collection("activity").document(dateStr)
        activityRef.set(
            mapOf(
                "steps" to snapshot.steps,
                "exerciseMinutes" to snapshot.exerciseMinutes,
                "calories" to snapshot.calories,
                "syncedAt" to syncedAt
            )
        ).addOnFailureListener { e ->
            Log.e(TAG, "Failed to write activity/$dateStr document", e)
        }
    }
}
