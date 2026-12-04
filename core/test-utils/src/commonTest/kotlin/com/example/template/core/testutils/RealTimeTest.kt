package com.example.template.core.testutils

import com.example.template.core.testutils.coroutines.awaitRealCondition
import com.example.template.core.testutils.coroutines.withRealTimeout
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class RealTimeTest {

    @Test
    fun `withRealTimeout returns the block's value`() = runTest {
        val value: String = withRealTimeout(5.seconds) { "done" }

        assertEquals("done", value)
    }

    @Test
    fun `withRealTimeout is measured on the real clock so it does not fire the instant the test idles`() =
        runTest {
            // Under a plain `withTimeout` inside runTest the scheduler fires the timer as soon as
            // nothing else is runnable — which for a rendezvous with a real thread is immediately.
            val waiter = CompletableDeferred<String>()
            val deferred = async { withRealTimeout(30.seconds) { waiter.await() } }

            testScheduler.advanceUntilIdle()
            assertFalse(deferred.isCompleted, "a real-clock timeout must survive the scheduler going idle")

            waiter.complete("arrived")
            assertEquals("arrived", deferred.await())
        }

    @Test
    fun `withRealTimeout throws when the block outlasts it`() = runTest {
        assertFailsWith<TimeoutCancellationException> {
            withRealTimeout(20.milliseconds) { CompletableDeferred<Unit>().await() }
        }
    }

    @Test
    fun `awaitRealCondition returns as soon as the condition holds`() = runTest {
        var ready = false
        launch { ready = true }

        awaitRealCondition(timeout = 5.seconds, description = "the flag to be set") { ready }

        assertTrue(ready)
    }

    @Test
    fun `awaitRealCondition fails with an AssertionError naming what it waited for`() = runTest {
        val failure: AssertionError = assertFailsWith {
            awaitRealCondition(
                timeout = 30.milliseconds,
                poll = 5.milliseconds,
                description = "the reader thread to publish",
            ) { false }
        }

        assertTrue(
            failure.message.orEmpty().contains("the reader thread to publish"),
            "the message must name the subject, was: ${failure.message}",
        )
    }

    @Test
    fun `awaitRealCondition does not evaluate a condition that already holds more than needed`() = runTest {
        var calls = 0

        awaitRealCondition(description = "an already-true condition") {
            calls++
            true
        }

        assertEquals(1, calls)
    }
}
