package com.example.mawaqitsalah

import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.espresso.Espresso.onView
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
        // MainActivity requests notification permission on Android 13+.
        // Grant it before launch so the system permission dialog does not
        // take focus away from Espresso's activity-resumed assertions.
        if (Build.VERSION.SDK_INT >= 33) {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val packageName = instrumentation.targetContext.packageName
            val descriptor = instrumentation.uiAutomation.executeShellCommand(
                "pm grant $packageName android.permission.POST_NOTIFICATIONS"
            )
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.tvDate)).check(matches(isDisplayed()))
            onView(withId(R.id.tvHijriDate)).check(matches(isDisplayed()))
            onView(withId(R.id.tvTodayOccasion)).check(matches(isDisplayed()))
            onView(withId(R.id.upcomingOccasions)).check(matches(isDisplayed()))
            onView(withId(R.id.tvCountdown)).check(matches(isDisplayed()))
            onView(withId(R.id.tvStatus)).check(matches(isDisplayed()))
            onView(withId(R.id.btnRefresh)).check(matches(isDisplayed()))
        }
    }
}
