# 30daysScaleGuard — Android Notification Listener Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the Android app's core accountability piece: detect Yemeksepeti food-delivery order notifications and write them to Firestore's `rawEvents` collection, where the already-built `onYemeksepetiEvent` Cloud Function picks them up and applies the penalty.

**Architecture:** A `NotificationListenerService` receives every posted notification on the phone. A pure Kotlin matcher (`YemeksepetiNotificationMatcher`, no Android framework dependency) decides whether a notification is a real Yemeksepeti order confirmation based on package name + text. A small `RawEventWriter` wraps the Firestore write. The service is a thin adapter: extract fields from the Android `StatusBarNotification`, hand them to the matcher, and if it matches, hand them to the writer. This mirrors the backend's split between pure logic and thin framework glue.

**Tech Stack:** Kotlin, Android Gradle Plugin, Firebase Firestore + Auth (Android SDK), JUnit + Mockito for unit tests. Target device: Samsung Galaxy S23 (`SM-S911B`), connected via USB/adb.

**Prerequisite (manual, human-only step — cannot be automated):** Before Task 3, go to the Firebase Console for the same Firebase project used by the backend, add an Android app with package name `com.scaleguard.app`, download the generated `google-services.json`, and place it at `android/app/google-services.json`. The build will fail without it.

**Known tradeoff, flagged for the human:** `firestore.rules` currently blocks all client writes (`allow write: if false` — Cloud Functions use the Admin SDK, which bypasses rules entirely, so this never blocked the backend). For the phone app to write directly to Firestore, this plan changes the rule to `allow read, write: if request.auth != null` and has the app sign in anonymously on startup. Since the Firebase Web API key is public by design, anyone who obtained it could also sign in anonymously and write to this project's Firestore. For a personal health-tracking app this is an acceptable tradeoff (not payment data, single user), but it's worth knowing — a tighter rule (e.g. checking a custom claim on the auth token) is a future improvement, out of scope here.

---

## File Structure

- `android/settings.gradle.kts` — Gradle module list
- `android/build.gradle.kts` — root plugin versions
- `android/gradle.properties` — Gradle/AndroidX flags
- `android/app/build.gradle.kts` — app module config + dependencies
- `android/app/proguard-rules.pro` — empty stub (required by AGP, minify is off)
- `android/app/src/main/AndroidManifest.xml` — app + service declarations
- `android/app/src/main/res/values/strings.xml` — app name
- `android/app/src/main/java/com/scaleguard/app/MainActivity.kt` — launcher screen with a button to open notification-access settings
- `android/app/src/main/java/com/scaleguard/app/ScaleGuardApplication.kt` — anonymous Firebase Auth bootstrap, runs before any component (including the background listener service)
- `android/app/src/main/java/com/scaleguard/app/notifications/YemeksepetiNotificationMatcher.kt` — pure matching logic
- `android/app/src/main/java/com/scaleguard/app/notifications/YemeksepetiNotificationListenerService.kt` — the actual `NotificationListenerService`
- `android/app/src/main/java/com/scaleguard/app/firestore/RawEventWriter.kt` — Firestore write wrapper
- `android/app/src/test/java/com/scaleguard/app/notifications/YemeksepetiNotificationMatcherTest.kt`
- `android/app/src/test/java/com/scaleguard/app/firestore/RawEventWriterTest.kt`
- `firestore.rules` — modified (repo root, already exists from the backend plan)

---

### Task 1: Project Scaffolding (bare Android app, build + install on connected device)

**Files:**
- Create: `android/settings.gradle.kts`
- Create: `android/build.gradle.kts`
- Create: `android/gradle.properties`
- Create: `android/app/build.gradle.kts`
- Create: `android/app/proguard-rules.pro`
- Create: `android/app/src/main/AndroidManifest.xml`
- Create: `android/app/src/main/res/values/strings.xml`
- Create: `android/app/src/main/java/com/scaleguard/app/MainActivity.kt`

- [ ] **Step 1: Generate the Gradle wrapper**

```bash
mkdir -p /Users/bhan/Desktop/30daysScaleGuard/android
cd /Users/bhan/Desktop/30daysScaleGuard/android
export JAVA_HOME="/opt/homebrew/opt/openjdk@17"
export PATH="$JAVA_HOME/bin:$PATH"
/opt/homebrew/bin/gradle wrapper --gradle-version 8.6 --distribution-type bin
```
Expected: creates `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties`. Use `./gradlew` for every command after this step (not the global `gradle`), and always export `JAVA_HOME`/`PATH` as above first — AGP requires JDK 17, and the system's default `java` (via `/opt/homebrew/opt/openjdk`) is a newer, incompatible version.

- [ ] **Step 2: Create `android/settings.gradle.kts`**

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "30daysScaleGuard"
include(":app")
```

- [ ] **Step 3: Create `android/build.gradle.kts`**

```kotlin
plugins {
    id("com.android.application") version "8.4.0" apply false
    id("org.jetbrains.kotlin.android") version "1.9.23" apply false
    id("com.google.gms.google-services") version "4.4.2" apply false
}
```

- [ ] **Step 4: Create `android/gradle.properties`**

```properties
org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
android.useAndroidX=true
kotlin.code.style=official
```

- [ ] **Step 5: Create `android/app/build.gradle.kts`**

```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.scaleguard.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.scaleguard.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    testImplementation("junit:junit:4.13.2")
}
```

- [ ] **Step 6: Create `android/app/proguard-rules.pro`**

```
# Intentionally empty — minify is disabled for this personal-use app.
```

- [ ] **Step 7: Create `android/app/src/main/AndroidManifest.xml`**

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <application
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
    </application>
</manifest>
```

- [ ] **Step 8: Create `android/app/src/main/res/values/strings.xml`**

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="app_name">30daysScaleGuard</string>
</resources>
```

- [ ] **Step 9: Create `android/app/src/main/java/com/scaleguard/app/MainActivity.kt`**

```kotlin
package com.scaleguard.app

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { text = "30daysScaleGuard" })
    }
}
```

- [ ] **Step 10: Build the debug APK**

```bash
cd /Users/bhan/Desktop/30daysScaleGuard/android
export JAVA_HOME="/opt/homebrew/opt/openjdk@17"
export PATH="$JAVA_HOME/bin:$PATH"
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew assembleDebug
```
Expected: `BUILD SUCCESSFUL`, produces `android/app/build/outputs/apk/debug/app-debug.apk`.

- [ ] **Step 11: Install on the connected device and verify it launches**

```bash
/opt/homebrew/bin/adb devices
/opt/homebrew/bin/adb install -r /Users/bhan/Desktop/30daysScaleGuard/android/app/build/outputs/apk/debug/app-debug.apk
/opt/homebrew/bin/adb shell am start -n com.scaleguard.app/.MainActivity
/opt/homebrew/bin/adb shell pidof com.scaleguard.app
```
Expected: `adb devices` shows the connected S23 (`RFCX1002ESB`); install succeeds; `pidof` returns a non-empty process ID, confirming the app is running.

- [ ] **Step 12: Commit**

```bash
cd /Users/bhan/Desktop/30daysScaleGuard
git add android/settings.gradle.kts android/build.gradle.kts android/gradle.properties android/gradlew android/gradlew.bat android/gradle/wrapper android/app/build.gradle.kts android/app/proguard-rules.pro android/app/src/main/AndroidManifest.xml android/app/src/main/res/values/strings.xml android/app/src/main/java/com/scaleguard/app/MainActivity.kt
git commit -m "chore: scaffold bare Android app project"
```

Note: add `android/.gradle/`, `android/app/build/`, `android/local.properties`, `android/.idea/` to the repo's `.gitignore` as part of this task (Gradle/AGP generate these on every build; they must never be committed) — before running `git add`, append these lines to the existing root `.gitignore`.

---

### Task 2: Yemeksepeti Notification Matcher (pure Kotlin, TDD)

**Files:**
- Create: `android/app/src/main/java/com/scaleguard/app/notifications/YemeksepetiNotificationMatcher.kt`
- Test: `android/app/src/test/java/com/scaleguard/app/notifications/YemeksepetiNotificationMatcherTest.kt`

- [ ] **Step 1: Write the failing tests**

```kotlin
// android/app/src/test/java/com/scaleguard/app/notifications/YemeksepetiNotificationMatcherTest.kt
package com.scaleguard.app.notifications

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YemeksepetiNotificationMatcherTest {
    @Test
    fun `matches when package is Yemeksepeti and text confirms an order`() {
        val result = YemeksepetiNotificationMatcher.isYemeksepetiOrderNotification(
            packageName = "com.yemeksepeti.android",
            title = "Siparişiniz Alındı!",
            text = "Restoranın siparişini hazırlıyor."
        )
        assertTrue(result)
    }

    @Test
    fun `does not match when package is not Yemeksepeti`() {
        val result = YemeksepetiNotificationMatcher.isYemeksepetiOrderNotification(
            packageName = "com.some.other.app",
            title = "Siparişiniz Alındı!",
            text = "Restoranın siparişini hazırlıyor."
        )
        assertFalse(result)
    }

    @Test
    fun `does not match a Yemeksepeti promo notification without order keywords`() {
        val result = YemeksepetiNotificationMatcher.isYemeksepetiOrderNotification(
            packageName = "com.yemeksepeti.android",
            title = "Bu haftaya özel indirimler!",
            text = "Kaçırma, yüzde 20 indirim seni bekliyor."
        )
        assertFalse(result)
    }

    @Test
    fun `matches an order-on-the-way notification with a null title`() {
        val result = YemeksepetiNotificationMatcher.isYemeksepetiOrderNotification(
            packageName = "com.yemeksepeti.android",
            title = null,
            text = "Siparişiniz yolda, afiyet olsun!"
        )
        assertTrue(result)
    }
}
```

- [ ] **Step 2: Run the tests to verify they fail**

```bash
cd /Users/bhan/Desktop/30daysScaleGuard/android
export JAVA_HOME="/opt/homebrew/opt/openjdk@17"
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew testDebugUnitTest --tests "com.scaleguard.app.notifications.YemeksepetiNotificationMatcherTest"
```
Expected: FAIL — `unresolved reference: YemeksepetiNotificationMatcher` (compile error).

- [ ] **Step 3: Write the implementation**

```kotlin
// android/app/src/main/java/com/scaleguard/app/notifications/YemeksepetiNotificationMatcher.kt
package com.scaleguard.app.notifications

object YemeksepetiNotificationMatcher {
    private const val PACKAGE_NAME = "com.yemeksepeti.android"
    private val ORDER_KEYWORDS = listOf("siparişiniz alındı", "siparişiniz yolda")

    fun isYemeksepetiOrderNotification(packageName: String, title: String?, text: String?): Boolean {
        if (packageName != PACKAGE_NAME) {
            return false
        }
        val combined = ((title ?: "") + " " + (text ?: "")).lowercase()
        return ORDER_KEYWORDS.any { combined.contains(it) }
    }
}
```

- [ ] **Step 4: Run the tests to verify they pass**

Same command as Step 2.
Expected: PASS (4 tests).

- [ ] **Step 5: Commit**

```bash
cd /Users/bhan/Desktop/30daysScaleGuard
git add android/app/src/main/java/com/scaleguard/app/notifications/YemeksepetiNotificationMatcher.kt android/app/src/test/java/com/scaleguard/app/notifications/YemeksepetiNotificationMatcherTest.kt
git commit -m "feat: add Yemeksepeti order notification matcher"
```

---

### Task 3: Firebase Setup + RawEventWriter (TDD)

**Files:**
- Create: `android/app/src/main/java/com/scaleguard/app/ScaleGuardApplication.kt`
- Create: `android/app/src/main/java/com/scaleguard/app/firestore/RawEventWriter.kt`
- Test: `android/app/src/test/java/com/scaleguard/app/firestore/RawEventWriterTest.kt`
- Modify: `android/app/build.gradle.kts` (add Firebase deps + google-services plugin)
- Modify: `android/app/src/main/AndroidManifest.xml` (register `ScaleGuardApplication`)
- Modify: `/Users/bhan/Desktop/30daysScaleGuard/firestore.rules` (repo root — allow authenticated client writes)

- [ ] **Step 1: Confirm `google-services.json` is present**

```bash
ls -la /Users/bhan/Desktop/30daysScaleGuard/android/app/google-services.json
```
Expected: file exists (downloaded manually from the Firebase Console per this plan's prerequisite note — **STOP and ask the human if it's missing**, do not fabricate a placeholder; a fake file will cause confusing build/runtime failures instead of a clear error).

- [ ] **Step 2: Add Firebase dependencies and the google-services plugin to `android/app/build.gradle.kts`**

Add this plugin line inside the existing `plugins { ... }` block:
```kotlin
    id("com.google.gms.google-services")
```

Add these dependencies inside the existing `dependencies { ... }` block:
```kotlin
    implementation(platform("com.google.firebase:firebase-bom:33.1.2"))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-auth")
    testImplementation("org.mockito:mockito-core:5.11.0")
    testImplementation("org.mockito.kotlin:mockito-kotlin:5.2.1")
```

- [ ] **Step 3: Write the failing test**

```kotlin
// android/app/src/test/java/com/scaleguard/app/firestore/RawEventWriterTest.kt
package com.scaleguard.app.firestore

import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import org.junit.Assert.assertEquals
import org.junit.Test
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
        whenever(firestore.collection("rawEvents")).thenReturn(collection)
        whenever(collection.document()).thenReturn(document)

        val writer = RawEventWriter(firestore)
        writer.recordYemeksepetiEvent("Siparişiniz alındı!", 1754598600000L)

        val captor = argumentCaptor<Map<String, Any>>()
        verify(document).set(captor.capture())
        assertEquals("yemeksepeti", captor.firstValue["source"])
        assertEquals("Siparişiniz alındı!", captor.firstValue["rawText"])
        assertEquals(1754598600000L, captor.firstValue["detectedAt"])
    }
}
```

- [ ] **Step 4: Run the test to verify it fails**

```bash
cd /Users/bhan/Desktop/30daysScaleGuard/android
export JAVA_HOME="/opt/homebrew/opt/openjdk@17"
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew testDebugUnitTest --tests "com.scaleguard.app.firestore.RawEventWriterTest"
```
Expected: FAIL — `unresolved reference: RawEventWriter` (compile error).

- [ ] **Step 5: Write the implementation**

```kotlin
// android/app/src/main/java/com/scaleguard/app/firestore/RawEventWriter.kt
package com.scaleguard.app.firestore

import com.google.firebase.firestore.FirebaseFirestore

class RawEventWriter(private val firestore: FirebaseFirestore) {
    fun recordYemeksepetiEvent(rawText: String, detectedAt: Long) {
        val eventRef = firestore.collection("rawEvents").document()
        eventRef.set(
            mapOf(
                "source" to "yemeksepeti",
                "rawText" to rawText,
                "detectedAt" to detectedAt
            )
        )
    }
}
```

- [ ] **Step 6: Run the test to verify it passes**

Same command as Step 4.
Expected: PASS (1 test).

- [ ] **Step 7: Create `android/app/src/main/java/com/scaleguard/app/ScaleGuardApplication.kt`**

```kotlin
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
```

- [ ] **Step 8: Register the Application class in `android/app/src/main/AndroidManifest.xml`**

Change the `<application ...>` opening tag from:
```xml
    <application
        android:allowBackup="true"
        android:label="@string/app_name"
        android:theme="@style/Theme.AppCompat.DayNight">
```
to:
```xml
    <application
        android:name=".ScaleGuardApplication"
        android:allowBackup="true"
        android:label="@string/app_name"
        android:theme="@style/Theme.AppCompat.DayNight">
```

- [ ] **Step 9: Update `firestore.rules` to allow authenticated client writes**

Read the current content of `/Users/bhan/Desktop/30daysScaleGuard/firestore.rules` first (it was written by the backend plan and currently blocks all client writes). Replace its single rule line so the file reads:

```
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /{document=**} {
      allow read, write: if request.auth != null;
    }
  }
}
```

- [ ] **Step 10: Build to confirm everything compiles with the new dependencies**

```bash
cd /Users/bhan/Desktop/30daysScaleGuard/android
export JAVA_HOME="/opt/homebrew/opt/openjdk@17"
export PATH="$JAVA_HOME/bin:$PATH"
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew assembleDebug
```
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 11: Commit**

```bash
cd /Users/bhan/Desktop/30daysScaleGuard
git add android/app/build.gradle.kts android/app/google-services.json android/app/src/main/AndroidManifest.xml android/app/src/main/java/com/scaleguard/app/ScaleGuardApplication.kt android/app/src/main/java/com/scaleguard/app/firestore/RawEventWriter.kt android/app/src/test/java/com/scaleguard/app/firestore/RawEventWriterTest.kt firestore.rules
git commit -m "feat: add Firebase Firestore/Auth setup and RawEventWriter"
```

---

### Task 4: Wire Up the NotificationListenerService + On-Device Verification

**Files:**
- Create: `android/app/src/main/java/com/scaleguard/app/notifications/YemeksepetiNotificationListenerService.kt`
- Modify: `android/app/src/main/AndroidManifest.xml` (register the service)
- Modify: `android/app/src/main/java/com/scaleguard/app/MainActivity.kt` (add a button to open notification-access settings)

- [ ] **Step 1: Create the service**

```kotlin
// android/app/src/main/java/com/scaleguard/app/notifications/YemeksepetiNotificationListenerService.kt
package com.scaleguard.app.notifications

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.google.firebase.firestore.FirebaseFirestore
import com.scaleguard.app.firestore.RawEventWriter

class YemeksepetiNotificationListenerService : NotificationListenerService() {

    private val writer by lazy { RawEventWriter(FirebaseFirestore.getInstance()) }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence("android.title")?.toString()
        val text = extras.getCharSequence("android.text")?.toString()

        if (YemeksepetiNotificationMatcher.isYemeksepetiOrderNotification(sbn.packageName, title, text)) {
            writer.recordYemeksepetiEvent(
                rawText = "${title.orEmpty()} ${text.orEmpty()}".trim(),
                detectedAt = System.currentTimeMillis()
            )
        }
    }
}
```

- [ ] **Step 2: Register the service in `android/app/src/main/AndroidManifest.xml`**

Add this inside `<application>`, after the `<activity>` block:
```xml
        <service
            android:name=".notifications.YemeksepetiNotificationListenerService"
            android:exported="true"
            android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE">
            <intent-filter>
                <action android:name="android.service.notification.NotificationListenerService" />
            </intent-filter>
        </service>
```

- [ ] **Step 3: Update `MainActivity.kt` to add a permission-settings shortcut**

Replace the full file content:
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

class MainActivity : AppCompatActivity() {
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
        setContentView(layout)
    }
}
```

- [ ] **Step 4: Build and install on the connected device**

```bash
cd /Users/bhan/Desktop/30daysScaleGuard/android
export JAVA_HOME="/opt/homebrew/opt/openjdk@17"
export PATH="$JAVA_HOME/bin:$PATH"
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew assembleDebug
/opt/homebrew/bin/adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Expected: `BUILD SUCCESSFUL`, install succeeds (replaces the Task 1 build).

- [ ] **Step 5: Grant notification listener access via adb (bypasses the manual Settings toggle for testing)**

```bash
/opt/homebrew/bin/adb shell settings put secure enabled_notification_listeners com.scaleguard.app/com.scaleguard.app.notifications.YemeksepetiNotificationListenerService
/opt/homebrew/bin/adb shell am force-stop com.scaleguard.app
/opt/homebrew/bin/adb shell am start -n com.scaleguard.app/.MainActivity
```

- [ ] **Step 6: Verify the service is bound**

```bash
/opt/homebrew/bin/adb shell dumpsys notification | grep -A5 "com.scaleguard.app"
```
Expected: output shows `com.scaleguard.app` listed among bound notification listeners. If it's not there, the adb-granted permission didn't take (some OEM builds, including some Samsung One UI versions, restrict this secure-setting write) — in that case, grant it manually on the device: Settings → Notifications → App notifications → Special access → Notification access → 30daysScaleGuard → Allow. Re-run the `dumpsys` check after doing so.

- [ ] **Step 7: Run the full unit test suite one final time**

```bash
cd /Users/bhan/Desktop/30daysScaleGuard/android
export JAVA_HOME="/opt/homebrew/opt/openjdk@17"
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew testDebugUnitTest
```
Expected: PASS (5 tests total: 4 matcher + 1 writer).

- [ ] **Step 8: Commit**

```bash
cd /Users/bhan/Desktop/30daysScaleGuard
git add android/app/src/main/java/com/scaleguard/app/notifications/YemeksepetiNotificationListenerService.kt android/app/src/main/AndroidManifest.xml android/app/src/main/java/com/scaleguard/app/MainActivity.kt
git commit -m "feat: wire NotificationListenerService to detect and record Yemeksepeti orders"
```

## Manual end-to-end check (for the human, after this plan is implemented)

The automated steps above confirm the service is installed, bound, and its unit-tested logic is correct — but they don't send a *real* Yemeksepeti notification (that requires the real Yemeksepeti app and a real order, which can't be triggered from this session). After Task 4 is merged: place a small real order (or wait for a Yemeksepeti promo push that happens to match — unlikely, promo notifications are filtered out by design) and check the Firebase Console's Firestore data tab for a new document under `rawEvents`. If nothing appears, check `adb logcat | grep scaleguard` while the notification arrives to see if `onNotificationPosted` fired at all.

## Self-Review

- **Spec coverage:** Design spec's Android app requirement — "NotificationListenerService: bildirimleri dinler, paket adı + metin eşleşmesi olursa Firestore'a olay yazar" — ✓ Tasks 2/4. `rawEvents/{eventId}` shape (`source`, `rawText`, `detectedAt`) matches exactly what the backend's `onYemeksepetiEvent` trigger expects (verified against `functions/src/index.ts`). Health Connect sync and the Wear OS Data Layer bridge are explicitly out of scope for this plan (separate plans, per user decision).
- **Placeholder scan:** none found — the one manual human step (`google-services.json`) is clearly flagged as a prerequisite, not hidden as a TBD.
- **Type consistency:** `RawEventWriter.recordYemeksepetiEvent(rawText: String, detectedAt: Long)` signature is used identically in its test (Task 3) and in the service (Task 4). `YemeksepetiNotificationMatcher.isYemeksepetiOrderNotification(packageName: String, title: String?, text: String?)` signature matches between Task 2's test and Task 4's service usage.
