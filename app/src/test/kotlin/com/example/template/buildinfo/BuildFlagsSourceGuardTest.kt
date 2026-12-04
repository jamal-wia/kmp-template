package com.example.template.buildinfo

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Where code may ask the platform «what kind of build is this». The answer is classified once per platform
 * (the Gradle table, the xcconfig key) and read through [buildFlags]; a class that reads `BuildConfig.DEBUG` or the
 * binary's debug flag itself would be a second classification, and the build types differ exactly where those
 * flags lie (iOS Beta is a release framework).
 * `releaseDebuggable` is debuggable but not a developer build. // feature:release-debuggable:line
 */
class BuildFlagsSourceGuardTest {

    @Test
    fun `nothing reads BuildConfig DEBUG or BUILD_TYPE directly except the logger's mirror`() {
        assertEquals(
            listOf("core/logger/src/androidMain/kotlin/com/example/template/core/logger/IsDebugBinary.android.kt"),
            filesContaining(Regex("""BuildConfig\.(DEBUG|BUILD_TYPE)\b""")),
        )
    }

    @Test
    fun `the binary's debug flag is read only by the logger, which the start-up checks against the table`() {
        assertEquals(
            listOf(
                "core/logger/src/commonMain/kotlin/com/example/template/core/logger/AppLogging.kt",
                "core/logger/src/iosMain/kotlin/com/example/template/core/logger/IsDebugBinary.ios.kt",
            ),
            filesContaining(Regex("""\bisDebugBinary\b""")).filterNot { it.endsWith("IsDebugBinary.android.kt") },
        )
        assertEquals(
            listOf("core/logger/src/iosMain/kotlin/com/example/template/core/logger/IsDebugBinary.ios.kt"),
            filesContaining(Regex("""Platform\.isDebugBinary""")),
        )
    }

    @Test
    fun `the generated constants are read only where the flags are built`() {
        assertEquals(
            listOf("app/src/androidMain/kotlin/com/example/template/buildinfo/BuildFlags.android.kt"),
            filesContaining(Regex("""BuildConfig\.(IS_DEV_BUILD|VARIANT_WIRE_NAME)""")),
        )
    }

    @Test
    fun `the iOS variant key is read only where the flags are built`() {
        val kotlinReaders: List<String> = filesContaining(Regex("""objectForInfoDictionaryKey"""))
        assertEquals(listOf("app/src/iosMain/kotlin/com/example/template/buildinfo/BuildFlags.ios.kt"), kotlinReaders)
        assertEquals(
            listOf("app/src/commonMain/kotlin/com/example/template/buildinfo/IosBuildFlagsTable.kt"),
            filesContaining(Regex("""\bfun iosBuildFlagsFor\b""")),
        )
        assertEquals(
            listOf("app/src/iosMain/kotlin/com/example/template/buildinfo/BuildFlags.ios.kt"),
            filesContaining(Regex("""\biosBuildFlagsFor\(""")).filterNot { it.endsWith("IosBuildFlagsTable.kt") },
        )
    }

    @Test
    fun `no code asks whether the app is debuggable at run time`() {
        assertEquals(
            emptyList(),
            filesContaining(Regex("""FLAG_DEBUGGABLE|\bisDebuggable\b|#if DEBUG""")),
        )
    }

    @Test
    fun `the guard sees the sources it is meant to guard`() {
        // A scan that found no files would pass every test above.
        assertTrue(sources().count { it.path.endsWith("BuildFlags.android.kt") } == 1)
        assertTrue(sources().count { it.path.endsWith(".swift") } > 0)
    }

    /**
     * The repo-relative paths of the sources whose code (comments removed) matches [pattern], sorted. Always with
     * `/`, so the lists above read the same on Windows, where this project is also built.
     */
    private fun filesContaining(pattern: Regex): List<String> = sources()
        .filter { file: File -> pattern.containsMatchIn(withoutComments(file.readText())) }
        .map { file: File -> file.relativeTo(repoRoot()).invariantSeparatorsPath }
        .sorted()

    private fun sources(): List<File> = repoRoot().walkTopDown()
        .onEnter { dir: File -> dir.name !in SKIPPED_DIRS && !dir.name.startsWith(".") && !isThisTest(dir) }
        .filter { it.isFile && (it.extension == "kt" || it.extension == "swift") }
        .toList()

    /** This test names every pattern it looks for, so its own folder is not scanned. */
    private fun isThisTest(dir: File): Boolean =
        dir.invariantSeparatorsPath.endsWith("src/test/kotlin/com/example/template/buildinfo")

    private fun withoutComments(text: String): String = text.replace(BLOCK_COMMENT, "").replace(LINE_COMMENT, "")

    private companion object {
        val SKIPPED_DIRS: Set<String> = setOf("build", "node_modules", "Pods", "DerivedData")
        val BLOCK_COMMENT: Regex = Regex("""/\*[\s\S]*?\*/""")
        val LINE_COMMENT: Regex = Regex("""(?m)(^|\s)//.*$""")
    }
}
