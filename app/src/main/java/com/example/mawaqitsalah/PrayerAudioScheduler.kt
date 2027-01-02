package com.example.mawaqitsalah

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local, offline scheduling for the user's optional pre-prayer and iqama
 * spoken reminders. Android's inexact idle-allowed alarms are used deliberately:
 * exact-alarm access is not requested and delivery can be deferred by the OS.
 */
internal object PrayerAudioScheduler {
    const val ACTION_SPEAK = "com.example.mawaqitsalah.action.SPEAK_PRAYER_REMINDER"
    const val ACTION_PLAY_ADHAN = "com.example.mawaqitsalah.action.PLAY_ADHAN"
    const val EXTRA_KIND = "reminder_kind"
    const val EXTRA_PRAYER = "reminder_prayer"
    const val EXTRA_MINUTES = "reminder_minutes"
    private const val CHANNEL_ID = "prayer_spoken_reminders"
    private const val REQUEST_BASE = 4200
    private const val ADHAN_REQUEST_BASE = 5200
    private val prayerNames = listOf("الفجر", "الظهر", "العصر", "المغرب", "العشاء")

    fun schedule(context: Context, items: List<Pair<String, String>>, timezoneId: String) {
        val prefs = context.getSharedPreferences(
            PrayerSettingsActivity.PREFERENCES_NAME, Context.MODE_PRIVATE
        )
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        // Cancel our complete, fixed set first so changing preferences cannot
        // leave stale reminders armed.
        repeat(prayerNames.size * 4) { index ->
            manager.cancel(pendingIntent(context, REQUEST_BASE + index, null, null, 0))
        }

        val preAlertEnabled = prefs.getBoolean(PrayerSettingsActivity.KEY_PRE_ALERT_ENABLED, true)
        val leadMinutes = prefs.getInt(PrayerSettingsActivity.KEY_PRE_ALERT_MINUTES, 10)
            .takeIf { it in setOf(10, 15, 30) } ?: 10
        val reminderSpeechEnabled = prefs.getBoolean(PrayerSettingsActivity.KEY_REMINDER_SPEECH, true)
        val iqamaSpeechEnabled = prefs.getBoolean(PrayerSettingsActivity.KEY_IQAMA_SPEECH, true)
        val iqamaKeys = listOf(
            PrayerSettingsActivity.KEY_IQAMA_FAJR,
            PrayerSettingsActivity.KEY_IQAMA_DHUHR,
            PrayerSettingsActivity.KEY_IQAMA_ASR,
            PrayerSettingsActivity.KEY_IQAMA_MAGHRIB,
            PrayerSettingsActivity.KEY_IQAMA_ISHA
        )
        val now = System.currentTimeMillis()

        // Keep reminders armed across midnight even when persistent notifications
        // are disabled or notification permission is unavailable. Each delivered
        // reminder refreshes this rolling two-day window.
        for (dayOffset in 0..1) {
            prayerNames.forEachIndexed { index, prayer ->
                val rawTime = items.firstOrNull { it.first == prayer }?.second ?: return@forEachIndexed
                val prayerAt = PrayerReminderTimeRules.prayerTimeMillis(
                    rawTime, timezoneId, now, dayOffset
                ) ?: return@forEachIndexed
                val requestBase = REQUEST_BASE + dayOffset * prayerNames.size * 2 + index * 2
                if (preAlertEnabled) {
                    val trigger = prayerAt - leadMinutes * 60_000L
                    if (trigger > now) {
                        arm(
                            context, manager, requestBase, trigger,
                            "pre_alert", prayer, leadMinutes, reminderSpeechEnabled
                        )
                    }
                }
                val storedDelay = prefs.getInt(iqamaKeys[index], IqamaDelays.DISABLED_VALUE)
                val delay = IqamaDelays.fromStoredMinutes(storedDelay)
                if (delay != null) {
                    val trigger = prayerAt + delay * 60_000L
                    if (trigger > now) {
                        arm(
                            context, manager, requestBase + 1, trigger,
                            "iqama", prayer, delay, iqamaSpeechEnabled
                        )
                    }
                }
            }
        }
        scheduleAdhan(context, manager, items, timezoneId, now)
    }

    private fun scheduleAdhan(
        context: Context,
        manager: AlarmManager,
        items: List<Pair<String, String>>,
        timezoneId: String,
        now: Long
    ) {
        for (dayOffset in 0..1) {
            PrayerAdhanRules.prayerNames.forEachIndexed { index, prayer ->
                val requestCode = ADHAN_REQUEST_BASE + dayOffset * PrayerAdhanRules.prayerNames.size + index
                val pending = PendingIntent.getBroadcast(
                    context, requestCode,
                    Intent(context, PrayerAdhanReceiver::class.java).apply {
                        action = ACTION_PLAY_ADHAN
                        putExtra(EXTRA_PRAYER, prayer)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                manager.cancel(pending)
                pending.cancel()
            }
        }
        val enabled = context.getSharedPreferences(
            PrayerSettingsActivity.PREFERENCES_NAME, Context.MODE_PRIVATE
        ).getBoolean(PrayerSettingsActivity.KEY_ADHAN_ENABLED, true)
        if (!enabled) return
        for (dayOffset in 0..1) {
            PrayerAdhanRules.prayerNames.forEachIndexed { index, prayer ->
                val rawTime = items.firstOrNull { it.first == prayer }?.second ?: return@forEachIndexed
                val trigger = PrayerReminderTimeRules.prayerTimeMillis(
                    rawTime, timezoneId, now, dayOffset
                ) ?: return@forEachIndexed
                if (trigger <= now) return@forEachIndexed
                val requestCode = ADHAN_REQUEST_BASE + dayOffset * PrayerAdhanRules.prayerNames.size + index
                val pending = PendingIntent.getBroadcast(
                    context, requestCode,
                    Intent(context, PrayerAdhanReceiver::class.java).apply {
                        action = ACTION_PLAY_ADHAN
                        putExtra(EXTRA_PRAYER, prayer)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms()) {
                        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
                    } else {
                        manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
                    }
                } catch (_: SecurityException) {
                    try {
                        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
                    } catch (_: SecurityException) {
                        // Android may defer or deny background alarms; refresh on next app launch.
                    }
                }
            }
        }
    }

    private fun arm(
        context: Context,
        manager: AlarmManager,
        requestCode: Int,
        triggerAt: Long,
        kind: String,
        prayer: String,
        minutes: Int,
        speechEnabled: Boolean
    ) {
        val intent = Intent(context, PrayerSpokenReminderReceiver::class.java).apply {
            action = ACTION_SPEAK
            putExtra(EXTRA_KIND, kind)
            putExtra(EXTRA_PRAYER, prayer)
            putExtra(EXTRA_MINUTES, minutes)
            putExtra("speech_enabled", speechEnabled)
        }
        val pending = PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            // Inexact by design; Android may defer delivery in Doze or battery saver.
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        } catch (_: SecurityException) {
            // The app does not request the special exact-alarm permission.
        }
    }

    private fun pendingIntent(
        context: Context,
        requestCode: Int,
        kind: String?,
        prayer: String?,
        minutes: Int
    ): PendingIntent {
        val intent = Intent(context, PrayerSpokenReminderReceiver::class.java).apply {
            action = ACTION_SPEAK
            if (kind != null) putExtra(EXTRA_KIND, kind)
            if (prayer != null) putExtra(EXTRA_PRAYER, prayer)
            putExtra(EXTRA_MINUTES, minutes)
        }
        return PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun showAndSpeak(
        context: Context,
        intent: Intent?,
        pendingResult: BroadcastReceiver.PendingResult? = null
    ) {
        val kind = intent?.getStringExtra(EXTRA_KIND) ?: return
        val prayer = intent.getStringExtra(EXTRA_PRAYER) ?: return
        val minutes = intent.getIntExtra(EXTRA_MINUTES, 0)
        val speechEnabled = intent.getBooleanExtra("speech_enabled", false)
        val text = if (kind == "pre_alert") {
            "الأذان بعد $minutes دقائق، تجهز للصلاة"
        } else {
            "موعد الإقامة المحدد لصلاة $prayer"
        }
        createChannel(context)
        try {
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_prayer_times)
                .setContentTitle(if (kind == "pre_alert") "تذكير قبل الأذان" else "موعد الإقامة")
                .setContentText(text)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            NotificationManagerCompat.from(context).notify(
                4300 + (prayer.hashCode().and(0x7fff)) + if (kind == "iqama") 1 else 0,
                notification
            )
        } catch (_: SecurityException) {
            // Text-to-speech may still run if notification permission was revoked.
        }
        if (speechEnabled && pendingResult != null) speakArabic(context, text, pendingResult)
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID, "تنبيهات الصلاة الناطقة", NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "تنبيه اختياري قبل الأذان وتذكير بموعد الإقامة"
            }
        )
    }

    private fun speakArabic(
        context: Context,
        text: String,
        pendingResult: BroadcastReceiver.PendingResult
    ) {
        val finished = AtomicBoolean(false)
        val timeout = Handler(Looper.getMainLooper())
        lateinit var tts: TextToSpeech
        fun finish() {
            if (!finished.compareAndSet(false, true)) return
            timeout.removeCallbacksAndMessages(null)
            try { tts.shutdown() } catch (_: Exception) { }
            try { pendingResult.finish() } catch (_: Exception) { }
        }
        timeout.postDelayed({ finish() }, 20_000L)
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status != TextToSpeech.SUCCESS || finished.get()) {
                finish()
                return@TextToSpeech
            }
            try {
                tts.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                val languageResult = tts.setLanguage(Locale("ar"))
                if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                    languageResult == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    finish()
                    return@TextToSpeech
                }
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) = finish()
                    @Deprecated("Deprecated in Android")
                    override fun onError(utteranceId: String?) = finish()
                    override fun onError(utteranceId: String?, errorCode: Int) = finish()
                })
                val result = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "prayer-${System.currentTimeMillis()}")
                if (result == TextToSpeech.ERROR) finish()
            } catch (_: Exception) {
                finish()
            }
        }
    }

}

class PrayerSpokenReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        intent?.getStringExtra(PrayerAudioScheduler.EXTRA_KIND) ?: return
        intent.getStringExtra(PrayerAudioScheduler.EXTRA_PRAYER) ?: return
        val pending = if (intent.getBooleanExtra("speech_enabled", false)) goAsync() else null
        // Each asynchronous TTS operation owns its own receiver result and timeout.
        PrayerAudioScheduler.showAndSpeak(context, intent, pending)
        // Re-arm the rolling window after every reminder. This keeps future
        // days covered even if countdown notifications are turned off.
        PrayerPersistentNotifications.refreshFromCache(context)
    }
}
