package com.example.template.core.testutils.coroutines

import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.Delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainCoroutineDispatcher
import kotlinx.coroutines.Runnable

/**
 * Thrown when a test ends while a coroutine it started on a tracked dispatcher is still running. The message names
 * each such coroutine and the code that launched it.
 */
class LeakedCoroutinesError(message: String) : AssertionError(message)

/**
 * Finds the coroutines a test leaves running on a dispatcher.
 *
 * A leaked coroutine is one that is still active when its test ends, on `Dispatchers.Main` or on the dispatchers of an
 * `ApplicationScope`: a `collect` that nobody cancels, a `delay` the test never advanced, a scope whose owner
 * was never destroyed. It is the usual culprit of `UncaughtExceptionsBeforeTest` in a LATER test, because the leaked
 * coroutine fails between tests and `kotlinx-coroutines-test` blames whichever `runTest` comes next. This class makes
 * the leak fail in its own test, with the place that started it.
 *
 * How it sees coroutines: [wrap] and [wrapMain] return a dispatcher that forwards everything to the one it wraps and
 * notes, on the first call, the `Job` of every coroutine that dispatcher is asked about (`isDispatchNeeded` runs when a
 * coroutine starts, also on an eager dispatcher that never calls `dispatch`). The call stack of that first call is the
 * launching code. [leaked] is the noted coroutines that are still active.
 *
 * Limits, so nobody trusts it too far:
 * - A coroutine started with `CoroutineStart.UNDISPATCHED` is first seen when it resumes after its first suspension,
 *   and one that never resumes is not seen. A coroutine on a dispatcher that was not wrapped is not seen.
 * - The wrapper hides what its delegate is. A wrapped `TestDispatcher` is not a `TestDispatcher`, so `runTest` does not
 *   adopt its scheduler: pass the original dispatcher to `runTest` when the test needs that.
 * - Only active coroutines count. A coroutine that was cancelled and is still finishing is not a leak.
 */
@OptIn(ExperimentalAtomicApi::class)
class CoroutineLeakTracker {

    private class Sighting(val job: Job, val label: String, val launchedAt: String)

    private val sightings: AtomicReference<List<Sighting>> = AtomicReference(emptyList())

    /** [dispatcher] with every coroutine started on it noted. Work is forwarded to [dispatcher] unchanged. */
    @OptIn(InternalCoroutinesApi::class)
    fun wrap(dispatcher: CoroutineDispatcher): CoroutineDispatcher =
        if (dispatcher is Delay) {
            TrackedDelayingDispatcher(dispatcher, dispatcher, this)
        } else {
            TrackedDispatcher(dispatcher, this)
        }

    /**
     * [dispatcher] as a `Dispatchers.Main` replacement, with every coroutine started on it noted, `immediate` included.
     * [dispatcher] must be a [Delay], which every main dispatcher is (the Android handler dispatcher and the test
     * dispatchers alike).
     */
    @OptIn(InternalCoroutinesApi::class)
    fun wrapMain(dispatcher: CoroutineDispatcher): MainCoroutineDispatcher {
        require(dispatcher is Delay) { "A main dispatcher must be a Delay, got $dispatcher" }
        return TrackedMain(dispatcher, dispatcher, this)
    }

    /**
     * The noted coroutines that are still active, outermost first: a coroutine whose parent is also in the list is
     * left out, since cancelling the parent ends it.
     */
    fun leaked(): List<LeakedCoroutine> {
        val active: List<Sighting> = sightings.load().filter { it.job.isActive }
        val children: Set<Job> = active.flatMap { it.job.children.toList() }.toSet()
        return active.filter { it.job !in children }
            .map { LeakedCoroutine(it.job, it.label, it.launchedAt) }
    }

    /**
     * Every noted coroutine that has not completed yet, a cancelled one that is still winding down included (it is
     * no [leaked] coroutine, but a test that resets shared state must still wait for it).
     */
    fun pending(): List<LeakedCoroutine> =
        sightings.load().filter { !it.job.isCompleted }.map { LeakedCoroutine(it.job, it.label, it.launchedAt) }

    /** Cancels every leaked coroutine, so that it cannot fail a later test. */
    fun cancelLeaked() {
        sightings.load().forEach { it.job.cancel() }
    }

    /**
     * Cancels every leaked coroutine and returns the error that describes them, or `null` when there are none. Does not
     * throw: a caller that must restore state before failing (`Dispatchers.Main`) takes the error, restores state,
     * then throws.
     * [source] names the test in the message.
     */
    fun inspect(source: String): LeakedCoroutinesError? {
        val leaks: List<LeakedCoroutine> = leaked()
        cancelLeaked()
        return if (leaks.isEmpty()) null else LeakedCoroutinesError(describe(leaks, source))
    }

    /**
     * Fails with [LeakedCoroutinesError] when a noted coroutine is still active. The leaked coroutines are cancelled
     * first, whether or not it fails. [source] names the test in the message.
     */
    fun assertNoLeaks(source: String) {
        inspect(source)?.let { throw it }
    }

    internal fun see(context: CoroutineContext) {
        val job: Job = context[Job] ?: return
        if (sightings.load().any { it.job === job }) return
        val sighting = Sighting(
            job = job,
            label = context[CoroutineName]?.name ?: (job::class.simpleName ?: "coroutine"),
            launchedAt = launchSite(),
        )
        while (true) {
            val current: List<Sighting> = sightings.load()
            if (current.any { it.job === job }) return
            // Finished coroutines are dropped as we go, so a long test does not keep every Job it ever started.
            val next: List<Sighting> = current.filter { !it.job.isCompleted } + sighting
            if (sightings.compareAndSet(current, next)) return
        }
    }

    private fun describe(leaks: List<LeakedCoroutine>, source: String): String = buildString {
        append(leaks.size).append(if (leaks.size == 1) " coroutine was" else " coroutines were")
        append(" still running when ").append(source).append(" ended:")
        leaks.forEach { leak ->
            val kind: String? = leak.job::class.simpleName
            append("\n  - ").append(leak.label).append(" (").append(kind).append("), launched at\n")
            append(leak.launchedAt)
        }
        append("\nCancel the scope that owns them before the test ends (destroy the component, cancel the scope). ")
        append("They have been cancelled now, so they cannot fail a later test.")
    }

    private fun launchSite(): String {
        val frames: List<String> = Throwable("launch site").stackTraceToString().lineSequence().drop(1)
            .map { it.trim() }
            .filter { it.isNotEmpty() && SKIPPED_FRAMES.none { skipped -> it.contains(skipped) } }
            .take(MAX_FRAMES)
            .toList()
        return if (frames.isEmpty()) {
            "        (no frame outside kotlinx.coroutines)"
        } else {
            frames.joinToString("\n") { "        $it" }
        }
    }

    private companion object {
        const val MAX_FRAMES: Int = 6

        val SKIPPED_FRAMES: List<String> = listOf(
            "kotlinx.coroutines.",
            "kotlin.coroutines.",
            "com.example.template.core.testutils.coroutines.CoroutineLeakTracker",
            "com.example.template.core.testutils.coroutines.Tracked",
            "java.lang.Thread.getStackTrace",
            "jdk.internal.",
        )
    }
}

/** A coroutine that was still active when its test ended: [label] is its `CoroutineName` or its kind. */
class LeakedCoroutine(val job: Job, val label: String, val launchedAt: String)

private open class TrackedDispatcher(
    val delegate: CoroutineDispatcher,
    val tracker: CoroutineLeakTracker,
) : CoroutineDispatcher() {

    override fun isDispatchNeeded(context: CoroutineContext): Boolean {
        tracker.see(context)
        return delegate.isDispatchNeeded(context)
    }

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        tracker.see(context)
        delegate.dispatch(context, block)
    }

    @OptIn(InternalCoroutinesApi::class)
    override fun dispatchYield(context: CoroutineContext, block: Runnable) {
        delegate.dispatchYield(context, block)
    }

    override fun toString(): String = "tracked($delegate)"
}

@OptIn(InternalCoroutinesApi::class)
private class TrackedDelayingDispatcher(
    delegate: CoroutineDispatcher,
    delay: Delay,
    tracker: CoroutineLeakTracker,
) : TrackedDispatcher(delegate, tracker), Delay by delay

@OptIn(InternalCoroutinesApi::class, ExperimentalCoroutinesApi::class)
private class TrackedMain(
    private val delegate: CoroutineDispatcher,
    delay: Delay,
    private val tracker: CoroutineLeakTracker,
) : MainCoroutineDispatcher(), Delay by delay {

    override val immediate: MainCoroutineDispatcher by lazy {
        val inner: MainCoroutineDispatcher? = (delegate as? MainCoroutineDispatcher)?.immediate
        if (inner == null || inner === delegate || inner !is Delay) this else TrackedMain(inner, inner, tracker)
    }

    override fun isDispatchNeeded(context: CoroutineContext): Boolean {
        tracker.see(context)
        return delegate.isDispatchNeeded(context)
    }

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        tracker.see(context)
        delegate.dispatch(context, block)
    }

    override fun dispatchYield(context: CoroutineContext, block: Runnable) {
        delegate.dispatchYield(context, block)
    }

    override fun toString(): String = "tracked($delegate)"
}
