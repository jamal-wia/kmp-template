package com.example.template.core.testutils

import com.example.template.core.testutils.coroutines.ownedScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

class OwnedScopeTest {

    @Test
    fun `a delay in the owned scope runs under advanceUntilIdle`() = runTest {
        val scope: CoroutineScope = ownedScope(StandardTestDispatcher(testScheduler))
        val steps = mutableListOf<String>()

        scope.launch {
            delay(1.hours)
            steps += "after the delay"
        }
        advanceUntilIdle()

        assertEquals(listOf("after the delay"), steps)
    }

    @Test
    fun `a delay in the background scope does not run under advanceUntilIdle`() = runTest {
        val steps = mutableListOf<String>()

        backgroundScope.launch(StandardTestDispatcher(testScheduler)) {
            delay(1.hours)
            steps += "after the delay"
        }
        advanceUntilIdle()

        assertTrue(steps.isEmpty(), "the contrast that the owned scope exists for")
    }

    @Test
    fun `the scope is cancelled when the test body ends and a child that never ends does not hold the test`() {
        var scopeJob: Job? = null
        var child: Job? = null

        runTest {
            val scope: CoroutineScope = ownedScope(StandardTestDispatcher(testScheduler))
            scopeJob = scope.coroutineContext.job
            child = scope.launch { awaitCancellation() }
            testScheduler.runCurrent()
            assertTrue(child!!.isActive)
        }

        assertTrue(scopeJob!!.isCancelled, "runTest must cancel the owned scope")
        assertTrue(child!!.isCancelled)
        assertFalse(child!!.isActive)
    }
}
