package com.example.template.core.testutils.coroutines

// flaky-guard-allow-file(real-dispatcher): this helper is the bounded real-time wait for real-thread tests

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Runs [block] under a timeout measured on the **real** clock, even inside `runTest`.
 *
 * `withTimeout` inside `runTest` is measured in *virtual* time: the scheduler fires the timer the
 * moment nothing else is runnable, which for work happening on a real thread means the timeout
 * expires while that thread is still starting. Switching to [Dispatchers.Default] first puts the
 * timer back on the real delay source, so the bound means what it reads as.
 *
 * Use it only for a rendezvous with something outside the coroutine test machinery — a real reader
 * thread, a real `Channel` fed from one, a latch. Code that merely suspends belongs in virtual time,
 * where it costs nothing; a real timeout there just makes the suite slower and flakier.
 *
 * Throws [kotlinx.coroutines.TimeoutCancellationException] on expiry, exactly as `withTimeout` does —
 * for an expiry that should read as a failed assertion instead, use [awaitRealCondition].
 *
 * **Not for Robolectric `Looper`-affine work.** [block] runs on a background thread, and a Robolectric
 * shadow that must observe the test's own looper will not see it there.
 */
suspend fun <T> withRealTimeout(timeout: Duration, block: suspend CoroutineScope.() -> T): T =
    withContext(Dispatchers.Default) {
        withTimeout(timeout) { block() }
    }

/**
 * Suspends until [condition] holds, polling on the real clock, and fails with [description] if it has
 * not held within [timeout].
 *
 * The assertion-shaped counterpart of [withRealTimeout]: it fails with an [AssertionError] naming what
 * was awaited, because "timed out" with no subject is the least useful thing a suite can print at 3am.
 *
 * [condition] is evaluated on [Dispatchers.Default], so it must not touch Robolectric looper-affine
 * state; it may suspend.
 */
suspend fun awaitRealCondition(
    timeout: Duration = 5.seconds,
    poll: Duration = 10.milliseconds,
    description: String,
    condition: suspend () -> Boolean,
) {
    val held: Boolean = withContext(Dispatchers.Default) {
        // Measured against a monotonic deadline rather than by subtracting `poll` per iteration.
        // Counting polls silently stretches the bound by however long `condition()` itself takes —
        // and a condition that reads a database or a channel is not free — so the wait would outlast
        // the timeout it printed, on exactly the loaded machine where that matters.
        val deadline: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow() + timeout
        while (!condition()) {
            if (deadline.hasPassedNow()) return@withContext false
            delay(poll)
        }
        true
    }
    if (!held) throw AssertionError("timed out after $timeout waiting for $description")
}
