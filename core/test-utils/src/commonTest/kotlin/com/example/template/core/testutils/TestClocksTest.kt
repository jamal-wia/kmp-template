package com.example.template.core.testutils

import com.example.template.core.testutils.time.FixedClock
import com.example.template.core.testutils.time.MovableClock
import com.example.template.core.testutils.time.VirtualClock
import com.example.template.core.testutils.time.virtualClock
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class TestClocksTest {

    private val noon: Instant = Instant.parse("2026-07-24T12:00:00Z")

    @Test
    fun `a fixed clock never moves`() = runTest {
        val clock = FixedClock(noon)

        assertEquals(noon, clock.now())
        testScheduler.advanceTimeBy(5.hours)
        assertEquals(noon, clock.now(), "virtual time must not move a fixed clock")
    }

    @Test
    fun `a movable clock moves only when the test moves it`() = runTest {
        val clock = MovableClock(noon)

        testScheduler.advanceTimeBy(5.hours)
        assertEquals(noon, clock.now(), "the scheduler must not move a hand-driven clock")

        clock.advanceBy(90.minutes)
        assertEquals(noon + 90.minutes, clock.now())

        clock.advanceTo(noon)
        assertEquals(noon, clock.now())
    }

    @Test
    fun `a movable clock can be set backwards as a device's clock can`() {
        val clock = MovableClock(noon)

        clock.advanceBy(-2.hours)

        assertEquals(noon - 2.hours, clock.now())
    }

    @Test
    fun `a virtual clock follows the scheduler's virtual time`() = runTest {
        val clock: VirtualClock = virtualClock(noon)

        assertEquals(noon, clock.now())
        testScheduler.advanceTimeBy(3.hours)
        assertEquals(noon + 3.hours, clock.now())
    }

    @Test
    fun `setting a virtual clock back reports an earlier instant than the scheduler's progress`() = runTest {
        val clock: VirtualClock = virtualClock(noon)
        testScheduler.advanceTimeBy(3.hours)

        clock.setBackBy = 5.hours

        assertEquals(noon - 2.hours, clock.now())
        testScheduler.advanceTimeBy(1.hours)
        assertEquals(noon - 1.hours, clock.now(), "virtual time still moves it; the offset is constant")
    }

    @Test
    fun `a virtual clock built on another scheduler ignores this test's advances`() = runTest {
        val elsewhere = TestCoroutineScheduler()
        val clock = VirtualClock(noon, elsewhere)

        testScheduler.advanceTimeBy(4.hours)

        assertEquals(noon, clock.now())
        assertTrue(testScheduler.currentTime > 0, "the test's own scheduler did move")
    }
}
