package com.example.template.core.testutils

// flaky-guard-allow-file(real-dispatcher): the test races several real threads against one shared object, and that race is what it checks

import com.example.template.core.testutils.coroutines.CancellationProbe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [CancellationProbe] on real threads, which is the claim its KDoc makes and the situation it is for.
 *
 * `runBlocking` rather than `runTest` on purpose: the point is genuine parallelism on
 * [Dispatchers.Default], and virtual time would serialise everything and prove nothing.
 */
class CancellationProbeConcurrencyTest {

    @Test
    fun `every concurrent tracked block is counted exactly once`() = runBlocking {
        val probe = CancellationProbe()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        val jobs: List<Job> = List(WORKERS) { scope.launch { probe.track { } } }
        jobs.joinAll()

        assertEquals(WORKERS, probe.started)
        assertEquals(WORKERS, probe.completed)
        assertEquals(0, probe.cancelled)
        assertEquals(0, probe.failed)
    }

    @Test
    fun `a cancellation is still recorded when many blocks are cancelled at once`() = runBlocking {
        // The case a Mutex-guarded counter loses. Taking a lock suspends under contention, and a
        // suspension point inside an already-cancelled coroutine throws rather than resuming — so the
        // cancellation counter, which is the entire point of the class, is the one write that would
        // never land, and only under concurrency.
        val probe = CancellationProbe()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val allInside = CompletableDeferred<Unit>()
        val inside = CancellationProbe()

        val jobs: List<Job> = List(WORKERS) {
            scope.launch {
                probe.track {
                    inside.track {
                        if (inside.started >= WORKERS) allInside.complete(Unit)
                        awaitCancellation()
                    }
                }
            }
        }
        allInside.await()
        jobs.forEach { job: Job -> job.cancelAndJoin() }

        assertEquals(WORKERS, probe.started)
        assertEquals(WORKERS, probe.cancelled, "a cancellation was lost")
        assertEquals(0, probe.completed, "a cancelled block must never be counted as completed")
    }

    private companion object {
        const val WORKERS: Int = 64
    }
}
