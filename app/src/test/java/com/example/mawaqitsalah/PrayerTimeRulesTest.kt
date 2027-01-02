package com.example.mawaqitsalah

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrayerTimeRulesTest {
    @Test
    fun acceptsOnlyRecentAndAccurateLocationFixes() {
        val now = 1_000_000L
        assertTrue(PrayerTimeRules.isUsableLocationFix(now, 10f, now))
        assertTrue(
            PrayerTimeRules.isUsableLocationFix(
                now - PrayerTimeRules.MAX_LOCATION_AGE_MILLIS,
                PrayerTimeRules.MAX_LOCATION_ACCURACY_METERS,
                now
            )
        )
        assertFalse(PrayerTimeRules.isUsableLocationFix(now + 1, 10f, now))
        assertFalse(PrayerTimeRules.isUsableLocationFix(-1L, 10f, now))
        assertFalse(
            PrayerTimeRules.isUsableLocationFix(Long.MAX_VALUE, 10f, Long.MIN_VALUE)
        )
        assertFalse(PrayerTimeRules.isUsableLocationFix(now - 1, 0f, now))
        assertFalse(PrayerTimeRules.isUsableLocationFix(now - 1, Float.NaN, now))
        assertFalse(
            PrayerTimeRules.isUsableLocationFix(
                now - PrayerTimeRules.MAX_LOCATION_AGE_MILLIS - 1,
                10f,
                now
            )
        )
        assertFalse(
            PrayerTimeRules.isUsableLocationFix(
                now,
                PrayerTimeRules.MAX_LOCATION_ACCURACY_METERS + 1f,
                now
            )
        )
    }

    @Test
    fun selectsNextPrayerAndSkipsSunrise() {
        val items = listOf(
            "الفجر" to "05:10",
            "الشروق" to "06:45",
            "الظهر" to "12:20",
            "العصر" to "15:40",
            "المغرب" to "18:05",
            "العشاء" to "19:30"
        )

        val next = PrayerTimeRules.nextPrayer(items, 6 * 3600)

        assertEquals("الظهر", next?.name)
        assertEquals("12:20", next?.time)
        assertEquals(6 * 3600 + 20 * 60, next?.secondsUntil)
        assertFalse(next?.isTomorrow ?: true)
    }

    @Test
    fun selectsFirstPrayerTomorrowAfterIsha() {
        val items = listOf(
            "الفجر" to "05:10",
            "الشروق" to "06:45",
            "الظهر" to "12:20",
            "العصر" to "15:40",
            "المغرب" to "18:05",
            "العشاء" to "19:30"
        )

        val next = PrayerTimeRules.nextPrayer(items, 22 * 3600)

        assertEquals("الفجر", next?.name)
        assertTrue(next?.isTomorrow ?: false)
        assertEquals(7 * 3600 + 10 * 60, next?.secondsUntil)
    }

    @Test
    fun calculatesSecondsUntilUpcomingPrayerPrecisely() {
        val next = PrayerTimeRules.nextPrayer(
            listOf("الفجر" to "05:21", "الشروق" to "06:40"),
            5 * 3600 + 20 * 60 + 30
        )

        assertEquals(30, next?.secondsUntil)
    }

    @Test
    fun ignoresInvalidPrayerTimesAndRejectsInvalidClockValue() {
        assertNull(PrayerTimeRules.nextPrayer(listOf("الفجر" to "29:90"), 0))
        assertNull(PrayerTimeRules.nextPrayer(listOf("الفجر" to "05:00:xx"), 0))
        assertNull(PrayerTimeRules.nextPrayer(listOf("الفجر" to "05:00:00:00"), 0))
        assertNull(PrayerTimeRules.nextPrayer(listOf("الفجر" to "05:00"), -1))
        assertNull(PrayerTimeRules.nextPrayer(listOf("الفجر" to "05:00"), 86_400))
    }
}
