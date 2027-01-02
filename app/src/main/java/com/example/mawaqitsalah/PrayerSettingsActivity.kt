package com.example.mawaqitsalah

import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class PrayerSettingsActivity : AppCompatActivity() {
    companion object {
        const val PREFERENCES_NAME = "prayer_settings"
        const val KEY_METHOD = "calculation_method"
        const val KEY_ASR_SCHOOL = "asr_school"
        const val KEY_MANUAL_TIMEZONE = "manual_timezone_enabled"
        const val KEY_TIMEZONE_ID = "manual_timezone_id"
        const val KEY_MANUAL_CITY = "manual_city_enabled"
        const val KEY_CITY = "manual_city"
        const val KEY_COUNTRY = "manual_country"
        const val KEY_IQAMA_FAJR = "iqama_fajr_minutes"
        const val KEY_IQAMA_DHUHR = "iqama_dhuhr_minutes"
        const val KEY_IQAMA_ASR = "iqama_asr_minutes"
        const val KEY_IQAMA_MAGHRIB = "iqama_maghrib_minutes"
        const val KEY_IQAMA_ISHA = "iqama_isha_minutes"
        const val KEY_PRE_ALERT_ENABLED = "pre_alert_enabled"
        const val KEY_PRE_ALERT_MINUTES = "pre_alert_minutes"
        const val KEY_IQAMA_SPEECH = "iqama_speech_enabled"
        const val KEY_REMINDER_SPEECH = "reminder_speech_enabled"
        const val KEY_ADHAN_ENABLED = "original_adhan_enabled"
        const val KEY_EXACT_ALARM_PROMPTED = "exact_alarm_permission_prompted"
        const val KEY_COUNTDOWN_NOTIFICATION = "countdown_notification_enabled"
        const val KEY_SCHEDULE_NOTIFICATION = "schedule_notification_enabled"
        const val KEY_HIJRI_OFFSET = "hijri_calendar_offset_days"
    }

    private val horizontalPadding = 22

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
            setPadding(horizontalPadding, 28, horizontalPadding, 24)
            setBackgroundColor(0xFFF4F7F4.toInt())
        }

        root.addView(TextView(this).apply {
            text = "إعدادات مواقيت الصلاة"
            textSize = 23f
            setTextColor(0xFF0B3D32.toInt())
            setTypeface(null, android.graphics.Typeface.BOLD)
        })

        root.addView(label("الموقع"))
        val manualCity = CheckBox(this).apply {
            text = "إدخال الإحداثيات يدوياً دون GPS (يعمل دون إنترنت)"
            isChecked = prefs.getBoolean(KEY_MANUAL_CITY, false)
            setTextColor(0xFF173D30.toInt())
        }
        root.addView(manualCity)
        val cityInput = EditText(this).apply {
            hint = "خط العرض Latitude، مثال: 33.5138"
            setSingleLine(true)
            setText(prefs.getString(KEY_CITY, ""))
            isEnabled = manualCity.isChecked
            textSize = 15f
        }
        val countryInput = EditText(this).apply {
            hint = "خط الطول Longitude، مثال: 36.2765"
            setSingleLine(true)
            setText(prefs.getString(KEY_COUNTRY, ""))
            isEnabled = manualCity.isChecked
            textSize = 15f
        }
        manualCity.setOnCheckedChangeListener { _, checked ->
            cityInput.isEnabled = checked
            countryInput.isEnabled = checked
        }
        root.addView(cityInput)
        root.addView(countryInput)

        root.addView(label("طريقة حساب الصلاة"))
        val methodNames = PrayerCalculationSettings.METHODS.map { it.nameArabic }
        val methodSpinner = spinner(methodNames)
        val storedMethod = prefs.getInt(KEY_METHOD, PrayerCalculationSettings.DEFAULT_METHOD_ID)
        val selectedMethodIndex = PrayerCalculationSettings.METHODS.indexOfFirst { it.id == storedMethod }
            .let { if (it >= 0) it else PrayerCalculationSettings.METHODS.indexOfFirst {
                it.id == PrayerCalculationSettings.DEFAULT_METHOD_ID
            } }
        methodSpinner.setSelection(selectedMethodIndex.coerceAtLeast(0))
        root.addView(methodSpinner)

        root.addView(label("طريقة حساب العصر"))
        val schoolSpinner = spinner(listOf("المذهب القياسي (شافعي ومالكي وحنبلي)", "المذهب الحنفي"))
        schoolSpinner.setSelection(prefs.getInt(KEY_ASR_SCHOOL, 0).coerceIn(0, 1))
        root.addView(schoolSpinner)

        root.addView(label("المنطقة الزمنية"))
        val manualTimezone = CheckBox(this).apply {
            text = "تحديد المنطقة الزمنية يدوياً بدلاً من التلقائي"
            isChecked = prefs.getBoolean(KEY_MANUAL_TIMEZONE, false)
            setTextColor(0xFF173D30.toInt())
        }
        root.addView(manualTimezone)

        val timezoneInput = EditText(this).apply {
            hint = "مثال: Europe/Amsterdam أو Asia/Damascus"
            setSingleLine(true)
            setText(prefs.getString(KEY_TIMEZONE_ID, ""))
            isEnabled = manualTimezone.isChecked
            textSize = 15f
        }
        manualTimezone.setOnCheckedChangeListener { _, checked ->
            timezoneInput.isEnabled = checked
        }
        root.addView(timezoneInput)

        root.addView(label("ضبط التقويم الهجري"))
        root.addView(TextView(this).apply {
            text = "قد يختلف بدء الشهر الهجري يوماً حسب رؤية الهلال. اختر الإزاحة التي توافق التقويم المحلي لديك."
            textSize = 13f
            setTextColor(0xFF60756B.toInt())
        })
        val hijriOffsetSpinner = spinner(listOf("دون تعديل", "تقديم يوم واحد", "تأخير يوم واحد"))
        hijriOffsetSpinner.setSelection(
            when (prefs.getInt(KEY_HIJRI_OFFSET, 0)) { 1 -> 1; -1 -> 2; else -> 0 }
        )
        root.addView(hijriOffsetSpinner)

        root.addView(label("وقت الإقامة لكل صلاة"))
        root.addView(TextView(this).apply {
            text = "أدخل عدد الدقائق بعد الأذان حسب جدول مسجدك. اترك الحقل فارغاً إذا لم تحدد وقت الإقامة بعد. الشروق لا توجد له إقامة."
            textSize = 13f
            setTextColor(0xFF60756B.toInt())
            setPadding(0, 0, 0, 8)
        })
        val iqamaInputs = linkedMapOf(
            KEY_IQAMA_FAJR to minutesInput("الفجر", prefs.getInt(KEY_IQAMA_FAJR, IqamaDelays.DISABLED_VALUE)),
            KEY_IQAMA_DHUHR to minutesInput("الظهر", prefs.getInt(KEY_IQAMA_DHUHR, IqamaDelays.DISABLED_VALUE)),
            KEY_IQAMA_ASR to minutesInput("العصر", prefs.getInt(KEY_IQAMA_ASR, IqamaDelays.DISABLED_VALUE)),
            KEY_IQAMA_MAGHRIB to minutesInput("المغرب", prefs.getInt(KEY_IQAMA_MAGHRIB, IqamaDelays.DISABLED_VALUE)),
            KEY_IQAMA_ISHA to minutesInput("العشاء", prefs.getInt(KEY_IQAMA_ISHA, IqamaDelays.DISABLED_VALUE))
        )
        iqamaInputs.values.forEach { root.addView(it) }

        val iqamaSpeech = CheckBox(this).apply {
            text = "نطق وقت الإقامة بصوت عربي"
            isChecked = prefs.getBoolean(KEY_IQAMA_SPEECH, true)
            setTextColor(0xFF173D30.toInt())
        }
        root.addView(iqamaSpeech)

        root.addView(label("الإشعارات الدائمة"))
        val countdownNotification = CheckBox(this).apply {
            text = "إظهار عداد حي دائم للوقت المتبقي للصلاة القادمة"
            isChecked = prefs.getBoolean(KEY_COUNTDOWN_NOTIFICATION, true)
            setTextColor(0xFF173D30.toInt())
        }
        root.addView(countdownNotification)
        val scheduleNotification = CheckBox(this).apply {
            text = "إظهار قائمة دائمة بمواقيت الصلوات الخمس"
            isChecked = prefs.getBoolean(KEY_SCHEDULE_NOTIFICATION, true)
            setTextColor(0xFF173D30.toInt())
        }
        root.addView(scheduleNotification)

        root.addView(label("الأذان الأصلي"))
        val originalAdhan = CheckBox(this).apply {
            text = "تشغيل تسجيل الأذان الأصلي عند دخول وقت الصلاة"
            isChecked = prefs.getBoolean(KEY_ADHAN_ENABLED, true)
            setTextColor(0xFF173D30.toInt())
        }
        root.addView(originalAdhan)

        root.addView(label("التنبيه قبل الأذان"))
        val preAlertEnabled = CheckBox(this).apply {
            text = "تفعيل التنبيه الكتابي والصوتي قبل الصلاة"
            isChecked = prefs.getBoolean(KEY_PRE_ALERT_ENABLED, true)
            setTextColor(0xFF173D30.toInt())
        }
        root.addView(preAlertEnabled)
        val preAlertSpinner = spinner(listOf("قبل 10 دقائق", "قبل 15 دقيقة", "قبل 30 دقيقة"))
        val storedLead = prefs.getInt(KEY_PRE_ALERT_MINUTES, 10)
        preAlertSpinner.setSelection(listOf(10, 15, 30).indexOf(storedLead).let { if (it < 0) 0 else it })
        preAlertSpinner.isEnabled = preAlertEnabled.isChecked
        preAlertEnabled.setOnCheckedChangeListener { _, checked ->
            preAlertSpinner.isEnabled = checked
        }
        root.addView(preAlertSpinner)
        val reminderSpeech = CheckBox(this).apply {
            text = "نطق عبارة: الأذان بعد كذا، تجهز للصلاة"
            isChecked = prefs.getBoolean(KEY_REMINDER_SPEECH, true)
            setTextColor(0xFF173D30.toInt())
        }
        root.addView(reminderSpeech)

        root.addView(TextView(this).apply {
            text = "تُحسب المواقيت فلكياً على الهاتف دون إنترنت. عند اختيار GPS يلزم استقبال الأقمار الصناعية؛ ويمكن إدخال الإحداثيات يدوياً. المنطقة الزمنية تلقائية من الهاتف أو يدوياً."
            textSize = 13f
            setTextColor(0xFF60756B.toInt())
            setPadding(0, 14, 0, 16)
        })

        val save = Button(this).apply {
            text = "حفظ الإعدادات"
            setOnClickListener {
                val method = PrayerCalculationSettings.METHODS[methodSpinner.selectedItemPosition]
                val city = cityInput.text.toString().trim()
                val country = countryInput.text.toString().trim()
                val timezone = timezoneInput.text.toString().trim()
                val latitude = city.toDoubleOrNull()
                val longitude = country.toDoubleOrNull()
                if (manualCity.isChecked &&
                    (latitude == null || longitude == null ||
                        latitude !in -90.0..90.0 || longitude !in -180.0..180.0)
                ) {
                    cityInput.error = "أدخل خط عرض بين -90 و90"
                    countryInput.error = "أدخل خط طول بين -180 و180"
                    return@setOnClickListener
                }
                if (manualTimezone.isChecked &&
                    (timezone.isBlank() || java.util.TimeZone.getTimeZone(timezone).id != timezone)
                ) {
                    timezoneInput.error = "أدخل منطقة زمنية صحيحة مثل Europe/Amsterdam"
                    return@setOnClickListener
                }
                val delays = iqamaInputs.mapValues { (_, field) ->
                    val raw = field.text.toString().trim()
                    if (raw.isBlank()) null else raw.toIntOrNull()
                }
                val invalidDelay = iqamaInputs.entries.firstOrNull { (_, field) ->
                    val raw = field.text.toString().trim()
                    val parsed = raw.toIntOrNull()
                    raw.isNotBlank() && (parsed == null || parsed !in 0..180)
                }
                if (invalidDelay != null) {
                    invalidDelay.value.error = "أدخل رقماً من 0 إلى 180 دقيقة"
                    return@setOnClickListener
                }
                prefs.edit()
                    .putInt(KEY_METHOD, method.id)
                    .putInt(KEY_ASR_SCHOOL, schoolSpinner.selectedItemPosition)
                    .putBoolean(KEY_MANUAL_CITY, manualCity.isChecked)
                    .putString(KEY_CITY, city)
                    .putString(KEY_COUNTRY, country)
                    .putBoolean(KEY_MANUAL_TIMEZONE, manualTimezone.isChecked)
                    .putString(KEY_TIMEZONE_ID, timezone)
                    .putInt(KEY_IQAMA_FAJR, delays[KEY_IQAMA_FAJR] ?: IqamaDelays.DISABLED_VALUE)
                    .putInt(KEY_IQAMA_DHUHR, delays[KEY_IQAMA_DHUHR] ?: IqamaDelays.DISABLED_VALUE)
                    .putInt(KEY_IQAMA_ASR, delays[KEY_IQAMA_ASR] ?: IqamaDelays.DISABLED_VALUE)
                    .putInt(KEY_IQAMA_MAGHRIB, delays[KEY_IQAMA_MAGHRIB] ?: IqamaDelays.DISABLED_VALUE)
                    .putInt(KEY_IQAMA_ISHA, delays[KEY_IQAMA_ISHA] ?: IqamaDelays.DISABLED_VALUE)
                    .putBoolean(KEY_IQAMA_SPEECH, iqamaSpeech.isChecked)
                    .putBoolean(KEY_PRE_ALERT_ENABLED, preAlertEnabled.isChecked)
                    .putInt(KEY_PRE_ALERT_MINUTES, listOf(10, 15, 30)[preAlertSpinner.selectedItemPosition])
                    .putBoolean(KEY_REMINDER_SPEECH, reminderSpeech.isChecked)
                    .putBoolean(KEY_ADHAN_ENABLED, originalAdhan.isChecked)
                    .putBoolean(KEY_COUNTDOWN_NOTIFICATION, countdownNotification.isChecked)
                    .putBoolean(KEY_SCHEDULE_NOTIFICATION, scheduleNotification.isChecked)
                    .putInt(KEY_HIJRI_OFFSET, when (hijriOffsetSpinner.selectedItemPosition) { 1 -> 1; 2 -> -1; else -> 0 })
                    .apply()
                PrayerPersistentNotifications.refreshFromCache(this@PrayerSettingsActivity)
                Toast.makeText(this@PrayerSettingsActivity, "تم حفظ الإعدادات", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
        root.addView(save, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = 18 })

        setContentView(android.widget.ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
    }

    private fun minutesInput(prayerName: String, storedMinutes: Int) = EditText(this).apply {
        hint = "$prayerName: دقائق بعد الأذان (0–180)"
        inputType = android.text.InputType.TYPE_CLASS_NUMBER
        setSingleLine(true)
        setText(IqamaDelays.fromStoredMinutes(storedMinutes)?.toString().orEmpty())
        textSize = 15f
    }

    private fun label(value: String) = TextView(this).apply {
        text = value
        textSize = 16f
        setTextColor(0xFF173D30.toInt())
        setTypeface(null, android.graphics.Typeface.BOLD)
        setPadding(0, 22, 0, 8)
    }

    private fun spinner(values: List<String>) = Spinner(this).apply {
        adapter = ArrayAdapter(
            this@PrayerSettingsActivity,
            android.R.layout.simple_spinner_dropdown_item,
            values
        )
        gravity = Gravity.CENTER_VERTICAL
    }
}
