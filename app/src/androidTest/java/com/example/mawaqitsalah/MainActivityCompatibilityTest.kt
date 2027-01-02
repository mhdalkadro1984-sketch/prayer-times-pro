package com.example.mawaqitsalah

import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityCompatibilityTest {
    @get:Rule
    val locationPermission: GrantPermissionRule =
        GrantPermissionRule.grant(android.Manifest.permission.ACCESS_COARSE_LOCATION)

    @Test
    fun mainScreenLaunchesWithCoarseLocationPermission() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val packageName = instrumentation.targetContext.packageName

        // MainActivity requests exact-alarm access on Android 12+. Grant the
        // app-op in the emulator so the system Settings page does not cover the
        // activity while this smoke test verifies the app's own UI.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val descriptor = instrumentation.uiAutomation.executeShellCommand(
                "cmd appops set $packageName SCHEDULE_EXACT_ALARM allow"
            )
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
        }

        if (Build.VERSION.SDK_INT >= 33) {
            val descriptor = instrumentation.uiAutomation.executeShellCommand(
                "pm grant $packageName android.permission.POST_NOTIFICATIONS"
            )
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            // The screen is a ScrollView; explicitly bring each assertion into view.
            listOf(
                R.id.tvDate,
                R.id.tvHijriDate,
                R.id.tvTodayOccasion,
                R.id.upcomingOccasions,
                R.id.tvCountdown,
                R.id.tvStatus,
                R.id.btnRefresh
            ).forEach { viewId ->
                onView(withId(viewId)).perform(scrollTo()).check(matches(isDisplayed()))
            }
        }
    }
}
