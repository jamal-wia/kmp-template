package com.example.template.buildinfo

/**
 * The iOS build traits, one row per `APP_BUILD_VARIANT` the xcconfig files set. iOS's own table, not a formula
 * shared with Android: Beta builds a RELEASE framework, so nothing about it can be derived from the framework's
 * debug flag, and the build type names differ.
 *
 * Pure and common so a unit test can walk it; `buildFlags` (iosMain) only reads the key and looks it up here.
 *
 * Throws on a key it does not know: an unset or mistyped `APP_BUILD_VARIANT` is a build mistake and must stop the
 * first launch, not run as some default variant.
 */
internal fun iosBuildFlagsFor(variantKey: String): BuildFlags = when (variantKey) {
    "debug" -> BuildFlags(isDev = true, wireName = "debug")
    // Beta sends `release`, as before this table existed: its variant was derived from the debug flag of a
    // release framework. The Android beta sends `release` too, so the backend cannot tell a tester's build from
    // the store's on either platform; changing that is a decision for the owner, not for a refactoring.
    "beta" -> BuildFlags(isDev = false, wireName = "release")
    "release" -> BuildFlags(isDev = false, wireName = "release")
    else -> error(
        "APP_BUILD_VARIANT is '$variantKey', expected debug, beta or release. It is set per configuration in " +
            "iosApp/Configuration/Config.<Configuration>.xcconfig and read from the Info.plist.",
    )
}
