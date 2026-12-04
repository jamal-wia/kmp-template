package com.example.template.core.testutils.coroutines

import android.os.Build
import android.os.Handler
import android.os.Looper
import com.example.template.core.testutils.MainDispatcherGuard
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.android.asCoroutineDispatcher
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.robolectric.Shadows.shadowOf
import org.robolectric.junit.rules.TimeoutRule

/**
 * Fails a Robolectric (or any Android JVM) JUnit 4 test that leaves a coroutine running on `Dispatchers.Main`.
 *
 * The rule is the JUnit 4 form of [MainDispatcherGuard]. It installs, as `Dispatchers.Main`, a dispatcher on the main
 * looper (the same looper and the same asynchronous messages as the real one) that notes every coroutine started on
 * it, and after the test waits for them. A coroutine that is still running then fails THE TEST THAT LEAKED, naming the
 * coroutine and the code that launched it, instead of failing a random later test of the same JVM fork.
 *
 * Declare it OUTSIDE the compose rule, so the compose rule has already finished (and the activity, its view models and
 * the scopes they own are gone) when the check runs. The lowest `order` is the outermost rule and a rule without an
 * `order` counts as -1, so:
 *
 * ```
 * @get:Rule(order = -1000) val mainLeakGuard = MainDispatcherRule()
 * @get:Rule val composeTestRule = createComposeRule()
 * ```
 *
 * Before it checks, the rule idles the main looper (no clock is advanced): a coroutine that was about to finish by
 * itself is not reported, one that never finishes is.
 *
 * The rule also bounds the test: one that runs longer than [timeLimitSeconds] is interrupted and fails with a
 * timeout, whatever it is blocked on (a `runBlocking`, a latch, a `Future.get`). It uses Robolectric's own
 * [TimeoutRule], which keeps the test on its thread (JUnit's `Timeout` runs it on another thread, which Robolectric's
 * looper does not support). A test that ignores interrupts is not ended by it.
 *
 * @param mainDispatcher the dispatcher that becomes `Dispatchers.Main`. The default is the main looper's handler
 * dispatcher, which behaves like the platform one. It is a lambda because the looper exists only once the test runs.
 * @param timeLimitSeconds how long a test may run. The default leaves room for a loaded machine.
 */
class MainDispatcherRule(
    private val mainDispatcher: () -> CoroutineDispatcher = ::mainLooperDispatcher,
    private val timeLimitSeconds: Long = DEFAULT_TIME_LIMIT_SECONDS,
) : TestRule {

    override fun apply(base: Statement, description: Description): Statement {
        val guarded = object : Statement() {
            override fun evaluate() {
                val guard = MainDispatcherGuard()
                guard.install(dispatcher = mainDispatcher())
                val failure: Throwable? = try {
                    base.evaluate()
                    null
                } catch (e: Throwable) {
                    e
                }
                try {
                    guard.releaseAfter({ shadowOf(Looper.getMainLooper()).idle() })
                } catch (e: Throwable) {
                    // The failure of the test itself is the first one; a leak it caused rides along.
                    if (failure == null) throw e
                    failure.addSuppressed(e)
                }
                if (failure != null) throw failure
            }
        }
        return TimeoutRule.seconds(timeLimitSeconds).apply(guarded, description)
    }

    companion object {
        const val DEFAULT_TIME_LIMIT_SECONDS: Long = 120
    }
}

// Asynchronous messages exist from API 28, as in the platform dispatcher; a test on an older SDK gets a plain handler.
private fun mainLooperDispatcher(): CoroutineDispatcher {
    val looper: Looper = Looper.getMainLooper()
    val handler: Handler =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Handler.createAsync(looper) else Handler(looper)
    return handler.asCoroutineDispatcher("Main")
}
