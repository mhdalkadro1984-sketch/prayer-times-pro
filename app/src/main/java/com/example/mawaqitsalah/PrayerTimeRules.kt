package com.example.mawaqitsalah

/**
 * Pure rules for validating location fixes and selecting the next prayer.
 * Kept independent of Android APIs so the edge cases can be unit-tested.
 */
internal object PrayerTimeRules {
    const val MAX_LOCATION_AGE_MILLIS = 15 * 60 * 1000L
    const val MAX_LOCATION_ACCURACY_METERS = 10_000f
    private const val SECONDS_PER_DAY = 24 * 60 * 60

    data class NextPrayer(
        val name: String,
        val time: String,
        val secondsUntil: Int,
        val isTomorrow: Boolean
    )

    fun isUsableLocationFix(
        locationTimeMillis: Long,
        accuracyMeters: Float,
        nowMillis: Long
    ): Boolean {
        if (locationTimeMillis < 0L || nowMillis < locationTimeMillis) return false
        val ageMillis = nowMillis - locationTimeMillis
        return ageMillis <= MAX_LOCATION_AGE_MILLIS &&
            accuracyMeters.isFinite() &&
            accuracyMeters > 0f &&
            accuracyMeters <= MAX_LOCATION_ACCURACY_METERS
    }

    /**
     * Prayer times are interpreted as local wall-clock times in the supplied
     * timezone. Sunrise is intentionally excluded from the next-prayer list.
     */
    fun nextPrayer(
        items: List<Pair<String, String>>,
        currentSecondsOfDay: Int
    ): NextPrayer? {
        if (currentSecondsOfDay !in 0 until SECONDS_PER_DAY) return null

        val prayers = items.mapNotNull { (name, rawTime) ->
            if (name == "الشروق") return@mapNotNull null
            val cleanTime = rawTime.substringBefore(' ').trim()
            val parts = cleanTime.split(':')
            if (parts.size !in 2..3) return@mapNotNull null
            val hour = parts[0].toIntOrNull() ?: return@mapNotNull null
            val minute = parts[1].toIntOrNull() ?: return@mapNotNull null
            if (hour !in 0..23 || minute !in 0..59) return@mapNotNull null
            val second = if (parts.size == 3) {
                parts[2].toIntOrNull() ?: return@mapNotNull null
            } else {
                0
            }
            if (second !in 0..59) return@mapNotNull null
            Triple(name, cleanTime, hour * 3600 + minute * 60 + second)
        }.sortedBy { it.third }

        if (prayers.isEmpty()) return null

        val next = prayers.firstOrNull { it.third >= currentSecondsOfDay }
        val isTomorrow = next == null
        val selected = next ?: prayers.first()
        val secondsUntil = selected.third - currentSecondsOfDay +
            if (isTomorrow) SECONDS_PER_DAY else 0

        return NextPrayer(
            name = selected.first,
            time = selected.second,
            secondsUntil = secondsUntil,
            isTomorrow = isTomorrow
        )
    }
}
