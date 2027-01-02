package com.example.mawaqitsalah

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PrayerAdhanRulesTest {
    @Test
    fun fajrUsesTheOriginalIslamSobhiRecording() {
        assertEquals(AdhanRecording.FAJR, PrayerAdhanRules.recordingForPrayer("الفجر"))
    }

    @Test
    fun remainingFourPrayersUseTheOriginalCollectiveUmayyadRecording() {
        listOf("الظهر", "العصر", "المغرب", "العشاء").forEach { prayer ->
            assertEquals(AdhanRecording.UMAYYAD, PrayerAdhanRules.recordingForPrayer(prayer))
        }
    }

    @Test
    fun unrelatedPrayerNamesDoNotSelectAnAdhanRecording() {
        assertNull(PrayerAdhanRules.recordingForPrayer("الشروق"))
    }
}
