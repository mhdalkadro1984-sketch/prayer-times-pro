package com.example.mawaqitsalah

import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.TimeZone

/**
 * User-selectable calculation preferences.
 *
 * The calculation method controls astronomical prayer-time parameters. It does
 * not define local mosque iqama times; those are stored separately per prayer.
 */
internal data class PrayerCalculationSettings(
    val methodId: Int = DEFAULT_METHOD_ID,
    val asrSchool: AsrSchool = AsrSchool.STANDARD,
    val timeZoneMode: TimeZoneMode = TimeZoneMode.AUTOMATIC,
    val manualTimeZoneId: String? = null
) {
    enum class AsrSchool(val apiValue: Int) {
        STANDARD(0),
        HANAFI(1)
    }

    enum class TimeZoneMode {
        AUTOMATIC,
        MANUAL
    }

    fun validated(): PrayerCalculationSettings {
        val safeMethod = if (METHODS.any { it.id == methodId }) methodId else DEFAULT_METHOD_ID
        val safeZone = manualTimeZoneId
            ?.takeIf { it.isNotBlank() && TimeZone.getTimeZone(it).id == it }
        return copy(
            methodId = safeMethod,
            manualTimeZoneId = safeZone,
            timeZoneMode = if (timeZoneMode == TimeZoneMode.MANUAL && safeZone == null) {
                TimeZoneMode.AUTOMATIC
            } else {
                timeZoneMode
            }
        )
    }

    /**
     * Query parameters accepted by AlAdhan. In automatic mode the service
     * resolves the timezone from coordinates; in manual mode the user's IANA
     * timezone is sent explicitly.
     */
    fun toApiQuery(): String {
        val safe = validated()
        val params = mutableListOf(
            "method=${safe.methodId}",
            "school=${safe.asrSchool.apiValue}"
        )
        if (safe.timeZoneMode == TimeZoneMode.MANUAL) {
            val encoded = URLEncoder.encode(
                requireNotNull(safe.manualTimeZoneId),
                StandardCharsets.UTF_8.name()
            )
            params += "timezonestring=$encoded"
        }
        return params.joinToString("&")
    }

    companion object {
        const val DEFAULT_METHOD_ID = 3

        data class CalculationMethod(val id: Int, val nameArabic: String)

        // IDs follow AlAdhan's documented calculation-method identifiers.
        val METHODS = listOf(
            CalculationMethod(0, "الجعفري"),
            CalculationMethod(1, "جامعة العلوم الإسلامية - كراتشي"),
            CalculationMethod(2, "الجمعية الإسلامية لأمريكا الشمالية"),
            CalculationMethod(3, "رابطة العالم الإسلامي"),
            CalculationMethod(4, "أم القرى - مكة"),
            CalculationMethod(5, "الهيئة المصرية العامة للمساحة"),
            CalculationMethod(7, "جامعة طهران"),
            CalculationMethod(8, "منطقة الخليج"),
            CalculationMethod(9, "الكويت"),
            CalculationMethod(10, "قطر"),
            CalculationMethod(11, "سنغافورة"),
            CalculationMethod(12, "فرنسا"),
            CalculationMethod(13, "ديانت - تركيا"),
            CalculationMethod(14, "روسيا"),
            CalculationMethod(15, "لجنة رؤية الهلال"),
            CalculationMethod(16, "دبي"),
            CalculationMethod(17, "ماليزيا - JAKIM"),
            CalculationMethod(18, "تونس"),
            CalculationMethod(19, "الجزائر"),
            CalculationMethod(20, "إندونيسيا"),
            CalculationMethod(21, "المغرب"),
            CalculationMethod(22, "البرتغال"),
            CalculationMethod(23, "الأردن")
        )
    }
}
