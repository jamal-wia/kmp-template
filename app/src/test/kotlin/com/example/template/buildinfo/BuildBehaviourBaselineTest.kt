package com.example.template.buildinfo

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The behaviour matrix ([BuildMatrix]) against the build files, read as text and as the build recorded them.
 *
 * The matrix is a literal written from the behaviour before the classification moved into one table. The same
 * literal has to pass against every later rebuild of the classification, and an edit to a cell is visible in review.
 */
class BuildBehaviourBaselineTest {

    @Test
    fun `every Android build type behaves as the matrix says`() {
        ANDROID_TYPES.forEach { buildType: String ->
            assertEquals(BuildMatrix.column(buildType), observeAndroid(buildType), "build type '$buildType'")
        }
    }

    @Test
    fun `every iOS configuration behaves as the matrix says`() {
        IOS_CONFIGURATIONS.forEach { (column: String, configuration: String) ->
            assertEquals(BuildMatrix.column(column), observeIos(configuration), "iOS $configuration")
        }
    }

    @Test
    fun `the build types Gradle declares are exactly the Android columns of the matrix`() {
        // A build type added to Gradle without a column here would be classified by nobody; a row in the table
        // without a build type (or the reverse) would be classified for nothing.
        assertEquals(ANDROID_TYPES.sorted(), GradleBuildTypeTable.declaredBuildTypes().sorted())
        assertEquals(ANDROID_TYPES.sorted(), GradleBuildTypeTable.rows().keys.sorted())
    }

    // ── observation: the build files as they are ────────────────────────────────────────────────────

    /**
     * The Android columns are the Gradle table's rows. What the build derives from them or declares beside them
     * (signing, debuggable, minified, the id suffix) is what the build recorded it did (`writeVariantBuildValues`),
     * not a function of the row computed here: a build that stopped honouring the table shows up as a different cell.
     */
    private fun observeAndroid(buildType: String): MatrixCell {
        val row: GradleTraits = GradleBuildTypeTable.rows().getValue(buildType)
        return MatrixCell(
            isDev = row.isDev,
            wireName = row.wireName,
            signing = GeneratedBuildValues.value(buildType, "SIGNING_CONFIG"),
            debuggable = GeneratedBuildValues.value(buildType, "IS_DEBUGGABLE").toBooleanStrict(),
            minified = GeneratedBuildValues.value(buildType, "IS_MINIFIED").toBooleanStrict(),
            idSuffix = GeneratedBuildValues.value(buildType, "APPLICATION_ID_SUFFIX"),
        )
    }

    private fun observeIos(configuration: String): MatrixCell {
        val settings: Map<String, String> = xcconfig("Config.$configuration.xcconfig")
        // The same lookup the app performs at launch: the configuration's own APP_BUILD_VARIANT key.
        val flags: BuildFlags = iosBuildFlagsFor(settings.getValue("APP_BUILD_VARIANT"))
        // Xcode infers the Kotlin framework build type from the configuration name only for Debug and Release;
        // Beta spells it out. That inferred flag is what the app's start-up compares with `isDev`.
        val frameworkType: String = settings["KOTLIN_FRAMEWORK_BUILD_TYPE"] ?: configuration.lowercase()
        assertEquals(frameworkType == "debug", flags.isDev, "iOS $configuration: framework build type vs isDev")
        return MatrixCell(
            isDev = flags.isDev,
            wireName = flags.wireName,
            signing = null,
            debuggable = null,
            minified = null,
            idSuffix = null,
        )
    }

    /** `KEY=VALUE` lines of an xcconfig and the files it includes, later lines winning. */
    private fun xcconfig(file: String): Map<String, String> {
        val settings: MutableMap<String, String> = linkedMapOf()
        // Only the required includes are followed: `#include?` files (Identity and the personal overrides) are generated or personal
        // and may be absent, and none of them sets a key this test reads.
        readRepoFile("$IOS_CONFIG/$file").lines().map(String::trim).forEach { line: String ->
            when {
                line.startsWith("#include \"") -> settings += xcconfig(line.substringAfter('"').substringBefore('"'))
                line.startsWith("//") || line.startsWith("#") || '=' !in line -> Unit
                else -> settings[line.substringBefore('=').trim()] = line.substringAfter('=').trim()
            }
        }
        return settings
    }

    private companion object {
        const val IOS_CONFIG = "iosApp/Configuration"

        val ANDROID_TYPES: List<String> = listOf(
            "debug",
            "beta",
            "release",
            "releaseDebuggable", // feature:release-debuggable:line
        )

        /** Matrix column to the Xcode configuration it stands for. */
        val IOS_CONFIGURATIONS: List<Pair<String, String>> =
            listOf("iosDebug" to "Debug", "iosBeta" to "Beta", "iosRelease" to "Release")
    }
}
