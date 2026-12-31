package com.example.template.core.testutils.coroutines

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The gates one test holds closed, to be opened whatever happens to the test.
 *
 * Register every gate the code under test can end up parked on ([register]); [runTestWithGates] opens all of
 * them when the body ends, normally or with a failure, and when the test is cancelled (the time limit).
 */
class TestGates {

    private val openers: MutableList<() -> Unit> = mutableListOf()

    /** Completed by the first [openAll]: the openers run once, whichever of the several triggers comes first. */
    private val opened: CompletableDeferred<Unit> = CompletableDeferred()

    /** Registers [gate]; it is completed when the test ends. Returns it, so declaring and registering is one step. */
    fun <G : CompletableDeferred<Unit>> register(gate: G): G {
        openers += { gate.complete(Unit) }
        return gate
    }

    /** Registers a [SuspendGate]; it is opened when the test ends. */
    fun register(gate: SuspendGate): SuspendGate {
        openers += { gate.open() }
        return gate
    }

    /** Registers any other way of letting parked work go (a latch, a flag); [open] runs when the test ends. */
    fun onEnd(open: () -> Unit) {
        openers += open
    }

    /**
     * Runs every opener, also after one has thrown (a gate left closed would park its work until the test's own bound),
     * and rethrows the first failure once all have run; the later failures are attached to it as suppressed.
     * Runs at most once per [TestGates]: the end of the body and the cancellation of the test both call it.
     */
    internal fun openAll() {
        if (!opened.complete(Unit)) return // already done by another trigger
        var failure: Throwable? = null
        for (open: () -> Unit in openers) {
            try {
                open()
            } catch (e: Throwable) {
                val first: Throwable? = failure
                if (first == null) failure = e else first.addSuppressed(e)
            }
        }
        failure?.let { throw it }
    }
}

/**
 * [runTest] for a test that parks code under test on gates, which FAILS where a plain `runTest` hangs.
 *
 * The trap: code that waits uncancellably on a gate (`withContext(NonCancellable) { gate.await() }`, which
 * is what a native call or a model load looks like to the code around it) cannot be cancelled by `runTest`. If an
 * assertion in the body fails before the test opens that gate, `runTest` cancels the body's children and waits
 * for them for ever: the failure is never reported, the test worker stays parked, and on a shared build machine
 * so does the Gradle queue behind it. A test that goes red at all, which is exactly when a hang is worst, must
 * not hang.
 *
 * Every registered gate is opened on each of three triggers, the first one to happen:
 *  - the body returns;
 *  - the body throws (its failure is the one reported; a failing opener is attached to it, never replaces it);
 *  - the test is CANCELLED, which is what the real-clock [timeout] does: `runTest` cancels the test and then waits
 *    for it to end, so a body parked uncancellably (a `stop()` that joins its workers inside `NonCancellable`) never
 *    reaches a `catch` or `finally` of its own. The gates are therefore opened from the cancellation of the test job
 *    itself, wherever the body is parked, and the parked work can end; `runTest` then reports the time limit as its
 *    standard failure instead of waiting for ever.
 *
 * What still hangs: work parked uncancellably on something that is NOT registered here. Nothing inside the test
 * can free it, so only a bound from outside (a JUnit `timeout`, the watchdog around the Gradle run) catches it.
 *
 * On the success path the parked work is released too, silently: a test that leaves work waiting on a gate it never
 * opened passes here, where a plain `runTest` would have exposed it as a timeout. Assert on the state that matters.
 */
@OptIn(InternalCoroutinesApi::class)
fun runTestWithGates(
    timeout: Duration = 20.seconds,
    body: suspend TestScope.(gates: TestGates) -> Unit,
): TestResult = runTest(timeout = timeout) {
    val gates = TestGates()
    // `onCancelling`: fires as the job starts to cancel, not when it has completed (it never would while the body is
    // parked). It runs on the thread that cancels, so it must not throw.
    coroutineContext.job.invokeOnCompletion(onCancelling = true) {
        val _: Result<Unit> = runCatching { gates.openAll() }
    }
    try {
        body(gates)
    } catch (e: Throwable) {
        // The body's own failure is the one to report; a failed opener must not replace it.
        try {
            gates.openAll()
        } catch (opening: Throwable) {
            e.addSuppressed(opening)
        }
        throw e
    }
    gates.openAll()
}
