package com.example.template.core.testutils

// flaky-guard-allow-file(real-dispatcher): it tests the teardown helper against a scope on a real dispatcher, which the helper exists to stop

import com.example.template.core.testutils.coroutines.cancelAndJoinChildren
import com.example.template.core.testutils.coroutines.closeAfterJoin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.withContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Every test is bounded from OUTSIDE by JUnit's `timeout`, so a broken helper is a failed test and not a parked worker. */
class ScopeTeardownTest {

    /** A scope with one child that is past its cancellation point until [release] is called. */
    private class Stuck {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val release = CountDownLatch(1)

        init {
            val inside = CountDownLatch(1)
            scope.launch { withContext(NonCancellable) { inside.countDown(); release.await() } }
            inside.await()
        }
    }

    @org.junit.Test(timeout = 60_000)
    fun `work that is past its cancellation point has ended when the call returns`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val inside = CountDownLatch(1)
        val finished = AtomicBoolean(false)
        scope.launch {
            // Like a database call already running on its executor: cancel cannot stop it, only wait for it.
            withContext(NonCancellable) {
                inside.countDown()
                delay(300.milliseconds)
                finished.set(true)
            }
        }
        inside.await()

        scope.cancelAndJoinChildren()

        assertTrue(finished.get(), "the call returned while the work was still running")
    }

    @org.junit.Test(timeout = 60_000)
    fun `a scope with nothing running returns at once and is cancelled`() {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(TestCoroutineScheduler()))

        scope.cancelAndJoinChildren()

        val child = scope.launch { }
        assertTrue(child.isCancelled, "a cancelled scope accepts no new work")
    }

    @org.junit.Test(timeout = 60_000)
    fun `work that never ends fails the call naming the wait instead of hanging`() {
        val stuck = Stuck()

        try {
            val failure = assertFailsWith<AssertionError> { stuck.scope.cancelAndJoinChildren(timeout = 300.milliseconds) }
            assertTrue(failure.message.orEmpty().contains("timed out"), failure.message)
        } finally {
            stuck.release.countDown()
        }
    }

    @org.junit.Test(timeout = 60_000)
    fun `a child suspended in delay on a test dispatcher is joined without sitting out the timeout`() {
        val scheduler = TestCoroutineScheduler()
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(scheduler))
        val child = scope.launch { delay(1_000_000) }
        scheduler.runCurrent() // the child is now parked in its delay; only the scheduler can resume it after a cancel
        val started = System.nanoTime()

        scope.cancelAndJoinChildren(timeout = 30.seconds)

        val tookMs: Long = (System.nanoTime() - started) / 1_000_000
        assertTrue(child.isCancelled, "the child is cancelled")
        assertTrue(tookMs < 5_000, "the join waited $tookMs ms: it did not run the scheduler")
    }

    @org.junit.Test(timeout = 60_000)
    fun `closeAfterJoin closes after the scopes have ended`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val inside = CountDownLatch(1)
        val finished = AtomicBoolean(false)
        scope.launch { withContext(NonCancellable) { inside.countDown(); delay(200.milliseconds); finished.set(true) } }
        inside.await()
        var finishedWhenClosed = false

        closeAfterJoin(scope) { finishedWhenClosed = finished.get() }

        assertTrue(finishedWhenClosed, "the resource was closed while the scope's work still ran")
    }

    @org.junit.Test(timeout = 60_000)
    fun `closeAfterJoin still closes when a join fails and reports that failure`() {
        val stuck = Stuck()
        var closed = false

        try {
            val failure = assertFailsWith<AssertionError> {
                closeAfterJoin(stuck.scope, timeout = 300.milliseconds) { closed = true }
            }
            assertTrue(failure.message.orEmpty().contains("timed out"), failure.message)
        } finally {
            stuck.release.countDown()
        }

        assertTrue(closed, "the cleanup was skipped because the join failed")
    }

    @org.junit.Test(timeout = 60_000)
    fun `closeAfterJoin joins every scope even when the first one fails`() {
        val stuck = Stuck()
        val healthy = CoroutineScope(SupervisorJob() + StandardTestDispatcher(TestCoroutineScheduler()))
        val child = healthy.launch { delay(1_000_000) }

        try {
            assertFailsWith<AssertionError> { closeAfterJoin(stuck.scope, healthy, timeout = 300.milliseconds) { } }
        } finally {
            stuck.release.countDown()
        }

        assertTrue(child.isCancelled, "the second scope was left running")
    }

    @org.junit.Test(timeout = 60_000)
    fun `closeAfterJoin attaches a failing close to the join failure and skips null scopes`() {
        val stuck = Stuck()

        try {
            val failure = assertFailsWith<AssertionError> {
                closeAfterJoin(null, stuck.scope, timeout = 300.milliseconds) { error("close failed") }
            }
            assertEquals("close failed", failure.suppressed.single().message)
        } finally {
            stuck.release.countDown()
        }
    }

    @org.junit.Test(timeout = 60_000)
    fun `a child suspended in delay on an unconfined test dispatcher is joined`() {
        val scheduler = TestCoroutineScheduler()
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(scheduler))
        val child = scope.launch { delay(1_000_000) }
        val started = System.nanoTime()

        scope.cancelAndJoinChildren(timeout = 30.seconds)

        val tookMs: Long = (System.nanoTime() - started) / 1_000_000
        assertTrue(child.isCancelled, "the child is cancelled")
        assertTrue(tookMs < 5_000, "the join waited $tookMs ms")
    }

    @org.junit.Test(timeout = 60_000)
    fun `a child that never ends on a test scheduler times out instead of looping for ever`() {
        val scheduler = TestCoroutineScheduler()
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(scheduler))
        // Cleanup that needs virtual time: only the current tasks are run, the clock is not advanced.
        scope.launch { withContext(NonCancellable) { delay(1_000_000) } }
        scheduler.runCurrent()

        val failure = assertFailsWith<AssertionError> { scope.cancelAndJoinChildren(timeout = 300.milliseconds) }

        assertTrue(failure.message.orEmpty().contains("timed out"), failure.message)
    }

    @org.junit.Test(timeout = 60_000)
    fun `closeAfterJoin reports the failure of close when the joins went well`() {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(TestCoroutineScheduler()))
        val boom = IllegalStateException("close failed")

        val failure = assertFailsWith<IllegalStateException> { closeAfterJoin(scope) { throw boom } }

        assertSame(boom, failure)
    }

    @org.junit.Test(timeout = 60_000)
    fun `closeAfterJoin keeps the first join failure when a second scope fails too`() {
        val one = Stuck()
        val two = Stuck()

        try {
            val failure = assertFailsWith<AssertionError> {
                closeAfterJoin(one.scope, two.scope, timeout = 300.milliseconds) { }
            }
            assertTrue(failure.message.orEmpty().contains("timed out"), failure.message)
            assertTrue(failure.suppressed.isEmpty(), "the second join failure was attached or replaced the first")
        } finally {
            one.release.countDown()
            two.release.countDown()
        }
    }

    @org.junit.Test(timeout = 60_000)
    fun `closeAfterJoin uses one deadline for all the scopes`() {
        val one = Stuck()
        val two = Stuck()
        val started = System.nanoTime()

        try {
            assertFailsWith<AssertionError> {
                closeAfterJoin(one.scope, two.scope, timeout = 2.seconds) { }
            }
            val tookMs: Long = (System.nanoTime() - started) / 1_000_000
            assertTrue(tookMs >= 1_900, "gave up after $tookMs ms, before the bound")
            // One deadline each would take 4 s; the margin to 3.5 s is large, and a regression to it is not noise.
            assertTrue(tookMs < 3_500, "two stuck scopes took $tookMs ms: each got its own 2 s")
        } finally {
            one.release.countDown()
            two.release.countDown()
        }
    }
}
