package com.scaleguard.app.health

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.aggregate.AggregationResult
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

        try {
            val hasHeartRate = granted.contains(HealthConnectPermissions.HEART_RATE)
            val hasSleep = granted.contains(HealthConnectPermissions.SLEEP)

            val metrics = mutableSetOf(
                StepsRecord.COUNT_TOTAL,
                ExerciseSessionRecord.EXERCISE_DURATION_TOTAL,
                TotalCaloriesBurnedRecord.ENERGY_TOTAL
            )
            if (hasHeartRate) metrics.add(HeartRateRecord.BPM_AVG)
            if (hasSleep) metrics.add(SleepSessionRecord.SLEEP_DURATION_TOTAL)

            val aggregate = client.aggregate(AggregateRequest(metrics = metrics, timeRangeFilter = filter))

            val snapshot = ActivitySnapshot(
                steps = aggregate[StepsRecord.COUNT_TOTAL] ?: 0L,
                exerciseMinutes = aggregate[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL]?.toMinutes() ?: 0L,
                calories = aggregate[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories?.toLong() ?: 0L
            )

            val vitals = readVitals(client, granted, filter, aggregate, hasHeartRate, hasSleep)

            signInThenWrite(dateStr, snapshot, vitals)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read Health Connect data for $dateStr", e)
            return Result.success()
        }

        return Result.success()
    }

    private suspend fun readVitals(
        client: HealthConnectClient,
        granted: Set<String>,
        filter: TimeRangeFilter,
        aggregate: AggregationResult,
        hasHeartRate: Boolean,
        hasSleep: Boolean
    ): VitalsSnapshot {
        val hasBloodPressure = granted.contains(HealthConnectPermissions.BLOOD_PRESSURE)

        var bpSystolic: Double? = null
        var bpDiastolic: Double? = null
        if (hasBloodPressure) {
            val bpRecords = client.readRecords(
                ReadRecordsRequest(BloodPressureRecord::class, timeRangeFilter = filter)
            ).records
            // Ties broken by list order — acceptable given expected low blood-pressure record volume per day.
            val latest = bpRecords.maxByOrNull { it.time }
            bpSystolic = latest?.systolic?.inMillimetersOfMercury
            bpDiastolic = latest?.diastolic?.inMillimetersOfMercury
        }

        return VitalsSnapshot(
            avgHeartRate = if (hasHeartRate) aggregate[HeartRateRecord.BPM_AVG]?.let { it.toLong() } else null,
            sleepMinutes = if (hasSleep) aggregate[SleepSessionRecord.SLEEP_DURATION_TOTAL]?.toMinutes() else null,
            bloodPressureSystolic = bpSystolic,
            bloodPressureDiastolic = bpDiastolic
        )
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
