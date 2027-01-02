package com.example.mawaqitsalah

/** The original recordings supplied for the five obligatory daily prayers. */
internal enum class AdhanRecording {
    FAJR,
    UMAYYAD
}

internal object PrayerAdhanRules {
    val prayerNames = listOf("الفجر", "الظهر", "العصر", "المغرب", "العشاء")

    fun recordingForPrayer(prayerName: String): AdhanRecording? = when (prayerName) {
        "الفجر" -> AdhanRecording.FAJR
        "الظهر", "العصر", "المغرب", "العشاء" -> AdhanRecording.UMAYYAD
        else -> null
    }
}
