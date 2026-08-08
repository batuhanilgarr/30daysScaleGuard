package com.scaleguard.app.health

data class VitalsSnapshot(
    val avgHeartRate: Long?,
    val sleepMinutes: Long?,
    val bloodPressureSystolic: Double?,
    val bloodPressureDiastolic: Double?
)
