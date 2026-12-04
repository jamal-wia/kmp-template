package com.example.template.buildinfo

import com.example.template.BuildConfig
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The flags the app is built with, checked against the behaviour matrix, for the build type this very test task
 * belongs to, which is `debug`: the unit-test task exists for that variant only. The other build types' generated
 * values are checked, as files, by [GeneratedBuildValuesPerVariantTest]. Were a test task for another variant ever
 * added, this class would run unchanged against its `BuildConfig`.
 */
class BuildFlagsPerVariantTest {

    private val buildType: String = BuildConfig.BUILD_TYPE

    @Test
    fun `the flags equal the matrix column of this build type`() {
        val expected: MatrixCell = BuildMatrix.column(buildType)
        assertEquals(expected.isDev, buildFlags.isDev, "isDev")
        assertEquals(expected.wireName, buildFlags.wireName, "wireName")
    }

    @Test
    fun `the generated constants are the ones the Gradle table recorded for this build type`() {
        assertEquals(GeneratedBuildValues.value(buildType, "IS_DEV_BUILD"), BuildConfig.IS_DEV_BUILD.toString())
        assertEquals(GeneratedBuildValues.value(buildType, "VARIANT_WIRE_NAME"), BuildConfig.VARIANT_WIRE_NAME)
    }
}
