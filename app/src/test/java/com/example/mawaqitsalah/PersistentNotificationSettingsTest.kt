package com.example.mawaqitsalah

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersistentNotificationSettingsTest {
    @Test
    fun bothPersistentNotificationsAreEnabledByDefault() {
        val settings = PersistentNotificationSettings()
        assertTrue(settings.nextPrayerCountdownEnabled)
        assertTrue(settings.dailyPrayerScheduleEnabled)
    }

    @Test
    fun countdownAndScheduleCanBeDisabledIndependently() {
        val countdownOff = PersistentNotificationSettings(nextPrayerCountdownEnabled = false)
        assertFalse(countdownOff.nextPrayerCountdownEnabled)
        assertTrue(countdownOff.dailyPrayerScheduleEnabled)

        val scheduleOff = PersistentNotificationSettings(dailyPrayerScheduleEnabled = false)
        assertTrue(scheduleOff.nextPrayerCountdownEnabled)
        assertFalse(scheduleOff.dailyPrayerScheduleEnabled)
    }
}
