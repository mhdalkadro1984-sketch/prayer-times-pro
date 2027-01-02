package com.example.mawaqitsalah

import android.icu.util.IslamicCalendar
import android.icu.util.ULocale
import android.icu.util.TimeZone as IcuTimeZone
import java.text.SimpleDateFormat
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

internal object IslamicOccasions {
    data class Occasion(val hijriMonth: Int, val hijriDay: Int, val name: String, val note: String = "")
    data class DatedOccasion(val name: String, val hijriDate: String, val gregorianDate: String, val note: String)

    private val monthNames = listOf(
        "محرّم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة",
        "رجب", "شعبان", "رمضان", "شوّال", "ذو القعدة", "ذو الحجة"
    )

    // Zero-based IslamicCalendar months. These are commonly observed dates, not a religious ruling.
    private val occasions = listOf(
        Occasion(0, 1, "رأس السنة الهجرية"),
        Occasion(0, 9, "يوم تاسوعاء", "يُذكر مع عاشوراء في صيام التاسع والعاشر من محرّم."),
        Occasion(0, 10, "يوم عاشوراء", "يُستحب صيامه، وتختلف تفاصيل الاستحباب بين المذاهب."),
        Occasion(2, 12, "ذكرى المولد النبوي", "تاريخ إحيائها يختلف بحسب التقويم والجهة المتبعة."),
        Occasion(6, 27, "ذكرى الإسراء والمعراج", "تاريخها محل اختلاف بين أهل العلم."),
        Occasion(7, 15, "ليلة النصف من شعبان", "إحياء هذه الليلة وتخصيصها محل اختلاف."),
        Occasion(8, 1, "بداية شهر رمضان"),
        Occasion(8, 17, "ذكرى غزوة بدر"),
        Occasion(8, 21, "ليلة من ليالي تحرّي ليلة القدر", "تُطلب ليلة القدر في العشر الأواخر، وخاصة الليالي الوترية."),
        Occasion(8, 23, "ليلة من ليالي تحرّي ليلة القدر", "تُطلب ليلة القدر في العشر الأواخر، وخاصة الليالي الوترية."),
        Occasion(8, 25, "ليلة من ليالي تحرّي ليلة القدر", "تُطلب ليلة القدر في العشر الأواخر، وخاصة الليالي الوترية."),
        Occasion(8, 27, "ليلة من ليالي تحرّي ليلة القدر", "تُطلب ليلة القدر في العشر الأواخر، وخاصة الليالي الوترية."),
        Occasion(8, 29, "ليلة من ليالي تحرّي ليلة القدر", "تُطلب ليلة القدر في العشر الأواخر، وخاصة الليالي الوترية."),
        Occasion(9, 1, "عيد الفطر"),
        Occasion(11, 1, "بداية العشر الأوائل من ذي الحجة", "أيام فاضلة يُستحب فيها الإكثار من العمل الصالح."),
        Occasion(11, 9, "يوم عرفة", "من أفضل أيام السنة، ويُستحب لغير الحاج صيامه."),
        Occasion(11, 10, "عيد الأضحى"),
        Occasion(11, 11, "أول أيام التشريق", "أيام التشريق هي 11 و12 و13 من ذي الحجة."),
        Occasion(11, 12, "ثاني أيام التشريق", "أيام التشريق هي 11 و12 و13 من ذي الحجة."),
        Occasion(11, 13, "ثالث أيام التشريق", "أيام التشريق هي 11 و12 و13 من ذي الحجة.")
    )

    fun hijriDate(timeMillis: Long, timezoneId: String, offsetDays: Int = 0): String {
        val calendar = islamicCalendar(timeMillis, timezoneId, offsetDays)
        val day = calendar.get(IslamicCalendar.DAY_OF_MONTH)
        val month = calendar.get(IslamicCalendar.MONTH)
        val year = calendar.get(IslamicCalendar.YEAR)
        return "${day} ${monthNames[month]} ${year} هـ"
    }

    fun todayAndUpcoming(
        timeMillis: Long, timezoneId: String, offsetDays: Int = 0, upcomingLimit: Int = 6
    ): Pair<DatedOccasion?, List<DatedOccasion>> {
        val islamic = islamicCalendar(timeMillis, timezoneId, offsetDays)
        val todayMonth = islamic.get(IslamicCalendar.MONTH)
        val todayDay = islamic.get(IslamicCalendar.DAY_OF_MONTH)
        val todayYear = islamic.get(IslamicCalendar.YEAR)
        val todayEvent = occasions.firstOrNull { it.hijriMonth == todayMonth && it.hijriDay == todayDay }
            ?.let { format(it, todayYear, islamic, timezoneId) }

        val upcoming = mutableListOf<DatedOccasion>()
        val scan = islamicCalendar(timeMillis, timezoneId, offsetDays)
        for (dayOffset in 1..370) {
            scan.add(IslamicCalendar.DATE, 1)
            val month = scan.get(IslamicCalendar.MONTH)
            val day = scan.get(IslamicCalendar.DAY_OF_MONTH)
            val event = occasions.firstOrNull { it.hijriMonth == month && it.hijriDay == day }
            if (event != null) {
                upcoming += format(event, scan.get(IslamicCalendar.YEAR), scan, timezoneId)
                if (upcoming.size >= upcomingLimit) break
            }
        }
        return todayEvent to upcoming
    }

    private fun format(event: Occasion, hijriYear: Int, islamic: IslamicCalendar, timezoneId: String): DatedOccasion {
        val gregorian = GregorianCalendar(TimeZone.getTimeZone(timezoneId), Locale.US).apply {
            timeInMillis = islamic.timeInMillis
        }
        val formatter = SimpleDateFormat("EEEE، d MMMM yyyy", Locale("ar")).apply {
            timeZone = TimeZone.getTimeZone(timezoneId)
        }
        return DatedOccasion(
            event.name,
            "${event.hijriDay} ${monthNames[event.hijriMonth]} ${hijriYear} هـ",
            formatter.format(gregorian.time),
            event.note
        )
    }

    private fun islamicCalendar(timeMillis: Long, timezoneId: String, offsetDays: Int): IslamicCalendar {
        val zone = IcuTimeZone.getTimeZone(timezoneId)
        require(zone.id == timezoneId) { "Invalid time zone" }
        return IslamicCalendar(zone, ULocale("ar")).apply {
            timeInMillis = timeMillis
            if (offsetDays != 0) add(IslamicCalendar.DATE, offsetDays)
        }
    }
}
