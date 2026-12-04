package com.example.template.buildchecks

import java.io.File
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * No test source of the repository uses a pattern that history made flaky (a sleep, a real dispatcher, a scope nobody
 * cancels, see [FlakyRule]) unless the use is justified in place:
 *
 *     // flaky-guard-allow(real-dispatcher): two real threads race for one read, that race is the subject
 *     // flaky-guard-allow-file(real-dispatcher): every test of the class stresses a lock with real threads
 *
 * The reason is the point: at least [MIN_REASON_LENGTH] characters, on the use's line or in the comment lines right
 * above it (or anywhere in the file for the `-file` form). A use without one fails here with the advice for its rule,
 * so new code cannot add a flaky pattern quietly and an old one cannot stay unexplained. An allowance that names no
 * rule or has no real reason fails too, since it would justify nothing.
 *
 * Scope is a rule, not a list of modules: every Kotlin source under any `src` directory that [isTestSourcePath] calls
 * test code. The Test task declares those sources as inputs (build.gradle.kts).
 */
class FlakyPatternGuardTest {

    private val root: File = File(requireNotNull(System.getProperty("template.repoRoot")) { "template.repoRoot is not set" })

    private fun scannedSources(): List<Pair<String, String>> = kotlinSourcesUnderSrc(root)
        .filter { (path, _) -> isTestSourcePath(path) && !path.startsWith(OWN_MODULE) }
        .map { (path, file) -> path to file.readText() }

    @Test
    fun `every use of a flaky pattern in a test source is justified in place`() {
        val offenders: List<Pair<String, Use>> = scannedSources().flatMap { (path, text) ->
            usesIn(text).filter { !it.allowed }.map { path to it }
        }
        val advice: String = FlakyRule.entries
            .filter { rule -> offenders.any { (_, use) -> use.rule == rule } }
            .joinToString("\n") { "  ${it.id}: ${it.advice}" }

        assertTrue(
            offenders.isEmpty(),
            "A flaky-test pattern without a reason. Use the alternative; if the " +
                "real thread or real time is the subject of the test, say so in place with " +
                "`// flaky-guard-allow(<rule>): <reason of $MIN_REASON_LENGTH+ characters>`:\n" + advice + "\n\n" +
                offenders.joinToString("\n") { (path, use) -> "${use.rule.id}  $path:${use.line}" },
        )
    }

    @Test
    fun `every allowance names a rule and gives a real reason`() {
        val bad: List<String> = scannedSources().flatMap { (path, text) ->
            badAllowancesIn(text).map { "$path:${it.line}: ${it.text}" }
        }

        assertEquals(
            emptyList(),
            bad,
            "flaky-guard-allow needs a rule id (${FlakyRule.entries.joinToString { it.id }}) and a reason of " +
                "$MIN_REASON_LENGTH+ characters that says why the real thread or real time is the subject of the " +
                "test. A reason that postpones the fix (not yet, TODO, for now, temporary, a workaround) is not one: " +
                "fix the test instead",
        )
    }

    // ---- the finder itself: positive and negative samples, so "found nothing" cannot pass ----

    private fun lines(rule: FlakyRule, source: String): List<Int> = usesIn(source).filter { it.rule == rule }.map { it.line }

    @Test
    fun `a sleep is found in code and not in a comment`() {
        assertEquals(listOf(1), lines(FlakyRule.THREAD_SLEEP, "fun a() { Thread.sleep(10) }"))
        assertEquals(listOf(1, 2), lines(FlakyRule.THREAD_SLEEP, "Thread.sleep(1)\nThread.sleep(2)"))
        assertEquals(emptyList(), lines(FlakyRule.THREAD_SLEEP, "// Thread.sleep(10)\n/* Thread.sleep(10) */"))
        assertEquals(emptyList(), lines(FlakyRule.THREAD_SLEEP, "fun sleep() = Unit\nval x = delay(5)"))
    }

    @Test
    fun `a real dispatcher is found and a test dispatcher is not`() {
        assertEquals(listOf(1), lines(FlakyRule.REAL_DISPATCHER, "withContext(Dispatchers.Default) { }"))
        assertEquals(listOf(1), lines(FlakyRule.REAL_DISPATCHER, "runBlocking(Dispatchers.IO) { }"))
        assertEquals(emptyList(), lines(FlakyRule.REAL_DISPATCHER, "// Dispatchers.IO\nStandardTestDispatcher()"))
        assertEquals(emptyList(), lines(FlakyRule.REAL_DISPATCHER, "val d = Dispatchers.Main\nval e = Dispatchers.Unconfined"))
        assertEquals(emptyList(), lines(FlakyRule.REAL_DISPATCHER, "val d = MyDispatchers.Default"))
        assertEquals(listOf(1), lines(FlakyRule.REAL_DISPATCHER, "val s = ApplicationCoroutineScope(DefaultAppDispatchers())"))
        assertEquals(emptyList(), lines(FlakyRule.REAL_DISPATCHER, "val s = TestAppDispatchers(scheduler)"))
    }

    @Test
    fun `a scope counts only in a file with no teardown`() {
        val built = "val scope = CoroutineScope(Job())\nval other = CoroutineScope(dispatcher)"

        assertEquals(listOf(1, 2), lines(FlakyRule.UNOWNED_SCOPE, built))
        assertEquals(emptyList(), lines(FlakyRule.UNOWNED_SCOPE, "$built\n@After fun tearDown() { scope.cancel() }"))
        assertEquals(emptyList(), lines(FlakyRule.UNOWNED_SCOPE, "$built\nscope.cancelAndJoin()"))
    }

    @Test
    fun `a cancel that only a comment or a string mentions is no teardown`() {
        assertEquals(listOf(1), lines(FlakyRule.UNOWNED_SCOPE, "val s = CoroutineScope(Job())\n// s.cancel()"))
        assertEquals(listOf(1), lines(FlakyRule.UNOWNED_SCOPE, "val s = CoroutineScope(Job())\nval t = \"s.cancel()\""))
    }

    @Test
    fun `a scope type that merely ends in CoroutineScope is not a scope construction`() {
        assertEquals(
            emptyList(),
            lines(FlakyRule.UNOWNED_SCOPE, "val s = ApplicationCoroutineScope(x)\nval t = TestCoroutineScope(y)"),
        )
    }

    @Test
    fun `a pattern inside a string literal is text and not a use`() {
        assertEquals(emptyList(), lines(FlakyRule.THREAD_SLEEP, "val sample = \"Thread.sleep(5)\""))
        assertEquals(emptyList(), lines(FlakyRule.THREAD_SLEEP, "val sample = \"\"\"\nThread.sleep(5)\nDispatchers.IO\n\"\"\""))
        assertEquals(emptyList(), lines(FlakyRule.REAL_DISPATCHER, "val sample = \"\"\"\nDispatchers.IO\n\"\"\""))
        assertEquals(emptyList(), lines(FlakyRule.UNOWNED_SCOPE, "val sample = \"CoroutineScope(Job())\""))
    }

    @Test
    fun `a use after a string, an escaped quote or a quote char literal is still found`() {
        assertEquals(listOf(1), lines(FlakyRule.THREAD_SLEEP, "val a = \"x\"; Thread.sleep(1)"))
        assertEquals(listOf(1), lines(FlakyRule.THREAD_SLEEP, "val a = \"say \\\"hi\\\"\"; Thread.sleep(1)"))
        assertEquals(listOf(1), lines(FlakyRule.THREAD_SLEEP, "val q = '\"'; Thread.sleep(1)"))
        assertEquals(listOf(1), lines(FlakyRule.REAL_DISPATCHER, "val t = \"\"\"a\"\"\"; val d = Dispatchers.IO"))
    }

    @Test
    fun `an unterminated string does not swallow the rest of the file`() {
        assertEquals(listOf(2), lines(FlakyRule.THREAD_SLEEP, "val broken = \"abc\nThread.sleep(1)"))
    }

    @Test
    fun `an allowance on the line or in the comment right above justifies a use`() {
        val reason = "two real threads race for one read, that race is the subject"

        assertTrue(usesIn("Thread.sleep(1) // flaky-guard-allow(thread-sleep): $reason").single().allowed)
        assertTrue(usesIn("// flaky-guard-allow(thread-sleep): $reason\nThread.sleep(1)").single().allowed)
        assertTrue(usesIn("// flaky-guard-allow(thread-sleep): $reason\n// more words\nThread.sleep(1)").single().allowed)
    }

    @Test
    fun `an allowance does not reach a use that it does not sit next to`() {
        val reason = "two real threads race for one read, that race is the subject"

        assertTrue(!usesIn("// flaky-guard-allow(thread-sleep): $reason\nval x = 1\nThread.sleep(1)").single().allowed)
        assertTrue(!usesIn("Thread.sleep(1)\n// flaky-guard-allow(thread-sleep): $reason").single().allowed)
    }

    @Test
    fun `an allowance is for its own rule and needs a real reason`() {
        val reason = "two real threads race for one read, that race is the subject"

        assertTrue(!usesIn("// flaky-guard-allow(real-dispatcher): $reason\nThread.sleep(1)").single().allowed)
        assertTrue(!usesIn("// flaky-guard-allow(thread-sleep): needed\nThread.sleep(1)").single().allowed)
        assertTrue(!usesIn("Thread.sleep(1) // flaky-guard-allow(thread-sleep):").single().allowed)
    }

    @Test
    fun `a reason that defers the fix is no reason`() {
        val deferrals = listOf(
            "not yet moved to virtual time, it runs on the real dispatcher",
            "TODO: use the scheduler once the helper exists",
            "temporary: the engine answers on a real thread",
            "temporarily on the real dispatcher while the test is rewritten",
            "a workaround for the engine answering on another thread",
            "for now it sleeps until the response has arrived",
            "to be converted to virtual time with the rest of the screen tests",
            "FIXME the dispatcher should come from the test",
        )

        deferrals.forEach { reason ->
            assertTrue(!usesIn("// flaky-guard-allow(thread-sleep): $reason\nThread.sleep(1)").single().allowed, reason)
            assertTrue(!usesIn("// flaky-guard-allow-file(thread-sleep): $reason\nThread.sleep(1)").single().allowed, reason)
            assertEquals(1, badAllowancesIn("// flaky-guard-allow(thread-sleep): $reason").size, reason)
            assertEquals(1, badAllowancesIn("// flaky-guard-allow-file(thread-sleep): $reason").size, reason)
        }
    }

    @Test
    fun `a reason that says why the real thread is the subject is accepted`() {
        val reasons = listOf(
            "the many-threads case races eight real producer threads against the consumer loop",
            "a blocked read ends only when a cancel from another thread closes the connection",
            "the cancel arrives later than the start on purpose: the order of two real threads is the subject",
            "the test waits until the watchdog thread has killed the hung call",
        )

        reasons.forEach { reason ->
            assertTrue(usesIn("// flaky-guard-allow(thread-sleep): $reason\nThread.sleep(1)").single().allowed, reason)
            assertEquals(0, badAllowancesIn("// flaky-guard-allow(thread-sleep): $reason").size, reason)
        }
    }

    @Test
    fun `a file allowance covers every use of its rule in the file and no other rule`() {
        val reason = "every test of the class stresses a lock with real threads"
        val source = "// flaky-guard-allow-file(real-dispatcher): $reason\n" +
            "val a = Dispatchers.IO\nval b = Dispatchers.Default\nThread.sleep(1)"
        val uses: List<Use> = usesIn(source)

        assertTrue(uses.filter { it.rule == FlakyRule.REAL_DISPATCHER }.all { it.allowed })
        assertTrue(uses.filter { it.rule == FlakyRule.THREAD_SLEEP }.none { it.allowed })
    }

    @Test
    fun `an allowance that names no rule or gives no reason is reported`() {
        assertEquals(1, badAllowancesIn("// flaky-guard-allow(thread-slep): a long enough reason is here").size)
        assertEquals(1, badAllowancesIn("// flaky-guard-allow(thread-sleep): short").size)
        assertEquals(1, badAllowancesIn("// flaky-guard-allow-file(unowned-scope):").size)
        assertEquals(
            0,
            badAllowancesIn("// flaky-guard-allow(thread-sleep): a long enough reason is here").size,
        )
    }

    private companion object {
        /** This module names the patterns in samples on purpose; its sources are the guard, not the thing guarded. */
        const val OWN_MODULE: String = "build-checks/"
    }
}
