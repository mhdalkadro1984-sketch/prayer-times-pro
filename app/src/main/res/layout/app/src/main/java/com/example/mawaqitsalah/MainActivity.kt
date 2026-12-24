package com.example.mawaqitsalah

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.mawaqitsalah.databinding.ActivityMainBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val dateFormat = SimpleDateFormat("EEEE، d MMMM yyyy", Locale("ar"))
        binding.tvDate.text = dateFormat.format(Date())

        // مواقيت مبدئية للتجربة (يمكن ربطها لاحقاً بـ API حقيقي)
        binding.tvFajr.text = "الفجر: 05:15 ص"
        binding.tvSunrise.text = "الشروق: 06:40 ص"
        binding.tvDhuhr.text = "الظهر: 12:05 م"
        binding.tvAsr.text = "العصر: 03:00 م"
        binding.tvMaghrib.text = "المغرب: 05:30 م"
        binding.tvIsha.text = "العشاء: 06:55 م"
    }
}
