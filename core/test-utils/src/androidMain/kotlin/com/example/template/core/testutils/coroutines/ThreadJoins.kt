package com.example.template.core.testutils.coroutines

// flaky-guard-allow-file(thread-sleep): a bounded join of real threads polls with a one-millisecond sleep

import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Waits for a real thread to end, and FAILS if it does not within [timeout].
 *
 * `Thread.join()` has no bound: a deadlock in the code under test parks the test worker for ever, and the
 * machine-wide Gradle queue behind it. `Thread.join(millis)` has a bound but returns silently when it
 * expires, so the test goes on to assert on a half-finished state and prints a misleading message. This
 * does what both meant: bounded, and the expiry is a failed assertion that names the thread, [description]
 * and the stack the thread is stuck in.
 */
fun Thread.joinOrFail(timeout: Duration = 10.seconds, description: String = "thread '$name' to end") {
    // A loop on a monotonic deadline: a single join(millis) may return a fraction of a millisecond early, and the
    // bound must mean what it says.
    val deadline: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow() + timeout
    while (isAlive) {
        val left: Duration = deadline - TimeSource.Monotonic.markNow()
        if (left <= Duration.ZERO) break
        join(left.inWholeMilliseconds.coerceAtLeast(1))
    }
    if (isAlive) {
        val stack: String = stackTrace.joinToString(separator = "\n    at ", prefix = "\n    at ")
        throw AssertionError("timed out after $timeout waiting for $description; it is stuck in:$stack")
    }
}

/**
 * Whether this thread is waiting for a lock that [owner] holds right now.
 *
 * Read from the JVM's thread bookkeeping (`ThreadInfo.lockOwnerId`), which names the holder of a monitor
 * (`synchronized`) and of an ownable synchronizer (`ReentrantLock`), so it separates "blocked on THIS lock" from
 * "blocked for some other reason" (class loading, a logging monitor, a latch), which `Thread.state` alone cannot.
 *
 * Reached by reflection because this source set also compiles against the Android API, which has no
 * `java.lang.management`; the tests that use it run on a real JVM. Where that package is missing (a device run, a
 * stripped JDK) the first call fails with an [AssertionError] saying so, not with a class-loading error.
 *
 * What it proves: that the thread waits for A lock this owner holds, not WHICH one. An owner that holds two locks, or a
 * lock the JDK itself holds for it (class initialisation), gives the same answer.
 */
fun Thread.isBlockedOn(owner: Thread): Boolean {
    val bookkeeping: ThreadBookkeeping = ThreadBookkeeping.get()
    val info: Any = bookkeeping.getThreadInfo.invoke(bookkeeping.bean, bookkeeping.idOf(this)) ?: return false
    return bookkeeping.getLockOwnerId.invoke(info) as Long == bookkeeping.idOf(owner)
}

private class ThreadBookkeeping private constructor() {
    private val managementFactory: Class<*> = Class.forName("java.lang.management.ManagementFactory")
    val bean: Any = checkNotNull(managementFactory.getMethod("getThreadMXBean").invoke(null))
    val getThreadInfo: java.lang.reflect.Method = Class.forName("java.lang.management.ThreadMXBean")
        .getMethod("getThreadInfo", Long::class.javaPrimitiveType)
    val getLockOwnerId: java.lang.reflect.Method = Class.forName("java.lang.management.ThreadInfo")
        .getMethod("getLockOwnerId")

    /**
     * `Thread.getId()` is deprecated from Java 19 in favour of `threadId()`, which does not exist on the Java 11
     * level this source set compiles for. Both are reached by reflection, `threadId` first, so no deprecated call
     * is compiled.
     */
    private val threadIdMethod: java.lang.reflect.Method =
        runCatching { Thread::class.java.getMethod("threadId") }.getOrElse { Thread::class.java.getMethod("getId") }

    fun idOf(thread: Thread): Long = threadIdMethod.invoke(thread) as Long

    companion object {
        private val instance: Result<ThreadBookkeeping> by lazy { runCatching { ThreadBookkeeping() } }

        fun get(): ThreadBookkeeping = instance.getOrElse { cause: Throwable ->
            throw AssertionError("awaitBlockedOn needs java.lang.management, which is not available here", cause)
        }
    }
}

/**
 * Waits until this thread is waiting for a lock that [owner] holds ([isBlockedOn]) or has ended, whichever happens
 * first, and returns `true` for blocked on [owner], `false` for ended.
 *
 * The deterministic form of "this call must wait for that lock": instead of sleeping and finding the thread alive, it
 * waits for the one fact that proves it, the lock owner the JVM reports for this thread. A call that wrongly goes
 * through ends the thread, so the answer is `false` at once rather than after a guess; a thread that is parked for
 * another reason does not count. Fails naming [description] only if neither happens within [timeout].
 */
fun Thread.awaitBlockedOn(
    owner: Thread,
    timeout: Duration = 10.seconds,
    description: String = "thread '$name' to block on a lock held by '${owner.name}' or end",
): Boolean {
    val deadline: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow() + timeout
    while (true) {
        if (isBlockedOn(owner)) return true
        if (state == Thread.State.TERMINATED) return false
        if (deadline.hasPassedNow()) {
            throw AssertionError("timed out after $timeout waiting for $description; its state is $state")
        }
        Thread.sleep(1)
    }
}

/**
 * [joinOrFail] for several threads, all measured against ONE deadline: [timeout] is the bound for the whole
 * group, not for each member, so ten stuck threads cost [timeout] and not ten times it.
 */
fun Iterable<Thread>.joinAllOrFail(timeout: Duration = 10.seconds, description: String = "the threads to end") {
    val deadline: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow() + timeout
    forEach { thread: Thread ->
        val left: Duration = deadline - TimeSource.Monotonic.markNow()
        thread.joinOrFail(
            timeout = maxOf(left, Duration.ZERO),
            description = "$description (thread '${thread.name}') within $timeout",
        )
    }
}

/** `await` that fails with an [AssertionError] naming [description] instead of returning `false` unchecked. */
fun CountDownLatch.awaitOrFail(timeout: Duration = 10.seconds, description: String) {
    if (!await(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)) {
        throw AssertionError("timed out after $timeout waiting for $description")
    }
}

/**
 * `Future.get` bounded by [timeout]; expiry is an [AssertionError] naming [description], and a failure
 * inside the task is re-thrown as its own cause rather than wrapped in an [ExecutionException].
 */
fun <T> Future<T>.getOrFail(timeout: Duration = 10.seconds, description: String): T =
    try {
        get(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
    } catch (expired: TimeoutException) {
        throw AssertionError("timed out after $timeout waiting for $description", expired)
    } catch (failed: ExecutionException) {
        throw failed.cause ?: failed
    }
