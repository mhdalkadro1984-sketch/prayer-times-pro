package com.example.mawaqitsalah

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IqamaSettingsTest {
    @Test
    fun iqamaDelaysAreIndependentForEachPrayer() {
        val settings = IqamaDelays(
            fajr = 25,
            dhuhr = 10,
            asr = 15,
            maghrib = 7,
            isha = 20
        )

        assertEquals(25, settings.delayFor("الفجر"))
        assertEquals(10, settings.delayFor("الظهر"))
        assertEquals(15, settings.delayFor("العصر"))
        assertEquals(7, settings.delayFor("المغرب"))
        assertEquals(20, settings.delayFor("العشاء"))
        assertNull(settings.delayFor("الشروق"))
    }

    @Test
    fun unsetIqamaDelayRemainsDisabledRatherThanAssumingAMosqueSchedule() {
        val settings = IqamaDelays()

        assertNull(settings.delayFor("الفجر"))
        assertTrue(settings.isValid())
    }

    @Test
    fun rejectsIqamaDelaysOutsideZeroToThreeHours() {
        assertFalse(IqamaDelays(fajr = -1).isValid())
        assertFalse(IqamaDelays(isha = 181).isValid())
        assertTrue(IqamaDelays(fajr = 0, asr = 180).isValid())
    }

    @Test
    fun storedDisabledSentinelDoesNotBecomeAZeroMinuteIqama() {
        assertNull(IqamaDelays.fromStoredMinutes(IqamaDelays.DISABLED_VALUE))
        assertEquals(0, IqamaDelays.fromStoredMinutes(0))
    }

    @Test
    fun reminderLeadTimeIsRestrictedToRequestedChoices() {
        assertEquals(10, PrayerReminderSettings(minutesBefore = 10).validated().minutesBefore)
        assertEquals(15, PrayerReminderSettings(minutesBefore = 15).validated().minutesBefore)
        assertEquals(30, PrayerReminderSettings(minutesBefore = 30).validated().minutesBefore)
        assertEquals(10, PrayerReminderSettings(minutesBefore = 22).validated().minutesBefore)
    }
}
