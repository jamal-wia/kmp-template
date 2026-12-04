package com.example.template.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Records the cold start: process launch, the Koin graph, the first screen's composition. Extend the
 * journey with the app's hot paths (open a list, scroll it) once they exist — every step covered here is
 * compiled ahead of time in the release build.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule: BaselineProfileRule = BaselineProfileRule()

    @Test
    fun generate() {
        rule.collect(packageName = targetAppId(), includeInStartupProfile = true) {
            pressHome()
            startActivityAndWait()
            device.waitForIdle()
        }
    }

    /**
     * The id of the build under test. The Android Gradle plugin passes it as the `targetAppId` runner
     * argument, taken from the variant of `:app` this module targets — so the id is not written here.
     */
    private fun targetAppId(): String =
        InstrumentationRegistry.getArguments().getString(TARGET_APP_ID_ARGUMENT)
            ?: error("No '$TARGET_APP_ID_ARGUMENT' runner argument: run :app:generateReleaseBaselineProfile")

    private companion object {
        const val TARGET_APP_ID_ARGUMENT: String = "targetAppId"
    }
}
