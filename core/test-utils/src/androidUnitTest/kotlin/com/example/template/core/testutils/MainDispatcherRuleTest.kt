package com.example.template.core.testutils

import com.example.template.core.testutils.coroutines.MainDispatcherRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Test
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Requirements of [MainDispatcherRule]: the rule is the JUnit 4 form of the leak guard, so a coroutine a test leaves
 * on Main fails THAT test, and the failure of the test body is never replaced by the report of a leak.
 */
@RunWith(RobolectricTestRunner::class)
class MainDispatcherRuleTest {

    private val description: Description = Description.createTestDescription(MainDispatcherRuleTest::class.java, "t")

    private fun run(rule: MainDispatcherRule, body: () -> Unit) {
        rule.apply(
            object : Statement() {
                override fun evaluate() = body()
            },
            description,
        ).evaluate()
    }

    @Test
    fun `a test that ends all its coroutines passes and Main is the platform one again`() {
        run(MainDispatcherRule()) {
            val scope = CoroutineScope(Dispatchers.Main)
            scope.launch { awaitCancellation() }
            scope.cancel()
        }

        // A second run installs again: nothing was left installed by the first.
        run(MainDispatcherRule()) { }
    }

    @Test
    fun `a coroutine left running on Main fails the test that left it`() {
        val leakedScope = CoroutineScope(Dispatchers.Main)
        try {
            val failure: IllegalStateException = assertFailsWith {
                run(MainDispatcherRule()) { leakedScope.launch { awaitCancellation() } }
            }

            assertTrue("still running" in failure.message.orEmpty(), "the leak must be reported: $failure")
        } finally {
            leakedScope.cancel()
        }
    }

    @Test
    fun `the failure of the test body is the one reported and a leak rides along`() {
        val leakedScope = CoroutineScope(Dispatchers.Main)
        val bodyFailure = IllegalArgumentException("the body failed")
        try {
            val thrown: Throwable = assertFailsWith<IllegalArgumentException> {
                run(MainDispatcherRule()) {
                    leakedScope.launch { awaitCancellation() }
                    throw bodyFailure
                }
            }

            assertSame(bodyFailure, thrown)
            assertEquals(1, thrown.suppressedExceptions.size, "the leak is attached, not lost")
        } finally {
            leakedScope.cancel()
        }
    }
}
