package com.example.template.core.testutils

import com.example.template.core.coroutines.AppDispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.time.Duration.Companion.hours

class TestDispatchersTest {

    // ── TestAppDispatchers ───────────────────────────────────────────────────────────────

    @Test
    fun `all three slots are the one eager dispatcher`() {
        val dispatchers = TestAppDispatchers(TestCoroutineScheduler())

        assertSame(dispatchers.testDispatcher, dispatchers.io)
        assertSame(dispatchers.testDispatcher, dispatchers.main)
        assertSame(dispatchers.testDispatcher, dispatchers.default)
    }

    @Test
    fun `work on the test dispatchers runs eagerly before the launch returns`() = runTest {
        val dispatchers = TestAppDispatchers(testScheduler)
        val steps: MutableList<String> = mutableListOf()

        backgroundScope.launch(dispatchers.io) { steps += "inside" }
        steps += "after launch"

        assertEquals(listOf("inside", "after launch"), steps)
    }

    @Test
    fun `detached builds a scheduler of its own that the test's advances cannot reach`() = runTest {
        // The defining property, and the one worth pinning: work that waits on virtual time is
        // STRANDED, because nothing advances the scheduler it was given. `assertNotSame` on the two
        // dispatchers would have been true however the schedulers were wired, so it proved nothing.
        val detached = TestAppDispatchers.detached()
        val reached: MutableList<String> = mutableListOf()

        // A scope of its own: the detached scheduler is not the test's, and runTest rejects a child of its
        // background scope that runs on another scheduler. The stranded child is cancelled below.
        val stranded = CoroutineScope(detached.io)
        stranded.launch {
            reached += "before the wait"
            kotlinx.coroutines.delay(1.hours)
            reached += "after the wait"
        }

        try {
            testScheduler.advanceUntilIdle()
            testScheduler.advanceTimeBy(24.hours)
            testScheduler.advanceUntilIdle()

            assertEquals(
                listOf("before the wait"),
                reached,
                "the test's scheduler must not be able to release work parked on a detached one",
            )
        } finally {
            stranded.cancel()
        }
    }

    @Test
    fun `queued dispatchers hold work until the test advances the scheduler`() = runTest {
        val dispatchers: AppDispatchers = queuedAppDispatchers(testScheduler)
        val steps: MutableList<String> = mutableListOf()

        backgroundScope.launch(dispatchers.default) { steps += "inside" }
        steps += "after launch"
        assertEquals(listOf("after launch"), steps, "a queued dispatcher must not run the body inline")

        runCurrent()
        assertEquals(listOf("after launch", "inside"), steps)
    }

    @Test
    fun `appDispatchersOf puts the given dispatcher in every slot`() {
        val dispatchers: AppDispatchers = appDispatchersOf(Dispatchers.Unconfined)

        assertSame(Dispatchers.Unconfined, dispatchers.io)
        assertSame(Dispatchers.Unconfined, dispatchers.main)
        assertSame(Dispatchers.Unconfined, dispatchers.default)
    }
}
