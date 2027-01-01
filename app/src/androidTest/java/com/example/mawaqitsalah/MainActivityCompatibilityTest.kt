package com.example.mawaqitsalah

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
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
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.tvDate)).check(matches(isDisplayed()))
            onView(withId(R.id.tvCountdown)).check(matches(isDisplayed()))
            onView(withId(R.id.tvStatus)).check(matches(isDisplayed()))
            onView(withId(R.id.btnRefresh)).check(matches(isDisplayed()))
        }
    }
}
