package com.example.template.core.testutils

import com.example.template.core.testutils.coroutines.CoroutineLeakTracker
import com.example.template.core.testutils.coroutines.LeakedCoroutine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * `Dispatchers.setMain` / `resetMain` for a test class that drives real components (Decompose components
 * whose `coroutineScope()` runs on `Dispatchers.Main.immediate`) — and the guarantee that no coroutine of
 * the test outlives it.
 *
 * ## Why this exists
 *
 * A bare `setMain(UnconfinedTestDispatcher())` / `resetMain()` pair only protects the test body. Whatever the
 * component still has in flight when `resetMain()` runs — a request on the Ktor `MockEngine`, which finishes
 * on an IO thread and then resumes the coroutine through `Dispatchers.Main` — reads `Dispatchers.Main` while
 * the next test's `setMain` is (or after `resetMain` already was) rewriting it. The result is one of
 * `Dispatchers.Main is used concurrently with setting it`, `Dispatchers.Main was accessed when the platform
 * dispatcher was absent`, or — because kotlinx-coroutines-test parks every exception nobody handled and
 * throws it at the start of the NEXT `runTest` — `UncaughtExceptionsBeforeTest` in some unrelated test class
 * that happens to run next in the same JVM. The victim is random; the culprit is the test that leaked.
 *
 * ## What it does
 *
 * - [install] sets the Main dispatcher to an [UnconfinedTestDispatcher] (or the dispatcher it is given) wrapped by a
 *   [CoroutineLeakTracker], so that every coroutine dispatched through Main is recorded together with the code that
 *   launched it (virtual time and the shared [TestCoroutineScheduler] work exactly as with the bare dispatcher).
 * - [release] — call it LAST in the teardown, after the components' lifecycle was destroyed — waits for
 *   every recorded job to finish, and only then `resetMain()`. A job that does not finish (a component
 *   whose lifecycle was never destroyed keeps its scope alive) fails THE LEAKING TEST with the coroutine
 *   named, instead of a random later one. Uncaught exceptions that reached the global handler during the
 *   test are surfaced here too, in the test that produced them.
 * - [releaseAfter] is the teardown to write — `releaseAfter({ lifecycle.destroyFromAnyState() }, { stopKoin() })`
 *   runs every step even when one throws, and [release] last.
 *
 * Neither step touches what a test asserts; they only make the test's own coroutines end inside the test.
 *
 * Limits, on purpose: only coroutines that reach Main's `isDispatchNeeded` are recorded (a
 * `CoroutineStart.UNDISPATCHED` coroutine is recorded once it first suspends and resumes); the set is taken once when
 * [release] starts. The dispatcher is not a `TestDispatcher`, so a `runTest {}` inside a guarded test does not share
 * a scheduler with Main — pass the scheduler to [install] when the test advances virtual time.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherGuard {

    private var tracker: CoroutineLeakTracker = CoroutineLeakTracker()
    private var installed: Boolean = false

    /**
     * Makes Main an unconfined test dispatcher (on [scheduler], when the test advances virtual time itself), or
     * [dispatcher] when the test brings its own: it must be a `Delay`, as every main dispatcher is, and when it is
     * given, [scheduler] is not used. `MainDispatcherRule` passes the main looper's handler dispatcher.
     */
    fun install(scheduler: TestCoroutineScheduler? = null, dispatcher: CoroutineDispatcher? = null) {
        check(!installed) { "MainDispatcherGuard.install() called twice without release()" }
        // kotlinx-coroutines-test parks unhandled coroutine exceptions only after its first runTest of the JVM; before
        // that they are merely printed. Starting it here makes release() see everything, and blames a leftover of an
        // EARLIER test for what it is instead of this one.
        reportUncaughtExceptions()?.let { leftover: Throwable -> throw leftover }
        installed = true
        tracker = CoroutineLeakTracker()
        val delegate: CoroutineDispatcher = dispatcher
            ?: if (scheduler == null) UnconfinedTestDispatcher() else UnconfinedTestDispatcher(scheduler)
        Dispatchers.setMain(tracker.wrapMain(delegate))
    }

    /**
     * Waits (up to [timeout]) for every coroutine that was dispatched through Main to finish, reports any
     * uncaught coroutine exception, and resets Main — the reset happens even when a check fails.
     *
     * Destroy the components' lifecycle BEFORE calling this: a scope that is still alive never finishes.
     */
    fun release(timeout: Duration = DEFAULT_TIMEOUT) {
        check(installed) { "MainDispatcherGuard.release() called without install()" }
        installed = false
        val problems: MutableList<Throwable> = mutableListOf()
        try {
            val stillRunning: List<String> = awaitRecordedJobs(timeout)
            if (stillRunning.isNotEmpty()) {
                problems += IllegalStateException(
                    "${stillRunning.size} coroutine(s) dispatched through Dispatchers.Main are still running " +
                        "$timeout after the test ended — a component whose lifecycle was not " +
                        "destroyed (essenty's destroy() does nothing from INITIALIZED) or a scope that was " +
                        "never cancelled. They would touch Dispatchers.Main after resetMain() and fail a " +
                        "later test: ${stillRunning.joinToString(separator = "\n", prefix = "\n", postfix = "")}",
                )
            }
            // Also when the check above failed: the leaked coroutines' exceptions belong to this test, not the next.
            reportUncaughtExceptions()?.let { problems += it }
        } finally {
            Dispatchers.resetMain()
            tracker = CoroutineLeakTracker()
        }
        problems.firstOrNull()?.let { first: Throwable ->
            problems.drop(1).forEach(first::addSuppressed)
            throw first
        }
    }

    /**
     * The whole teardown of a guarded test: runs every step of [teardown] in order — each one even when an earlier
     * one threw — and then [release], always.
     *
     * A plain `destroy(); stopKoin(); release()` stops at the first step that throws: Koin stays started, so every
     * later test of the JVM fails in its own `startKoin` and hides what failed here, and Main is never reset nor the
     * test's coroutines joined — the leak [release] exists to catch goes unreported. The first failure is thrown;
     * every later one, [release]'s own report included, is attached to it as suppressed.
     */
    fun releaseAfter(vararg teardown: () -> Unit, timeout: Duration = DEFAULT_TIMEOUT) {
        val steps: List<() -> Unit> = teardown.asList() + listOf { release(timeout) }
        val failures: List<Throwable> = steps.mapNotNull { step: () -> Unit -> runTeardownStep(step) }
        failures.firstOrNull()?.let { first: Throwable ->
            failures.drop(1).forEach(first::addSuppressed)
            throw first
        }
    }

    /** A teardown step's failure, or null — caught so that the steps after it still run. */
    private fun runTeardownStep(step: () -> Unit): Throwable? = try {
        step()
        null
    } catch (e: Throwable) {
        e
    }

    /**
     * Joins every recorded job. Returns the description of those still alive after [timeout] — and cancels them (while
     * Main is still installed), so that the leak fails this test only and does not spill an exception into the next.
     */
    private fun awaitRecordedJobs(timeout: Duration): List<String> {
        val jobs: List<LeakedCoroutine> = tracker.pending()
        // Not runTest: it would throw the exceptions parked by OTHER tests here, before this test's own are known.
        // Real time on purpose: the jobs finish on real IO threads, so the timeout must not be virtual.
        runBlocking { withTimeoutOrNull(timeout) { jobs.map { it.job }.joinAll() } }
        // isCompleted, not isActive: a cancelled job that is still winding down is exactly the leak.
        val live: List<LeakedCoroutine> = jobs.filter { !it.job.isCompleted }
        val description: List<String> = live.map { "${it.job} (${it.label}), launched at\n${it.launchedAt}" }
        if (live.isNotEmpty()) {
            live.forEach { it.job.cancel() }
            runBlocking { withTimeoutOrNull(CLEANUP_TIMEOUT) { live.map { it.job }.joinAll() } }
        }
        return description
    }

    /**
     * kotlinx-coroutines-test keeps an exception no coroutine handled until the next `runTest` starts, and throws
     * `UncaughtExceptionsBeforeTest` there. An empty `runTest` right here moves that report into the test that
     * caused the exception.
     */
    private fun reportUncaughtExceptions(): Throwable? = try {
        runTest { }
        null
    } catch (e: Throwable) {
        IllegalStateException(
            "a coroutine threw an exception nobody handled (during this test, or an earlier test of this JVM left " +
                "one behind); kotlinx-coroutines-test would have reported it in whichever test runs next",
            e,
        )
    }

    private companion object {
        val DEFAULT_TIMEOUT: Duration = 10.seconds
        val CLEANUP_TIMEOUT: Duration = 5.seconds
    }
}
