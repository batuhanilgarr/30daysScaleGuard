package com.scaleguard.app.auth

import com.google.android.gms.tasks.OnSuccessListener
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class AuthGatewayTest {
    @Test
    fun `calls onSuccess immediately when already signed in`() {
        val auth = mock<FirebaseAuth>()
        whenever(auth.currentUser).thenReturn(mock<FirebaseUser>())
        var successCalled = false

        AuthGateway.ensureSignedIn(auth, onSuccess = { successCalled = true }, onFailure = { })

        assertTrue(successCalled)
        verify(auth, never()).signInAnonymously()
    }

    @Test
    fun `shares a single in-flight sign-in across two callers instead of starting a second one`() {
        val auth = mock<FirebaseAuth>()
        whenever(auth.currentUser).thenReturn(null)
        val signInTask = mock<Task<AuthResult>>()
        val successCaptor = argumentCaptor<OnSuccessListener<AuthResult>>()
        whenever(auth.signInAnonymously()).thenReturn(signInTask)
        whenever(signInTask.addOnSuccessListener(successCaptor.capture())).thenReturn(signInTask)
        whenever(signInTask.addOnFailureListener(any())).thenReturn(signInTask)

        var firstCallSucceeded = false
        var secondCallSucceeded = false
        AuthGateway.ensureSignedIn(auth, onSuccess = { firstCallSucceeded = true }, onFailure = { })
        AuthGateway.ensureSignedIn(auth, onSuccess = { secondCallSucceeded = true }, onFailure = { })

        verify(auth, times(1)).signInAnonymously()

        successCaptor.allValues.forEach { it.onSuccess(mock()) }

        assertTrue(firstCallSucceeded)
        assertTrue(secondCallSucceeded)
    }
}
