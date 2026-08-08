package com.scaleguard.app.notifications

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.scaleguard.app.auth.AuthGateway
import com.scaleguard.app.firestore.RawEventWriter
import com.scaleguard.app.lock.PenaltyLogic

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
        AuthGateway.ensureSignedIn(
            auth = FirebaseAuth.getInstance(),
            onSuccess = {
                val eventId = detectedAt.toString()
                writer.recordYemeksepetiEvent(rawText, detectedAt)
                PenaltyLogic.applyYemeksepetiPenalty(
                    firestore = FirebaseFirestore.getInstance(),
                    dateStr = todayIstanbulDateString(),
                    eventId = eventId
                )
            },
            onFailure = { e ->
                Log.e(TAG, "Could not authenticate to record Yemeksepeti event, dropping it", e)
            }
        )
    }

    private fun todayIstanbulDateString(): String {
        val formatter = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.forLanguageTag("tr"))
        formatter.timeZone = java.util.TimeZone.getTimeZone("Europe/Istanbul")
        return formatter.format(java.util.Date())
    }
}
