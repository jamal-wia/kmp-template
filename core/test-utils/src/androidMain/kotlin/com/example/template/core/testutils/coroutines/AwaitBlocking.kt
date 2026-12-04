package com.example.template.core.testutils.coroutines

// flaky-guard-allow-file(thread-sleep): the poll of a bounded real-time wait is a real sleep with a deadline

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Blocks the calling thread until [condition] holds, and fails naming [description] if it has not
 * within [timeout].
 *
 * The non-suspending counterpart of [awaitRealCondition], for a test that is not a coroutine test at
 * all: a real reader thread, a Robolectric looper, a callback delivered by a platform shadow. Three
 * copies of this exist in the suite and two of them are byte-identical.
 *
 * Measured with a monotonic time source, not by counting `sleep`s: a starved CI machine sleeps longer
 * than it was asked to, and a loop that counts iterations gives up early on exactly the machine where
 * the wait was justified.
 *
 * Do not reach for it inside `runTest` — nothing advances virtual time while the thread is parked, so
 * a condition that depends on a virtual-time `delay` waits out the whole [timeout] and then fails.
 */
fun awaitBlocking(
    timeout: Duration = 2.seconds,
    poll: Duration = 5.milliseconds,
    description: String,
    condition: () -> Boolean,
) {
    val deadline: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow() + timeout
    while (!condition()) {
        if (deadline.hasPassedNow()) {
            throw AssertionError("timed out after $timeout waiting for $description")
        }
        Thread.sleep(poll.inWholeMilliseconds.coerceAtLeast(1))
    }
}
