package com.example.mawaqitsalah

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PrayerReminderTimeRulesTest {
    @Test
    fun parsesPrayerTimeInTheRequestedTimezone() {
        val zone = TimeZone.getTimeZone("Europe/Amsterdam")
        val now = GregorianCalendar(zone, Locale.US).apply {
            set(2027, Calendar.JANUARY, 2, 8, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val result = PrayerReminderTimeRules.prayerTimeMillis(
            "12:34 (CET)", "Europe/Amsterdam", now
        )

        val expected = GregorianCalendar(zone, Locale.US).apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 34)
            set(Calendar.SECOND, 0)
        }.timeInMillis
        assertEquals(expected, result)
    }

    @Test
    fun canResolveTheSamePrayerTimeOnTheFollowingLocalDay() {
        val zone = TimeZone.getTimeZone("Europe/Amsterdam")
        val now = GregorianCalendar(zone, Locale.US).apply {
            set(2027, Calendar.MARCH, 27, 8, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val result = PrayerReminderTimeRules.prayerTimeMillis(
            "12:34", "Europe/Amsterdam", now, dayOffset = 1
        )
        val expected = GregorianCalendar(zone, Locale.US).apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 34)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        assertEquals(expected, result)
    }

    @Test
    fun rejectsMalformedPrayerTimesAndUnknownTimezones() {
        assertNull(PrayerReminderTimeRules.prayerTimeMillis("25:10", "Europe/Amsterdam", 1L))
        assertNull(PrayerReminderTimeRules.prayerTimeMillis("12:90", "Europe/Amsterdam", 1L))
        assertNull(PrayerReminderTimeRules.prayerTimeMillis("12:10:xx", "Europe/Amsterdam", 1L))
        assertNull(PrayerReminderTimeRules.prayerTimeMillis("12:10", "Not/AZone", 1L))
    }
}
