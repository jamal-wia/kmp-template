package com.example.template.core.testutils.coroutines

// flaky-guard-allow-file(thread-sleep): a bounded join of real work polls with a one-millisecond sleep

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestDispatcher
import kotlin.coroutines.ContinuationInterceptor
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Cancels this scope and WAITS until every coroutine started in it has ended, failing if one has not within [timeout].
 *
 * For a test teardown that closes something those coroutines use (an in-memory Room database, a file, a socket).
 * `scope.cancel()` only asks: a coroutine that is inside a database call, or has one queued on the database's own
 * executor, goes on after it returns, so the `db.close()` on the next line can overtake it and the call fails with
 * "connection is closed" on a worker thread. Nobody catches that, so it is reported as an uncaught exception against
 * whichever test runs next on the same fork: a failure that moves from run to run and points at the wrong class.
 *
 * Joining the children (not the scope's own job, which a `SupervisorJob` never completes) makes the order the code
 * under test assumes true: nothing is using the resource when it is closed.
 *
 * **A scope on a test dispatcher** (`StandardTestDispatcher`, `UnconfinedTestDispatcher`) is handled: a child that was
 * cancelled while suspended on it ends only when the scheduler runs, so the wait runs the scheduler's current tasks
 * on every turn. Without that the wait would sit out all of [timeout] and then fail in the teardown.
 *
 * To close something afterwards use [closeAfterJoin], which closes even when this wait fails.
 *
 * **Not on the Robolectric main thread, for a child that must end on `Dispatchers.Main`.** The wait sleeps the
 * calling thread and does not pump its message queue. In a Robolectric `@After` that thread IS the main looper
 * thread, so a cancelled child that has to resume on `Dispatchers.Main` to complete (a `withContext(Main)` in its
 * cleanup, a scope created on Main) can never run, and the call fails with the timeout after [timeout]. A child
 * on `Dispatchers.Default`, `IO`, `Unconfined` or a test dispatcher is not affected. Not pumped here because this
 * source set also compiles for hosts without a looper; give such a scope a dispatcher of its own in the test.
 *
 * What it cannot see: the scheduler is taken from the scope's own dispatcher, so a scope on `Dispatchers.Main` (with
 * `Dispatchers.setMain(StandardTestDispatcher)`) or on a wrapper around a test dispatcher is not recognised, its
 * cancelled children never get to run, and the wait ends in the timeout failure. It waits for the children that
 * exist when it is called: a child started later by a surviving child, or a detached `Job()`, is not awaited. A
 * child whose cleanup needs virtual time (a `delay` in `NonCancellable`) cannot end either, because only the current
 * tasks are run, not the clock advanced.
 */
fun CoroutineScope.cancelAndJoinChildren(timeout: Duration = 10.seconds) {
    cancelAndJoinChildrenUntil(TimeSource.Monotonic.markNow() + timeout, timeout)
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun CoroutineScope.cancelAndJoinChildrenUntil(
    deadline: TimeSource.Monotonic.ValueTimeMark,
    timeout: Duration,
) {
    val parent: Job = coroutineContext[Job] ?: return
    parent.cancel()
    val scheduler: TestCoroutineScheduler? = (coroutineContext[ContinuationInterceptor] as? TestDispatcher)?.scheduler
    val children: List<Job> = parent.children.toList()
    while (!children.all { child: Job -> child.isCompleted }) {
        if (deadline.hasPassedNow()) {
            throw AssertionError("timed out after $timeout waiting for the scope's coroutines to end after cancel")
        }
        scheduler?.runCurrent()
        Thread.sleep(1)
    }
}

/**
 * The teardown of a test that owns [scopes] and something they use: cancels and joins every scope
 * ([cancelAndJoinChildren]), then runs [close], and runs [close] whatever the joins did.
 *
 * A join that fails (a coroutine stuck past [timeout]) must not skip the cleanup behind it, or the open database
 * and its executor threads leak into the next test of the fork and fail it for a reason that points at the wrong
 * class. Every scope is joined even when an earlier one failed; the first failure is rethrown after [close] has run,
 * with a failure of [close] itself attached to it as suppressed. A `null` scope is skipped.
 *
 * Same limit as [cancelAndJoinChildren] for a scope whose children must end on the Robolectric main thread while
 * the teardown runs on it.
 *
 * [timeout] is the bound for the WHOLE call, not for each scope: two stuck scopes cost [timeout] together, not twice
 * it (the code this replaced shared one bound as well).
 */
fun closeAfterJoin(
    vararg scopes: CoroutineScope?,
    timeout: Duration = 10.seconds,
    close: () -> Unit,
) {
    var failure: Throwable? = null
    val deadline: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow() + timeout
    for (scope: CoroutineScope? in scopes) {
        try {
            scope?.cancelAndJoinChildrenUntil(deadline, timeout)
        } catch (e: Throwable) {
            failure = failure ?: e
        }
    }
    try {
        close()
    } catch (e: Throwable) {
        val first: Throwable? = failure
        if (first == null) failure = e else first.addSuppressed(e)
    }
    failure?.let { throw it }
}
