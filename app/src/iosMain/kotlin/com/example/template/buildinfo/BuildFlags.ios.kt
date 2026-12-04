package com.example.template.buildinfo

import com.example.template.core.logger.AppLogging
import platform.Foundation.NSBundle

private const val VARIANT_KEY: String = "APP_BUILD_VARIANT"

/**
 * The classification is the one `APP_BUILD_VARIANT` key each configuration's xcconfig sets and the Info.plist
 * carries; [iosBuildFlagsFor] turns it into [BuildFlags]. Nothing else about the bundle is consulted (not the bundle
 * id, whose suffix a developer's own team changes). A missing or unknown key stops the app.
 */
actual val buildFlags: BuildFlags = run {
    val key: String = NSBundle.mainBundle.objectForInfoDictionaryKey(VARIANT_KEY) as? String
        ?: error("$VARIANT_KEY is missing from Info.plist; Config.<Configuration>.xcconfig must set it.")
    val flags: BuildFlags = iosBuildFlagsFor(key)
    // The log's verbosity follows the Kotlin framework's own debug flag: a Debug configuration links the debug
    // framework and nothing else does. A disagreement means the xcconfig and the framework build type have
    // drifted apart (a Beta-style override missing, a mistyped key).
    check(flags.isDev == AppLogging.logsAsDebugBuild) {
        "APP_BUILD_VARIANT '$key' disagrees with the Kotlin framework: " +
            "the logger runs as a debug build: ${AppLogging.logsAsDebugBuild}."
    }
    flags
}
