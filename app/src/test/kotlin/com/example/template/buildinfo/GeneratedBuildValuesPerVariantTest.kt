package com.example.template.buildinfo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * What the build wiring generates for EVERY build type, checked against the behaviour matrix.
 *
 * The unit-test task exists for the `debug` variant only, so [BuildFlagsPerVariantTest] can observe the flags of
 * `debug` alone. For the others this test reads `values.properties`, which the `writeVariantBuildValues` task writes
 * from the very table `onVariants` puts into `buildConfigFields`: one statement drives both, so a wrong trait, a
 * wrong name or a missing variant shows here. A release-only mistake is therefore visible without a release build.
 *
 * The task has no variant dependencies on purpose: the signed variants need keys this machine may not have.
 */
class GeneratedBuildValuesPerVariantTest {

    private val buildTypes: List<String> = listOf(
        "debug",
        "beta",
        "release",
        "releaseDebuggable", // feature:release-debuggable:line
    )

    // feature:baseline-profile:begin
    /** The copies the baselineprofile plugin makes of the non-debuggable types: a nonMinified and a benchmark each. */
    private val baselineCopies: Map<String, String> = listOf("beta", "release").flatMap { base: String ->
        val cap: String = base.replaceFirstChar(Char::uppercaseChar)
        listOf("nonMinified$cap" to base, "benchmark$cap" to base)
    }.toMap()
    // feature:baseline-profile:else
    // private val baselineCopies: Map<String, String> = emptyMap()
    // feature:baseline-profile:end

    private fun value(type: String, name: String): String = GeneratedBuildValues.value(type, name)

    @Test
    fun `exactly the declared build types are recorded`() {
        // EXACT, not containsAll: a type that appears or disappears (a renamed type, a new copy) is a decision about
        // what it sends to the server and must show up here.
        assertEquals((buildTypes + baselineCopies.keys).toSet(), GeneratedBuildValues.recordedTypes())
        assertEquals(4, baselineCopies.size) // feature:baseline-profile:line
    }

    @Test
    fun `the constants of every build type equal its matrix column`() {
        buildTypes.forEach { type: String ->
            val expected: MatrixCell = BuildMatrix.column(type)
            assertEquals(expected.isDev.toString(), value(type, "IS_DEV_BUILD"), "$type: IS_DEV_BUILD")
            assertEquals(expected.wireName, value(type, "VARIANT_WIRE_NAME"), "$type: VARIANT_WIRE_NAME")
        }
    }

    // feature:baseline-profile:begin
    @Test
    fun `a baseline-profile copy equals its base column`() {
        baselineCopies.forEach { (copy: String, base: String) ->
            val expected: MatrixCell = BuildMatrix.column(base)
            assertEquals(expected.isDev.toString(), value(copy, "IS_DEV_BUILD"), "$copy: IS_DEV_BUILD")
            assertEquals(expected.wireName, value(copy, "VARIANT_WIRE_NAME"), "$copy: VARIANT_WIRE_NAME")
            assertEquals(expected.signing, value(copy, "SIGNING_CONFIG"), "$copy: SIGNING_CONFIG")
            assertEquals(expected.debuggable.toString(), value(copy, "IS_DEBUGGABLE"), "$copy: IS_DEBUGGABLE")
        }
    }
    // feature:baseline-profile:end

    @Test
    fun `the build types block produced what the matrix says for every build type`() {
        buildTypes.forEach { type: String ->
            val expected: MatrixCell = BuildMatrix.column(type)
            assertEquals(expected.signing, value(type, "SIGNING_CONFIG"), "$type: SIGNING_CONFIG")
            assertEquals(expected.debuggable.toString(), value(type, "IS_DEBUGGABLE"), "$type: IS_DEBUGGABLE")
            assertEquals(expected.minified.toString(), value(type, "IS_MINIFIED"), "$type: IS_MINIFIED")
            assertEquals(expected.idSuffix, value(type, "APPLICATION_ID_SUFFIX"), "$type: APPLICATION_ID_SUFFIX")
        }
    }

    @Test
    fun `a developer build is signed with the debug key kept in the repo and every other with the release key`() {
        (buildTypes + baselineCopies.keys).forEach { type: String ->
            val isDev: Boolean = value(type, "IS_DEV_BUILD").toBooleanStrict()
            assertEquals(if (isDev) "debug" else "release", value(type, "SIGNING_CONFIG"), "$type: SIGNING_CONFIG")
        }
    }

    @Test
    fun `only a debuggable build type can be a developer build, and no minified one`() {
        buildTypes.forEach { type: String ->
            if (value(type, "IS_DEV_BUILD").toBooleanStrict()) {
                assertTrue(value(type, "IS_DEBUGGABLE").toBooleanStrict(), "$type: a developer build is debuggable")
                assertEquals("false", value(type, "IS_MINIFIED"), "$type: a developer build is not minified")
            }
        }
    }
}
