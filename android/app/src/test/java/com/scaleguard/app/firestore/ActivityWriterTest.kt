package com.scaleguard.app.firestore

import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.scaleguard.app.health.ActivitySnapshot
import com.scaleguard.app.health.VitalsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class ActivityWriterTest {
    @Test
    fun `recordActivity writes steps, exerciseMinutes, calories, and syncedAt to activity by date doc`() {
        val firestore = mock<FirebaseFirestore>()
        val collection = mock<CollectionReference>()
        val document = mock<DocumentReference>()
        val setTask = mock<Task<Void>>()
        whenever(firestore.collection("activity")).thenReturn(collection)
        whenever(collection.document("2026-08-07")).thenReturn(document)
        whenever(document.set(any<Map<String, Any>>())).thenReturn(setTask)
        whenever(setTask.addOnFailureListener(any())).thenReturn(setTask)

        val writer = ActivityWriter(firestore)
        writer.recordActivity(
            dateStr = "2026-08-07",
            snapshot = ActivitySnapshot(steps = 8342, exerciseMinutes = 25, calories = 2140),
            vitals = VitalsSnapshot(
                avgHeartRate = null,
                sleepMinutes = null,
                bloodPressureSystolic = null,
                bloodPressureDiastolic = null
            ),
            syncedAt = 1754598600000L
        )

        val captor = argumentCaptor<Map<String, Any>>()
        verify(document).set(captor.capture())
        assertEquals(8342L, captor.firstValue["steps"])
        assertEquals(25L, captor.firstValue["exerciseMinutes"])
        assertEquals(2140L, captor.firstValue["calories"])
        assertEquals(1754598600000L, captor.firstValue["syncedAt"])
        assertFalse("null vitals fields must be omitted, not written as null", captor.firstValue.containsKey("avgHeartRate"))
        assertFalse(captor.firstValue.containsKey("sleepMinutes"))
        assertFalse(captor.firstValue.containsKey("bloodPressureSystolic"))
        assertFalse(captor.firstValue.containsKey("bloodPressureDiastolic"))
    }

    @Test
    fun `recordActivity includes vitals fields when present`() {
        val firestore = mock<FirebaseFirestore>()
        val collection = mock<CollectionReference>()
        val document = mock<DocumentReference>()
        val setTask = mock<Task<Void>>()
        whenever(firestore.collection("activity")).thenReturn(collection)
        whenever(collection.document("2026-08-07")).thenReturn(document)
        whenever(document.set(any<Map<String, Any>>())).thenReturn(setTask)
        whenever(setTask.addOnFailureListener(any())).thenReturn(setTask)

        val writer = ActivityWriter(firestore)
        writer.recordActivity(
            dateStr = "2026-08-07",
            snapshot = ActivitySnapshot(steps = 8342, exerciseMinutes = 25, calories = 2140),
            vitals = VitalsSnapshot(
                avgHeartRate = 68,
                sleepMinutes = 410,
                bloodPressureSystolic = 118.0,
                bloodPressureDiastolic = 76.0
            ),
            syncedAt = 1754598600000L
        )

        val captor = argumentCaptor<Map<String, Any>>()
        verify(document).set(captor.capture())
        assertEquals(68L, captor.firstValue["avgHeartRate"])
        assertEquals(410L, captor.firstValue["sleepMinutes"])
        assertEquals(118.0, captor.firstValue["bloodPressureSystolic"])
        assertEquals(76.0, captor.firstValue["bloodPressureDiastolic"])
        assertTrue(captor.firstValue.containsKey("steps"))
    }
}
