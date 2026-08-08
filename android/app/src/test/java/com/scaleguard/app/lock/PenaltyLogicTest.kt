package com.scaleguard.app.lock

import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Transaction
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class PenaltyLogicTest {
    @Test
    fun `writes a violation doc keyed by eventId and resets state to locked with streak 0`() {
        val firestore = mock<FirebaseFirestore>()
        val collection = mock<CollectionReference>()
        val violationRef = mock<DocumentReference>()
        val stateRef = mock<DocumentReference>()
        val transaction = mock<Transaction>()
        val violationSnapshot = mock<DocumentSnapshot>()

        whenever(firestore.collection("violations")).thenReturn(collection)
        whenever(collection.document("event-1")).thenReturn(violationRef)
        whenever(firestore.document("state/current")).thenReturn(stateRef)
        whenever(transaction.get(violationRef)).thenReturn(violationSnapshot)
        whenever(violationSnapshot.exists()).thenReturn(false)

        val transactionTask = mock<Task<Unit>>()
        whenever(transactionTask.addOnFailureListener(any())).thenReturn(transactionTask)
        whenever(firestore.runTransaction(any<Transaction.Function<Unit>>())).thenAnswer { invocation ->
            val function = invocation.getArgument<Transaction.Function<Unit>>(0)
            function.apply(transaction)
            transactionTask
        }

        PenaltyLogic.applyYemeksepetiPenalty(firestore, "2026-08-08", "event-1")

        val violationCaptor = argumentCaptor<Map<String, Any>>()
        verify(transaction).set(org.mockito.kotlin.eq(violationRef), violationCaptor.capture())
        assertEquals("2026-08-08", violationCaptor.firstValue["date"])
        assertEquals("yemeksepeti_order", violationCaptor.firstValue["type"])
        assertEquals(false, violationCaptor.firstValue["dismissed"])

        val stateCaptor = argumentCaptor<Map<String, Any>>()
        verify(transaction).set(org.mockito.kotlin.eq(stateRef), stateCaptor.capture(), any())
        assertEquals(true, stateCaptor.firstValue["locked"])
        assertEquals(0L, stateCaptor.firstValue["streak"])
    }

    @Test
    fun `is a no-op when a violation with the same eventId already exists`() {
        val firestore = mock<FirebaseFirestore>()
        val collection = mock<CollectionReference>()
        val violationRef = mock<DocumentReference>()
        val stateRef = mock<DocumentReference>()
        val transaction = mock<Transaction>()
        val violationSnapshot = mock<DocumentSnapshot>()

        whenever(firestore.collection("violations")).thenReturn(collection)
        whenever(collection.document("event-1")).thenReturn(violationRef)
        whenever(firestore.document("state/current")).thenReturn(stateRef)
        whenever(transaction.get(violationRef)).thenReturn(violationSnapshot)
        whenever(violationSnapshot.exists()).thenReturn(true)

        val transactionTask = mock<Task<Unit>>()
        whenever(transactionTask.addOnFailureListener(any())).thenReturn(transactionTask)
        whenever(firestore.runTransaction(any<Transaction.Function<Unit>>())).thenAnswer { invocation ->
            val function = invocation.getArgument<Transaction.Function<Unit>>(0)
            function.apply(transaction)
            transactionTask
        }

        PenaltyLogic.applyYemeksepetiPenalty(firestore, "2026-08-08", "event-1")

        verify(transaction, org.mockito.kotlin.never()).set(any<DocumentReference>(), any<Map<String, Any>>())
    }
}
