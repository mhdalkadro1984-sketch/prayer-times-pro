package com.example.mawaqitsalah

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.mawaqitsalah.databinding.ActivityMainBinding
import com.google.android.material.card.MaterialCardView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeLocationListener: LocationListener? = null
    private var locationTimeout: Runnable? = null
    private var displayedPrayerTimes: List<Pair<String, String>> = emptyList()
    private var prayerTimeZoneId: String = TimeZone.getDefault().id
    private var loadedDateKey: String? = null
    private var lastAutoRefreshAttemptDate: String? = null
    private var lastAutoRefreshAttemptAtMillis: Long = 0L
    private var isFetchingPrayerTimes = false
    private var lastLoadedCalculationSettings: PrayerCalculationSettings? = null
    private var lastLoadedLocationSelectionKey: String? = null

    companion object {
        private const val AUTO_REFRESH_RETRY_INTERVAL_MILLIS = 5 * 60 * 1000L
    }

    private val notificationPermissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) PrayerPersistentNotifications.refreshFromCache(this)
    }

    private val clockTicker = object : Runnable {
        override fun run() {
            updateNextPrayerUi()
            refreshPrayerTimesIfDateChanged()
            mainHandler.postDelayed(this, 1000L)
        }
    }

    private val permissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            loadPrayerTimes()
        } else {
            binding.tvLocation.text = "تعذر تحديد الموقع"
            binding.tvStatus.text = "اسمح بالوصول إلى الموقع لحساب المواقيت بدقة."
        }
        requestNotificationPermissionIfNeeded()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        requestExactAlarmAccessIfNeeded()
        binding.tvDate.text = "سيُحدَّد التاريخ حسب الموقع"
        binding.btnRefresh.setOnClickListener { loadPrayerTimes() }
        binding.btnSettings.setOnClickListener {
            startActivity(android.content.Intent(this, PrayerSettingsActivity::class.java))
        }
        loadPrayerTimes()
        val manualCitySelected = getSharedPreferences(
            PrayerSettingsActivity.PREFERENCES_NAME, MODE_PRIVATE
        ).getBoolean(PrayerSettingsActivity.KEY_MANUAL_CITY, false)
        if (hasLocationPermission() || manualCitySelected) {
            requestNotificationPermissionIfNeeded()
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            PrayerPersistentNotifications.refreshFromCache(this)
        }
    }

    private fun requestExactAlarmAccessIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val prefs = getSharedPreferences(PrayerSettingsActivity.PREFERENCES_NAME, MODE_PRIVATE)
        val enabled = prefs.getBoolean(PrayerSettingsActivity.KEY_ADHAN_ENABLED, true)
        if (!enabled) return
        val alarms = getSystemService(ALARM_SERVICE) as android.app.AlarmManager
        if (alarms.canScheduleExactAlarms()) return
        if (prefs.getBoolean(PrayerSettingsActivity.KEY_EXACT_ALARM_PROMPTED, false)) return
        prefs.edit().putBoolean(PrayerSettingsActivity.KEY_EXACT_ALARM_PROMPTED, true).apply()
        binding.tvStatus.text = "لضمان تشغيل الأذان في وقته، فعّل إذن المنبّهات الدقيقة من إعدادات النظام."
        try {
            startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = android.net.Uri.parse("package:$packageName")
            })
        } catch (_: Exception) {
            // The scheduler retains its inexact fallback if this settings page is unavailable.
        }
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun loadPrayerTimes() {
        if (isFetchingPrayerTimes) return
        cancelLocationRequest()
        val prefs = getSharedPreferences(PrayerSettingsActivity.PREFERENCES_NAME, MODE_PRIVATE)
        if (prefs.getBoolean(PrayerSettingsActivity.KEY_MANUAL_CITY, false)) {
            val latitude = prefs.getString(PrayerSettingsActivity.KEY_CITY, "").orEmpty().toDoubleOrNull()
            val longitude = prefs.getString(PrayerSettingsActivity.KEY_COUNTRY, "").orEmpty().toDoubleOrNull()
            if (latitude == null || longitude == null || latitude !in -90.0..90.0 || longitude !in -180.0..180.0) {
                binding.tvLocation.text = "أدخل إحداثيات صحيحة من الإعدادات"
                binding.tvStatus.text = "يعمل التطبيق دون إنترنت؛ أدخل خط العرض والطول أو فعّل GPS."
                return
            }
            fetchPrayerTimes(Location("manual").apply {
                this.latitude = latitude
                this.longitude = longitude
                accuracy = 0f
                time = System.currentTimeMillis()
            })
            return
        }
        if (!hasLocationPermission()) {
            permissionRequest.launch(arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ))
            return
        }
        val cached = lastKnownLocation()
        if (cached != null) fetchPrayerTimes(cached) else requestCurrentLocation()
    }

    @Suppress("MissingPermission")
    private fun lastKnownLocation(): Location? {
        val manager = getSystemService(LOCATION_SERVICE) as LocationManager
        val now = System.currentTimeMillis()
        val providers = try {
            manager.getProviders(true)
        } catch (_: SecurityException) {
            return null
        }
        // Reject stale or low-quality fixes rather than silently calculating
        // timings for a potentially distant or outdated location.
        return providers.asSequence().filter { it == LocationManager.GPS_PROVIDER }.mapNotNull { provider ->
            try {
                manager.getLastKnownLocation(provider)
            } catch (_: SecurityException) {
                null
            }
        }.filter { location ->
            PrayerTimeRules.isUsableLocationFix(
                locationTimeMillis = location.time,
                accuracyMeters = location.accuracy,
                nowMillis = now
            )
        }.minWithOrNull(
            compareBy<Location> { it.accuracy }.thenByDescending { it.time }
        )
    }

    @Suppress("MissingPermission")
    private fun requestCurrentLocation() {
        cancelLocationRequest()
        val manager = getSystemService(LOCATION_SERVICE) as LocationManager
        // Android 12+ users may grant approximate (coarse) location only.
        // GPS requires fine permission, so never request it in coarse-only mode.
        val hasFinePermission = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val providers = try {
            manager.getProviders(true).filter { provider ->
                hasFinePermission && provider == LocationManager.GPS_PROVIDER
            }
        } catch (_: SecurityException) {
            emptyList()
        }

        if (providers.isEmpty()) {
            binding.tvLocation.text = "خدمات الموقع غير مفعّلة"
            binding.tvStatus.text = "فعّل GPS أو خدمة تحديد الموقع ثم أعد المحاولة."
            return
        }

        binding.tvLocation.text = "جارٍ تحديد موقعك..."
        binding.tvStatus.text = "قد يستغرق تحديد الموقع عدة ثوانٍ."
        var bestLocation: Location? = null
        lateinit var listener: LocationListener

        var requestFinished = false
        fun finishRequest(result: Location?) {
            // Location providers may deliver callbacks after timeout or after a
            // better fix has already completed this request. Finish exactly once.
            if (requestFinished || activeLocationListener !== listener) return
            requestFinished = true
            activeLocationListener = null
            try {
                manager.removeUpdates(listener)
            } catch (_: SecurityException) {
                // Permission may have been revoked while the request was active.
            }
            locationTimeout?.let(mainHandler::removeCallbacks)
            locationTimeout = null

            if (result != null) {
                fetchPrayerTimes(result)
            } else {
                binding.tvLocation.text = "تعذر تحديد موقع بدقة مقبولة"
                binding.tvStatus.text = "لم يصل موقع حديث بدقة 10 كم أو أفضل خلال 15 ثانية. تحقق من خدمات الموقع وحاول مجدداً."
            }
        }

        listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val accuracy = location.accuracy
                if (!PrayerTimeRules.isUsableLocationFix(
                        locationTimeMillis = location.time,
                        accuracyMeters = accuracy,
                        nowMillis = System.currentTimeMillis()
                    )
                ) return
                val previous = bestLocation
                if (previous == null || accuracy < previous.accuracy) {
                    bestLocation = location
                }
                if (accuracy <= 100f) finishRequest(bestLocation)
            }

            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
            @Deprecated("Deprecated in Android")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }

        activeLocationListener = listener
        var registeredProviders = 0
        providers.forEach { provider ->
            try {
                manager.requestLocationUpdates(
                    provider, 1000L, 0f, listener, Looper.getMainLooper()
                )
                registeredProviders++
            } catch (_: SecurityException) {
                // A provider can be unavailable under the granted permission level.
            } catch (_: IllegalArgumentException) {
                // Ignore providers not supported by this device or ROM.
            }
        }
        if (registeredProviders == 0) {
            finishRequest(bestLocation)
            return
        }
        val timeout = Runnable { finishRequest(bestLocation) }
        locationTimeout = timeout
        mainHandler.postDelayed(timeout, 15_000L)
    }

    private fun cancelLocationRequest() {
        activeLocationListener?.let { listener ->
            val manager = getSystemService(LOCATION_SERVICE) as LocationManager
            try {
                manager.removeUpdates(listener)
            } catch (_: SecurityException) {
                // Permission may have been revoked while the request was active.
            }
        }
        activeLocationListener = null
        locationTimeout?.let(mainHandler::removeCallbacks)
        locationTimeout = null
    }

    private fun currentCalculationSettings(): PrayerCalculationSettings {
        val prefs = getSharedPreferences(PrayerSettingsActivity.PREFERENCES_NAME, MODE_PRIVATE)
        val school = if (prefs.getInt(PrayerSettingsActivity.KEY_ASR_SCHOOL, 0) == 1) {
            PrayerCalculationSettings.AsrSchool.HANAFI
        } else {
            PrayerCalculationSettings.AsrSchool.STANDARD
        }
        val mode = if (prefs.getBoolean(PrayerSettingsActivity.KEY_MANUAL_TIMEZONE, false)) {
            PrayerCalculationSettings.TimeZoneMode.MANUAL
        } else {
            PrayerCalculationSettings.TimeZoneMode.AUTOMATIC
        }
        return PrayerCalculationSettings(
            methodId = prefs.getInt(
                PrayerSettingsActivity.KEY_METHOD,
                PrayerCalculationSettings.DEFAULT_METHOD_ID
            ),
            asrSchool = school,
            timeZoneMode = mode,
            manualTimeZoneId = prefs.getString(PrayerSettingsActivity.KEY_TIMEZONE_ID, null)
        ).validated()
    }

    private fun fetchPrayerTimes(location: Location) {
        if (isFetchingPrayerTimes) return
        isFetchingPrayerTimes = true
        binding.btnRefresh.isEnabled = false
        binding.tvStatus.text = "جارٍ حساب المواقيت محلياً دون إنترنت..."
        val settings = currentCalculationSettings()
        val timezoneId = if (settings.timeZoneMode == PrayerCalculationSettings.TimeZoneMode.MANUAL) {
            requireNotNull(settings.manualTimeZoneId)
        } else TimeZone.getDefault().id
        val locationKey = if (location.provider == "manual") "manual" else "gps"
        executor.execute {
            try {
                val now = System.currentTimeMillis()
                val items = OfflinePrayerCalculator.calculate(
                    location.latitude, location.longitude, now, timezoneId, settings
                )
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    isFetchingPrayerTimes = false
                    binding.btnRefresh.isEnabled = true
                    binding.tvLocation.text = String.format(
                        Locale.getDefault(), "الموقع: %.4f, %.4f", location.latitude, location.longitude
                    )
                    binding.tvDate.text = SimpleDateFormat("EEEE، d MMMM yyyy", Locale("ar")).format(Date(now))
                    renderIslamicOccasions(timezoneId)
                    prayerTimeZoneId = timezoneId
                    lastLoadedCalculationSettings = settings
                    lastLoadedLocationSelectionKey = locationKey
                    displayedPrayerTimes = items
                    PrayerPersistentNotifications.updatePrayerTimes(this@MainActivity, items, timezoneId)
                    loadedDateKey = dateKeyInTimeZone(timezoneId)
                    renderPrayerTimes(items, timezoneId)
                    val methodName = PrayerCalculationSettings.METHODS.firstOrNull { it.id == settings.methodId }?.nameArabic
                        ?: "طريقة الحساب المختارة"
                    binding.tvStatus.text = "حُسبت المواقيت على الجهاز دون اتصال بالإنترنت وفق $methodName."
                }
            } catch (_: Exception) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    isFetchingPrayerTimes = false
                    binding.btnRefresh.isEnabled = true
                    binding.tvStatus.text = "تعذر الحساب. تحقق من الإحداثيات والمنطقة الزمنية."
                }
            }
        }
    }

    private fun renderIslamicOccasions(timezoneId: String) {
        val prefs = getSharedPreferences(PrayerSettingsActivity.PREFERENCES_NAME, MODE_PRIVATE)
        val offset = prefs.getInt(PrayerSettingsActivity.KEY_HIJRI_OFFSET, 0).coerceIn(-1, 1)
        val now = System.currentTimeMillis()
        binding.tvHijriDate.text = IslamicOccasions.hijriDate(now, timezoneId, offset)
        val (today, upcoming) = IslamicOccasions.todayAndUpcoming(now, timezoneId, offset)
        binding.tvTodayOccasion.text = today?.let {
            "مناسبة اليوم: ${it.name} — ${it.hijriDate}"
        } ?: "مناسبة اليوم: لا توجد مناسبة محددة في التقويم"
        binding.upcomingOccasions.removeAllViews()
        upcoming.forEach { event ->
            val card = MaterialCardView(this).apply {
                radius = 14f
                cardElevation = 0f
                setCardBackgroundColor(0xFFF2F6F3.toInt())
                layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 }
            }
            val content = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding(12, 10, 12, 10)
            }
            content.addView(TextView(this).apply {
                text = event.name
                textSize = 15f
                setTextColor(0xFF173D30.toInt())
                setTypeface(null, android.graphics.Typeface.BOLD)
            })
            content.addView(TextView(this).apply {
                text = "${event.hijriDate}  •  ${event.gregorianDate}"
                textSize = 12f
                setTextColor(0xFF137A5B.toInt())
            })
            if (event.note.isNotBlank()) content.addView(TextView(this).apply {
                text = event.note
                textSize = 11f
                setTextColor(0xFF60756B.toInt())
            })
            card.addView(content)
            binding.upcomingOccasions.addView(card)
        }
    }

    private fun renderPrayerTimes(items: List<Pair<String, String>>, timezoneId: String) {
        binding.prayerList.removeAllViews()
        items.forEachIndexed { index, (name, rawTime) ->
            val time = rawTime.substringBefore(" ")
            val card = MaterialCardView(this).apply {
                radius = 18f
                cardElevation = 1f
                setCardBackgroundColor(
                    if (index % 2 == 0) 0xFFFFFFFF.toInt() else 0xFFF0F5F1.toInt()
                )
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 8 }
            }
            val row = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                setPadding(18, 17, 18, 17)
                layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            val title = TextView(this).apply {
                text = name
                textSize = 17f
                setTextColor(0xFF173D30.toInt())
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val value = TextView(this).apply {
                text = time
                textSize = 18f
                setTextColor(0xFF137A5B.toInt())
                setTypeface(null, android.graphics.Typeface.BOLD)
                gravity = android.view.Gravity.END
            }
            row.addView(title, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(value)
            card.addView(row)
            binding.prayerList.addView(card)
        }

        prayerTimeZoneId = timezoneId
        displayedPrayerTimes = items
        updateNextPrayerUi()
    }

    private fun updateNextPrayerUi() {
        if (displayedPrayerTimes.isEmpty()) return
        val now = GregorianCalendar(TimeZone.getTimeZone(prayerTimeZoneId), Locale.US)
        val currentSeconds = now.get(Calendar.HOUR_OF_DAY) * 3600 +
            now.get(Calendar.MINUTE) * 60 + now.get(Calendar.SECOND)
        val next = PrayerTimeRules.nextPrayer(displayedPrayerTimes, currentSeconds)
        if (next == null) {
            binding.tvNextPrayer.text = "مواقيت الصلاة"
            binding.tvNextTime.text = "--:--"
            binding.tvCountdown.text = "تعذر تحديد الصلاة القادمة"
            return
        }

        binding.tvNextPrayer.text = if (next.isTomorrow) {
            "الصلاة القادمة غداً: ${next.name}"
        } else {
            "الصلاة القادمة: ${next.name}"
        }
        binding.tvNextTime.text = next.time
        val hours = next.secondsUntil / 3600
        val minutes = (next.secondsUntil % 3600) / 60
        val seconds = next.secondsUntil % 60
        binding.tvCountdown.text = if (next.secondsUntil == 0) {
            "حان وقت الصلاة الآن"
        } else {
            String.format(Locale.US, "المتبقي: %02d:%02d:%02d", hours, minutes, seconds)
        }
    }

    private fun dateKeyInTimeZone(timeZoneId: String): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        formatter.timeZone = TimeZone.getTimeZone(timeZoneId)
        return formatter.format(Date())
    }

    private fun refreshPrayerTimesIfDateChanged() {
        val loadedDate = loadedDateKey ?: return
        val today = dateKeyInTimeZone(prayerTimeZoneId)
        val nowMillis = System.currentTimeMillis()
        val isNewDateAttempt = lastAutoRefreshAttemptDate != today
        val retryIntervalElapsed = nowMillis - lastAutoRefreshAttemptAtMillis >=
            AUTO_REFRESH_RETRY_INTERVAL_MILLIS
        if (today != loadedDate && !isFetchingPrayerTimes &&
            (isNewDateAttempt || retryIntervalElapsed)
        ) {
            // Retry failed midnight refreshes at a bounded interval instead of
            // either retrying every second or remaining stale for the whole day.
            lastAutoRefreshAttemptDate = today
            lastAutoRefreshAttemptAtMillis = nowMillis
            loadPrayerTimes()
        }
    }

    override fun onResume() {
        super.onResume()
        PrayerPersistentNotifications.refreshFromCache(this)
        mainHandler.removeCallbacks(clockTicker)
        mainHandler.post(clockTicker)
        val currentSettings = currentCalculationSettings()
        val prefs = getSharedPreferences(PrayerSettingsActivity.PREFERENCES_NAME, MODE_PRIVATE)
        renderIslamicOccasions(prayerTimeZoneId)
        val currentLocationKey = if (prefs.getBoolean(PrayerSettingsActivity.KEY_MANUAL_CITY, false)) "manual" else "gps"
        if (lastLoadedCalculationSettings != null &&
            (lastLoadedCalculationSettings != currentSettings ||
                lastLoadedLocationSelectionKey != currentLocationKey) &&
            !isFetchingPrayerTimes
        ) {
            loadPrayerTimes()
        }
    }

    override fun onPause() {
        mainHandler.removeCallbacks(clockTicker)
        super.onPause()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(clockTicker)
        cancelLocationRequest()
        executor.shutdownNow()
        super.onDestroy()
    }
}
