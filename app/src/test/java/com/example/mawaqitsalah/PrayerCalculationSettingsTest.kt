package com.example.mawaqitsalah

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrayerCalculationSettingsTest {
    @Test
    fun defaultsToMuslimWorldLeagueAndAutomaticTimezone() {
        val settings = PrayerCalculationSettings()

        assertEquals(3, settings.methodId)
        assertEquals(PrayerCalculationSettings.AsrSchool.STANDARD, settings.asrSchool)
        assertEquals(
            PrayerCalculationSettings.TimeZoneMode.AUTOMATIC,
            settings.timeZoneMode
        )
        assertEquals("method=3&school=0", settings.toApiQuery())
    }

    @Test
    fun supportsHanafiAsrWithoutChangingCalculationMethod() {
        val settings = PrayerCalculationSettings(
            methodId = 3,
            asrSchool = PrayerCalculationSettings.AsrSchool.HANAFI
        )

        assertEquals("method=3&school=1", settings.toApiQuery())
    }

    @Test
    fun manualTimezoneIsEncodedAndSentExplicitly() {
        val settings = PrayerCalculationSettings(
            timeZoneMode = PrayerCalculationSettings.TimeZoneMode.MANUAL,
            manualTimeZoneId = "Europe/Amsterdam"
        )

        assertTrue(settings.toApiQuery().contains("timezonestring=Europe%2FAmsterdam"))
    }

    @Test
    fun invalidMethodFallsBackToDefaultAndInvalidTimezoneFallsBackToAutomatic() {
        val settings = PrayerCalculationSettings(
            methodId = 999,
            timeZoneMode = PrayerCalculationSettings.TimeZoneMode.MANUAL,
            manualTimeZoneId = "Not/A_Real_Zone"
        ).validated()

        assertEquals(PrayerCalculationSettings.DEFAULT_METHOD_ID, settings.methodId)
        assertEquals(
            PrayerCalculationSettings.TimeZoneMode.AUTOMATIC,
            settings.timeZoneMode
        )
        assertFalse(settings.toApiQuery().contains("timezonestring"))
    }

    @Test
    fun exposesUniqueSupportedMethodIdsIncludingDefault() {
        val ids = PrayerCalculationSettings.METHODS.map { it.id }

        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.contains(PrayerCalculationSettings.DEFAULT_METHOD_ID))
    }
}
