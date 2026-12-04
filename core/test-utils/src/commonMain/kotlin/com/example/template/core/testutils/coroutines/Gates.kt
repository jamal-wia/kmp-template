package com.example.template.core.testutils.coroutines

import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/**
 * A suspension point a test can see a coroutine reach, and choose when to let it leave.
 *
 * The two questions a test asks about work in flight — "has it started yet?" and "what happens if
 * something else occurs while it is still running?" — both need the work to stop somewhere
 * observable. A `delay` cannot answer either: virtual time skips it, real time makes the test slow
 * and racy.
 *
 * ```
 * val gate = SuspendGate()
 * val job = launch { repository.refresh { gate.pass() } }
 * gate.awaitEntered()          // the refresh is definitely inside
 * component.onLeaveScreen()    // …and now the thing under test happens
 * gate.open()                  // let it finish, and see where its result lands
 * ```
 *
 * [pass] may be called more than once; every caller waits for the same [open].
 */
class SuspendGate {

    private val entered: CompletableDeferred<Unit> = CompletableDeferred()
    private val released: CompletableDeferred<Unit> = CompletableDeferred()

    /** `true` once at least one coroutine has reached [pass]. */
    val isEntered: Boolean get() = entered.isCompleted

    /** `true` once [open] has been called. */
    val isOpen: Boolean get() = released.isCompleted

    /** Called by the code under test: announces arrival, then waits for [open]. */
    suspend fun pass() {
        entered.complete(Unit)
        released.await()
    }

    /** Suspends until some coroutine has reached [pass]. Returns immediately if one already has. */
    suspend fun awaitEntered() {
        entered.await()
    }

    /** Lets every waiting [pass] return. Idempotent. */
    fun open() {
        released.complete(Unit)
    }
}

/**
 * Evidence that work started on behalf of state that has since died actually stopped.
 *
 * The project's rule is that whatever dies on screen must die under the hood, and the honest check is
 * not "the button is gone" but "the work stopped and cannot land its result on the new state". This
 * records which of the three ends a tracked block reached, so a test can assert the one it means
 * instead of inferring it from a side effect that a leak would also produce.
 *
 * ```
 * val probe = CancellationProbe()
 * val job = launch { probe.track { recorder.record() } }
 * component.onDestroy()
 * job.join()
 * assertEquals(1, probe.started)
 * assertEquals(1, probe.cancelled)
 * assertEquals(0, probe.completed, "a cancelled recording must not publish a result")
 * ```
 *
 * Safe to share across threads, and safe inside a coroutine that is already cancelled — which is the
 * only situation this class is ever used in. The counters are atomics rather than guarded by a
 * `Mutex` for exactly that reason: `Mutex.lock()` suspends under contention, and a suspension point
 * in an already-cancelled coroutine throws instead of resuming. The cancellation counter — the whole
 * point of the class — would then be the one write that never happens, and only under concurrency,
 * where the single-threaded tests still pass because an uncontended lock never suspends.
 */
@OptIn(ExperimentalAtomicApi::class)
class CancellationProbe {

    private val startedCount: AtomicInt = AtomicInt(0)
    private val completedCount: AtomicInt = AtomicInt(0)
    private val cancelledCount: AtomicInt = AtomicInt(0)
    private val failedCount: AtomicInt = AtomicInt(0)

    /** How many times [track] was entered. */
    val started: Int get() = startedCount.load()

    /** How many tracked blocks returned normally. */
    val completed: Int get() = completedCount.load()

    /** How many tracked blocks ended in cancellation. */
    val cancelled: Int get() = cancelledCount.load()

    /** How many tracked blocks ended in a failure that was not cancellation. */
    val failed: Int get() = failedCount.load()

    /** `true` once any tracked block has been cancelled. */
    val wasCancelled: Boolean get() = cancelled > 0

    /** `true` while at least one tracked block has been entered and none of its ends has been reached. */
    val isRunning: Boolean get() = started > completed + cancelled + failed

    /**
     * Runs [block], recording which end it reached. Every outcome — including cancellation and
     * failure — is re-thrown unchanged, so tracking cannot alter what the caller observes.
     */
    @Suppress("TooGenericExceptionCaught")
    suspend fun <T> track(block: suspend () -> T): T {
        startedCount.fetchAndIncrement()
        val result: T = try {
            block()
        } catch (cancellation: CancellationException) {
            cancelledCount.fetchAndIncrement()
            throw cancellation
        } catch (failure: Throwable) {
            failedCount.fetchAndIncrement()
            throw failure
        }
        completedCount.fetchAndIncrement()
        return result
    }
}
