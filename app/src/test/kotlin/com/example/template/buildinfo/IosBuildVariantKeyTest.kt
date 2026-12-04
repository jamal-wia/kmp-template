package com.example.template.buildinfo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * iOS classifies its build with one key: `APP_BUILD_VARIANT`, set per configuration in the xcconfig files, carried
 * by the Info.plist and looked up in [iosBuildFlagsFor]. Its failure mode matters as much as its values: an unset
 * or mistyped key must stop the app, never run it as a default variant.
 */
class IosBuildVariantKeyTest {

    @Test
    fun `an unknown variant key is refused instead of defaulted`() {
        val unknown: List<String> = listOf(
            "", " ", "Debug", "DEBUG", "debug ",
            "releaseDebuggable", // feature:release-debuggable:line
            "\$(APP_BUILD_VARIANT)",
        )
        unknown.forEach { key: String ->
            assertFailsWith<IllegalStateException>("key '$key'") { iosBuildFlagsFor(key) }
        }
    }

    @Test
    fun `the error names the key and the three accepted values`() {
        val message: String = assertFailsWith<IllegalStateException> { iosBuildFlagsFor("Beta") }.message.orEmpty()
        assertTrue("'Beta'" in message, message)
        assertTrue("debug, beta or release" in message, message)
    }

    @Test
    fun `only the debug variant is a dev build`() {
        assertTrue(iosBuildFlagsFor("debug").isDev)
        assertFalse(iosBuildFlagsFor("beta").isDev)
        assertFalse(iosBuildFlagsFor("release").isDev)
    }

    @Test
    fun `the wire name of iOS beta is release, as it was before the table`() {
        assertEquals("debug", iosBuildFlagsFor("debug").wireName)
        assertEquals("release", iosBuildFlagsFor("beta").wireName)
        assertEquals("release", iosBuildFlagsFor("release").wireName)
    }

    @Test
    fun `each configuration names itself, the base file does not, and the Info plist carries the key`() {
        listOf("Debug", "Beta", "Release").forEach { configuration: String ->
            val file: String = readRepoFile("$CONFIG/Config.$configuration.xcconfig")
            val lines: List<String> = file.lines().map(String::trim).filter { it.startsWith("APP_BUILD_VARIANT=") }
            assertEquals(
                listOf("APP_BUILD_VARIANT=${configuration.lowercase()}"),
                lines,
                "Config.$configuration.xcconfig must set APP_BUILD_VARIANT once, to its own name",
            )
        }
        val base: List<String> = readRepoFile("$CONFIG/Config.xcconfig").lines().map(String::trim)
        assertTrue(
            base.none { it.startsWith("APP_BUILD_VARIANT=") },
            "the base xcconfig must not default APP_BUILD_VARIANT; a configuration that forgot it must fail",
        )
        // Debug reads a copy of this file made by a build phase, so the one key here reaches every configuration.
        val plist: String = readRepoFile("iosApp/iosApp/Info.plist")
        assertTrue(
            Regex("""<key>APP_BUILD_VARIANT</key>\s*<string>\$\(APP_BUILD_VARIANT\)</string>""").containsMatchIn(plist),
            "Info.plist must expose APP_BUILD_VARIANT from the build setting",
        )
    }

    private companion object {
        const val CONFIG = "iosApp/Configuration"
    }
}
