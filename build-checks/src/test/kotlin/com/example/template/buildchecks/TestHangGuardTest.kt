package com.example.template.buildchecks

import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Requirements of `gradle/test-hang-guard.gradle.kts`, checked by applying the real script to a small fixture build
 * that holds real JUnit tests:
 * - a test that never ends fails the build in about the limit, the output names the test and the dump, and the thread
 *   dump of the worker is on disk and shows the hung test: the build does not wait for the test;
 * - a test that blocks in a way `Thread.interrupt` cannot reach (a thread that swallows interrupts) is ended too,
 *   because the guard kills the worker process;
 * - tests that finish inside the limit pass, and a slow one is reported as SLOW without failing the build.
 *
 * The fixture uses the JUnit jars of this test's own class path, so it needs no network.
 */
class TestHangGuardTest {

    @get:Rule
    val folder: TemporaryFolder = TemporaryFolder()

    private val script: File = File(checkNotNull(System.getProperty("template.hangGuardScript")))

    private fun jarOf(type: Class<*>): String =
        File(type.protectionDomain.codeSource.location.toURI()).absolutePath.replace('\\', '/')

    /** The JUnit and Hamcrest jars of this test's own class path, as the fixture's `testImplementation`. */
    private val testJars: String = "'${jarOf(Test::class.java)}', '${jarOf(org.hamcrest.Matcher::class.java)}'"

    private fun testKitDir(): File = File(checkNotNull(System.getProperty("template.testKitDir")))

    private fun fixture(tests: Map<String, String>): File {
        val root: File = folder.newFolder("fixture")
        File(root, "gradle").mkdirs()
        script.copyTo(File(root, "gradle/test-hang-guard.gradle.kts"))
        File(root, "settings.gradle").writeText("rootProject.name = 'fixture'\n")
        File(root, "build.gradle").writeText(
            """
            plugins { id 'java-library' }
            dependencies { testImplementation files($testJars) }
            test { useJUnit() }
            apply from: 'gradle/test-hang-guard.gradle.kts'
            """.trimIndent() + "\n",
        )
        tests.forEach { (name, body) ->
            val file = File(root, "src/test/java/$name.java")
            file.parentFile.mkdirs()
            file.writeText("import org.junit.Test;\npublic class $name {\n$body\n}\n")
        }
        return root
    }

    private fun run(root: File, vararg args: String): Pair<BuildResult, Long> {
        val runner: GradleRunner = GradleRunner.create()
            .withProjectDir(root)
            .withTestKitDir(testKitDir())
            .withArguments("test", "--console=plain", "-PtestHangCheckSeconds=1", *args)
        val began: Long = System.nanoTime()
        val result: BuildResult = if (args.contains("-PexpectFailure=true")) runner.buildAndFail() else runner.build()
        return result to (System.nanoTime() - began) / 1_000_000_000L
    }

    @Test
    fun `a test that never ends fails the build in about the limit and is named`() {
        val root: File = fixture(
            mapOf(
                "HangingTest" to """
                    @Test public void passes() {}
                    @Test public void hangs() throws Exception { Thread.sleep(3_600_000L); }
                """.trimIndent(),
            ),
        )

        val (result, seconds) = run(root, "-PtestHangLimitSeconds=5", "-PexpectFailure=true")
        val output: String = result.output

        assertEquals(TaskOutcome.FAILED, result.task(":test")?.outcome)
        assertTrue("HUNG TEST: HangingTest.hangs" in output, "the hung test must be named:\n$output")
        assertTrue(seconds < 120, "the build must end near the limit, not wait for the test: took ${seconds}s")
        val dumps: List<File> = File(root, "build/test-hang").listFiles().orEmpty().toList()
        assertTrue(dumps.isNotEmpty(), "a thread dump must be saved")
        assertTrue(dumps.any { "HangingTest" in it.readText() }, "a dump must show the hung test's thread")
    }

    @Test
    fun `a thread that swallows interrupts is ended too`() {
        val root: File = fixture(
            mapOf(
                "StubbornTest" to """
                    @Test public void ignoresInterrupts() {
                        while (true) {
                            try { Thread.sleep(1_000L); } catch (InterruptedException ignored) { }
                        }
                    }
                """.trimIndent(),
            ),
        )

        val (result, seconds) = run(root, "-PtestHangLimitSeconds=5", "-PexpectFailure=true")

        assertEquals(TaskOutcome.FAILED, result.task(":test")?.outcome)
        assertTrue("HUNG TEST: StubbornTest.ignoresInterrupts" in result.output, result.output)
        assertTrue(seconds < 120, "took ${seconds}s")
    }

    @Test
    fun `tests inside the limit pass and a slow one is reported but not failed`() {
        val root: File = fixture(
            mapOf(
                "FineTest" to """
                    @Test public void quick() {}
                    @Test public void slowButFine() throws Exception { Thread.sleep(2_500L); }
                """.trimIndent(),
            ),
        )

        val (result, _) = run(root, "-PtestHangLimitSeconds=60", "-PtestSlowLimitSeconds=1")

        assertEquals(TaskOutcome.SUCCESS, result.task(":test")?.outcome)
        assertTrue("SLOW TEST: FineTest.slowButFine" in result.output, result.output)
        assertTrue("HUNG TEST" !in result.output, result.output)
    }

    /** A project `hangs` with the given test sources next to a healthy `works` whose tests outlast the kill. */
    private fun twoProjects(hangsSources: Map<String, String>): BuildResult {
        val root: File = folder.newFolder("two-projects")
        File(root, "gradle").mkdirs()
        script.copyTo(File(root, "gradle/test-hang-guard.gradle.kts"))
        File(root, "settings.gradle").writeText("rootProject.name = 'fixture'\ninclude 'hangs', 'works'\n")
        File(root, "build.gradle").writeText(
            "allprojects { apply from: rootProject.file('gradle/test-hang-guard.gradle.kts') }\n",
        )
        listOf("hangs", "works").forEach { name ->
            File(root, name).mkdirs()
            File(root, "$name/build.gradle").writeText(
                """
                plugins { id 'java-library' }
                dependencies { testImplementation files($testJars) }
                test { useJUnit() }
                """.trimIndent() + "\n",
            )
        }
        File(root, "hangs/src/test/java").mkdirs()
        hangsSources.forEach { (name, text) -> File(root, "hangs/src/test/java/$name.java").writeText(text) }
        File(root, "works/src/test/java").mkdirs()
        // Four tests of 3 s each: under the 5 s limit one by one, but still running when the other project is killed.
        File(root, "works/src/test/java/WorksTest.java").writeText(
            "import org.junit.Test;\npublic class WorksTest {\n" +
                (1..4).joinToString("\n") {
                    "  @Test public void t$it() throws Exception { Thread.sleep(3_000L); }"
                } + "\n}\n",
        )
        return GradleRunner.create()
            .withProjectDir(root)
            .withTestKitDir(testKitDir())
            .withArguments(
                "test", "--continue", "--parallel", "--console=plain",
                "-PtestHangCheckSeconds=1", "-PtestHangLimitSeconds=5",
            )
            .buildAndFail()
    }

    private fun assertHealthyProjectFinished(result: BuildResult) {
        assertEquals(
            TaskOutcome.SUCCESS,
            result.task(":works:test")?.outcome,
            "the healthy project must finish:\n${result.output}",
        )
    }

    @Test
    fun `a hung test does not take down the workers of another project`() {
        val result: BuildResult = twoProjects(
            mapOf(
                "HangsTest" to """
                    import org.junit.Test;
                    public class HangsTest {
                        @Test public void hangs() throws Exception { Thread.sleep(3_600_000L); }
                    }
                """.trimIndent() + "\n",
            ),
        )

        assertEquals(TaskOutcome.FAILED, result.task(":hangs:test")?.outcome, result.output)
        assertHealthyProjectFinished(result)
    }

    @Test
    fun `a hang in a frame that does not name the test class is still ended and only in its own project`() {
        // The block is in a rule's teardown, after the test method returned: no frame of the dump names RuleHangTest.
        val result: BuildResult = twoProjects(
            mapOf(
                "BlockingRule" to """
                    import org.junit.rules.TestRule;
                    import org.junit.runner.Description;
                    import org.junit.runners.model.Statement;
                    public class BlockingRule implements TestRule {
                        public Statement apply(Statement base, Description d) {
                            return new Statement() { public void evaluate() throws Throwable {
                                base.evaluate();
                                Thread.sleep(3_600_000L);
                            } };
                        }
                    }
                """.trimIndent() + "\n",
                "RuleHangTest" to """
                    import org.junit.Rule;
                    import org.junit.Test;
                    public class RuleHangTest {
                        @Rule public BlockingRule rule = new BlockingRule();
                        @Test public void bodyEnds() {}
                    }
                """.trimIndent() + "\n",
            ),
        )

        assertEquals(TaskOutcome.FAILED, result.task(":hangs:test")?.outcome, result.output)
        assertTrue("HUNG TEST: RuleHangTest.bodyEnds" in result.output, result.output)
        assertHealthyProjectFinished(result)
    }

    @Test
    fun `a test under the limit is not killed while another test of the task is slow`() {
        val root: File = fixture(
            mapOf(
                "TwoTest" to """
                    @Test public void first() throws Exception { Thread.sleep(2_000L); }
                    @Test public void second() throws Exception { Thread.sleep(2_000L); }
                """.trimIndent(),
            ),
        )

        val (result, _) = run(root, "-PtestHangLimitSeconds=4")

        assertEquals(TaskOutcome.SUCCESS, result.task(":test")?.outcome)
        assertTrue("HUNG TEST" !in result.output, "the limit is per test, not per task:\n${result.output}")
    }
}
