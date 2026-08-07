package com.scaleguard.app.firestore

import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class RawEventWriterTest {
    @Test
    fun `recordYemeksepetiEvent writes source, rawText, and detectedAt to a new rawEvents doc`() {
        val firestore = mock<FirebaseFirestore>()
        val collection = mock<CollectionReference>()
        val document = mock<DocumentReference>()
        val setTask = mock<Task<Void>>()
        whenever(firestore.collection("rawEvents")).thenReturn(collection)
        whenever(collection.document()).thenReturn(document)
        whenever(document.set(any<Map<String, Any>>())).thenReturn(setTask)
        whenever(setTask.addOnFailureListener(any())).thenReturn(setTask)

        val writer = RawEventWriter(firestore)
        writer.recordYemeksepetiEvent("Siparişiniz alındı!", 1754598600000L)

        val captor = argumentCaptor<Map<String, Any>>()
        verify(document).set(captor.capture())
        assertEquals("yemeksepeti", captor.firstValue["source"])
        assertEquals("Siparişiniz alındı!", captor.firstValue["rawText"])
        assertEquals(1754598600000L, captor.firstValue["detectedAt"])
    }
}
