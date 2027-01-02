package com.example.mawaqitsalah

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class OfflinePrayerCalculatorTest {
    @Test
    fun calculatesAllSixDailyTimesWithoutNetworkInputs() {
        val zone = ZoneId.of("Europe/Amsterdam")
        val date = LocalDate.of(2027, 1, 2).atStartOfDay(zone).toInstant().toEpochMilli()
        val times = OfflinePrayerCalculator.calculate(
            latitude = 52.3676,
            longitude = 4.9041,
            dateMillis = date,
            timezoneId = "Europe/Amsterdam",
            settings = PrayerCalculationSettings()
        )

        assertEquals(listOf("الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء"), times.map { it.first })
        assertTrue(times.all { it.second.matches(Regex("\\d{2}:\\d{2}")) })
        val minutes = times.map { (_, time) ->
            val parts = time.split(":").map(String::toInt)
            parts[0] * 60 + parts[1]
        }
        assertTrue(minutes.zipWithNext().all { (a, b) -> a < b })
    }

    @Test
    fun hanafiAsrIsNotEarlierThanStandardAsr() {
        val date = LocalDate.of(2027, 1, 2).atStartOfDay(ZoneId.of("Europe/Amsterdam"))
            .toInstant().toEpochMilli()
        val standard = OfflinePrayerCalculator.calculate(
            52.3676, 4.9041, date, "Europe/Amsterdam", PrayerCalculationSettings()
        )
        val hanafi = OfflinePrayerCalculator.calculate(
            52.3676, 4.9041, date, "Europe/Amsterdam",
            PrayerCalculationSettings(asrSchool = PrayerCalculationSettings.AsrSchool.HANAFI)
        )
        assertTrue(hanafi[3].second >= standard[3].second)
    }
}
