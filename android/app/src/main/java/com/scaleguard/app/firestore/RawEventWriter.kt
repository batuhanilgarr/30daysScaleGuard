package com.scaleguard.app.firestore

import com.google.firebase.firestore.FirebaseFirestore

class RawEventWriter(private val firestore: FirebaseFirestore) {
    fun recordYemeksepetiEvent(rawText: String, detectedAt: Long) {
        val eventRef = firestore.collection("rawEvents").document()
        eventRef.set(
            mapOf(
                "source" to "yemeksepeti",
                "rawText" to rawText,
                "detectedAt" to detectedAt
            )
        )
    }
}
