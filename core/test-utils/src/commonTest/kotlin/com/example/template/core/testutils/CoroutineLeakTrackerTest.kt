package com.example.template.core.testutils

import com.example.template.core.testutils.coroutines.CoroutineLeakTracker
import com.example.template.core.testutils.coroutines.LeakedCoroutinesError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withContext

/**
 * Requirements of [CoroutineLeakTracker]: a coroutine still active when the test ends is reported by name and cancelled;
 * everything that is finished, cancelled, or not on a tracked dispatcher is not reported; the wrapped dispatcher still
 * schedules like the original. The launch site is not asserted here: Kotlin/Native stack traces do not promise
 * method names.
 */
class CoroutineLeakTrackerTest {

    private val tracker = CoroutineLeakTracker()

    @Test
    fun `a coroutine suspended forever is reported with its CoroutineName and the test source`() {
        val scope = CoroutineScope(tracker.wrap(UnconfinedTestDispatcher()) + CoroutineName("status-watcher"))
        scope.launch { awaitCancellation() }

        val error = assertFailsWith<LeakedCoroutinesError> { tracker.assertNoLeaks("SomeScreenTest") }

        val message: String = error.message.orEmpty()
        assertTrue("status-watcher" in message, message)
        assertTrue("SomeScreenTest" in message, message)
        assertTrue(message.startsWith("1 coroutine was still running"), message)
    }

    @Test
    fun `pending lists a cancelled coroutine until it has finished winding down while leaked does not`() {
        val gate = CompletableDeferred<Unit>()
        val job: Job = CoroutineScope(tracker.wrap(UnconfinedTestDispatcher())).launch {
            try {
                awaitCancellation()
            } finally {
                withContext(NonCancellable) { gate.await() }
            }
        }

        job.cancel()

        assertTrue(tracker.leaked().isEmpty(), "a cancelled coroutine is no leak")
        assertEquals(listOf(job), tracker.pending().map { it.job }, "but it has not finished yet")
        gate.complete(Unit)
        assertTrue(tracker.pending().isEmpty(), "finished: nothing left to wait for")
    }

    @Test
    fun `a coroutine without a name is reported by its kind`() {
        CoroutineScope(tracker.wrap(UnconfinedTestDispatcher())).launch { awaitCancellation() }

        val error = assertFailsWith<LeakedCoroutinesError> { tracker.assertNoLeaks("T") }

        assertTrue("StandaloneCoroutine" in error.message.orEmpty(), error.message)
    }

    @Test
    fun `leaked coroutines are cancelled after the report so they cannot fail a later test`() {
        val job: Job = CoroutineScope(tracker.wrap(UnconfinedTestDispatcher())).launch { awaitCancellation() }

        assertFailsWith<LeakedCoroutinesError> { tracker.assertNoLeaks("T") }

        assertTrue(job.isCancelled, "the leaked coroutine is cancelled")
        tracker.assertNoLeaks("T again")
    }

    @Test
    fun `a parent with a child is one leak and not two`() {
        val scope = CoroutineScope(tracker.wrap(UnconfinedTestDispatcher()))
        scope.launch { launch { awaitCancellation() } }

        val error = assertFailsWith<LeakedCoroutinesError> { tracker.assertNoLeaks("T") }

        assertTrue(error.message.orEmpty().startsWith("1 coroutine was"), error.message)
    }

    @Test
    fun `two independent leaks are both reported`() {
        val scope = CoroutineScope(tracker.wrap(UnconfinedTestDispatcher()) + SupervisorJob())
        scope.launch(CoroutineName("first")) { awaitCancellation() }
        scope.launch(CoroutineName("second")) { awaitCancellation() }

        val message: String = assertFailsWith<LeakedCoroutinesError> { tracker.assertNoLeaks("T") }.message.orEmpty()

        assertTrue(message.startsWith("2 coroutines were"), message)
        assertTrue("first" in message && "second" in message, message)
    }

    @Test
    fun `a coroutine that finished is not a leak`() {
        val finished = CompletableDeferred<Unit>()
        val job: Job = CoroutineScope(tracker.wrap(UnconfinedTestDispatcher())).launch { finished.await() }
        finished.complete(Unit)

        assertTrue(job.isCompleted)
        tracker.assertNoLeaks("T")
    }

    @Test
    fun `a coroutine the test cancelled is not a leak`() {
        val job: Job = CoroutineScope(tracker.wrap(UnconfinedTestDispatcher())).launch { awaitCancellation() }
        job.cancel()

        tracker.assertNoLeaks("T")
    }

    @Test
    fun `a scope cancelled by its owner leaves nothing behind`() {
        val scope = CoroutineScope(tracker.wrap(UnconfinedTestDispatcher()) + SupervisorJob())
        repeat(3) { scope.launch { awaitCancellation() } }

        scope.cancel()

        tracker.assertNoLeaks("T")
    }

    @Test
    fun `a coroutine on a dispatcher that was not wrapped is not tracked`() {
        val untracked: Job = CoroutineScope(UnconfinedTestDispatcher()).launch { awaitCancellation() }

        tracker.assertNoLeaks("T")

        untracked.cancel()
    }

    @Test
    fun `nothing launched means nothing to report`() {
        tracker.wrap(UnconfinedTestDispatcher())

        assertTrue(tracker.leaked().isEmpty())
        tracker.assertNoLeaks("T")
    }

    @Test
    fun `a queued coroutine that never ran is a leak until the test runs it`() {
        val scheduler = TestCoroutineScheduler()
        val scope = CoroutineScope(tracker.wrap(StandardTestDispatcher(scheduler)))
        var ran = false
        scope.launch { ran = true }

        assertFalse(ran, "a standard dispatcher queues the work")
        assertFailsWith<LeakedCoroutinesError> { tracker.assertNoLeaks("T") }
    }

    @Test
    fun `a queued coroutine the test advanced to completion is not a leak`() {
        val scheduler = TestCoroutineScheduler()
        val scope = CoroutineScope(tracker.wrap(StandardTestDispatcher(scheduler)))
        var ran = false
        scope.launch { ran = true }

        scheduler.runCurrent()

        assertTrue(ran)
        tracker.assertNoLeaks("T")
    }

    @Test
    fun `a wrapped standard dispatcher still follows virtual time`() {
        val scheduler = TestCoroutineScheduler()
        val scope = CoroutineScope(tracker.wrap(StandardTestDispatcher(scheduler)))
        val order = mutableListOf<String>()
        scope.launch {
            order += "start"
            delay(100)
            order += "after delay"
        }

        scheduler.runCurrent()
        assertEquals(listOf("start"), order)
        scheduler.advanceTimeBy(99)
        scheduler.runCurrent()
        assertEquals(listOf("start"), order, "one tick before the delay ends")
        scheduler.advanceTimeBy(1)
        scheduler.runCurrent()

        assertEquals(listOf("start", "after delay"), order)
        tracker.assertNoLeaks("T")
    }

    @Test
    fun `a wrapped unconfined dispatcher still runs eagerly`() {
        val scope = CoroutineScope(tracker.wrap(UnconfinedTestDispatcher()))
        var ran = false

        scope.launch { ran = true }

        assertTrue(ran, "no scheduler step was needed")
    }

    @Test
    fun `app dispatchers built on a tracker report the scope work left running`() {
        val scheduler = TestCoroutineScheduler()
        val dispatchers = trackedAppDispatchers(tracker, scheduler)
        val appScope = CoroutineScope(SupervisorJob() + dispatchers.io)
        appScope.launch(CoroutineName("outbox-drain")) { awaitCancellation() }

        val error = assertFailsWith<LeakedCoroutinesError> { tracker.assertNoLeaks("T") }
        assertTrue("outbox-drain" in error.message.orEmpty(), error.message)
    }

    @Test
    fun `app dispatchers built on a tracker report nothing once the owner cancels the scope`() {
        val scheduler = TestCoroutineScheduler()
        val dispatchers = trackedAppDispatchers(tracker, scheduler)
        val appScope = CoroutineScope(SupervisorJob() + dispatchers.main)
        appScope.launch { awaitCancellation() }

        appScope.cancel()

        tracker.assertNoLeaks("T")
    }
}
