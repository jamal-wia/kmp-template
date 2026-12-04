package com.example.template.core.testutils

import com.example.template.core.testutils.flow.FlowRecording
import com.example.template.core.testutils.flow.recordIn
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FlowRecordingTest {

    @Test
    fun `nothing is recorded until the scheduler runs the collector`() = runTest {
        val source = MutableStateFlow(1)

        val recording: FlowRecording<Int> = recordIn(source)

        assertTrue(recording.isEmpty, "the collector has been launched but not yet run")
        runCurrent()
        assertEquals(listOf(1), recording.values)
    }

    @Test
    fun `every emission is recorded in order`() = runTest {
        val source = MutableSharedFlow<String>()
        val recording: FlowRecording<String> = recordIn(source)
        runCurrent()

        source.emit("a")
        source.emit("b")
        source.emit("c")
        runCurrent()

        assertEquals(listOf("a", "b", "c"), recording.values)
        assertEquals(3, recording.size)
        assertEquals("a", recording.first)
        assertEquals("c", recording.last)
        assertEquals("c", recording.lastOrNull)
    }

    @Test
    fun `values is a snapshot so a later emission cannot change a list already read`() = runTest {
        val source = MutableSharedFlow<Int>()
        val recording: FlowRecording<Int> = recordIn(source)
        runCurrent()
        source.emit(1)
        runCurrent()

        val readEarly: List<Int> = recording.values
        source.emit(2)
        runCurrent()

        assertEquals(listOf(1), readEarly, "an assertion must not change under it as the flow keeps going")
        assertEquals(listOf(1, 2), recording.values)
    }

    @Test
    fun `an empty recording reports no last value rather than an arbitrary one`() = runTest {
        val recording: FlowRecording<Int> = recordIn(MutableSharedFlow())
        runCurrent()

        assertTrue(recording.isEmpty)
        assertEquals(0, recording.size)
        assertNull(recording.lastOrNull)
        assertFailsWith<NoSuchElementException> { recording.last }
        assertFailsWith<NoSuchElementException> { recording.first }
    }

    @Test
    fun `clear makes the record start again from now`() = runTest {
        val source = MutableSharedFlow<Int>()
        val recording: FlowRecording<Int> = recordIn(source)
        runCurrent()
        source.emit(1)
        runCurrent()

        recording.clear()
        source.emit(2)
        runCurrent()

        assertEquals(listOf(2), recording.values)
    }

    @Test
    fun `two recordings of one flow are independent`() = runTest {
        val source = MutableSharedFlow<Int>()
        val first: FlowRecording<Int> = recordIn(source)
        val second: FlowRecording<Int> = recordIn(source)
        runCurrent()

        source.emit(7)
        runCurrent()
        first.clear()
        source.emit(8)
        runCurrent()

        assertEquals(listOf(8), first.values)
        assertEquals(listOf(7, 8), second.values)
    }

    @Test
    fun `a flow that never completes does not hang the test`() = runTest {
        // The whole point of collecting on backgroundScope: no cancel() tail to forget, and a
        // forgotten one no longer keeps the test's scope alive forever.
        val forever = flow<Int> {
            emit(1)
            kotlinx.coroutines.awaitCancellation()
        }

        val recording: FlowRecording<Int> = recordIn(forever)
        runCurrent()

        assertEquals(listOf(1), recording.values)
    }
}
