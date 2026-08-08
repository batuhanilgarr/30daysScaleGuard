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
    val HEART_RATE: String = HealthPermission.getReadPermission(HeartRateRecord::class)
    val SLEEP: String = HealthPermission.getReadPermission(SleepSessionRecord::class)
    val BLOOD_PRESSURE: String = HealthPermission.getReadPermission(BloodPressureRecord::class)

    val VITALS: Set<String> = setOf(HEART_RATE, SLEEP, BLOOD_PRESSURE)

    // Requested together in one consent screen; a partial grant is fine — see CORE_ACTIVITY/VITALS split above.
    val REQUIRED: Set<String> = CORE_ACTIVITY + VITALS
}
