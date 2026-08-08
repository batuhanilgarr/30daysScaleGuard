package com.scaleguard.app.health

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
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
        if (!granted.containsAll(HealthConnectPermissions.REQUIRED)) {
            Log.i(TAG, "Health Connect permissions not granted yet, skipping sync")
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

        val snapshot: ActivitySnapshot
        try {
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

            snapshot = ActivitySnapshot(
                steps = aggregate[StepsRecord.COUNT_TOTAL] ?: 0L,
                exerciseMinutes = aggregate[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL]?.toMinutes() ?: 0L,
                calories = aggregate[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories?.toLong() ?: 0L
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to aggregate Health Connect data, skipping sync", e)
            return Result.success()
        }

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
