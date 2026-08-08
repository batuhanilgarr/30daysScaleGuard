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
