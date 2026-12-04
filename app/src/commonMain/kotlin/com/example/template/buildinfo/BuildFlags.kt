package com.example.template.buildinfo

/**
 * What kind of build this is, as answered by the build system, never by parsing a name at run time.
 *
 * Android copies the constants Gradle generated from its build-type table (`buildTypeTraits` in
 * `app/build.gradle.kts`); iOS reads the one `APP_BUILD_VARIANT` key its xcconfig sets ([iosBuildFlagsFor]). Both
 * factories only copy or look up, so there is one classification per platform and it is not in Kotlin.
 *
 * Read through [buildFlags] and nowhere else; `BuildFlagsSourceGuardTest` pins that no other code asks the
 * platform «is this a debug build» on its own.
 */
data class BuildFlags(
    /**
     * A developer build: a custom backend address and the verbose log.
     * It has the dev menu and its mock backend too. // feature:dev-menu:line
     * Only the `debug` build type (Android) / Debug configuration (iOS).
     * A debuggable release build (`releaseDebuggable`) is NOT a developer build. // feature:release-debuggable:line
     */
    val isDev: Boolean,
    /**
     * The variant the backend sees in `X-App-Variant`: `debug` for a developer build and `release` for every
     * other, as it was before the classification moved into one table. `beta` is deliberately not told apart
     * from `release` on the wire (see the README, «Builds»).
     */
    val wireName: String,
)

/** This process's [BuildFlags]. Android: the constants Gradle generated. iOS: the Info.plist's variant key. */
expect val buildFlags: BuildFlags
