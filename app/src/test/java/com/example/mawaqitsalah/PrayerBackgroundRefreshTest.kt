package com.example.mawaqitsalah

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class PrayerBackgroundRefreshTest {
    @Test
    fun dateKeyUsesThePrayerLocationTimezone() {
        val instant = Instant.parse("2027-01-02T00:30:00Z").toEpochMilli()

        assertEquals(
            "2027-01-02",
            PrayerBackgroundRefresh.dateKey("Europe/Amsterdam", instant)
        )
        assertEquals(
            "2027-01-01",
            PrayerBackgroundRefresh.dateKey("America/Los_Angeles", instant)
        )
    }
}
