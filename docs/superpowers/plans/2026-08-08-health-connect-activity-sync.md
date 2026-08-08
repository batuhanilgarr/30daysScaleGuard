# Health Connect Activity Sync Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Read today's step count, exercise duration, and calories burned from Health Connect on a periodic schedule and write them to Firestore's `activity/{date}` collection, so the web dashboard's "Aktivite" panel stops being empty.

**Architecture:** A `CoroutineWorker` (`ActivitySyncWorker`), scheduled every 6 hours via WorkManager from `ScaleGuardApplication`, checks Health Connect availability and permissions, aggregates today's Istanbul-local-day totals via `HealthConnectClient.aggregate`, and writes them through a new `ActivityWriter` (mirrors the existing `RawEventWriter` pattern). A button in `MainActivity` requests the three read permissions on demand. A debug broadcast receiver (mirrors the existing `DebugTestEventReceiver`) lets you trigger a sync immediately instead of waiting for the schedule. If Health Connect isn't available or permission isn't granted, the worker no-ops — the dashboard already renders "Veri yok" for a missing `activity/{date}` doc, so nothing else needs to change for that case.

**Tech Stack:** Kotlin, `androidx.health.connect:connect-client:1.1.0`, `androidx.work:work-runtime-ktx:2.11.2`, existing Firebase Firestore/Auth setup, JUnit + Mockito for unit tests (matching `RawEventWriterTest`'s style).

---

## Plan Amendment (discovered during Task 3)

Task 1 pinned `connect-client:1.1.0` and `work-runtime-ktx:2.11.2` without checking their toolchain requirements against this project's existing Android Gradle Plugin 8.4.0 / compileSdk 34 / Kotlin 1.9.23 setup. Task 3's implementer hit a real build failure:

```
Dependency 'androidx.health.connect:connect-client:1.1.0' requires libraries and
applications that depend on it to compile against version 36 or later of the
Android APIs. :app is currently compiled against android-34. [...]
Recommended action: Update this project's version of the Android Gradle plugin
to one that supports 36, then update this project to use compileSdk of at least 36.
Dependency 'androidx.health.connect:connect-client:1.1.0' requires Android Gradle
plugin 8.9.1 or higher. This build currently uses Android Gradle plugin 8.4.0.
```

(`androidx.work:work-runtime-ktx:2.11.2` has the same requirement.) Both the `android-36` SDK platform and the Gradle 8.11.1 wrapper distribution are already present in this machine's local caches, so **Task 2b** below performs the toolchain upgrade the error recommends, as its own reviewed task — not silently folded into Task 1 or Task 3. Task 3 (`IstanbulDayRange`) itself is unaffected content-wise; it was just blocked until Task 2b lands.

---

### Task 2b: Upgrade Android/Kotlin toolchain (required by Task 1's dependencies)

**Files:**
- Modify: `android/build.gradle.kts`
- Modify: `android/app/build.gradle.kts`
- Modify: `android/gradle/wrapper/gradle-wrapper.properties`

- [ ] **Step 1: Bump the Android Gradle Plugin and Kotlin plugin versions**

In `android/build.gradle.kts`, change:
```kotlin
plugins {
    id("com.android.application") version "8.4.0" apply false
    id("org.jetbrains.kotlin.android") version "1.9.23" apply false
    id("com.google.gms.google-services") version "4.4.2" apply false
}
```
to:
```kotlin
plugins {
    id("com.android.application") version "8.9.1" apply false
    id("org.jetbrains.kotlin.android") version "2.0.20" apply false
    id("com.google.gms.google-services") version "4.4.2" apply false
}
```
(`google-services` plugin version is unrelated to this blocker — leave it unchanged.)

- [ ] **Step 2: Bump compileSdk and targetSdk**

In `android/app/build.gradle.kts`, change:
```kotlin
    compileSdk = 34
```
to:
```kotlin
    compileSdk = 36
```
and change:
```kotlin
        targetSdk = 34
```
to:
```kotlin
        targetSdk = 36
```
Leave `minSdk = 26` unchanged — Health Connect's own runtime minSdk requirement is lower than this project's floor, so it doesn't need to move.

- [ ] **Step 3: Bump the Gradle wrapper**

In `android/gradle/wrapper/gradle-wrapper.properties`, change:
```
distributionUrl=https\://services.gradle.org/distributions/gradle-8.6-bin.zip
```
to:
```
distributionUrl=https\://services.gradle.org/distributions/gradle-8.11.1-bin.zip
```

- [ ] **Step 4: Verify the full existing test suite still passes on the new toolchain**

Run: `cd android && ./gradlew :app:testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`, all pre-existing tests pass (`RawEventWriterTest`, `AuthGatewayTest`, `PenaltyLogicTest`, `YemeksepetiNotificationMatcherTest` — 10 tests total before this task adds any new ones).

- [ ] **Step 5: Verify Task 1's dependencies now resolve cleanly**

Run: `cd android && ./gradlew :app:checkDebugAarMetadata`
Expected: `BUILD SUCCESSFUL` (this is the exact task that failed with the AAR metadata error before this upgrade).

- [ ] **Step 6: Commit**

```bash
git add android/build.gradle.kts android/app/build.gradle.kts android/gradle/wrapper/gradle-wrapper.properties
git commit -m "chore: upgrade AGP/Kotlin/compileSdk/Gradle wrapper for Health Connect 1.1.0 compatibility"
```

---

## File Structure

- `android/app/build.gradle.kts` — add the two new dependencies
- `android/app/src/main/AndroidManifest.xml` — add 3 health read permissions, a `<queries>` entry for the Health Connect provider package, the Android-14 permissions-rationale activity/alias, and the debug receiver
- `android/app/src/main/java/com/scaleguard/app/time/IstanbulDayRange.kt` — pure date/time helper: today's date string + the Instant range for a given date, in Europe/Istanbul. New file because the two existing ad-hoc copies of this logic (in `YemeksepetiNotificationListenerService.kt` and `DebugTestEventReceiver.kt`) only produce a date *string*, not an Instant *range*, which is what aggregate queries need.
- `android/app/src/main/java/com/scaleguard/app/health/ActivitySnapshot.kt` — plain data class: `steps`, `exerciseMinutes`, `calories`
- `android/app/src/main/java/com/scaleguard/app/firestore/ActivityWriter.kt` — writes an `ActivitySnapshot` to `activity/{date}`, mirroring `RawEventWriter`
- `android/app/src/main/java/com/scaleguard/app/health/HealthConnectPermissions.kt` — the `Set<String>` of required read permissions, shared by the worker and `MainActivity`
- `android/app/src/main/java/com/scaleguard/app/health/PermissionsRationaleActivity.kt` — required by Health Connect on Android 14+ so the system's permission screen can link to an explanation
- `android/app/src/main/java/com/scaleguard/app/health/ActivitySyncWorker.kt` — the `CoroutineWorker`: availability/permission check, aggregate read, write, plus `schedule()` and `runOnce()` companion helpers
- `android/app/src/main/java/com/scaleguard/app/ScaleGuardApplication.kt` — modify: call `ActivitySyncWorker.schedule(this)` in `onCreate`
- `android/app/src/main/java/com/scaleguard/app/MainActivity.kt` — modify: add a "Health Connect İzinlerini İste" button
- `android/app/src/main/java/com/scaleguard/app/debug/DebugSyncActivityReceiver.kt` — debug-only manual sync trigger, mirrors `DebugTestEventReceiver.kt`
- Tests: `IstanbulDayRangeTest.kt`, `ActivityWriterTest.kt` (both plain JUnit/Mockito, no Android framework needed — matches how `RawEventWriterTest` and `dateUtils.test.ts`-equivalents are already tested in this repo)

`ActivitySyncWorker` itself is not unit-tested: it's a thin adapter over the Health Connect SDK and WorkManager, both of which require a real Android runtime. Task 11 covers it with an on-device manual test, the same strategy the project's spec already uses for the Wear OS lock screen and Notification Listener.

---

### Task 1: Add Health Connect and WorkManager dependencies

**Files:**
- Modify: `android/app/build.gradle.kts`

- [ ] **Step 1: Add the two dependencies**

In `android/app/build.gradle.kts`, inside the existing `dependencies { }` block, add these two lines right after the `firebase-auth` line:

```kotlin
    implementation("androidx.health.connect:connect-client:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.11.2")
```

The full `dependencies` block should now read:

```kotlin
dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation(platform("com.google.firebase:firebase-bom:33.1.2"))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-auth")
    implementation("androidx.health.connect:connect-client:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.11.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.mockito:mockito-core:5.11.0")
    testImplementation("org.mockito.kotlin:mockito-kotlin:5.2.1")
}
```

- [ ] **Step 2: Verify the project still syncs**

Run: `cd android && ./gradlew :app:dependencies --configuration debugRuntimeClasspath -q | grep -i "health.connect\|work-runtime"`
Expected: both `androidx.health.connect:connect-client:1.1.0` and `androidx.work:work-runtime-ktx:2.11.2` appear in the output.

- [ ] **Step 3: Commit**

```bash
git add android/app/build.gradle.kts
git commit -m "chore: add Health Connect and WorkManager dependencies"
```

---

### Task 2: Manifest permissions, provider query, and permissions-rationale screen

**Files:**
- Modify: `android/app/src/main/AndroidManifest.xml`
- Create: `android/app/src/main/java/com/scaleguard/app/health/PermissionsRationaleActivity.kt`

Android 14+ requires an activity the Health Connect permissions screen can link to, explaining why the app wants the data. Without it, the permission request can fail to show a rationale on Android 14+ devices (the target device here is a Samsung S23, which runs Android 14+).

- [ ] **Step 1: Create the rationale activity**

```kotlin
// android/app/src/main/java/com/scaleguard/app/health/PermissionsRationaleActivity.kt
package com.scaleguard.app.health

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

// Required by Health Connect on Android 14+: the system links here from the
// Health Connect permissions screen so the user can see why ScaleGuard reads
// step/exercise/calorie data.
// https://developer.android.com/health-and-fitness/guides/health-connect/migrate/migrate-from-android-13-to-14
class PermissionsRationaleActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(
            TextView(this).apply {
                text = "ScaleGuard, aktivite panelini doldurmak için Health Connect'ten " +
                    "adım, egzersiz ve kalori verisini okur. Bu veri sadece kendi " +
                    "Firestore projene yazılır, başka kimseyle paylaşılmaz."
                setPadding(48, 48, 48, 48)
            }
        )
    }
}
```

- [ ] **Step 2: Add permissions, the provider query, the rationale activity, and its alias to the manifest**

In `android/app/src/main/AndroidManifest.xml`, add the three `<uses-permission>` tags and the `<queries>` block as siblings of `<application>` (after the closing `</manifest>` opening tag, before `<application>`):

```xml
    <uses-permission android:name="android.permission.health.READ_STEPS"/>
    <uses-permission android:name="android.permission.health.READ_EXERCISE"/>
    <uses-permission android:name="android.permission.health.READ_TOTAL_CALORIES_BURNED"/>

    <queries>
        <package android:name="com.google.android.apps.healthdata" />
    </queries>

```

Then, inside `<application>`, add the rationale activity and its alias (anywhere among the other `<activity>`/`<service>`/`<receiver>` entries):

```xml
        <activity
            android:name=".health.PermissionsRationaleActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE"/>
            </intent-filter>
        </activity>

        <activity-alias
            android:name=".health.PermissionsRationaleAlias"
            android:exported="true"
            android:targetActivity=".health.PermissionsRationaleActivity"
            android:permission="android.permission.START_VIEW_PERMISSION_USAGE">
            <intent-filter>
                <action android:name="android.intent.action.VIEW_PERMISSION_USAGE" />
                <category android:name="android.intent.category.HEALTH_PERMISSIONS" />
            </intent-filter>
        </activity-alias>
```

The full manifest should now read:

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.health.READ_STEPS"/>
    <uses-permission android:name="android.permission.health.READ_EXERCISE"/>
    <uses-permission android:name="android.permission.health.READ_TOTAL_CALORIES_BURNED"/>

    <queries>
        <package android:name="com.google.android.apps.healthdata" />
    </queries>

    <application
        android:name=".ScaleGuardApplication"
        android:allowBackup="true"
        android:label="@string/app_name"
        android:theme="@style/Theme.AppCompat.DayNight">

        <activity
            android:name=".MainActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>

        <activity
            android:name=".health.PermissionsRationaleActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE"/>
            </intent-filter>
        </activity>

        <activity-alias
            android:name=".health.PermissionsRationaleAlias"
            android:exported="true"
            android:targetActivity=".health.PermissionsRationaleActivity"
            android:permission="android.permission.START_VIEW_PERMISSION_USAGE">
            <intent-filter>
                <action android:name="android.intent.action.VIEW_PERMISSION_USAGE" />
                <category android:name="android.intent.category.HEALTH_PERMISSIONS" />
            </intent-filter>
        </activity-alias>

        <service
            android:name=".notifications.YemeksepetiNotificationListenerService"
            android:exported="true"
            android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE">
            <intent-filter>
                <action android:name="android.service.notification.NotificationListenerService" />
            </intent-filter>
        </service>

        <receiver
            android:name=".debug.DebugTestEventReceiver"
            android:exported="false">
            <intent-filter>
                <action android:name="com.scaleguard.app.DEBUG_TEST_EVENT" />
            </intent-filter>
        </receiver>
    </application>
</manifest>
```

(The `DebugSyncActivityReceiver` entry is added in Task 10, once that class exists.)

- [ ] **Step 3: Verify the manifest merges cleanly**

Run: `cd android && ./gradlew :app:processDebugMainManifest`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 4: Commit**

```bash
git add android/app/src/main/AndroidManifest.xml android/app/src/main/java/com/scaleguard/app/health/PermissionsRationaleActivity.kt
git commit -m "feat: add Health Connect permissions, provider query, and Android 14 rationale screen"
```

---

### Task 3: IstanbulDayRange — Istanbul-local day boundaries as an Instant range

**Files:**
- Create: `android/app/src/main/java/com/scaleguard/app/time/IstanbulDayRange.kt`
- Test: `android/app/src/test/java/com/scaleguard/app/time/IstanbulDayRangeTest.kt`

`minSdk` is 26 (Android O), so `java.time` is available natively — no desugaring needed.

- [ ] **Step 1: Write the failing test**

```kotlin
// android/app/src/test/java/com/scaleguard/app/time/IstanbulDayRangeTest.kt
package com.scaleguard.app.time

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class IstanbulDayRangeTest {
    @Test
    fun `dayRange returns the Istanbul midnight-to-midnight Instant window`() {
        val (start, end) = IstanbulDayRange.dayRange("2026-08-07")

        // 2026-08-07 00:00 Europe/Istanbul (fixed UTC+3, no DST) == 2026-08-06 21:00 UTC
        assertEquals(Instant.parse("2026-08-06T21:00:00Z"), start)
        assertEquals(Instant.parse("2026-08-07T21:00:00Z"), end)
    }

    @Test
    fun `todayDateString matches the YYYY-MM-DD format used elsewhere in the app`() {
        val result = IstanbulDayRange.todayDateString()
        assertEquals(true, Regex("""\d{4}-\d{2}-\d{2}""").matches(result))
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests "com.scaleguard.app.time.IstanbulDayRangeTest"`
Expected: FAIL — `IstanbulDayRange` is unresolved

- [ ] **Step 3: Write the implementation**

```kotlin
// android/app/src/main/java/com/scaleguard/app/time/IstanbulDayRange.kt
package com.scaleguard.app.time

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

object IstanbulDayRange {
    private val ZONE: ZoneId = ZoneId.of("Europe/Istanbul")

    fun todayDateString(): String = LocalDate.now(ZONE).toString()

    // Returns the [start, end) Instant window covering the given YYYY-MM-DD date
    // in Europe/Istanbul local time, for scoping Health Connect aggregate queries.
    fun dayRange(dateStr: String): Pair<Instant, Instant> {
        val date = LocalDate.parse(dateStr)
        val start = date.atStartOfDay(ZONE).toInstant()
        val end = date.plusDays(1).atStartOfDay(ZONE).toInstant()
        return start to end
    }
}
```

- [ ] **Step 4: Run the test to verify it passes**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests "com.scaleguard.app.time.IstanbulDayRangeTest"`
Expected: PASS (2 tests)

- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/java/com/scaleguard/app/time/IstanbulDayRange.kt android/app/src/test/java/com/scaleguard/app/time/IstanbulDayRangeTest.kt
git commit -m "feat: add IstanbulDayRange for Health Connect aggregate query windows"
```

---

### Task 4: ActivitySnapshot + ActivityWriter

**Files:**
- Create: `android/app/src/main/java/com/scaleguard/app/health/ActivitySnapshot.kt`
- Create: `android/app/src/main/java/com/scaleguard/app/firestore/ActivityWriter.kt`
- Test: `android/app/src/test/java/com/scaleguard/app/firestore/ActivityWriterTest.kt`

- [ ] **Step 1: Create the data class**

```kotlin
// android/app/src/main/java/com/scaleguard/app/health/ActivitySnapshot.kt
package com.scaleguard.app.health

data class ActivitySnapshot(
    val steps: Long,
    val exerciseMinutes: Long,
    val calories: Long
)
```

- [ ] **Step 2: Write the failing test for ActivityWriter**

This mirrors `RawEventWriterTest.kt` exactly in structure.

```kotlin
// android/app/src/test/java/com/scaleguard/app/firestore/ActivityWriterTest.kt
package com.scaleguard.app.firestore

import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.scaleguard.app.health.ActivitySnapshot
import org.junit.Assert.assertEquals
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
            syncedAt = 1754598600000L
        )

        val captor = argumentCaptor<Map<String, Any>>()
        verify(document).set(captor.capture())
        assertEquals(8342L, captor.firstValue["steps"])
        assertEquals(25L, captor.firstValue["exerciseMinutes"])
        assertEquals(2140L, captor.firstValue["calories"])
        assertEquals(1754598600000L, captor.firstValue["syncedAt"])
    }
}
```

- [ ] **Step 3: Run the test to verify it fails**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests "com.scaleguard.app.firestore.ActivityWriterTest"`
Expected: FAIL — `ActivityWriter` is unresolved

- [ ] **Step 4: Write the implementation**

```kotlin
// android/app/src/main/java/com/scaleguard/app/firestore/ActivityWriter.kt
package com.scaleguard.app.firestore

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.scaleguard.app.health.ActivitySnapshot

class ActivityWriter(private val firestore: FirebaseFirestore) {

    companion object {
        private const val TAG = "ActivityWriter"
    }

    fun recordActivity(dateStr: String, snapshot: ActivitySnapshot, syncedAt: Long) {
        val activityRef = firestore.collection("activity").document(dateStr)
        activityRef.set(
            mapOf(
                "steps" to snapshot.steps,
                "exerciseMinutes" to snapshot.exerciseMinutes,
                "calories" to snapshot.calories,
                "syncedAt" to syncedAt
            )
        ).addOnFailureListener { e ->
            Log.e(TAG, "Failed to write activity/$dateStr document", e)
        }
    }
}
```

- [ ] **Step 5: Run the test to verify it passes**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests "com.scaleguard.app.firestore.ActivityWriterTest"`
Expected: PASS

- [ ] **Step 6: Commit**

```bash
git add android/app/src/main/java/com/scaleguard/app/health/ActivitySnapshot.kt android/app/src/main/java/com/scaleguard/app/firestore/ActivityWriter.kt android/app/src/test/java/com/scaleguard/app/firestore/ActivityWriterTest.kt
git commit -m "feat: add ActivityWriter to persist Health Connect snapshots to Firestore"
```

---

### Task 5: HealthConnectPermissions

**Files:**
- Create: `android/app/src/main/java/com/scaleguard/app/health/HealthConnectPermissions.kt`

No test here: this is a static SDK-provided constant set (`HealthPermission.getReadPermission(...)` returns fixed permission-name strings from the `connect-client` library itself), so there's no app logic to verify — Task 11's on-device check confirms the real permission dialog lists the right three permissions.

- [ ] **Step 1: Create the permission set**

```kotlin
// android/app/src/main/java/com/scaleguard/app/health/HealthConnectPermissions.kt
package com.scaleguard.app.health

import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord

object HealthConnectPermissions {
    val REQUIRED: Set<String> = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class)
    )
}
```

- [ ] **Step 2: Verify it compiles**

Run: `cd android && ./gradlew :app:compileDebugKotlin`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 3: Commit**

```bash
git add android/app/src/main/java/com/scaleguard/app/health/HealthConnectPermissions.kt
git commit -m "feat: add HealthConnectPermissions required-permission set"
```

---

### Task 6: ActivitySyncWorker

**Files:**
- Create: `android/app/src/main/java/com/scaleguard/app/health/ActivitySyncWorker.kt`

> **Amendment (discovered during implementation):** `HealthConnectClient.DEFAULT_PROVIDER_PACKAGE_NAME` is Kotlin `internal` in `connect-client:1.1.0` and isn't accessible from app code — the 2-arg `getSdkStatus(context, providerPackage)` call below does not compile. Use the 1-arg overload `HealthConnectClient.getSdkStatus(applicationContext)` instead (same behavior, defaults to the same provider internally). Verified empirically: reverting to the 2-arg form reproduces `Cannot access 'val DEFAULT_PROVIDER_PACKAGE_NAME: String': it is internal`.

- [ ] **Step 1: Write the worker**

```kotlin
// android/app/src/main/java/com/scaleguard/app/health/ActivitySyncWorker.kt
package com.scaleguard.app.health

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.scaleguard.app.auth.AuthGateway
import com.scaleguard.app.firestore.ActivityWriter
import com.scaleguard.app.time.IstanbulDayRange
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

class ActivitySyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val providerPackage = HealthConnectClient.DEFAULT_PROVIDER_PACKAGE_NAME
        val status = HealthConnectClient.getSdkStatus(applicationContext, providerPackage)
        if (status != HealthConnectClient.SDK_AVAILABLE) {
            Log.i(TAG, "Health Connect not available on this device (status=$status), skipping sync")
            return Result.success()
        }

        val client = HealthConnectClient.getOrCreate(applicationContext)
        val granted = client.permissionController.getGrantedPermissions()
        if (!granted.containsAll(HealthConnectPermissions.REQUIRED)) {
            Log.i(TAG, "Health Connect permissions not granted yet, skipping sync")
            return Result.success()
        }

        val dateStr = IstanbulDayRange.todayDateString()
        val (start, end) = IstanbulDayRange.dayRange(dateStr)

        val aggregate = client.aggregate(
            AggregateRequest(
                metrics = setOf(
                    StepsRecord.COUNT_TOTAL,
                    ExerciseSessionRecord.EXERCISE_DURATION_TOTAL,
                    TotalCaloriesBurnedRecord.ENERGY_TOTAL
                ),
                timeRangeFilter = TimeRangeFilter.between(start, end)
            )
        )

        val snapshot = ActivitySnapshot(
            steps = aggregate[StepsRecord.COUNT_TOTAL] ?: 0L,
            exerciseMinutes = aggregate[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL]?.toMinutes() ?: 0L,
            calories = aggregate[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories?.toLong() ?: 0L
        )

        signInThenWrite(dateStr, snapshot)
        return Result.success()
    }

    private suspend fun signInThenWrite(dateStr: String, snapshot: ActivitySnapshot) =
        suspendCancellableCoroutine<Unit> { cont ->
            AuthGateway.ensureSignedIn(
                auth = FirebaseAuth.getInstance(),
                onSuccess = {
                    ActivityWriter(FirebaseFirestore.getInstance())
                        .recordActivity(dateStr, snapshot, System.currentTimeMillis())
                    if (cont.isActive) cont.resume(Unit)
                },
                onFailure = { e ->
                    Log.e(TAG, "Auth failed, could not sync activity", e)
                    if (cont.isActive) cont.resume(Unit)
                }
            )
        }

    companion object {
        private const val TAG = "ActivitySyncWorker"
        const val UNIQUE_WORK_NAME = "activity-sync"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ActivitySyncWorker>(6, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun runOnce(context: Context) {
            val request = OneTimeWorkRequestBuilder<ActivitySyncWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "$UNIQUE_WORK_NAME-once",
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
```

- [ ] **Step 2: Verify it compiles**

Run: `cd android && ./gradlew :app:compileDebugKotlin`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 3: Commit**

```bash
git add android/app/src/main/java/com/scaleguard/app/health/ActivitySyncWorker.kt
git commit -m "feat: add ActivitySyncWorker to aggregate and persist Health Connect activity"
```

---

### Task 7: Schedule the periodic sync from ScaleGuardApplication

**Files:**
- Modify: `android/app/src/main/java/com/scaleguard/app/ScaleGuardApplication.kt`

- [ ] **Step 1: Call `ActivitySyncWorker.schedule(this)` in `onCreate`**

```kotlin
// android/app/src/main/java/com/scaleguard/app/ScaleGuardApplication.kt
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
```

- [ ] **Step 2: Verify it compiles**

Run: `cd android && ./gradlew :app:compileDebugKotlin`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 3: Commit**

```bash
git add android/app/src/main/java/com/scaleguard/app/ScaleGuardApplication.kt
git commit -m "feat: schedule periodic Health Connect activity sync on app start"
```

---

### Task 8: Permission-request button in MainActivity

**Files:**
- Modify: `android/app/src/main/java/com/scaleguard/app/MainActivity.kt`

- [ ] **Step 1: Add the button and permission launcher**

```kotlin
// android/app/src/main/java/com/scaleguard/app/MainActivity.kt
package com.scaleguard.app

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.health.connect.client.PermissionController
import com.scaleguard.app.health.ActivitySyncWorker
import com.scaleguard.app.health.HealthConnectPermissions

class MainActivity : AppCompatActivity() {

    private val requestHealthConnectPermissions =
        registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
            if (granted.containsAll(HealthConnectPermissions.REQUIRED)) {
                ActivitySyncWorker.runOnce(applicationContext)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        layout.addView(TextView(this).apply { text = "30daysScaleGuard" })
        layout.addView(Button(this).apply {
            text = "Bildirim İzni Ayarlarını Aç"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        })
        layout.addView(Button(this).apply {
            text = "Health Connect İzinlerini İste"
            setOnClickListener {
                requestHealthConnectPermissions.launch(HealthConnectPermissions.REQUIRED)
            }
        })
        setContentView(layout)
    }
}
```

- [ ] **Step 2: Verify it compiles**

Run: `cd android && ./gradlew :app:compileDebugKotlin`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 3: Commit**

```bash
git add android/app/src/main/java/com/scaleguard/app/MainActivity.kt
git commit -m "feat: add Health Connect permission request button to MainActivity"
```

---

### Task 9: Debug receiver for manual sync trigger

**Files:**
- Create: `android/app/src/main/java/com/scaleguard/app/debug/DebugSyncActivityReceiver.kt`
- Modify: `android/app/src/main/AndroidManifest.xml`

- [ ] **Step 1: Create the receiver**

```kotlin
// android/app/src/main/java/com/scaleguard/app/debug/DebugSyncActivityReceiver.kt
package com.scaleguard.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.scaleguard.app.health.ActivitySyncWorker

// Debug-only test hook: lets us trigger an immediate Health Connect sync via
// `adb shell am broadcast -a com.scaleguard.app.DEBUG_SYNC_ACTIVITY -p com.scaleguard.app`
// without waiting for the periodic schedule, to verify the sync pipeline end-to-end.
class DebugSyncActivityReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.i(TAG, "Triggering a manual Health Connect activity sync")
        ActivitySyncWorker.runOnce(context.applicationContext)
    }

    companion object {
        private const val TAG = "DebugSyncActivity"
    }
}
```

- [ ] **Step 2: Register it in the manifest**

In `android/app/src/main/AndroidManifest.xml`, add this receiver entry right after the existing `.debug.DebugTestEventReceiver` entry, still inside `<application>`:

```xml
        <receiver
            android:name=".debug.DebugSyncActivityReceiver"
            android:exported="false">
            <intent-filter>
                <action android:name="com.scaleguard.app.DEBUG_SYNC_ACTIVITY" />
            </intent-filter>
        </receiver>
```

- [ ] **Step 3: Verify the manifest merges cleanly**

Run: `cd android && ./gradlew :app:processDebugMainManifest`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 4: Commit**

```bash
git add android/app/src/main/java/com/scaleguard/app/debug/DebugSyncActivityReceiver.kt android/app/src/main/AndroidManifest.xml
git commit -m "feat: add debug broadcast receiver to trigger activity sync on demand"
```

---

## Plan Amendment 2 (discovered during final review)

A whole-feature review after Task 9 found a real gap: Health Connect requires a separate
permission, `android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND`, to read data when
the calling app is not in the foreground. This app's entire premise is a periodic
**background** WorkManager sync — without this permission, `ActivitySyncWorker.doWork()`'s
`client.aggregate(...)` call will fail once the app is backgrounded (the normal case),
and since that call has no try/catch, the exception propagates uncaught out of the worker
instead of degrading gracefully like the availability/permission guard clauses above it do.
**Task 9b** below fixes both: adds the background-read permission (manifest + requested
permission set, gated behind a feature-availability check since not all devices support it)
and wraps the aggregate call so any Health Connect read failure — including a missing
background permission — degrades to a logged no-op instead of crashing the worker.

---

### Task 9b: Add background-read permission and guard the aggregate call

**Files:**
- Modify: `android/app/src/main/AndroidManifest.xml`
- Modify: `android/app/src/main/java/com/scaleguard/app/health/HealthConnectPermissions.kt`
- Modify: `android/app/src/main/java/com/scaleguard/app/health/ActivitySyncWorker.kt`

- [ ] **Step 1: Declare the background-read permission in the manifest**

In `android/app/src/main/AndroidManifest.xml`, add this line next to the other 3
`android.permission.health.*` lines (as a sibling of `<application>`):

```xml
    <uses-permission android:name="android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"/>
```

- [ ] **Step 2: Add it to the requested permission set**

In `HealthConnectPermissions.kt`, add the background-read permission string to `REQUIRED`.
Prefer the SDK's own named constant if `androidx.health.connect:connect-client:1.1.0`
exposes one (check for something like
`HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND` under
`androidx.health.connect.client.permission.HealthPermission.Companion`). If it isn't
exposed in this version, use the literal string `"android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"`
directly — that string is stable Android platform API regardless of SDK wrapper version.

- [ ] **Step 3: Guard the aggregate call in ActivitySyncWorker**

In `ActivitySyncWorker.doWork()`, wrap the `client.aggregate(...)` call (and the
`ActivitySnapshot` construction that reads from it) in a try/catch, matching the
defensive style already used for the availability and permission checks above it in the
same function. On any exception, log it at `Log.e` and `return Result.success()` (same
no-op-and-move-on behavior as the other guard clauses — the dashboard already renders
"Veri yok" for a missing `activity/{date}` doc, so a failed sync attempt shouldn't crash
the worker or spam retries against a permission gap only the user can fix by re-granting).

If the SDK exposes `healthConnectClient.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND)`
in this version, use it as an early guard before attempting the aggregate call (skip with
a log line if the feature isn't `FEATURE_STATUS_AVAILABLE` on this device). If that API
isn't available in `connect-client:1.1.0`, it's fine to skip the explicit feature check —
the try/catch around the aggregate call already covers the failure case defensively.

- [ ] **Step 4: Verify**

Run: `cd android && ./gradlew :app:compileDebugKotlin`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 5: Commit**

```bash
git add android/app/src/main/AndroidManifest.xml android/app/src/main/java/com/scaleguard/app/health/HealthConnectPermissions.kt android/app/src/main/java/com/scaleguard/app/health/ActivitySyncWorker.kt
git commit -m "fix: request background-read permission and guard the aggregate call in ActivitySyncWorker"
```

---

### Task 10: Full unit test suite + debug build sanity check

**Files:** none new — this is a verification checkpoint before moving to on-device testing.

- [ ] **Step 1: Run the full unit test suite**

Run: `cd android && ./gradlew :app:testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`, all tests pass including the pre-existing `RawEventWriterTest`, `AuthGatewayTest`, `PenaltyLogicTest`, `YemeksepetiNotificationMatcherTest`, plus the new `IstanbulDayRangeTest` and `ActivityWriterTest`.

- [ ] **Step 2: Build the debug APK**

Run: `cd android && ./gradlew :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 3: Commit (only if Steps 1-2 required any fixes)**

If everything already passed, there's nothing to commit — skip this step. Otherwise:

```bash
git add -A
git commit -m "fix: resolve issues found by full test suite / debug build"
```

---

### Task 11: On-device manual verification

**Files:** none — this is a manual QA checklist, run on the Samsung S23 (or an emulator with Health Connect installed).

- [ ] **Step 1: Install the debug build**

Run: `cd android && ./gradlew :app:installDebug`
Expected: app installs successfully

- [ ] **Step 2: Grant Health Connect permissions**

Open the ScaleGuard app, tap "Health Connect İzinlerini İste". If Health Connect isn't installed, Android will prompt to install it from Play Store first — install it, then retry. Grant all four permissions (Steps, Exercise, Total calories burned, and background access — added in Task 9b) when the Health Connect permission screen appears.

Expected: after granting, the app returns to MainActivity with no crash (the `runOnce` call happens automatically after grant).

**Unverified assumption to check here:** `MainActivity` requests all 4 permissions (3 foreground + 1 background) in a single `PermissionController` call. Google's own Health Connect docs/samples never show combining a background permission into the same request as foreground ones alongside a separate two-step flow, but they also never explicitly confirm one combined request is sufficient — this could only be confirmed by code review, not by testing against the real permission screen, so this step is where it gets confirmed for real. Watch the permission screen carefully: if it shows the background toggle as part of the same consent screen and granting once satisfies `getGrantedPermissions().containsAll(HealthConnectPermissions.REQUIRED)`, the assumption holds. If Health Connect instead requires a *second*, separate grant step for background access (the screen closes without it, or `adb shell dumpsys` / logcat shows the background permission still ungranted after this step), that's a real bug: `ActivitySyncWorker`'s permission check would then permanently fail on every future periodic run with no visible error (it degrades to a silent, logged no-op, not a crash) — file it as a follow-up task to split `MainActivity`'s request into two sequential `launch()` calls (foreground 3 first, then the background permission alone) rather than patching it ad hoc here.

- [ ] **Step 3: Confirm the sync wrote data**

Run: `adb logcat -s ActivitySyncWorker:* ActivityWriter:*`

In another terminal, trigger a manual sync in case Step 2's automatic one already completed and scrolled past:

Run: `adb shell am broadcast -a com.scaleguard.app.DEBUG_SYNC_ACTIVITY -p com.scaleguard.app`

Expected in logcat: `Triggering a manual Health Connect activity sync` (from the receiver, visible via `adb logcat -s DebugSyncActivity:*` in a third terminal) followed by no `ActivityWriter` error log line.

- [ ] **Step 4: Confirm the Firestore document**

Open the Firebase Console → Firestore Database → `activity` collection → today's date document (`YYYY-MM-DD`).
Expected: a document exists with `steps`, `exerciseMinutes`, `calories` (numbers — 0 if Health Connect has no data yet for today), and `syncedAt` (a recent epoch-millis timestamp).

- [ ] **Step 5: Confirm the dashboard reflects it**

Open the ScaleGuard dashboard (`dashboard/README.md` has the local-dev instructions), log in.
Expected: the "Aktivite (Bugün)" panel shows the same steps/exercise/calories values instead of "Veri yok".

- [ ] **Step 6: Confirm the no-permission fallback**

Revoke the Health Connect permissions for ScaleGuard (Android Settings → Apps → Health Connect → App permissions → ScaleGuard → remove all four), then trigger another manual sync (Step 3's broadcast command).
Expected in logcat: `Health Connect permissions not granted yet, skipping sync`, and no new/changed `activity/{date}` document is written.

- [ ] **Step 7: Confirm the background-read path actually works (re-grant permissions first)**

Re-grant all four permissions (repeat Step 2). Force-close the ScaleGuard app (Android Settings → Apps → ScaleGuard → Force stop, or swipe it away from Recents) so it is fully backgrounded — not just minimized. Wait a few seconds, then trigger the debug broadcast (Step 3's command) from a terminal.
Expected in logcat: the same success path as Step 3 (no `ActivityWriter` error, Firestore doc updates) — this reproduces the actual condition the 6-hour periodic schedule runs under (app not in foreground), which is the scenario Task 9b's fix specifically addresses. If this step fails where Step 3 (app foregrounded/recently used) succeeded, the background-read permission or feature-availability guard needs another look.

---

## Plan Amendment 3 (requested during Task 11): heart rate, sleep, blood pressure

After confirming the core activity sync works end-to-end (Task 11 Steps 1-5), the user asked
for three more Health Connect data types on the dashboard: heart rate, sleep, and blood
pressure. Samsung Health syncs steps/exercise/heart rate/sleep to Health Connect already;
blood pressure support is newer and device/calibration-dependent, so it's read defensively —
missing data renders as "Veri yok" like everything else in this app.

**Design decision:** these three are requested in the same permission batch as the original
three (Health Connect's consent screen handles partial grants fine — confirmed on-device in
Task 11 Step 2, where only 3 of 4 requested permissions were visibly toggled but all 4 ended
up granted). But `ActivitySyncWorker`'s permission **gate** must NOT require all six — a user
denying just blood pressure shouldn't stop steps/exercise/calories from syncing. So
`HealthConnectPermissions` splits into `CORE_ACTIVITY` (gates the whole sync, unchanged
behavior) and `VITALS` (each checked independently, degrades per-metric).

Firestore document shape: same `activity/{date}` doc gets 4 new optional fields
(`avgHeartRate`, `sleepMinutes`, `bloodPressureSystolic`, `bloodPressureDiastolic`) — omitted
from the write entirely when not available (not written as `null`), consistent with the
existing "full daily snapshot, no merge" design from Task 4's review.

---

### Task 12: Split HealthConnectPermissions into CORE_ACTIVITY and VITALS

**Files:**
- Modify: `android/app/src/main/java/com/scaleguard/app/health/HealthConnectPermissions.kt`
- Modify: `android/app/src/main/AndroidManifest.xml`

- [ ] **Step 1: Rewrite HealthConnectPermissions**

```kotlin
// android/app/src/main/java/com/scaleguard/app/health/HealthConnectPermissions.kt
package com.scaleguard.app.health

import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord

object HealthConnectPermissions {
    // Gates the whole sync in ActivitySyncWorker — if any of these is missing, skip entirely.
    val CORE_ACTIVITY: Set<String> = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND
    )

    // Each checked independently in ActivitySyncWorker — missing one just omits that field.
    val VITALS: Set<String> = setOf(
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(BloodPressureRecord::class)
    )

    // Requested together in one consent screen; a partial grant is fine — see CORE_ACTIVITY/VITALS split above.
    val REQUIRED: Set<String> = CORE_ACTIVITY + VITALS
}
```

- [ ] **Step 2: Add the 3 new manifest permissions**

In `android/app/src/main/AndroidManifest.xml`, add next to the existing 4 `android.permission.health.*` lines:

```xml
    <uses-permission android:name="android.permission.health.READ_HEART_RATE"/>
    <uses-permission android:name="android.permission.health.READ_SLEEP"/>
    <uses-permission android:name="android.permission.health.READ_BLOOD_PRESSURE"/>
```

- [ ] **Step 3: Verify**

Run: `cd android && ./gradlew :app:compileDebugKotlin`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 4: Commit**

```bash
git add android/app/src/main/java/com/scaleguard/app/health/HealthConnectPermissions.kt android/app/src/main/AndroidManifest.xml
git commit -m "feat: split Health Connect permissions into core activity and optional vitals"
```

---

### Task 13: VitalsSnapshot + extend ActivityWriter

**Files:**
- Create: `android/app/src/main/java/com/scaleguard/app/health/VitalsSnapshot.kt`
- Modify: `android/app/src/main/java/com/scaleguard/app/firestore/ActivityWriter.kt`
- Modify: `android/app/src/test/java/com/scaleguard/app/firestore/ActivityWriterTest.kt`

This changes `ActivityWriter.recordActivity`'s signature (adds a `vitals: VitalsSnapshot`
parameter) — the existing test needs updating to match, not just a new test added.

- [ ] **Step 1: Create the data class**

```kotlin
// android/app/src/main/java/com/scaleguard/app/health/VitalsSnapshot.kt
package com.scaleguard.app.health

data class VitalsSnapshot(
    val avgHeartRate: Long?,
    val sleepMinutes: Long?,
    val bloodPressureSystolic: Double?,
    val bloodPressureDiastolic: Double?
)
```

- [ ] **Step 2: Update the (already-passing) ActivityWriterTest to the new signature first**

Replace the whole file:

```kotlin
// android/app/src/test/java/com/scaleguard/app/firestore/ActivityWriterTest.kt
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
```

- [ ] **Step 3: Run the tests to verify they fail (old signature doesn't match)**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests "com.scaleguard.app.firestore.ActivityWriterTest"`
Expected: FAIL — compile error, `recordActivity` doesn't accept a `vitals` parameter yet

- [ ] **Step 4: Update ActivityWriter**

```kotlin
// android/app/src/main/java/com/scaleguard/app/firestore/ActivityWriter.kt
package com.scaleguard.app.firestore

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.scaleguard.app.health.ActivitySnapshot
import com.scaleguard.app.health.VitalsSnapshot

class ActivityWriter(private val firestore: FirebaseFirestore) {

    companion object {
        private const val TAG = "ActivityWriter"
    }

    fun recordActivity(
        dateStr: String,
        snapshot: ActivitySnapshot,
        vitals: VitalsSnapshot,
        syncedAt: Long
    ) {
        val activityRef = firestore.collection("activity").document(dateStr)
        val data = buildMap<String, Any> {
            put("steps", snapshot.steps)
            put("exerciseMinutes", snapshot.exerciseMinutes)
            put("calories", snapshot.calories)
            put("syncedAt", syncedAt)
            vitals.avgHeartRate?.let { put("avgHeartRate", it) }
            vitals.sleepMinutes?.let { put("sleepMinutes", it) }
            vitals.bloodPressureSystolic?.let { put("bloodPressureSystolic", it) }
            vitals.bloodPressureDiastolic?.let { put("bloodPressureDiastolic", it) }
        }
        activityRef.set(data).addOnFailureListener { e ->
            Log.e(TAG, "Failed to write activity/$dateStr document", e)
        }
    }
}
```

- [ ] **Step 5: Run the tests to verify they pass**

Run: `cd android && ./gradlew :app:testDebugUnitTest --tests "com.scaleguard.app.firestore.ActivityWriterTest"`
Expected: PASS (2 tests)

- [ ] **Step 6: Commit**

```bash
git add android/app/src/main/java/com/scaleguard/app/health/VitalsSnapshot.kt android/app/src/main/java/com/scaleguard/app/firestore/ActivityWriter.kt android/app/src/test/java/com/scaleguard/app/firestore/ActivityWriterTest.kt
git commit -m "feat: add VitalsSnapshot and extend ActivityWriter to persist optional vitals"
```

---

### Task 14: Read vitals in ActivitySyncWorker

**Files:**
- Modify: `android/app/src/main/java/com/scaleguard/app/health/ActivitySyncWorker.kt`

- [ ] **Step 1: Update the worker**

Replace the whole file:

```kotlin
// android/app/src/main/java/com/scaleguard/app/health/ActivitySyncWorker.kt
package com.scaleguard.app.health

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.scaleguard.app.auth.AuthGateway
import com.scaleguard.app.firestore.ActivityWriter
import com.scaleguard.app.time.IstanbulDayRange
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine

class ActivitySyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val status = HealthConnectClient.getSdkStatus(applicationContext)
        if (status != HealthConnectClient.SDK_AVAILABLE) {
            Log.i(TAG, "Health Connect not available on this device (status=$status), skipping sync")
            return Result.success()
        }

        val client = HealthConnectClient.getOrCreate(applicationContext)
        val granted = client.permissionController.getGrantedPermissions()
        if (!granted.containsAll(HealthConnectPermissions.CORE_ACTIVITY)) {
            Log.i(TAG, "Core Health Connect permissions not granted yet, skipping sync")
            return Result.success()
        }

        val backgroundReadStatus = client.features.getFeatureStatus(
            HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND
        )
        if (backgroundReadStatus != HealthConnectFeatures.FEATURE_STATUS_AVAILABLE) {
            Log.i(TAG, "Background health data read not available on this device (status=$backgroundReadStatus), skipping sync")
            return Result.success()
        }

        val dateStr = IstanbulDayRange.todayDateString()
        val (start, end) = IstanbulDayRange.dayRange(dateStr)
        val filter = TimeRangeFilter.between(start, end)

        val heartRatePermission = androidx.health.connect.client.permission.HealthPermission.getReadPermission(HeartRateRecord::class)
        val sleepPermission = androidx.health.connect.client.permission.HealthPermission.getReadPermission(SleepSessionRecord::class)
        val bloodPressurePermission = androidx.health.connect.client.permission.HealthPermission.getReadPermission(BloodPressureRecord::class)

        try {
            val metrics = mutableSetOf(
                StepsRecord.COUNT_TOTAL,
                ExerciseSessionRecord.EXERCISE_DURATION_TOTAL,
                TotalCaloriesBurnedRecord.ENERGY_TOTAL
            )
            if (granted.contains(heartRatePermission)) metrics.add(HeartRateRecord.BPM_AVG)
            if (granted.contains(sleepPermission)) metrics.add(SleepSessionRecord.SLEEP_DURATION_TOTAL)

            val aggregate = client.aggregate(AggregateRequest(metrics = metrics, timeRangeFilter = filter))

            val snapshot = ActivitySnapshot(
                steps = aggregate[StepsRecord.COUNT_TOTAL] ?: 0L,
                exerciseMinutes = aggregate[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL]?.toMinutes() ?: 0L,
                calories = aggregate[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories?.toLong() ?: 0L
            )

            var bpSystolic: Double? = null
            var bpDiastolic: Double? = null
            if (granted.contains(bloodPressurePermission)) {
                val bpRecords = client.readRecords(
                    ReadRecordsRequest(BloodPressureRecord::class, timeRangeFilter = filter)
                ).records
                val latest = bpRecords.maxByOrNull { it.time }
                bpSystolic = latest?.systolic?.inMillimetersOfMercury
                bpDiastolic = latest?.diastolic?.inMillimetersOfMercury
            }

            val vitals = VitalsSnapshot(
                avgHeartRate = if (granted.contains(heartRatePermission)) aggregate[HeartRateRecord.BPM_AVG]?.let { it.toLong() } else null,
                sleepMinutes = if (granted.contains(sleepPermission)) aggregate[SleepSessionRecord.SLEEP_DURATION_TOTAL]?.toMinutes() else null,
                bloodPressureSystolic = bpSystolic,
                bloodPressureDiastolic = bpDiastolic
            )

            signInThenWrite(dateStr, snapshot, vitals)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read Health Connect data for $dateStr", e)
            return Result.success()
        }

        return Result.success()
    }

    private suspend fun signInThenWrite(dateStr: String, snapshot: ActivitySnapshot, vitals: VitalsSnapshot) =
        suspendCancellableCoroutine<Unit> { cont ->
            AuthGateway.ensureSignedIn(
                auth = FirebaseAuth.getInstance(),
                onSuccess = {
                    ActivityWriter(FirebaseFirestore.getInstance())
                        .recordActivity(dateStr, snapshot, vitals, System.currentTimeMillis())
                    if (cont.isActive) cont.resume(Unit)
                },
                onFailure = { e ->
                    Log.e(TAG, "Auth failed, could not sync activity", e)
                    if (cont.isActive) cont.resume(Unit)
                }
            )
        }

    companion object {
        private const val TAG = "ActivitySyncWorker"
        const val UNIQUE_WORK_NAME = "activity-sync"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ActivitySyncWorker>(6, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun runOnce(context: Context) {
            val request = OneTimeWorkRequestBuilder<ActivitySyncWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "$UNIQUE_WORK_NAME-once",
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
```

Note: `import androidx.health.connect.client.HealthConnectFeatures` is required too (it was
already used in Task 9b's version of this file via a fully-qualified-less import — check the
current file on disk before replacing it wholesale, since Task 9b's exact final form is the
real baseline, not the plan's Task 6 code block. Diff carefully; the block above is the
target end state, but copy the Task 9b file's actual imports for
`HealthConnectFeatures`/`CancellationException` rather than assuming this listing is
byte-exact, since it was hand-assembled from the plan text, not copied from the real file).

- [ ] **Step 2: Verify it compiles**

Run: `cd android && ./gradlew :app:compileDebugKotlin`
Expected: `BUILD SUCCESSFUL`. If `HealthPermission.getReadPermission(...)` fully-qualified
inline calls are awkward, it's fine to add proper top-level imports instead
(`import androidx.health.connect.client.permission.HealthPermission`) — clean that up, this
was written with inline qualification only to keep the diff-vs-plan unambiguous, not because
it's the preferred style.

- [ ] **Step 3: Commit**

```bash
git add android/app/src/main/java/com/scaleguard/app/health/ActivitySyncWorker.kt
git commit -m "feat: read heart rate, sleep, and blood pressure vitals in ActivitySyncWorker"
```

---

### Task 15: Dashboard — show vitals in the Aktivite panel

**Files:**
- Modify: `dashboard/public/js/app.js`

**Important:** `dashboard/` does not exist in this worktree (it was committed on `main`
locally but never pushed to `origin`, and this worktree branched from `origin/main`). Work
on this task from the main checkout at `/Users/bhan/Desktop/30daysScaleGuard`, NOT from
`.claude/worktrees/health-connect-activity-sync` — there is no Android/Gradle build
dependency here, it's a standalone static-file change with no test suite (matches how the
rest of `dashboard/` was built).

- [ ] **Step 1: Update `renderActivityTiles` in `dashboard/public/js/app.js`**

Find the existing function (currently renders 3 tiles: Adım, Egzersiz, Kalori) and add up to
3 more tiles when the corresponding fields are present on the day's `activity` doc:

```javascript
function renderActivityTiles() {
  const container = document.getElementById("activity-tiles");
  const today = activity[todayDateString()];
  if (!today) {
    container.innerHTML = '<div class="empty-state">Bugün için veri yok</div>';
    return;
  }
  const tiles = [
    `<div class="stat-tile">
      <span class="label"><span class="swatch" style="background: var(--series-1)"></span>Adım</span>
      <span class="value">${today.steps ?? 0}</span>
    </div>`,
    `<div class="stat-tile">
      <span class="label"><span class="swatch" style="background: var(--series-3)"></span>Egzersiz</span>
      <span class="value">${today.exerciseMinutes ?? 0}<span class="unit">dk</span></span>
    </div>`,
    `<div class="stat-tile">
      <span class="label"><span class="swatch" style="background: var(--series-2)"></span>Kalori</span>
      <span class="value">${today.calories ?? 0}<span class="unit">kcal</span></span>
    </div>`,
  ];
  if (today.avgHeartRate != null) {
    tiles.push(`
      <div class="stat-tile">
        <span class="label">Nabız</span>
        <span class="value">${today.avgHeartRate}<span class="unit">bpm</span></span>
      </div>`);
  }
  if (today.sleepMinutes != null) {
    const hours = Math.floor(today.sleepMinutes / 60);
    const mins = today.sleepMinutes % 60;
    tiles.push(`
      <div class="stat-tile">
        <span class="label">Uyku</span>
        <span class="value">${hours}<span class="unit">sa</span> ${mins}<span class="unit">dk</span></span>
      </div>`);
  }
  if (today.bloodPressureSystolic != null && today.bloodPressureDiastolic != null) {
    tiles.push(`
      <div class="stat-tile">
        <span class="label">Tansiyon</span>
        <span class="value">${Math.round(today.bloodPressureSystolic)}/${Math.round(today.bloodPressureDiastolic)}<span class="unit">mmHg</span></span>
      </div>`);
  }
  container.innerHTML = tiles.join("");
}
```

- [ ] **Step 2: Verify it loads without errors**

Run: `cd dashboard/public && python3 -m http.server 8091` (from the main checkout), open
`http://localhost:8091`, log in, confirm the Aktivite panel still renders the 3 existing
tiles with no console errors (vitals tiles won't show yet until Task 14's worker has synced
data with those fields — that's expected, not a bug in this step).

- [ ] **Step 3: Commit**

```bash
git add dashboard/public/js/app.js
git commit -m "feat: show heart rate, sleep, and blood pressure on the dashboard when available"
```

---

### Task 16: Full test suite + debug build check (re-run)

**Files:** none new — verification checkpoint, mirrors Task 10.

- [ ] **Step 1: Run the full unit test suite**

Run: `cd android && ./gradlew :app:testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`, all tests pass (13 from before, still 2 for
`ActivityWriterTest` since Task 13 replaced rather than added to that file — recount if
this doesn't match).

- [ ] **Step 2: Build the debug APK**

Run: `cd android && ./gradlew :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 3: Commit (only if fixes were needed)**

Same as Task 10 — skip if nothing needed fixing.

---

### Task 17: On-device re-verification of vitals

**Files:** none — manual QA, continues from Task 11.

- [ ] **Step 1: Reinstall and re-grant permissions**

Run: `cd android && ./gradlew :app:installDebug`. Open ScaleGuard, tap "Health Connect
İzinlerini İste" again — 3 new data types (Heart rate, Sleep, Blood pressure) should now
appear alongside the original 3. Grant whichever are actually available/meaningful on this
device; partial grants are fine per this amendment's design.

- [ ] **Step 2: Trigger a sync and check the result**

Run: `adb shell am broadcast -a com.scaleguard.app.DEBUG_SYNC_ACTIVITY -p com.scaleguard.app`
(now `exported="true"` per the Task 11 fix, so this works directly). Check logcat for no
new errors, then check the dashboard (main checkout, not this worktree) — confirm whichever
of Nabız/Uyku/Tansiyon have real device data now show up, and the ones without data simply
don't render a tile (not a broken/zero tile).

---

## Self-Review Notes

- **Spec coverage:** the spec's "Health Connect okuma" bullet (periodic step/exercise/calorie sync to Firestore) is covered by Tasks 1–9; the "Health Connect izni verilmemişse" edge case is covered by the worker's permission check (Task 6) and verified in Task 11 Step 6; the dashboard's existing "Veri yok" empty state (already shipped) needed no changes.
- **Type consistency:** `ActivitySnapshot(steps: Long, exerciseMinutes: Long, calories: Long)` defined in Task 4 is used with the same field names and types in `ActivityWriter.recordActivity` (Task 4) and `ActivitySyncWorker` (Task 6). `HealthConnectPermissions.REQUIRED` (Task 5) is referenced identically in `ActivitySyncWorker` (Task 6) and `MainActivity` (Task 8).
- **Out of scope, deliberately:** the Wear OS app and the Android↔Wear Data Layer bridge service are a separate, tightly-coupled subsystem — tracked as a follow-up plan, not folded in here.
