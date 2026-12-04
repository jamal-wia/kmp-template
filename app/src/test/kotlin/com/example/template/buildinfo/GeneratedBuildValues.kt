package com.example.template.buildinfo

import java.io.File
import java.util.Properties
import kotlin.test.assertTrue

/**
 * What the build wiring recorded for every build type (`values.properties`, written by the
 * `writeVariantBuildValues` task from the very table and DSL the build uses). Keys are `<buildType>.<NAME>`. The
 * file is an input of the unit-test task, so it is current whenever a test reads it.
 */
internal object GeneratedBuildValues {

    private val values: Properties by lazy {
        val file = File(repoRoot(), "app/build/generated/variantBuildValues/values.properties")
        assertTrue(
            file.isFile,
            "${file.path} was not written; is writeVariantBuildValues a dependency of the test task?",
        )
        Properties().apply { file.reader(Charsets.UTF_8).use(::load) }
    }

    /** The build types the wiring visited: the part of every key before the first dot. */
    fun recordedTypes(): Set<String> = values.stringPropertyNames().map { it.substringBefore('.') }.toSet()

    fun value(type: String, name: String): String =
        values.getProperty("$type.$name") ?: error("$type.$name is not recorded; the build did not visit '$type'")
}
