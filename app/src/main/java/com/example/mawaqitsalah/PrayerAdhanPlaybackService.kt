package com.example.mawaqitsalah

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/** Plays the supplied, unmodified adhan recording while keeping playback alive in the background. */
class PrayerAdhanPlaybackService : Service() {
    private var player: MediaPlayer? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prayer = intent?.getStringExtra(PrayerAudioScheduler.EXTRA_PRAYER)
        val recording = prayer?.let(PrayerAdhanRules::recordingForPrayer)
        val resourceId = when (recording) {
            AdhanRecording.FAJR -> R.raw.adhan_fajr
            AdhanRecording.UMAYYAD -> R.raw.adhan_umayyad
            null -> 0
        }
        if (resourceId == 0) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        createNotificationChannel()
        startForeground(NOTIFICATION_ID, playbackNotification(prayer.orEmpty()))
        releasePlayer()

        val media = MediaPlayer.create(this, resourceId)
        if (media == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        player = media
        media.setOnCompletionListener { stopSelf(startId) }
        media.setOnErrorListener { _, _, _ ->
            stopSelf(startId)
            true
        }
        try {
            media.start()
        } catch (_: IllegalStateException) {
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun playbackNotification(prayer: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            5301,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_prayer_times)
            .setContentTitle("الأذان جارٍ")
            .setContentText("صلاة $prayer")
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "تشغيل الأذان",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "إشعار أثناء تشغيل تسجيل الأذان الأصلي"
                setShowBadge(false)
            }
        )
    }

    private fun releasePlayer() {
        try {
            player?.setOnCompletionListener(null)
            player?.setOnErrorListener(null)
            player?.release()
        } catch (_: Exception) {
        }
        player = null
    }

    override fun onDestroy() {
        releasePlayer()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "original_adhan_playback"
        private const val NOTIFICATION_ID = 5300
    }
}

class PrayerAdhanReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != PrayerAudioScheduler.ACTION_PLAY_ADHAN) return
        val prayer = intent.getStringExtra(PrayerAudioScheduler.EXTRA_PRAYER) ?: return
        if (PrayerAdhanRules.recordingForPrayer(prayer) == null) return
        val enabled = context.getSharedPreferences(
            PrayerSettingsActivity.PREFERENCES_NAME, Context.MODE_PRIVATE
        ).getBoolean(PrayerSettingsActivity.KEY_ADHAN_ENABLED, true)
        if (!enabled) return

        val serviceIntent = Intent(context, PrayerAdhanPlaybackService::class.java).apply {
            putExtra(PrayerAudioScheduler.EXTRA_PRAYER, prayer)
        }
        try {
            ContextCompat.startForegroundService(context, serviceIntent)
        } catch (_: Exception) {
            // The next app launch refreshes the schedule; no substitute audio is played.
        }
        PrayerPersistentNotifications.refreshFromCache(context)
    }
}
