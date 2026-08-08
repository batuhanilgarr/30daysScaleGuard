# 30daysScaleGuard — Client-Side Penalty Logic Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Port the Cloud Functions `applyYemeksepetiPenalty` logic (Firestore backend plan, Task 5) to Kotlin and call it directly from the Android app's `YemeksepetiNotificationListenerService`, so the penalty system works without deploying any Cloud Functions (avoiding the Blaze plan's mandatory prepayment).

**Architecture:** A new `PenaltyLogic` class in `com.scaleguard.app.lock`, using the Firestore Android client SDK's transaction API (`Firestore.runTransaction`), mirrors the already-tested TypeScript logic: writes an idempotent `violations` doc keyed by a caller-supplied event ID, and resets `state/current` to `{ locked: true, streak: 0 }` — inside one transaction, exactly like the backend version. `YemeksepetiNotificationListenerService` calls it directly instead of only writing to `rawEvents` and waiting for a server-side trigger that no longer exists.

**Tech Stack:** Kotlin, Firebase Firestore Android SDK (already a dependency), JUnit + Mockito (already set up from the Android plan).

---

## File Structure

- `android/app/src/main/java/com/scaleguard/app/lock/PenaltyLogic.kt` — the ported transaction logic
- `android/app/src/test/java/com/scaleguard/app/lock/PenaltyLogicTest.kt`
- Modify: `android/app/src/main/java/com/scaleguard/app/notifications/YemeksepetiNotificationListenerService.kt` — call `PenaltyLogic` directly after a successful `RawEventWriter` write

---

### Task 1: PenaltyLogic (TDD)

**Files:**
- Create: `android/app/src/main/java/com/scaleguard/app/lock/PenaltyLogic.kt`
- Test: `android/app/src/test/java/com/scaleguard/app/lock/PenaltyLogicTest.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
// android/app/src/test/java/com/scaleguard/app/lock/PenaltyLogicTest.kt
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

        whenever(firestore.runTransaction(any<Transaction.Function<Unit>>())).thenAnswer { invocation ->
            val function = invocation.getArgument<Transaction.Function<Unit>>(0)
            function.apply(transaction)
            mock<Task<Unit>>()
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

        whenever(firestore.runTransaction(any<Transaction.Function<Unit>>())).thenAnswer { invocation ->
            val function = invocation.getArgument<Transaction.Function<Unit>>(0)
            function.apply(transaction)
            mock<Task<Unit>>()
        }

        PenaltyLogic.applyYemeksepetiPenalty(firestore, "2026-08-08", "event-1")

        verify(transaction, org.mockito.kotlin.never()).set(any<DocumentReference>(), any<Map<String, Any>>())
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

```bash
cd /Users/bhan/Desktop/30daysScaleGuard/android
export JAVA_HOME="/opt/homebrew/opt/openjdk@17"
export PATH="$JAVA_HOME/bin:$PATH"
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew testDebugUnitTest --tests "com.scaleguard.app.lock.PenaltyLogicTest"
```
Expected: FAIL — `unresolved reference: PenaltyLogic` (compile error).

- [ ] **Step 3: Write the implementation**

```kotlin
// android/app/src/main/java/com/scaleguard/app/lock/PenaltyLogic.kt
package com.scaleguard.app.lock

import com.google.firebase.firestore.FirebaseFirestore

object PenaltyLogic {
    fun applyYemeksepetiPenalty(firestore: FirebaseFirestore, dateStr: String, eventId: String) {
        val violationRef = firestore.collection("violations").document(eventId)
        val stateRef = firestore.document("state/current")

        firestore.runTransaction { transaction ->
            val existing = transaction.get(violationRef)
            if (existing.exists()) {
                return@runTransaction null
            }
            transaction.set(
                violationRef,
                mapOf(
                    "date" to dateStr,
                    "type" to "yemeksepeti_order",
                    "createdAt" to System.currentTimeMillis(),
                    "dismissed" to false
                )
            )
            transaction.set(
                stateRef,
                mapOf(
                    "locked" to true,
                    "streak" to 0L,
                    "lastUpdated" to System.currentTimeMillis()
                ),
                com.google.firebase.firestore.SetOptions.merge()
            )
            null
        }
    }
}
```

- [ ] **Step 4: Run the test to verify it passes**

Same command as Step 2.
Expected: PASS (2 tests).

- [ ] **Step 5: Commit**

```bash
cd /Users/bhan/Desktop/30daysScaleGuard
git add android/app/src/main/java/com/scaleguard/app/lock/PenaltyLogic.kt android/app/src/test/java/com/scaleguard/app/lock/PenaltyLogicTest.kt
git commit -m "feat: port applyYemeksepetiPenalty to Kotlin (replaces Cloud Functions trigger)"
```

---

### Task 2: Wire PenaltyLogic into the NotificationListenerService

**Files:**
- Modify: `android/app/src/main/java/com/scaleguard/app/notifications/YemeksepetiNotificationListenerService.kt`

- [ ] **Step 1: Update the service to call `PenaltyLogic` after a successful write**

Change `recordEventWhenAuthenticated` from:
```kotlin
    private fun recordEventWhenAuthenticated(rawText: String, detectedAt: Long) {
        AuthGateway.ensureSignedIn(
            auth = FirebaseAuth.getInstance(),
            onSuccess = { writer.recordYemeksepetiEvent(rawText, detectedAt) },
            onFailure = { e ->
                Log.e(TAG, "Could not authenticate to record Yemeksepeti event, dropping it", e)
            }
        )
    }
```
to:
```kotlin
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
```
Add `import com.scaleguard.app.lock.PenaltyLogic` to the file's imports.

(Note: `eventId = detectedAt.toString()` is a simple idempotency key — `detectedAt` is `System.currentTimeMillis()` at detection time, unique enough per real-world notification for this personal single-device app; two genuinely distinct orders will essentially never share the same millisecond.)

- [ ] **Step 2: Build to confirm it compiles**

```bash
cd /Users/bhan/Desktop/30daysScaleGuard/android
export JAVA_HOME="/opt/homebrew/opt/openjdk@17"
export PATH="$JAVA_HOME/bin:$PATH"
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew assembleDebug
```
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 3: Install on the connected device and verify end-to-end using the existing debug test hook**

```bash
/opt/homebrew/bin/adb install -r app/build/outputs/apk/debug/app-debug.apk
/opt/homebrew/bin/adb shell logcat -c
/opt/homebrew/bin/adb shell am broadcast -a com.scaleguard.app.DEBUG_TEST_EVENT -p com.scaleguard.app
sleep 3
/opt/homebrew/bin/adb logcat -d | grep -E "DebugTestEvent|RawEventWriter|ScaleGuardApp"
```
Expected: `Test event written to rawEvents` log line, no errors.

Note: `DebugTestEventReceiver` (already in the tree from manual testing) calls `RawEventWriter` directly, not `YemeksepetiNotificationListenerService.onNotificationPosted` — so this verification step confirms the write path still works after this change, but does NOT exercise the new `PenaltyLogic` call (that only runs from the real notification-listener path). To verify `PenaltyLogic` itself end-to-end, check the Firestore Console's `state/current` and `violations` collections after the debug receiver runs `RawEventWriter` — they will NOT change from this specific step (expected, this step only checks the write path didn't break). A full end-to-end check of `PenaltyLogic` requires either a real Yemeksepeti notification, or (better, cheaper to set up) extending `DebugTestEventReceiver` to also call `PenaltyLogic.applyYemeksepetiPenalty` — that extension is intentionally left out of this plan's scope; do it as a follow-up manual step if verification is needed before a real order arrives.

- [ ] **Step 4: Run the full unit test suite**

```bash
cd /Users/bhan/Desktop/30daysScaleGuard/android
export JAVA_HOME="/opt/homebrew/opt/openjdk@17"
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew testDebugUnitTest
```
Expected: PASS (10 tests: 5 matcher + 1 writer + 2 auth gateway + 2 penalty logic).

- [ ] **Step 5: Commit**

```bash
cd /Users/bhan/Desktop/30daysScaleGuard
git add android/app/src/main/java/com/scaleguard/app/notifications/YemeksepetiNotificationListenerService.kt
git commit -m "feat: apply penalty directly from NotificationListenerService instead of waiting on a Cloud Functions trigger"
```

## Self-Review

- **Spec coverage:** Design spec's 2026-08-08 architecture update requires `applyYemeksepetiPenalty` to move client-side and be called directly from the notification listener — ✓ Task 1 (port) + Task 2 (wiring). `checkAndLockIfMissing`/`clearLockOnWeightLog` are explicitly out of scope per the spec note (deferred to the Wear OS plan).
- **Placeholder scan:** none found. Task 2's Step 3 note is an explicit, deliberate scope boundary (not a hidden TBD) — it says exactly what is and isn't verified and why.
- **Type consistency:** `PenaltyLogic.applyYemeksepetiPenalty(firestore: FirebaseFirestore, dateStr: String, eventId: String)` signature is identical between its test (Task 1) and its call site (Task 2).
