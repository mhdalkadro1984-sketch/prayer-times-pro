package com.example.mawaqitsalah

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.*

/** Offline solar-position prayer-time calculator. No network or external data required. */
internal object OfflinePrayerCalculator {
    private data class Parameters(val fajr: Double, val isha: Double, val ishaMinutes: Int = 0)

    private fun parameters(method: Int): Parameters = when (method) {
        0 -> Parameters(16.0, 14.0)
        1 -> Parameters(18.0, 18.0)
        2 -> Parameters(15.0, 15.0)
        3 -> Parameters(18.0, 17.0)
        4 -> Parameters(18.5, 0.0, 90)
        5 -> Parameters(19.5, 17.5)
        7 -> Parameters(17.7, 14.0)
        8 -> Parameters(19.5, 0.0, 90)
        9 -> Parameters(18.0, 17.5)
        10 -> Parameters(18.0, 0.0, 90)
        11 -> Parameters(20.0, 18.0)
        12 -> Parameters(12.0, 12.0)
        13 -> Parameters(18.0, 17.0)
        14 -> Parameters(18.0, 17.0)
        15 -> Parameters(18.0, 17.0)
        16 -> Parameters(18.2, 18.2)
        17 -> Parameters(20.0, 18.0)
        18 -> Parameters(18.0, 18.0)
        19 -> Parameters(18.0, 17.0)
        20 -> Parameters(20.0, 18.0)
        21 -> Parameters(19.0, 17.0)
        22 -> Parameters(18.0, 18.0)
        23 -> Parameters(18.0, 18.0)
        else -> Parameters(18.0, 17.0)
    }

    fun calculate(
        latitude: Double,
        longitude: Double,
        dateMillis: Long,
        timezoneId: String,
        settings: PrayerCalculationSettings
    ): List<Pair<String, String>> {
        require(latitude.isFinite() && latitude in -90.0..90.0)
        require(longitude.isFinite() && longitude in -180.0..180.0)
        val zone = TimeZone.getTimeZone(timezoneId)
        require(zone.id == timezoneId)
        val calendar = GregorianCalendar(zone, Locale.US).apply { timeInMillis = dateMillis }
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH) + 1
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        val julian = julianDate(year, month, day) + 0.5
        val timezoneHours = zone.getOffset(dateMillis) / 3_600_000.0
        val p = parameters(settings.methodId)
        val noon = solarNoon(julian, longitude) + timezoneHours
        val sunrise = hourAngle(julian, latitude, -0.833)
        val fajr = hourAngle(julian, latitude, -p.fajr)
        val isha = if (p.ishaMinutes > 0) null else hourAngle(julian, latitude, -p.isha)
        val asrFactor = if (settings.asrSchool == PrayerCalculationSettings.AsrSchool.HANAFI) 2.0 else 1.0
        val asrAltitude = -atan(1.0 / (asrFactor + tan(abs(Math.toRadians(latitude - solarDeclination(julian))))))
        val asr = hourAngleForAltitude(julian, latitude, Math.toDegrees(asrAltitude))
        val values = listOf(
            "الفجر" to (noon - (fajr ?: 1.5)),
            "الشروق" to (noon - (sunrise ?: 6.0)),
            "الظهر" to (noon + 0.0),
            "العصر" to (noon + (asr ?: 3.0)),
            "المغرب" to (noon + (sunrise ?: 6.0)),
            "العشاء" to (noon + (sunrise ?: 6.0) + (isha ?: if (p.ishaMinutes > 0) p.ishaMinutes / 60.0 else 1.5))
        )
        return values.mapIndexed { index, pair ->
            val hours = pair.second
            pair.first to formatHours(hours)
        }
    }

    private fun formatHours(value: Double): String {
        val total = ((value * 60.0).roundToInt() % 1440 + 1440) % 1440
        return String.format(Locale.US, "%02d:%02d", total / 60, total % 60)
    }

    private fun julianDate(y: Int, m: Int, d: Int): Double {
        val a = (14 - m) / 12
        val yy = y + 4800 - a
        val mm = m + 12 * a - 3
        return (d + (153 * mm + 2) / 5 + 365 * yy + yy / 4 - yy / 100 + yy / 400 - 32045).toDouble() - 0.5
    }

    private fun solarNoon(jd: Double, longitude: Double): Double {
        val t = (jd - 2451545.0) / 36525.0
        val eq = equationOfTime(t)
        return 12.0 - longitude / 15.0 - eq
    }

    private fun equationOfTime(t: Double): Double {
        val e = eccentricity(t)
        val m = Math.toRadians(meanAnomaly(t))
        val y = tan(Math.toRadians(obliquity(t)) / 2).pow(2)
        val l = Math.toRadians(meanLongitude(t))
        return 4.0 * Math.toDegrees(y * sin(2*l) - 2*e*sin(m) + 4*e*y*sin(m)*cos(2*l) - 0.5*y*y*sin(4*l) - 1.25*e*e*sin(2*m))
    }

    private fun solarDeclination(jd: Double): Double {
        val t = (jd - 2451545.0) / 36525.0
        val l = meanLongitude(t)
        val m = Math.toRadians(meanAnomaly(t))
        val c = sin(m) * (1.914602 - t*(0.004817 + 0.000014*t)) +
            sin(2*m) * (0.019993 - 0.000101*t) + sin(3*m)*0.000289
        val lambda = Math.toRadians(l + c)
        return Math.toDegrees(asin(sin(Math.toRadians(obliquity(t))) * sin(lambda)))
    }

    private fun hourAngle(jd: Double, latitude: Double, altitude: Double): Double? =
        hourAngleForAltitude(jd, latitude, altitude)

    private fun hourAngleForAltitude(jd: Double, latitude: Double, altitude: Double): Double? {
        val decl = Math.toRadians(solarDeclination(jd))
        val lat = Math.toRadians(latitude)
        val alt = Math.toRadians(altitude)
        val cosH = (sin(alt) - sin(lat)*sin(decl)) / (cos(lat)*cos(decl))
        if (!cosH.isFinite() || cosH !in -1.0..1.0) return null
        return Math.toDegrees(acos(cosH)) / 15.0
    }

    private fun meanLongitude(t: Double) = (280.46646 + t*(36000.76983 + 0.0003032*t)) % 360.0
    private fun meanAnomaly(t: Double) = 357.52911 + t*(35999.05029 - 0.0001537*t)
    private fun eccentricity(t: Double) = 0.016708634 - t*(0.000042037 + 0.0000001267*t)
    private fun obliquity(t: Double): Double {
        val seconds = 21.448 - t*(46.815 + t*(0.00059 - t*0.001813))
        return 23.0 + (26.0 + seconds/60.0)/60.0
    }
}
