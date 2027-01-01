package com.example.mawaqitsalah

/**
 * Iqama delays are local mosque/user settings, not values derived from the
 * astronomical calculation method. Null means the prayer has no configured
 * iqama time yet.
 */
internal data class IqamaDelays(
    val fajr: Int? = null,
    val dhuhr: Int? = null,
    val asr: Int? = null,
    val maghrib: Int? = null,
    val isha: Int? = null
) {
    fun delayFor(prayerName: String): Int? = when (prayerName) {
        "الفجر" -> fajr
        "الظهر" -> dhuhr
        "العصر" -> asr
        "المغرب" -> maghrib
        "العشاء" -> isha
        else -> null
    }

    fun isValid(): Boolean = listOf(fajr, dhuhr, asr, maghrib, isha)
        .all { it == null || it in MIN_DELAY_MINUTES..MAX_DELAY_MINUTES }

    companion object {
        const val MIN_DELAY_MINUTES = 0
        const val MAX_DELAY_MINUTES = 180
        const val DISABLED_VALUE = -1

        fun fromStoredMinutes(value: Int): Int? =
            value.takeIf { it in MIN_DELAY_MINUTES..MAX_DELAY_MINUTES }
    }
}

internal data class PrayerReminderSettings(
    val enabled: Boolean = false,
    val minutesBefore: Int = 10,
    val iqamaSpeechEnabled: Boolean = true,
    val reminderSpeechEnabled: Boolean = true
) {
    fun validated(): PrayerReminderSettings = copy(
        minutesBefore = minutesBefore.takeIf { it in ALLOWED_REMINDER_MINUTES } ?: 10
    )

    companion object {
        val ALLOWED_REMINDER_MINUTES = setOf(10, 15, 30)
    }
}
