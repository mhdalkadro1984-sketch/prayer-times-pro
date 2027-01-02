package com.example.mawaqitsalah

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import org.json.JSONObject

/** Keeps the cached daily timings fresh after midnight when connectivity is available. */
internal object PrayerBackgroundRefresh {
    const val KEY_LATITUDE = "background_refresh_latitude"
    const val KEY_LONGITUDE = "background_refresh_longitude"
    const val KEY_LAST_SUCCESSFUL_DATE = "background_refresh_last_successful_date"
    private const val UNIQUE_WORK_NAME = "prayer_daily_timings_refresh"

    fun schedule(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<PrayerTimesRefreshWorker>(
            15, TimeUnit.MINUTES
        ).setConstraints(constraints)
            .setBackoffCriteria(
                androidx.work.BackoffPolicy.EXPONENTIAL,
                30,
                TimeUnit.SECONDS
            )
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    internal fun dateKey(timeZoneId: String, nowMillis: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        formatter.timeZone = TimeZone.getTimeZone(timeZoneId)
        return formatter.format(Date(nowMillis))
    }
}

class PrayerTimesRefreshWorker(
    context: Context,
    parameters: WorkerParameters
) : Worker(context, parameters) {

    override fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences(
            PrayerSettingsActivity.PREFERENCES_NAME, Context.MODE_PRIVATE
        )
        val manualTimezone = prefs.getBoolean(PrayerSettingsActivity.KEY_MANUAL_TIMEZONE, false)
        val requestedTimezone = if (manualTimezone) {
            prefs.getString(PrayerSettingsActivity.KEY_TIMEZONE_ID, null)
        } else {
            prefs.getString("persistent_notification_timezone", TimeZone.getDefault().id)
        } ?: TimeZone.getDefault().id
        if (prefs.getString(PrayerBackgroundRefresh.KEY_LAST_SUCCESSFUL_DATE, null) ==
            PrayerBackgroundRefresh.dateKey(requestedTimezone)
        ) {
            return Result.success()
        }

        return try {
            val settings = PrayerCalculationSettings(
                methodId = prefs.getInt(
                    PrayerSettingsActivity.KEY_METHOD,
                    PrayerCalculationSettings.DEFAULT_METHOD_ID
                ),
                asrSchool = if (prefs.getInt(PrayerSettingsActivity.KEY_ASR_SCHOOL, 0) == 1) {
                    PrayerCalculationSettings.AsrSchool.HANAFI
                } else {
                    PrayerCalculationSettings.AsrSchool.STANDARD
                },
                timeZoneMode = if (manualTimezone) {
                    PrayerCalculationSettings.TimeZoneMode.MANUAL
                } else {
                    PrayerCalculationSettings.TimeZoneMode.AUTOMATIC
                },
                manualTimeZoneId = prefs.getString(PrayerSettingsActivity.KEY_TIMEZONE_ID, null)
            ).validated()

            val url = buildRequestUrl(prefs, settings) ?: return Result.success()
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
            }
            val response = try {
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (status !in 200..299) throw IllegalStateException("Prayer service HTTP $status")
                body
            } finally {
                connection.disconnect()
            }

            val data = JSONObject(response).getJSONObject("data")
            val timings = data.getJSONObject("timings")
            val timezoneId = if (settings.timeZoneMode == PrayerCalculationSettings.TimeZoneMode.MANUAL) {
                requireNotNull(settings.manualTimeZoneId)
            } else {
                data.getJSONObject("meta").optString("timezone", TimeZone.getDefault().id)
            }
            val items = listOf(
                "الفجر" to timings.getString("Fajr"),
                "الشروق" to timings.getString("Sunrise"),
                "الظهر" to timings.getString("Dhuhr"),
                "العصر" to timings.getString("Asr"),
                "المغرب" to timings.getString("Maghrib"),
                "العشاء" to timings.getString("Isha")
            )
            PrayerPersistentNotifications.updatePrayerTimes(applicationContext, items, timezoneId)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun buildRequestUrl(
        prefs: android.content.SharedPreferences,
        settings: PrayerCalculationSettings
    ): URL? {
        return if (prefs.getBoolean(PrayerSettingsActivity.KEY_MANUAL_CITY, false)) {
            val city = prefs.getString(PrayerSettingsActivity.KEY_CITY, "").orEmpty().trim()
            val country = prefs.getString(PrayerSettingsActivity.KEY_COUNTRY, "").orEmpty().trim()
            if (city.isBlank() || country.isBlank()) return null
            val encodedCity = java.net.URLEncoder.encode(city, "UTF-8")
            val encodedCountry = java.net.URLEncoder.encode(country, "UTF-8")
            URL(
                "https://api.aladhan.com/v1/timingsByCity" +
                    "?city=$encodedCity&country=$encodedCountry&${settings.toApiQuery()}"
            )
        } else {
            val latitude = prefs.getString(PrayerBackgroundRefresh.KEY_LATITUDE, null)
                ?.toDoubleOrNull() ?: return null
            val longitude = prefs.getString(PrayerBackgroundRefresh.KEY_LONGITUDE, null)
                ?.toDoubleOrNull() ?: return null
            if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
            URL(
                "https://api.aladhan.com/v1/timings" +
                    "?latitude=$latitude&longitude=$longitude&${settings.toApiQuery()}"
            )
        }
    }
}
