package com.scaleguard.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.scaleguard.app.auth.AuthGateway
import com.scaleguard.app.firestore.RawEventWriter

// Debug-only test hook: lets us simulate a Yemeksepeti order event via
// `adb shell am broadcast -a com.scaleguard.app.DEBUG_TEST_EVENT -p com.scaleguard.app`
// without needing a real notification, to verify the Firestore -> Cloud Function
// -> penalty pipeline end-to-end.
class DebugTestEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.i(TAG, "Simulating a Yemeksepeti order event for testing")
        val writer = RawEventWriter(FirebaseFirestore.getInstance())
        AuthGateway.ensureSignedIn(
            auth = FirebaseAuth.getInstance(),
            onSuccess = {
                writer.recordYemeksepetiEvent(
                    rawText = "TEST: Siparişiniz alındı! (manuel test tetikleyicisi)",
                    detectedAt = System.currentTimeMillis()
                )
                Log.i(TAG, "Test event written to rawEvents")
            },
            onFailure = { e -> Log.e(TAG, "Auth failed, could not write test event", e) }
        )
    }

    companion object {
        private const val TAG = "DebugTestEvent"
    }
}
