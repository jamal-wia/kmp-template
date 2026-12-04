package com.example.template.buildinfo

/** One column of the behaviour matrix: what a build does, in the terms the matrix uses. */
internal data class MatrixCell(
    /** The developer build: dev menu, mock backend, custom backend address, verbose log. */
    val isDev: Boolean,
    /** The variant the backend sees in `X-App-Variant`. */
    val wireName: String,
    /** The Gradle signing config of the build type; `null` on iOS. */
    val signing: String?,
    /** The build type's debuggable flag; `null` on iOS. */
    val debuggable: Boolean?,
    /** R8 on; `null` on iOS. */
    val minified: Boolean?,
    /** The application id suffix; `null` on iOS (there it is the bundle id's, in the xcconfig). */
    val idSuffix: String?,
)

/**
 * The behaviour matrix as a literal, shared by every test that checks a build against it. It was written against
 * the code as it was before the classification moved into one table; an edit to a cell shows up in review as an
 * edit to this file, a deliberate change and not an accident.
 */
internal object BuildMatrix {

    /** The signing config every build type but debug is built with. */
    const val RELEASE_SIGNING: String = "release"

    fun column(name: String): MatrixCell = columns.getValue(name)

    val columns: Map<String, MatrixCell> = mapOf(
        "debug" to MatrixCell(
            isDev = true, wireName = "debug", signing = "debug", debuggable = true,
            minified = false, idSuffix = ".debug",
        ),
        "beta" to MatrixCell(
            isDev = false, wireName = "release", signing = RELEASE_SIGNING, debuggable = false,
            minified = true, idSuffix = ".beta",
        ),
        "release" to MatrixCell(
            isDev = false, wireName = "release", signing = RELEASE_SIGNING, debuggable = false,
            minified = true, idSuffix = "",
        ),
        // feature:release-debuggable:begin
        "releaseDebuggable" to MatrixCell(
            isDev = false, wireName = "release", signing = RELEASE_SIGNING, debuggable = true,
            minified = false, idSuffix = "",
        ),
        // feature:release-debuggable:end
        "iosDebug" to MatrixCell(
            isDev = true, wireName = "debug", signing = null, debuggable = null,
            minified = null, idSuffix = null,
        ),
        // Beta says `release` on the wire, as the Android beta does (see iosBuildFlagsFor).
        "iosBeta" to MatrixCell(
            isDev = false, wireName = "release", signing = null, debuggable = null,
            minified = null, idSuffix = null,
        ),
        "iosRelease" to MatrixCell(
            isDev = false, wireName = "release", signing = null, debuggable = null,
            minified = null, idSuffix = null,
        ),
    )
}
