package com.scaleguard.app.health

data class ActivitySnapshot(
    val steps: Long,
    val exerciseMinutes: Long,
    val calories: Long
)
