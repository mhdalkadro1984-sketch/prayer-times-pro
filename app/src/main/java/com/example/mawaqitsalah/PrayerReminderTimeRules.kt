package com.example.mawaqitsalah

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

/** Pure date/time conversion used by local reminder scheduling and unit tests. */
internal object PrayerReminderTimeRules {
    fun prayerTimeMillis(rawTime: String, timezoneId: String, nowMillis: Long, dayOffset: Int = 0): Long? {
        if (dayOffset !in 0..1) return null;
        val time = rawTime.substringBefore(' ').trim()
        val parts = time.split(':')
        if (parts.size !in 2..3) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        val second = if (parts.size == 3) parts[2].toIntOrNull() ?: return null else 0
        if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
        val zone = TimeZone.getTimeZone(timezoneId)
        if (zone.id != timezoneId && timezoneId != "GMT") return null
        return GregorianCalendar(zone, Locale.US).apply {
            timeInMillis = nowMillis
            if (dayOffset != 0) add(Calendar.DAY_OF_YEAR, dayOffset)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, second)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
