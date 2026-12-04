package com.example.template.core.testutils

import com.example.template.core.testutils.coroutines.SuspendGate
import com.example.template.core.testutils.coroutines.runTestWithGates
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * Every test here that could hang is bounded from OUTSIDE by JUnit's `timeout` (it runs the test on a thread of its
 * own and fails it when it does not return), so a broken [runTestWithGates] shows as a failed test and never parks
 * the worker.
 */
class RunTestWithGatesTest {

    @org.junit.Test(timeout = 60_000)
    fun `a failing body with work parked uncancellably on a registered gate reports the failure instead of hanging`() {
        val gate = CompletableDeferred<Unit>()

        // This body is the trap: a plain runTest never reports the failure, it waits for the parked child for ever.
        val failure = assertFailsWith<AssertionError> {
            runTestWithGates(timeout = 10.seconds) { gates ->
                gates.register(gate)
                launch { withContext(NonCancellable) { gate.await() } }
                runCurrent()
                throw AssertionError("the assertion of the test failed")
            }
        }

        assertEquals("the assertion of the test failed", failure.message)
        assertTrue(gate.isCompleted, "the gate was opened")
    }

    @org.junit.Test(timeout = 60_000)
    fun `the gates are opened on the success path too`() {
        val completable = CompletableDeferred<Unit>()
        val suspendGate = SuspendGate()
        val flag = AtomicBoolean(false)

        runTestWithGates { gates ->
            gates.register(completable)
            gates.register(suspendGate)
            gates.onEnd { flag.set(true) }
        }

        assertTrue(completable.isCompleted)
        assertTrue(suspendGate.isOpen)
        assertTrue(flag.get())
    }

    @org.junit.Test(timeout = 60_000)
    fun `work that never finishes is a failure after the bound, not a hang`() {
        val started = System.nanoTime()

        assertFailsWith<Throwable> {
            runTestWithGates(timeout = 1.seconds) {
                CompletableDeferred<Unit>().await() // nobody ever completes it, and it is not registered
            }
        }

        assertTrue(System.nanoTime() - started < 30_000_000_000L, "the bound ended the test")
    }

    @org.junit.Test(timeout = 60_000)
    fun `an opener that throws does not leave the later gates closed and its failure is reported`() {
        val later = CompletableDeferred<Unit>()
        val laterFlag = AtomicBoolean(false)

        val failure = assertFailsWith<IllegalStateException> {
            runTestWithGates { gates ->
                gates.onEnd { error("the first opener failed") }
                gates.register(later)
                gates.onEnd { laterFlag.set(true) }
            }
        }

        assertEquals("the first opener failed", failure.message)
        assertTrue(later.isCompleted, "a gate registered after the failing opener stayed closed")
        assertTrue(laterFlag.get(), "an opener registered after the failing one never ran")
    }

    @org.junit.Test(timeout = 60_000)
    fun `a failing opener does not replace the failure of the body`() {
        val failure = assertFailsWith<AssertionError> {
            runTestWithGates { gates ->
                gates.onEnd { error("the opener failed") }
                throw AssertionError("the assertion of the test failed")
            }
        }

        assertEquals("the assertion of the test failed", failure.message)
        assertEquals("the opener failed", failure.suppressed.single().message)
    }

    @org.junit.Test(timeout = 60_000)
    fun `two failing openers report the first and attach the second`() {
        val failure = assertFailsWith<IllegalStateException> {
            runTestWithGates { gates ->
                gates.onEnd { error("opener one failed") }
                gates.onEnd { error("opener two failed") }
            }
        }

        assertEquals("opener one failed", failure.message)
        assertEquals("opener two failed", failure.suppressed.single().message)
    }

    /**
     * The incident of corrections round 3 in its exact shape: the BODY itself is parked uncancellably, so it never
     * reaches a `catch`; only the cancellation of the test (the time limit) can open the gate. The JUnit `timeout` is
     * the bound of this test's own: if the helper regresses, the test fails after 30 s instead of freezing the suite.
     */
    @org.junit.Test(timeout = 30_000)
    fun `a body parked uncancellably on a registered gate fails after the limit instead of hanging`() {
        val gate = CompletableDeferred<Unit>()
        val started = System.nanoTime()

        val failure = assertFailsWith<Throwable> {
            runTestWithGates(timeout = 1.seconds) { gates ->
                gates.register(gate)
                withContext(NonCancellable) { gate.await() }
            }
        }

        val tookMs: Long = (System.nanoTime() - started) / 1_000_000
        assertTrue(gate.isCompleted, "the gate was opened by the cancellation of the test")
        assertTrue(failure.message.orEmpty().isNotEmpty(), "the time limit is reported, not swallowed")
        // A regression is not caught here by a time (it hangs); the JUnit timeout above is the bound. This only
        // shows the failure came from the limit and not after some long wait.
        assertTrue(tookMs >= 900, "failed after $tookMs ms, before the 1 s limit")
    }

    @org.junit.Test(timeout = 30_000)
    fun `the openers run once when the body fails and the test is cancelled after it`() {
        val calls = java.util.concurrent.atomic.AtomicInteger(0)

        assertFailsWith<AssertionError> {
            runTestWithGates { gates ->
                gates.onEnd { calls.incrementAndGet() }
                throw AssertionError("body failed")
            }
        }

        assertEquals(1, calls.get(), "the opener ran once, not once per trigger")
    }
}
