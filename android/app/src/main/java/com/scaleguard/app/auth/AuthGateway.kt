package com.scaleguard.app.auth

import com.google.android.gms.tasks.Task
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth

object AuthGateway {
    private var pendingSignIn: Task<AuthResult>? = null

    @Synchronized
    fun ensureSignedIn(
        auth: FirebaseAuth,
        onSuccess: () -> Unit,
        onFailure: (Exception) -> Unit
    ) {
        if (auth.currentUser != null) {
            onSuccess()
            return
        }
        val task = pendingSignIn ?: auth.signInAnonymously().also { pendingSignIn = it }
        task.addOnSuccessListener {
            pendingSignIn = null
            onSuccess()
        }.addOnFailureListener { e ->
            pendingSignIn = null
            onFailure(e)
        }
    }
}
