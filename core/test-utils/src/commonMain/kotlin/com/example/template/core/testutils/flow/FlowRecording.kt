package com.example.template.core.testutils.flow

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope

/**
 * What a background collector has received so far.
 *
 * Deliberately **not** an await-based event stream: it never waits, never times out, and never fails
 * a test for leaving an emission unconsumed. It is a readable view over the `MutableList` these tests
 * already kept by hand, so `seen.last()` stays `recording.last` and every existing assertion carries
 * over unchanged.
 *
 * The test drives the flow with the scheduler it already drives everything else with — `runCurrent()`,
 * `advanceTimeBy(...)`, `advanceUntilIdle()` — and then reads. That keeps one clock in the test
 * instead of two, which is the whole reason this exists rather than a library whose waits are
 * measured on the wall clock while the rest of the test runs in virtual time.
 */
class FlowRecording<T> internal constructor(private val sink: MutableList<T>) {

    /** Everything received so far, oldest first. A snapshot: later emissions do not mutate it. */
    val values: List<T> get() = sink.toList()

    /** How many emissions have been received. */
    val size: Int get() = sink.size

    /** `true` when nothing has been received yet. */
    val isEmpty: Boolean get() = sink.isEmpty()

    /** The most recent emission. Throws [NoSuchElementException] if there is none. */
    val last: T get() = sink.last()

    /** The most recent emission, or `null` if there is none. */
    val lastOrNull: T? get() = sink.lastOrNull()

    /** The first emission. Throws [NoSuchElementException] if there is none. */
    val first: T get() = sink.first()

    /** Forgets everything received so far, so an assertion can talk about "since this point". */
    fun clear() {
        sink.clear()
    }
}

/**
 * Collects [flow] in the background for the rest of the test and returns the growing record.
 *
 * The collector runs on `backgroundScope`, which `runTest` cancels when the test body ends — so the
 * `job.cancel()` / `coroutineContext.cancelChildren()` tail that every hand-written version needed,
 * and that a returning `return@runTest` or a failing assertion silently skipped, is gone. A skipped
 * tail is not a tidiness problem: an uncancelled collector on a hot flow keeps the test's scope alive,
 * which is how a suite acquires a hang that only reproduces in the fork that ran two particular
 * tests in sequence.
 *
 * Nothing is collected until the scheduler runs the new coroutine, exactly as before: call
 * `runCurrent()` (or any advance) before the first read.
 *
 * A flow that throws surfaces the failure the same way it does today — `backgroundScope` reports a
 * failed child as a failed test.
 */
fun <T> TestScope.recordIn(flow: Flow<T>): FlowRecording<T> {
    val sink: MutableList<T> = mutableListOf()
    backgroundScope.launch { flow.collect { value: T -> sink += value } }
    return FlowRecording(sink)
}
