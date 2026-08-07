package com.scaleguard.app

import android.app.Application
import android.util.Log
import com.google.firebase.auth.FirebaseAuth

class ScaleGuardApplication : Application() {

    companion object {
        private const val TAG = "ScaleGuardApp"
    }

    override fun onCreate() {
        super.onCreate()
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser == null) {
            auth.signInAnonymously()
                .addOnSuccessListener { Log.i(TAG, "Anonymous sign-in succeeded") }
                .addOnFailureListener { e -> Log.e(TAG, "Anonymous sign-in failed", e) }
        }
    }
}
