package com.example.template.detekt

import io.github.detekt.test.utils.compileContentForTest
import io.gitlab.arturbosch.detekt.api.Finding
import io.gitlab.arturbosch.detekt.test.lint
import org.jetbrains.kotlin.psi.KtFile
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NativeIllegalTestNameTest {

    private val rule: NativeIllegalTestName = NativeIllegalTestName()

    private fun lintAt(path: String, code: String): List<Finding> {
        val file: KtFile = compileContentForTest(code, path)
        return rule.lint(file)
    }

    private val commonTest: String =
        "/project/core/network/src/commonTest/kotlin/com/example/template/core/network/SomeTest.kt"

    @Test
    fun `issue id is the name detekt config and baseline entries key on`() {
        assertEquals("NativeIllegalTestName", rule.issue.id)
    }

    // ───────────────── the characters that actually broke the build ─────────────────

    @Test
    fun `flags a comma - the character that broke 11 real tests`() {
        val findings: List<Finding> = lintAt(
            commonTest,
            """
            class SomeTest {
                fun `unknown values are omitted, not sent blank`() {}
            }
            """.trimIndent(),
        )

        assertEquals(1, findings.size)
        assertTrue(findings.single().message.contains("\",\""))
    }

    @Test
    fun `flags parentheses`() {
        val findings: List<Finding> = lintAt(
            commonTest,
            """
            class SomeTest {
                fun `setting the same value twice is a no-op (StateFlow distinct)`() {}
            }
            """.trimIndent(),
        )

        assertEquals(1, findings.size)
    }

    @Test
    fun `reports each offending character once, not once per occurrence`() {
        val findings: List<Finding> = lintAt(
            commonTest,
            """
            class SomeTest {
                fun `a, b, c (and d)`() {}
            }
            """.trimIndent(),
        )

        // one finding for the function, naming all three distinct offenders
        assertEquals(1, findings.size)
        val message: String = findings.single().message
        assertTrue(message.contains("\"(\""), message)
        assertTrue(message.contains("\")\""), message)
        assertTrue(message.contains("\",\""), message)
    }

    @Test
    fun `flags every offending function in a file, not just the first`() {
        val findings: List<Finding> = lintAt(
            commonTest,
            """
            class SomeTest {
                fun `first, offender`() {}
                fun `a clean name`() {}
                fun `second, offender`() {}
            }
            """.trimIndent(),
        )

        assertEquals(2, findings.size)
    }

    // ───────────────── characters proven to compile fine for native ─────────────────

    @Test
    fun `allows punctuation that native accepts and this repo already uses`() {
        val findings: List<Finding> = lintAt(
            commonTest,
            """
            class SomeTest {
                fun `AppConfig defaults keep debug-only flags off`() {}
                fun `patientDiary parses page items + cursor`() {}
                fun `maps to NotFound - don't leak existence`() {}
                fun `orderingKey is the thread id — per-thread FIFO`() {}
                fun `an expired lease re-executes the handler with wasDetached=true`() {}
            }
            """.trimIndent(),
        )

        assertTrue(findings.isEmpty(), "unexpected: ${findings.map { it.message }}")
    }

    @Test
    fun `ignores plain identifiers, which cannot carry this punctuation anyway`() {
        val findings: List<Finding> = lintAt(
            commonTest,
            """
            class SomeTest {
                fun setUp() {}
            }
            """.trimIndent(),
        )

        assertTrue(findings.isEmpty())
    }

    // ───────────────── scope: only source sets compiled for native ─────────────────

    @Test
    fun `does not flag JVM-only Robolectric tests under src-test`() {
        val findings: List<Finding> = lintAt(
            "/project/core/ui/src/test/kotlin/com/example/template/core/ui/SomeUiTest.kt",
            """
            class SomeUiTest {
                fun `button is disabled when input is empty, even after focus`() {}
            }
            """.trimIndent(),
        )

        assertTrue(findings.isEmpty(), "src/test never reaches Kotlin/Native")
    }

    @Test
    fun `does not flag androidUnitTest or jvmTest`() {
        val android: List<Finding> = lintAt(
            "/project/core/scheduler/src/androidUnitTest/kotlin/com/example/template/AlarmTest.kt",
            "class AlarmTest { fun `schedules, then cancels`() {} }",
        )
        val jvm: List<Finding> = lintAt(
            "/project/core/outbox/src/jvmTest/kotlin/com/example/template/StoreTest.kt",
            "class StoreTest { fun `inserts, then reads back`() {} }",
        )

        assertTrue(android.isEmpty())
        assertTrue(jvm.isEmpty())
    }

    @Test
    fun `flags iosTest, which does reach Kotlin-Native`() {
        val findings: List<Finding> = lintAt(
            "/project/core/network/src/iosTest/kotlin/com/example/template/DarwinTest.kt",
            "class DarwinTest { fun `connects, then retries`() {} }",
        )

        assertEquals(1, findings.size)
    }
}
