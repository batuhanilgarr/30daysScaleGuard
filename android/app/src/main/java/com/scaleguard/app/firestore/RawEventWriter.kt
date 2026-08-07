package com.scaleguard.app.firestore

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore

class RawEventWriter(private val firestore: FirebaseFirestore) {

    companion object {
        private const val TAG = "RawEventWriter"
    }

    fun recordYemeksepetiEvent(rawText: String, detectedAt: Long) {
        val eventRef = firestore.collection("rawEvents").document()
        eventRef.set(
            mapOf(
                "source" to "yemeksepeti",
                "rawText" to rawText,
                "detectedAt" to detectedAt
            )
        ).addOnFailureListener { e ->
            Log.e(TAG, "Failed to write rawEvents document", e)
        }
    }
}
