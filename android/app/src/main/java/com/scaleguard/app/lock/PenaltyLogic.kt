package com.scaleguard.app.lock

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

object PenaltyLogic {

    private const val TAG = "PenaltyLogic"

    fun applyYemeksepetiPenalty(firestore: FirebaseFirestore, dateStr: String, eventId: String) {
        val violationRef = firestore.collection("violations").document(eventId)
        val stateRef = firestore.document("state/current")

        firestore.runTransaction { transaction ->
            val existing = transaction.get(violationRef)
            if (existing.exists()) {
                return@runTransaction null
            }
            transaction.set(
                violationRef,
                mapOf(
                    "date" to dateStr,
                    "type" to "yemeksepeti_order",
                    "createdAt" to System.currentTimeMillis(),
                    "dismissed" to false
                )
            )
            transaction.set(
                stateRef,
                mapOf(
                    "locked" to true,
                    "streak" to 0L,
                    "lastUpdated" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            )
            null
        }.addOnFailureListener { e ->
            Log.e(TAG, "Failed to apply Yemeksepeti penalty for event $eventId", e)
        }
    }
}
