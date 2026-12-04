package com.example.template.core.testutils

import com.example.template.core.testutils.coroutines.CancellationProbe
import com.example.template.core.testutils.coroutines.SuspendGate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GatesTest {

    // ── SuspendGate ──────────────────────────────────────────────────────────────────────

    @Test
    fun `a gate holds its caller until it is opened`() = runTest {
        val gate = SuspendGate()
        val finished = CompletableDeferred<Unit>()

        val job: Job = launch {
            gate.pass()
            finished.complete(Unit)
        }
        gate.awaitEntered()

        assertTrue(gate.isEntered)
        assertFalse(gate.isOpen)
        assertFalse(finished.isCompleted, "the caller must still be inside the gate")

        gate.open()
        job.join()
        assertTrue(finished.isCompleted)
    }

    @Test
    fun `every caller waiting on one gate is released together`() = runTest {
        val gate = SuspendGate()
        val passed: MutableList<Int> = mutableListOf()

        repeat(3) { index: Int -> launch { gate.pass().also { passed += index } } }
        runCurrent()
        assertEquals(emptyList(), passed)

        gate.open()
        runCurrent()
        assertEquals(listOf(0, 1, 2), passed)
    }

    @Test
    fun `opening a gate twice is harmless and passing an already open gate does not suspend`() = runTest {
        val gate = SuspendGate()
        gate.open()
        gate.open()

        gate.pass()

        assertTrue(gate.isOpen)
        assertTrue(gate.isEntered, "pass() records arrival even when it never had to wait")
    }

    @Test
    fun `awaitEntered returns immediately once someone has already passed`() = runTest {
        val gate = SuspendGate()
        gate.open()
        gate.pass()

        gate.awaitEntered()

        assertTrue(gate.isEntered)
    }

    // ── CancellationProbe ────────────────────────────────────────────────────────────────

    @Test
    fun `a completed block counts as started and completed and nothing else`() = runTest {
        val probe = CancellationProbe()

        val result: Int = probe.track { 42 }

        assertEquals(42, result)
        assertEquals(1, probe.started)
        assertEquals(1, probe.completed)
        assertEquals(0, probe.cancelled)
        assertEquals(0, probe.failed)
        assertFalse(probe.wasCancelled)
        assertFalse(probe.isRunning)
    }

    @Test
    fun `a cancelled block is recorded as cancelled and never as completed`() = runTest {
        val probe = CancellationProbe()

        val job: Job = launch { probe.track { awaitCancellation() } }
        runCurrent()
        assertTrue(probe.isRunning, "the block is inside track() and has not reached an end")

        job.cancelAndJoin()

        assertEquals(1, probe.started)
        assertEquals(1, probe.cancelled)
        assertEquals(0, probe.completed, "a cancelled block must not be counted as having produced a result")
        assertTrue(probe.wasCancelled)
        assertFalse(probe.isRunning)
    }

    @Test
    fun `a failing block is recorded as failed and the failure reaches the caller unchanged`() = runTest {
        val probe = CancellationProbe()

        val failure: IllegalStateException = assertFailsWith {
            probe.track { error("recorder died") }
        }

        assertEquals("recorder died", failure.message)
        assertEquals(1, probe.started)
        assertEquals(1, probe.failed)
        assertEquals(0, probe.completed)
        assertEquals(0, probe.cancelled)
    }

    @Test
    fun `a probe counts every tracked block including nested ones`() = runTest {
        val probe = CancellationProbe()

        probe.track { probe.track { Unit } }

        assertEquals(2, probe.started)
        assertEquals(2, probe.completed)
        assertFalse(probe.isRunning)
    }
}
