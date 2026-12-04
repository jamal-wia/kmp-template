package com.example.template.core.testutils.time

import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/**
 * The wall clock that never moves.
 *
 * No default instant, on purpose: a clock with a hidden "now" is exactly the readability failure
 * these replace. A test states the instant it reasons about.
 */
class FixedClock(private val instant: Instant) : Clock {
    override fun now(): Instant = instant
}

/**
 * The wall clock the test moves by hand.
 *
 * Independent of any coroutine scheduler: moving virtual time does **not** move this, and moving this
 * does not move virtual time. That separation is the point — it is how a test says "four hours of wall
 * clock passed while the code ran for a millisecond", and how it says the opposite.
 *
 * [current] is writable directly as well as through [advanceTo] / [advanceBy]; the methods exist
 * because `clock.advanceBy(2.hours)` says at the call site what `clock.current += 2.hours` makes the
 * reader work out.
 */
class MovableClock(initial: Instant) : Clock {
    var current: Instant = initial

    override fun now(): Instant = current

    /** Move the clock to [instant] — forwards or, for a clock correction, backwards. */
    fun advanceTo(instant: Instant) {
        current = instant
    }

    /** Move the clock by [duration]. A negative [duration] moves it back. */
    fun advanceBy(duration: Duration) {
        current += duration
    }
}

/**
 * The wall clock that follows a [TestCoroutineScheduler]'s virtual time: [origin] plus however far the
 * test has advanced the scheduler.
 *
 * For code that both suspends on virtual time and reads a [Clock], where the two must agree — a
 * countdown that `delay`s until a deadline it computed from `now()`. A [FixedClock] there makes the
 * deadline recede forever; a [MovableClock] makes the test restate by hand what the scheduler already
 * knows.
 *
 * [setBackBy] models a wall clock that was set back while virtual time kept going forward — a real
 * device's user changing the date, which a deadline computed from `now()` must survive. It is
 * subtracted from every reading, so a non-zero value makes the clock report an earlier instant than
 * the scheduler's own progress implies.
 */
class VirtualClock(
    private val origin: Instant,
    private val scheduler: TestCoroutineScheduler,
) : Clock {
    var setBackBy: Duration = Duration.ZERO

    override fun now(): Instant = origin + scheduler.currentTime.milliseconds - setBackBy
}

/**
 * A [VirtualClock] on this scope's own scheduler — the form to use inside `runTest`, where reaching
 * for any other scheduler is the bug this saves the reader from spotting.
 */
fun TestScope.virtualClock(origin: Instant): VirtualClock = VirtualClock(origin, testScheduler)
