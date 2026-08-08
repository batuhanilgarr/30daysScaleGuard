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
