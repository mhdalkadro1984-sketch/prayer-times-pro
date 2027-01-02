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
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import org.json.JSONObject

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
        PrayerBackgroundRefresh.schedule(this)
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
        val locationPrefs = getSharedPreferences(PrayerSettingsActivity.PREFERENCES_NAME, MODE_PRIVATE)
        if (locationPrefs.getBoolean(PrayerSettingsActivity.KEY_MANUAL_CITY, false)) {
            val city = locationPrefs.getString(PrayerSettingsActivity.KEY_CITY, "").orEmpty().trim()
            val country = locationPrefs.getString(PrayerSettingsActivity.KEY_COUNTRY, "").orEmpty().trim()
            if (city.isBlank() || country.isBlank()) {
                binding.tvLocation.text = "أكمل اسم المدينة والبلد في الإعدادات"
                binding.tvStatus.text = "لم يتم تحديد موقع يدوي صالح."
                return
            }
            fetchPrayerTimesByCity(city, country)
            return
        }
        if (!hasLocationPermission()) {
            permissionRequest.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
            return
        }

        val cached = lastKnownLocation()
        if (cached != null) {
            fetchPrayerTimes(cached)
        } else {
            requestCurrentLocation()
        }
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
        return providers.asSequence().mapNotNull { provider ->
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
                provider == LocationManager.NETWORK_PROVIDER ||
                    (hasFinePermission && provider == LocationManager.GPS_PROVIDER)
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
        getSharedPreferences(PrayerSettingsActivity.PREFERENCES_NAME, MODE_PRIVATE).edit()
            .putString(PrayerBackgroundRefresh.KEY_LATITUDE, location.latitude.toString())
            .putString(PrayerBackgroundRefresh.KEY_LONGITUDE, location.longitude.toString())
            .apply()
        val settings = currentCalculationSettings()
        val url = URL(
            "https://api.aladhan.com/v1/timings" +
                "?latitude=${location.latitude}&longitude=${location.longitude}&${settings.toApiQuery()}"
        )
        val description = String.format(
            Locale.getDefault(), "الموقع: %.4f, %.4f • الدقة ±%.0f م",
            location.latitude, location.longitude, location.accuracy
        )
        fetchPrayerTimes(url, description, settings, "gps")
    }

    private fun fetchPrayerTimesByCity(city: String, country: String) {
        val settings = currentCalculationSettings()
        val encodedCity = java.net.URLEncoder.encode(city, "UTF-8")
        val encodedCountry = java.net.URLEncoder.encode(country, "UTF-8")
        val url = URL(
            "https://api.aladhan.com/v1/timingsByCity" +
                "?city=$encodedCity&country=$encodedCountry&${settings.toApiQuery()}"
        )
        fetchPrayerTimes(url, "الموقع المختار: $city، $country", settings, "city:$city|$country")
    }

    private fun fetchPrayerTimes(
        url: URL,
        locationDescription: String,
        calculationSettings: PrayerCalculationSettings,
        locationSelectionKey: String
    ) {
        if (isFetchingPrayerTimes) return
        isFetchingPrayerTimes = true
        binding.btnRefresh.isEnabled = false
        binding.tvStatus.text = "جارٍ جلب مواقيت اليوم..."

        executor.execute {
            try {
                val connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    connectTimeout = 15000
                    readTimeout = 15000
                    setRequestProperty("Accept", "application/json")
                }
                val response = try {
                    val status = connection.responseCode
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    if (status !in 200..299) {
                        throw IllegalStateException("Prayer service HTTP $status")
                    }
                    body
                } finally {
                    connection.disconnect()
                }

                val data = JSONObject(response).getJSONObject("data")
                val timings = data.getJSONObject("timings")
                val timezoneId = if (
                    calculationSettings.timeZoneMode == PrayerCalculationSettings.TimeZoneMode.MANUAL
                ) {
                    requireNotNull(calculationSettings.manualTimeZoneId)
                } else {
                    data.getJSONObject("meta")
                        .optString("timezone", TimeZone.getDefault().id)
                }
                val apiDate = data.optJSONObject("date")
                val parsedApiDate = parseApiDate(apiDate)
                val apiDateKey = parseApiDateKey(apiDate)
                val items = listOf(
                    "الفجر" to timings.getString("Fajr"),
                    "الشروق" to timings.getString("Sunrise"),
                    "الظهر" to timings.getString("Dhuhr"),
                    "العصر" to timings.getString("Asr"),
                    "المغرب" to timings.getString("Maghrib"),
                    "العشاء" to timings.getString("Isha")
                )

                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    isFetchingPrayerTimes = false
                    binding.btnRefresh.isEnabled = true
                    binding.tvLocation.text = locationDescription
                    parsedApiDate?.let { apiDate ->
                        binding.tvDate.text = SimpleDateFormat(
                            "EEEE، d MMMM yyyy", Locale("ar")
                        ).format(apiDate)
                    }
                    prayerTimeZoneId = timezoneId
                    lastLoadedCalculationSettings = calculationSettings
                    lastLoadedLocationSelectionKey = locationSelectionKey
                    displayedPrayerTimes = items
                    PrayerPersistentNotifications.updatePrayerTimes(
                        this@MainActivity, items, timezoneId
                    )
                    loadedDateKey = apiDateKey ?: dateKeyInTimeZone(timezoneId)
                    renderPrayerTimes(items, timezoneId)
                    val methodName = PrayerCalculationSettings.METHODS
                        .firstOrNull { it.id == calculationSettings.methodId }?.nameArabic
                        ?: "طريقة الحساب المختارة"
                    binding.tvStatus.text = "تم جلب المواقيت وفق $methodName."
                }
            } catch (_: Exception) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    isFetchingPrayerTimes = false
                    binding.btnRefresh.isEnabled = true
                    binding.tvStatus.text = if (displayedPrayerTimes.isNotEmpty()) {
                        "تعذر التحديث؛ المعروض آخر مواقيت تم جلبها وقد لا يكون محدثاً."
                    } else {
                        "تعذر جلب المواقيت. تحقق من الإنترنت وحاول مجدداً."
                    }
                }
            }
        }
    }

    private fun parseApiDateKey(date: JSONObject?): String? {
        val raw = date?.optJSONObject("gregorian")?.optString("date").orEmpty()
        if (raw.isBlank()) return null
        val parsed = try {
            SimpleDateFormat("dd-MM-yyyy", Locale.US).apply {
                isLenient = false
            }.parse(raw)
        } catch (_: Exception) {
            null
        } ?: return null
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(parsed)
    }

    private fun parseApiDate(date: JSONObject?): Date? {
        val candidates = listOf(
            "dd MMM yyyy" to date?.optString("readable").orEmpty(),
            "dd-MM-yyyy" to date?.optJSONObject("gregorian")?.optString("date").orEmpty()
        )
        candidates.forEach { (pattern, value) ->
            if (value.isBlank()) return@forEach
            val parsed = try {
                SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                }.parse(value)
            } catch (_: Exception) {
                null
            }
            if (parsed != null) return parsed
        }
        return null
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
        mainHandler.removeCallbacks(clockTicker)
        mainHandler.post(clockTicker)
        val currentSettings = currentCalculationSettings()
        val prefs = getSharedPreferences(PrayerSettingsActivity.PREFERENCES_NAME, MODE_PRIVATE)
        val currentLocationKey = if (prefs.getBoolean(PrayerSettingsActivity.KEY_MANUAL_CITY, false)) {
            "city:${prefs.getString(PrayerSettingsActivity.KEY_CITY, "").orEmpty().trim()}|" +
                prefs.getString(PrayerSettingsActivity.KEY_COUNTRY, "").orEmpty().trim()
        } else {
            "gps"
        }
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
