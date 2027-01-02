package com.example.mawaqitsalah

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

internal data class PersistentNotificationSettings(
    val nextPrayerCountdownEnabled: Boolean = true,
    val dailyPrayerScheduleEnabled: Boolean = true
)

internal object PrayerPersistentNotifications {
    const val ACTION_REFRESH = "com.example.mawaqitsalah.action.REFRESH_PRAYER_NOTIFICATIONS"
    private const val CHANNEL_COUNTDOWN = "prayer_next_countdown"
    private const val CHANNEL_SCHEDULE = "prayer_daily_schedule"
    private const val NOTIFICATION_COUNTDOWN_ID = 4101
    private const val NOTIFICATION_SCHEDULE_ID = 4102
    private const val ALARM_REQUEST_CODE = 4103
    private const val KEY_CACHED_TIMES = "persistent_notification_prayer_times"
    private const val KEY_CACHED_TIMEZONE = "persistent_notification_timezone"

    fun updatePrayerTimes(context: Context, items: List<Pair<String, String>>, timezoneId: String) {
        val array = JSONArray()
        items.forEach { (name, time) ->
            array.put(JSONObject().put("name", name).put("time", time))
        }
        context.getSharedPreferences(PrayerSettingsActivity.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CACHED_TIMES, array.toString())
            .putString(KEY_CACHED_TIMEZONE, timezoneId)
            .putString(
                PrayerBackgroundRefresh.KEY_LAST_SUCCESSFUL_DATE,
                PrayerBackgroundRefresh.dateKey(timezoneId)
            )
            .apply()
        refreshFromCache(context)
    }

    fun refreshFromCache(context: Context) {
        createChannels(context)
        val prefs = context.getSharedPreferences(
            PrayerSettingsActivity.PREFERENCES_NAME, Context.MODE_PRIVATE
        )
        val settings = PersistentNotificationSettings(
            nextPrayerCountdownEnabled = prefs.getBoolean(
                PrayerSettingsActivity.KEY_COUNTDOWN_NOTIFICATION, true
            ),
            dailyPrayerScheduleEnabled = prefs.getBoolean(
                PrayerSettingsActivity.KEY_SCHEDULE_NOTIFICATION, true
            )
        )
        val raw = prefs.getString(KEY_CACHED_TIMES, null)
        val timezoneId = prefs.getString(KEY_CACHED_TIMEZONE, TimeZone.getDefault().id)
            ?: TimeZone.getDefault().id
        val items = parseTimes(raw)
        // Spoken reminders are independent of notification permission. The
        // receiver still attempts TTS if Android notification access is denied.
        PrayerAudioScheduler.schedule(context, items, timezoneId)
        if (items.isEmpty()) {
            cancelAll(context)
            return
        }
        if (!hasNotificationPermission(context)) {
            cancelAll(context)
            return
        }

        if (settings.dailyPrayerScheduleEnabled) {
            showDailySchedule(context, items)
        } else {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_SCHEDULE_ID)
        }

        if (settings.nextPrayerCountdownEnabled) {
            val next = nextPrayerTarget(items, timezoneId, System.currentTimeMillis())
            if (next != null) {
                showCountdown(context, next.first, next.second)
                scheduleRefresh(context, next.second + 1500L)
            } else {
                NotificationManagerCompat.from(context).cancel(NOTIFICATION_COUNTDOWN_ID)
                cancelRefreshAlarm(context)
            }
        } else {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_COUNTDOWN_ID)
            cancelRefreshAlarm(context)
        }
    }

    private fun parseTimes(raw: String?): List<Pair<String, String>> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val name = item.optString("name")
                val time = item.optString("time")
                if (name.isBlank() || time.isBlank()) null else name to time
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun nextPrayerTarget(
        items: List<Pair<String, String>>,
        timezoneId: String,
        nowMillis: Long
    ): Pair<String, Long>? {
        val zone = TimeZone.getTimeZone(timezoneId)
        val now = GregorianCalendar(zone, Locale.US).apply { timeInMillis = nowMillis }
        val secondsNow = now.get(Calendar.HOUR_OF_DAY) * 3600 +
            now.get(Calendar.MINUTE) * 60 + now.get(Calendar.SECOND)
        val next = PrayerTimeRules.nextPrayer(items, secondsNow) ?: return null
        val parts = next.time.substringBefore(' ').split(':')
        if (parts.size < 2) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        val target = GregorianCalendar(zone, Locale.US).apply {
            timeInMillis = nowMillis
            if (next.isTomorrow) add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return next.name to target
    }

    private fun showCountdown(context: Context, prayerName: String, targetMillis: Long) {
        val openApp = PendingIntent.getActivity(
            context, 4104,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_COUNTDOWN)
            .setSmallIcon(R.drawable.ic_prayer_times)
            .setContentTitle("الصلاة القادمة: $prayerName")
            .setContentText("الوقت المتبقي للأذان")
            .setStyle(NotificationCompat.BigTextStyle().bigText("الصلاة القادمة: $prayerName"))
            .setWhen(targetMillis)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openApp)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        notifySafely(context, NOTIFICATION_COUNTDOWN_ID, notification)
    }

    private fun showDailySchedule(context: Context, items: List<Pair<String, String>>) {
        val lines = items.filter { it.first != "الشروق" }
            .joinToString("\n") { (name, time) -> "$name: ${time.substringBefore(' ')}" }
        val openApp = PendingIntent.getActivity(
            context, 4105, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_SCHEDULE)
            .setSmallIcon(R.drawable.ic_prayer_times)
            .setContentTitle("مواقيت الصلوات اليوم")
             .setContentText(lines.replace("\n", " • "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openApp)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        notifySafely(context, NOTIFICATION_SCHEDULE_ID, notification)
    }

    private fun scheduleRefresh(context: Context, triggerAtMillis: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = refreshPendingIntent(context)
        try {
            // Inexact idle-allowed alarms avoid requiring the special exact-alarm
            // permission. Android may defer this update during deep idle.
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        } catch (_: SecurityException) {
            // The notification chronometer continues independently; next app
            // launch or boot/time change will recalculate the next prayer.
        }
    }

    private fun cancelRefreshAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(refreshPendingIntent(context))
    }

    private fun refreshPendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, ALARM_REQUEST_CODE, Intent(context, PrayerNotificationReceiver::class.java).apply {
            action = ACTION_REFRESH
        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_COUNTDOWN, "عداد الصلاة القادمة", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "إشعار دائم يعرض الوقت المتبقي للصلاة القادمة"
                setShowBadge(false)
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SCHEDULE, "جدول مواقيت الصلوات", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "إشعار دائم يعرض مواقيت الصلوات الخمس"
                setShowBadge(false)
            }
        )
    }

    private fun hasNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

    private fun notifySafely(context: Context, id: Int, notification: android.app.Notification) {
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Notification permission can be revoked while the app is running.
        }
    }

    private fun cancelAll(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_COUNTDOWN_ID)
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_SCHEDULE_ID)
        cancelRefreshAlarm(context)
    }
}

class PrayerNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == PrayerPersistentNotifications.ACTION_REFRESH) {
            PrayerPersistentNotifications.refreshFromCache(context)
        }
    }
}

class PrayerNotificationBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> PrayerPersistentNotifications.refreshFromCache(context)
        }
    }
}
