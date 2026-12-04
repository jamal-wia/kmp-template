package com.example.template.buildchecks

import java.io.File
import org.junit.Test
import kotlin.test.assertTrue

/**
 * Keeps `Dispatchers.setMain` and `Dispatchers.resetMain` out of test sources, except in the guard itself. A test that
 * calls them directly can forget the reset, and then the leak is seen by the next test in the JVM fork. The guard is the
 * one place that installs and restores `Dispatchers.Main`, so its checks cover every test.
 *
 * Lives in this module, not in an application: it reads the sources of every module as text, and a shared check must
 * not belong to an app module. The Test task declares those sources as inputs (see build.gradle.kts).
 */
class MainDispatcherSourceGuardTest {

    @Test
    fun `test sources call setMain and resetMain only through MainDispatcherGuard`() {
        val root: File = File(requireNotNull(System.getProperty("template.repoRoot")) { "template.repoRoot is not set" })
        val offenders: List<String> = kotlinSourcesUnderSrc(root)
            .filter { (path, _) -> isTestSourcePath(path) && path !in ALLOWED_FILES }
            .flatMap { (path, file) -> directCalls(path, file) }

        assertTrue(
            offenders.isEmpty(),
            "Use MainDispatcherGuard (install / release) instead of Dispatchers.setMain/resetMain in test sources and in the " +
                "test helpers of core/test-utils:\n" + offenders.joinToString("\n"),
        )
    }

    private fun directCalls(path: String, file: File): List<String> =
        stripKotlinComments(file.readText()).lines().mapIndexedNotNull { index: Int, line: String ->
            if (line.contains("setMain(") || line.contains("resetMain(")) "$path:${index + 1}" else null
        }

    private companion object {
        /** The guard, its own tests and this scan: they name setMain/resetMain on purpose. By path, not by file name. */
        val ALLOWED_FILES: Set<String> = setOf(
            "core/test-utils/src/commonMain/kotlin/com/example/template/core/testutils/MainDispatcherGuard.kt",
            "core/test-utils/src/commonTest/kotlin/com/example/template/core/testutils/MainDispatcherGuardTest.kt",
            "build-checks/src/test/kotlin/com/example/template/buildchecks/MainDispatcherSourceGuardTest.kt",
        )
    }
}
