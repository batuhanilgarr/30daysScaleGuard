package com.scaleguard.app.notifications

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.scaleguard.app.firestore.RawEventWriter

class YemeksepetiNotificationListenerService : NotificationListenerService() {

    companion object {
        private const val TAG = "YemeksepetiListener"
    }

    private val writer by lazy { RawEventWriter(FirebaseFirestore.getInstance()) }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence("android.title")?.toString()
        val text = extras.getCharSequence("android.text")?.toString()

        if (!YemeksepetiNotificationMatcher.isYemeksepetiOrderNotification(sbn.packageName, title, text)) {
            return
        }

        val rawText = "${title.orEmpty()} ${text.orEmpty()}".trim()
        val detectedAt = System.currentTimeMillis()
        recordEventWhenAuthenticated(rawText, detectedAt)
    }

    private fun recordEventWhenAuthenticated(rawText: String, detectedAt: Long) {
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser != null) {
            writer.recordYemeksepetiEvent(rawText, detectedAt)
            return
        }
        auth.signInAnonymously()
            .addOnSuccessListener { writer.recordYemeksepetiEvent(rawText, detectedAt) }
            .addOnFailureListener { e ->
                Log.e(TAG, "Could not authenticate to record Yemeksepeti event, dropping it", e)
            }
    }
}
