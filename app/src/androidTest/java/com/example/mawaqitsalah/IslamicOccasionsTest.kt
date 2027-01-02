package com.example.mawaqitsalah

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

class IslamicOccasionsTest {
    private fun fixedMillis(): Long =
        GregorianCalendar(TimeZone.getTimeZone("Europe/Amsterdam")).apply {
            clear()
            set(2027, Calendar.JANUARY, 2, 12, 0, 0)
        }.timeInMillis

    @Test
    fun returnsHijriDateAndUpcomingOccasionsOffline() {
        val millis = fixedMillis()
        val zoneId = "Europe/Amsterdam"

        val hijri = IslamicOccasions.hijriDate(millis, zoneId)
        val (_, upcoming) = IslamicOccasions.todayAndUpcoming(millis, zoneId)

        assertTrue(hijri.endsWith("هـ"))
        assertFalse(upcoming.isEmpty())
        assertTrue(upcoming.size <= 6)
        assertTrue(upcoming.all { it.hijriDate.endsWith("هـ") && it.gregorianDate.isNotBlank() })
    }

    @Test
    fun oneDayAdjustmentChangesHijriDate() {
        val millis = fixedMillis()
        val zoneId = "Europe/Amsterdam"
        val normal = IslamicOccasions.hijriDate(millis, zoneId, 0)
        val advanced = IslamicOccasions.hijriDate(millis, zoneId, 1)
        assertFalse(normal == advanced)
    }
}
