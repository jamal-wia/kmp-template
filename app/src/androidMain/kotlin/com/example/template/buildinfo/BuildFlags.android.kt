package com.example.template.buildinfo

import com.example.template.BuildConfig
import com.example.template.core.logger.AppLogging

/**
 * Copies the constants Gradle generated for this variant. No logic: the classification is the `buildTypeTraits`
 * table in `app/build.gradle.kts`.
 */
actual val buildFlags: BuildFlags = BuildFlags(
    isDev = BuildConfig.IS_DEV_BUILD,
    wireName = BuildConfig.VARIANT_WIRE_NAME,
).also { flags: BuildFlags ->
    // The log's verbosity comes from the logger module's own BuildConfig.DEBUG, which the app's table does not
    // reach. A disagreement means a build type was added or changed without the logger following (a verbose
    // log in a build that ships, or a developer build with a silent one).
    check(flags.isDev == AppLogging.logsAsDebugBuild) {
        "The build type table says isDev=${flags.isDev} but the logger runs as a debug build: " +
            "${AppLogging.logsAsDebugBuild}."
    }
}
