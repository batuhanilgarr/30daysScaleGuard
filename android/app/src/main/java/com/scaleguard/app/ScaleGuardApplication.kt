package com.scaleguard.app

import android.app.Application
import com.google.firebase.auth.FirebaseAuth

class ScaleGuardApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser == null) {
            auth.signInAnonymously()
        }
    }
}
