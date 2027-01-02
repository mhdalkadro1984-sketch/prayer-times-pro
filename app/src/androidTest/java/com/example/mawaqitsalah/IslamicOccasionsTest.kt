package com.example.mawaqitsalah

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class IslamicOccasionsTest {
    @Test
    fun returnsHijriDateAndUpcomingOccasionsOffline() {
        val zone = ZoneId.of("Europe/Amsterdam")
        val millis = LocalDate.of(2027, 1, 2).atStartOfDay(zone).toInstant().toEpochMilli()

        val hijri = IslamicOccasions.hijriDate(millis, zone.id)
        val (today, upcoming) = IslamicOccasions.todayAndUpcoming(millis, zone.id)

        assertTrue(hijri.endsWith("هـ"))
        assertFalse(upcoming.isEmpty())
        assertTrue(upcoming.size <= 6)
        assertTrue(upcoming.all { it.hijriDate.endsWith("هـ") && it.gregorianDate.isNotBlank() })
    }

    @Test
    fun oneDayAdjustmentChangesHijriDate() {
        val zone = ZoneId.of("Europe/Amsterdam")
        val millis = LocalDate.of(2027, 1, 2).atStartOfDay(zone).toInstant().toEpochMilli()
        val normal = IslamicOccasions.hijriDate(millis, zone.id, 0)
        val advanced = IslamicOccasions.hijriDate(millis, zone.id, 1)
        assertFalse(normal == advanced)
    }
}
