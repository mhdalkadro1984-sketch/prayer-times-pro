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
            text = "اختيار البلد والمدينة يدوياً بدلاً من GPS"
            isChecked = prefs.getBoolean(KEY_MANUAL_CITY, false)
            setTextColor(0xFF173D30.toInt())
        }
        root.addView(manualCity)
        val cityInput = EditText(this).apply {
            hint = "اسم المدينة، مثال: Damascus"
            setSingleLine(true)
            setText(prefs.getString(KEY_CITY, ""))
            isEnabled = manualCity.isChecked
            textSize = 15f
        }
        val countryInput = EditText(this).apply {
            hint = "اسم البلد، مثال: Syria"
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

        root.addView(TextView(this).apply {
            text = "الإعداد الافتراضي هو رابطة العالم الإسلامي والمنطقة الزمنية التلقائية. لا تغيّر المنطقة الزمنية يدوياً إلا إذا كان توقيت الهاتف غير صحيح."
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
                if (manualCity.isChecked && (city.isBlank() || country.isBlank())) {
                    if (city.isBlank()) cityInput.error = "أدخل اسم المدينة"
                    if (country.isBlank()) countryInput.error = "أدخل اسم البلد"
                    return@setOnClickListener
                }
                if (manualTimezone.isChecked &&
                    (timezone.isBlank() || java.util.TimeZone.getTimeZone(timezone).id != timezone)
                ) {
                    timezoneInput.error = "أدخل منطقة زمنية صحيحة مثل Europe/Amsterdam"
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
                    .apply()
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
