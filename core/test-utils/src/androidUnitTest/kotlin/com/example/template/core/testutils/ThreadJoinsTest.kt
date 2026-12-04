package com.example.template.core.testutils

import com.example.template.core.testutils.coroutines.awaitOrFail
import com.example.template.core.testutils.coroutines.awaitBlockedOn
import com.example.template.core.testutils.coroutines.isBlockedOn
import com.example.template.core.testutils.coroutines.getOrFail
import com.example.template.core.testutils.coroutines.joinAllOrFail
import com.example.template.core.testutils.coroutines.joinOrFail
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class ThreadJoinsTest {

    /** A thread parked on a latch until the test lets it go, so "stuck" is deterministic and never sleeps. */
    private class Parked(name: String) {
        val release = CountDownLatch(1)
        val thread = Thread({ release.await() }, name).apply {
            isDaemon = true
            start()
        }
    }

    @Test
    fun `a thread that ends is joined without failing`() {
        val done = Thread { }.apply { start() }

        done.joinOrFail(description = "an empty thread")

        assertTrue(!done.isAlive)
    }

    @Test
    fun `a thread that is stuck fails naming it and its stack`() {
        val stuck = Parked("stuck-worker")

        val failure: AssertionError = assertFailsWith { stuck.thread.joinOrFail(50.milliseconds, "the worker") }
        stuck.release.countDown()
        stuck.thread.join()

        assertContains(failure.message.orEmpty(), "the worker")
        assertContains(failure.message.orEmpty(), "timed out after")
    }

    @Test
    fun `a group shares one deadline instead of multiplying it`() {
        val parked: List<Parked> = List(5) { Parked("p$it") }
        val started: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow()

        assertFailsWith<AssertionError> { parked.map { it.thread }.joinAllOrFail(2.seconds, "the pool") }

        val took = started.elapsedNow()
        parked.forEach {
            it.release.countDown()
            it.thread.joinOrFail(description = "a released thread")
        }
        // One deadline each would take 10 s for five threads; the margin to 5 s is large.
        assertTrue(took < 5.seconds, "five stuck threads took $took, the bound is for the group")
        assertTrue(took >= 1_900.milliseconds, "gave up after $took, before the bound")
    }

    @Test
    fun `a group of finished threads passes`() {
        List(3) { Thread { }.apply { start() } }.joinAllOrFail(description = "three empty threads")
    }

    @Test
    fun `a latch that never opens fails naming what it waited for`() {
        val failure: AssertionError = assertFailsWith {
            CountDownLatch(1).awaitOrFail(30.milliseconds, "the release")
        }

        assertContains(failure.message.orEmpty(), "the release")
    }

    /** A thread that holds [monitor] until [letGo], started and inside. */
    private fun holderOf(monitor: Any, letGo: CountDownLatch): Thread {
        val inside = CountDownLatch(1)
        val holder = Thread {
            synchronized(monitor) {
                inside.countDown()
                letGo.await()
            }
        }.apply { start() }
        inside.await()
        return holder
    }

    @Test
    fun `a thread blocked on a monitor is reported blocked on its holder`() {
        val monitor = Any()
        val letGo = CountDownLatch(1)
        val holder = holderOf(monitor, letGo)
        val waiter = Thread { synchronized(monitor) { } }.apply { start() }

        assertTrue(waiter.awaitBlockedOn(holder, description = "the waiter"))

        letGo.countDown()
        holder.join()
        waiter.join()
    }

    @Test
    fun `a thread waiting for a ReentrantLock is reported blocked on its holder`() {
        val lock = java.util.concurrent.locks.ReentrantLock()
        val inside = CountDownLatch(1)
        val letGo = CountDownLatch(1)
        val holder = Thread {
            lock.lock()
            try {
                inside.countDown()
                letGo.await()
            } finally {
                lock.unlock()
            }
        }.apply { start() }
        inside.await()
        val waiter = Thread { lock.lock(); lock.unlock() }.apply { start() }

        assertTrue(waiter.awaitBlockedOn(holder, description = "the waiter"))

        letGo.countDown()
        holder.join()
        waiter.join()
    }

    @Test
    fun `a thread parked on a latch is not blocked on a lock holder`() {
        val letGo = CountDownLatch(1)
        val holder = holderOf(Any(), letGo)
        val parked = Parked("parked")

        assertEquals(false, parked.thread.isBlockedOn(holder))
        val failure: AssertionError = assertFailsWith {
            parked.thread.awaitBlockedOn(holder, 50.milliseconds, "the latch waiter")
        }

        assertContains(failure.message.orEmpty(), "the latch waiter")
        parked.release.countDown()
        parked.thread.join()
        letGo.countDown()
        holder.join()
    }

    @Test
    fun `a thread blocked on one holder is not reported blocked on another thread`() {
        val monitor = Any()
        val letGo = CountDownLatch(1)
        val holder = holderOf(monitor, letGo)
        val bystanderRelease = CountDownLatch(1)
        val bystander = Thread { bystanderRelease.await() }.apply { isDaemon = true; start() }
        val waiter = Thread { synchronized(monitor) { } }.apply { start() }
        assertTrue(waiter.awaitBlockedOn(holder, description = "the waiter"))

        assertEquals(false, waiter.isBlockedOn(bystander))
        val failure: AssertionError = assertFailsWith {
            waiter.awaitBlockedOn(bystander, 50.milliseconds, "the waiter on the wrong owner")
        }

        assertContains(failure.message.orEmpty(), "the waiter on the wrong owner")
        letGo.countDown()
        holder.join()
        waiter.join()
        bystanderRelease.countDown()
        bystander.join()
    }

    @Test
    fun `a thread that returns is reported ended`() {
        val holder = Thread { }.apply { start() }
        val done = Thread { }.apply { start() }

        assertEquals(false, done.awaitBlockedOn(holder, description = "the empty thread"))
    }

    @Test
    fun `a thread that keeps running is a failure naming it`() {
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        val busy = Thread { while (!stop.get()) Thread.onSpinWait() }.apply { isDaemon = true; start() }

        val failure: AssertionError = assertFailsWith { busy.awaitBlockedOn(Thread.currentThread(), 50.milliseconds, "the busy thread") }
        stop.set(true)
        busy.join()

        assertContains(failure.message.orEmpty(), "the busy thread")
    }

    @Test
    fun `a future returns its value and unwraps its failure`() {
        val pool = Executors.newSingleThreadExecutor()
        try {
            assertEquals(7, pool.submit<Int> { 7 }.getOrFail(description = "seven"))
            val boom = IllegalStateException("boom")
            val thrown = assertFailsWith<IllegalStateException> {
                pool.submit<Int> { throw boom }.getOrFail(5.seconds, "a failing task")
            }
            assertEquals(boom, thrown)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun `a future that never completes fails naming it`() {
        val pool = Executors.newSingleThreadExecutor()
        val gate = CountDownLatch(1)
        try {
            val failure: AssertionError = assertFailsWith {
                pool.submit<Unit> { gate.await() }.getOrFail(30.milliseconds, "the blocked task")
            }
            assertContains(failure.message.orEmpty(), "the blocked task")
        } finally {
            gate.countDown()
            pool.shutdownNow()
        }
    }
}
