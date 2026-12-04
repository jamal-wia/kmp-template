package com.example.template.core.testutils

import com.example.template.core.testutils.coroutines.awaitBlocking
import com.example.template.core.testutils.coroutines.awaitOrFail
import com.example.template.core.testutils.coroutines.joinOrFail
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class AwaitBlockingTest {

    @Test
    fun `it returns immediately when the condition already holds`() {
        val calls = AtomicInteger()

        awaitBlocking(description = "an already-true condition") {
            calls.incrementAndGet()
            true
        }

        assertEquals(1, calls.get())
    }

    @Test
    fun `it waits for a real thread to set the flag`() {
        val ready = AtomicBoolean(false)
        val release = CountDownLatch(1)
        val worker = Thread {
            release.awaitOrFail(timeout = 5.seconds, description = "the test to release the worker")
            ready.set(true)
        }
        worker.start()
        var polls = 0

        awaitBlocking(timeout = 5.seconds, description = "the worker thread to finish") {
            polls++
            // The first poll sees the worker still parked on the gate, so the helper must poll again to see the flag.
            if (polls == 2) release.countDown()
            ready.get()
        }

        assertTrue(ready.get())
        worker.joinOrFail(description = "the worker thread to end")
    }

    @Test
    fun `it fails with an AssertionError naming what it waited for`() {
        val failure: AssertionError = assertFailsWith {
            awaitBlocking(
                timeout = 40.milliseconds,
                poll = 5.milliseconds,
                description = "a condition that never holds",
            ) { false }
        }

        assertContains(failure.message.orEmpty(), "a condition that never holds")
        assertContains(failure.message.orEmpty(), "timed out after")
    }

    @Test
    fun `the timeout is measured on the clock not by counting polls`() {
        // A loop that counted iterations would give up early on a starved machine — exactly the
        // machine where the wait was justified in the first place.
        val started: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow()

        assertFailsWith<AssertionError> {
            awaitBlocking(timeout = 200.milliseconds, poll = 1.milliseconds, description = "never") { false }
        }

        assertTrue(
            started.elapsedNow() >= 200.milliseconds,
            "gave up after ${started.elapsedNow()}, before the timeout it was given",
        )
    }

    @Test
    fun `a zero timeout still evaluates the condition once`() {
        val calls = AtomicInteger()

        awaitBlocking(timeout = kotlin.time.Duration.ZERO, description = "already true") {
            calls.incrementAndGet()
            true
        }

        assertEquals(1, calls.get(), "the condition must be checked before the deadline is consulted")
    }
}
