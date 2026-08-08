package com.scaleguard.app

import android.app.Application
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.scaleguard.app.auth.AuthGateway
import com.scaleguard.app.health.ActivitySyncWorker

class ScaleGuardApplication : Application() {

    companion object {
        private const val TAG = "ScaleGuardApp"
    }

    override fun onCreate() {
        super.onCreate()
        AuthGateway.ensureSignedIn(
            auth = FirebaseAuth.getInstance(),
            onSuccess = { Log.i(TAG, "Anonymous sign-in succeeded") },
            onFailure = { e -> Log.e(TAG, "Anonymous sign-in failed", e) }
        )
        ActivitySyncWorker.schedule(this)
    }
}
