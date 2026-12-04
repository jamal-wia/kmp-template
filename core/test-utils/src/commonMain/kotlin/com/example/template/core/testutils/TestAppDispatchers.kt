package com.example.template.core.testutils

import com.example.template.core.coroutines.AppDispatchers
import com.example.template.core.testutils.coroutines.CoroutineLeakTracker
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher

/**
 * All three dispatchers collapse onto one [UnconfinedTestDispatcher], so a test runs deterministically.
 *
 * Inside `runTest`, pass its `testScheduler`: `advanceUntilIdle()`, `runCurrent()` and `advanceTimeBy()` move only that
 * scheduler, so work dispatched on any other one is silently left behind.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TestAppDispatchers(
    scheduler: TestCoroutineScheduler = TestCoroutineScheduler(),
) : AppDispatchers {
    val testDispatcher: CoroutineDispatcher = UnconfinedTestDispatcher(scheduler)
    override val io: CoroutineDispatcher = testDispatcher
    override val main: CoroutineDispatcher = testDispatcher
    override val default: CoroutineDispatcher = testDispatcher

    companion object {
        /**
         * Dispatchers on a scheduler of their own that nothing advances: work runs eagerly until it waits
         * on virtual time (a `delay`, a `withTimeout`), and from there it never resumes. Only for code whose
         * work on these dispatchers never waits on virtual time — typically tests outside `runTest`, or a
         * fixture built before `testScheduler` exists. Deliberately a named call rather than the default
         * argument, so a detached scheduler is always a visible choice in a `runTest`.
         */
        fun detached(): TestAppDispatchers = TestAppDispatchers(TestCoroutineScheduler())
    }
}

/**
 * [AppDispatchers] whose three slots are all a **queued** dispatcher on [scheduler] — nothing runs
 * until the test advances it.
 *
 * The counterpart of [TestAppDispatchers], which is eager. Eagerness is the right default, but it also hides ordering
 * bugs: work that a real dispatcher would have queued runs inline, so a test can pass because the launch happened to
 * complete before the assertion rather than because the code orders it correctly. Reach for this when the ordering
 * *is* the subject.
 *
 * Pass `runTest`'s own `testScheduler` unless the test deliberately wants a scheduler `advanceUntilIdle()`
 * does not reach; a scheduler of its own is a different test, not a tidier one.
 */
fun queuedAppDispatchers(scheduler: TestCoroutineScheduler): AppDispatchers =
    appDispatchersOf(StandardTestDispatcher(scheduler))

/**
 * [AppDispatchers] like [TestAppDispatchers] (eager, on [scheduler]) whose coroutines are noted by [tracker], so a test
 * can fail on work it left running in a scope built on them, an `ApplicationScope` for one:
 *
 * ```
 * val tracker = CoroutineLeakTracker()
 * val scope = ApplicationScope(trackedAppDispatchers(tracker, testScheduler))
 * // ... the test ...
 * scope.cancel()                      // the owner stops what it started
 * tracker.assertNoLeaks("MyTest")     // and nothing is left
 * ```
 *
 * The dispatcher inside is wrapped, so it is not a `TestDispatcher`: a `runTest` context cannot be taken from it.
 */
fun trackedAppDispatchers(tracker: CoroutineLeakTracker, scheduler: TestCoroutineScheduler): AppDispatchers =
    appDispatchersOf(tracker.wrap(UnconfinedTestDispatcher(scheduler)))

/**
 * [AppDispatchers] whose `io`, `main` and `default` are all [dispatcher].
 *
 * For the tests that hand the system under test one dispatcher of their own choosing — an
 * `UnconfinedTestDispatcher` with a name, a `StandardTestDispatcher`, or a real one in a test that
 * genuinely needs real threads. Replaces the anonymous `object : AppDispatchers { … }` that otherwise
 * appears at every such site.
 */
fun appDispatchersOf(dispatcher: CoroutineDispatcher): AppDispatchers = SingleAppDispatchers(dispatcher)

private class SingleAppDispatchers(dispatcher: CoroutineDispatcher) : AppDispatchers {
    override val io: CoroutineDispatcher = dispatcher
    override val main: CoroutineDispatcher = dispatcher
    override val default: CoroutineDispatcher = dispatcher
}
