package com.example.template.core.testutils

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/**
 * The tripwire of T-105: [MainDispatcherGuard.release] must fail THE TEST THAT LEAKED — with the coroutine named —
 * instead of letting the leak surface as `UncaughtExceptionsBeforeTest` in a random later test of the same JVM.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherGuardTest {

    private val guard: MainDispatcherGuard = MainDispatcherGuard()

    @Test
    fun `a scope that was never cancelled fails the test that leaked it and names the coroutine`() {
        guard.install()
        val leakedScope: CoroutineScope = CoroutineScope(Dispatchers.Main)
        leakedScope.launch { awaitCancellation() }

        try {
            val failure: IllegalStateException = assertFailsWith { guard.release(timeout = 300.milliseconds) }

            assertTrue("still running" in failure.message.orEmpty(), "the report must say what leaked: $failure")
            assertTrue("StandaloneCoroutine" in failure.message.orEmpty(), "the coroutine must be named: $failure")
        } finally {
            leakedScope.cancel()
        }
    }

    @Test
    fun `a failed release leaves the guard reusable for the next test`() {
        guard.install()
        val leakedScope: CoroutineScope = CoroutineScope(Dispatchers.Main)
        leakedScope.launch { awaitCancellation() }
        try {
            assertFailsWith<IllegalStateException> { guard.release(timeout = 100.milliseconds) }

            guard.install()
            guard.release()
        } finally {
            leakedScope.cancel()
        }
    }

    @Test
    fun `release waits for a cancelled call that still finishes on a background thread`() {
        guard.install()
        val scope: CoroutineScope = CoroutineScope(Dispatchers.Main)
        // Stands in for a Ktor call that ignores cancellation for a while: it finishes on another thread and only
        // then resumes the coroutine through Main — the resumption that used to land after resetMain.
        // flaky-guard-allow(real-dispatcher): the subject is release() waiting for a call that ends on a real thread
        val call: Job = scope.launch { withContext(Dispatchers.Default + NonCancellable) { delay(300.milliseconds) } }

        scope.cancel()
        guard.release()

        assertTrue(call.isCompleted, "release() returned while the cancelled call was still in flight")
    }

    @Test
    fun `a finished coroutine is nothing to wait for`() {
        guard.install()
        var ran = false
        CoroutineScope(Dispatchers.Main).launch { ran = true }

        guard.release()

        assertTrue(ran)
    }

    @Test
    fun `delay on Main runs on the shared test scheduler`() {
        val scheduler = TestCoroutineScheduler()
        guard.install(scheduler)
        val scope: CoroutineScope = CoroutineScope(Dispatchers.Main)
        var fired = false
        scope.launch {
            delay(1_000)
            fired = true
        }

        scheduler.advanceTimeBy(999)
        scheduler.runCurrent()
        assertFalse(fired, "not yet: 999 of 1000 virtual ms")
        scheduler.advanceTimeBy(1)
        scheduler.runCurrent()
        assertTrue(fired, "the debounce-style tests depend on virtual time reaching a delay on Main")

        scope.cancel()
        guard.release()
    }

    @Test
    fun `releaseAfter runs every teardown step and releases even when an earlier step throws`() {
        guard.install()
        val ran: MutableList<String> = mutableListOf()
        val destroyFailure = IllegalStateException("destroy failed")
        val koinFailure = IllegalArgumentException("stopKoin failed")

        val thrown: Throwable = assertFailsWith<IllegalStateException> {
            guard.releaseAfter(
                {
                    ran += "destroy"
                    throw destroyFailure
                },
                {
                    ran += "stopKoin"
                    throw koinFailure
                },
                { ran += "close" },
            )
        }

        assertEquals(listOf("destroy", "stopKoin", "close"), ran, "a throwing step must not skip the ones after it")
        assertSame(destroyFailure, thrown, "the first failure is the one reported")
        assertEquals(listOf<Throwable>(koinFailure), thrown.suppressedExceptions, "a later failure is not lost")
        // Released: a new install() would fail with «called twice without release()» otherwise.
        guard.install()
        guard.release()
    }

    @Test
    fun `releaseAfter still reports a leak when a teardown step throws`() {
        guard.install()
        val leakedScope: CoroutineScope = CoroutineScope(Dispatchers.Main)
        leakedScope.launch { awaitCancellation() }
        val destroyFailure = IllegalStateException("destroy failed")

        try {
            val thrown: Throwable = assertFailsWith<IllegalStateException> {
                guard.releaseAfter({ throw destroyFailure }, timeout = 300.milliseconds)
            }

            assertSame(destroyFailure, thrown)
            val leak: Throwable? = thrown.suppressedExceptions.singleOrNull()
            assertTrue("still running" in leak?.message.orEmpty(), "the leak must ride along: $thrown")
        } finally {
            leakedScope.cancel()
        }
    }

    @Test
    fun `a step that throws CancellationException does not skip the steps after it`() {
        guard.install()
        val ran: MutableList<String> = mutableListOf()
        val cancelled = CancellationException("the step's scope was cancelled")

        val thrown: Throwable = assertFailsWith<CancellationException> {
            guard.releaseAfter(
                {
                    ran += "destroy"
                    throw cancelled
                },
                { ran += "stopKoin" },
            )
        }

        assertEquals(listOf("destroy", "stopKoin"), ran, "a cancellation is a failed step like any other here")
        assertSame(cancelled, thrown)
        guard.install()
        guard.release()
    }

    @Test
    fun `releaseAfter without steps still reports the leak it finds`() {
        guard.install()
        val leakedScope: CoroutineScope = CoroutineScope(Dispatchers.Main)
        leakedScope.launch { awaitCancellation() }

        try {
            val thrown: IllegalStateException = assertFailsWith { guard.releaseAfter(timeout = 300.milliseconds) }

            assertTrue("still running" in thrown.message.orEmpty(), "the report must say what leaked: $thrown")
            assertEquals(emptyList<Throwable>(), thrown.suppressedExceptions, "the leak is the only failure")
        } finally {
            leakedScope.cancel()
        }
    }

    @Test
    fun `releaseAfter with steps that pass is a plain release`() {
        guard.install()
        var destroyed = false

        guard.releaseAfter({ destroyed = true })

        assertTrue(destroyed)
        guard.install()
        guard.release()
    }

    @Test
    fun `installing twice without a release is a mistake of the test`() {
        guard.install()
        try {
            assertFailsWith<IllegalStateException> { guard.install() }
        } finally {
            guard.release()
        }
    }

    @Test
    fun `releasing without an install is a mistake of the test`() {
        assertEquals(
            "MainDispatcherGuard.release() called without install()",
            assertFailsWith<IllegalStateException> { guard.release() }.message,
        )
    }
}
