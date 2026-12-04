package com.example.template.core.testutils.coroutines

// flaky-guard-allow-file(unowned-scope): the one scope here hangs under backgroundScope, so runTest cancels it

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestScope

/**
 * A scope for the long-lived work of the code under test, owned by the test: runTest cancels it when the body ends
 * (README_FLAKY_TESTS.md, F-O1), so it cannot leak into the next test of the fork.
 *
 * The difference from [TestScope.backgroundScope] is what `advanceUntilIdle()` does. Work in the background scope is
 * not waited for, so a `delay` in it never runs under `advanceUntilIdle()`. Work here counts as foreground: it runs
 * under `advanceUntilIdle()`, `advanceTimeBy` and `runCurrent`, as it did on a bare scope. Use this for a scope that
 * the test drives with `advanceUntilIdle()`, and `backgroundScope` when the test only uses `runCurrent`.
 *
 * Its job is a child of the background scope's, so a child that never ends does not hold the test open either.
 * [dispatcher] must run on this test's scheduler (a dispatcher of another scheduler is not supported by runTest).
 */
fun TestScope.ownedScope(dispatcher: CoroutineDispatcher): CoroutineScope =
    CoroutineScope(dispatcher + SupervisorJob(backgroundScope.coroutineContext.job))
