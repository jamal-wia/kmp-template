package com.example.template.core.session

import com.example.template.core.testutils.TestAppDispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SessionManagerTest {

    private class RecordingCleaner : SessionCleaner {
        var cleanCalls = 0
            private set

        override suspend fun clean() {
            cleanCalls++
        }
    }

    private class FailingCleaner : SessionCleaner {
        override suspend fun clean() {
            throw RuntimeException("boom")
        }
    }

    private class StuckCleaner : SessionCleaner {
        override suspend fun clean() {
            delay(Long.MAX_VALUE)
        }
    }

    @Test
    fun `forceLogout runs every registered cleaner`() = runTest {
        val a = RecordingCleaner()
        val b = RecordingCleaner()
        val manager = SessionManager(cleaners = listOf(a, b), dispatchers = TestAppDispatchers(testScheduler))

        manager.forceLogout()

        assertEquals(1, a.cleanCalls)
        assertEquals(1, b.cleanCalls)
    }

    @Test
    fun `forceLogout invokes the registered handler`() = runTest {
        val manager = SessionManager(cleaners = emptyList(), dispatchers = TestAppDispatchers(testScheduler))
        var invoked = false
        manager.setForceLogoutHandler(owner = "owner") { invoked = true }

        manager.forceLogout()

        assertTrue(invoked)
    }

    @Test
    fun `forceLogout with no handler registered does not throw`() = runTest {
        val manager = SessionManager(cleaners = emptyList(), dispatchers = TestAppDispatchers(testScheduler))

        manager.forceLogout()
    }

    @Test
    fun `a failing cleaner does not prevent other cleaners or the handler from running`() = runTest {
        val ok = RecordingCleaner()
        val manager = SessionManager(
            cleaners = listOf(FailingCleaner(), ok),
            dispatchers = TestAppDispatchers(testScheduler),
        )
        var invoked = false
        manager.setForceLogoutHandler(owner = "owner") { invoked = true }

        manager.forceLogout()

        assertEquals(1, ok.cleanCalls)
        assertTrue(invoked)
    }

    @Test
    fun `a stuck cleaner does not prevent the handler from running`() = runTest {
        val manager = SessionManager(
            cleaners = listOf(StuckCleaner()),
            dispatchers = TestAppDispatchers(testScheduler),
        )
        var invoked = false
        manager.setForceLogoutHandler(owner = "owner") { invoked = true }

        manager.forceLogout()

        assertTrue(invoked)
    }

    @Test
    fun `two genuinely concurrent forceLogout calls only run the cleaners and handler once`() = runTest {
        val cleaner = RecordingCleaner()
        val manager = SessionManager(cleaners = listOf(cleaner), dispatchers = TestAppDispatchers(testScheduler))
        var handlerCalls = 0
        manager.setForceLogoutHandler(owner = "owner") { handlerCalls++ }

        // Both callers race in before either has a chance to reset the guard — mirrors, e.g., a
        // 401-triggered forced logout racing a manual logout tap.
        listOf(
            async { manager.forceLogout() },
            async { manager.forceLogout() },
        ).awaitAll()

        assertEquals(1, cleaner.cleanCalls)
        assertEquals(1, handlerCalls)
    }

    @Test
    fun `a sequential forceLogout after a completed one is a no-op`(): TestResult = runTest {
        val cleaner = RecordingCleaner()
        val manager = SessionManager(
            cleaners = listOf(cleaner),
            dispatchers = TestAppDispatchers(testScheduler),
            sessionEpoch = SessionEpoch(),
        )
        var handlerCalls = 0
        manager.setForceLogoutHandler(owner = "owner") { handlerCalls++ }

        // The refresh coordinator ends the expired session, then a launch screen ends it again.
        manager.forceLogout()
        manager.forceLogout()

        assertEquals(1, cleaner.cleanCalls)
        assertEquals(1, handlerCalls)
    }

    @Test
    fun `without an epoch every forceLogout runs - the once-only rule is off`(): TestResult = runTest {
        val cleaner = RecordingCleaner()
        val manager = SessionManager(cleaners = listOf(cleaner), dispatchers = TestAppDispatchers(testScheduler))
        var handlerCalls = 0
        manager.setForceLogoutHandler(owner = "owner") { handlerCalls++ }

        manager.forceLogout()
        manager.forceLogout()

        assertEquals(2, cleaner.cleanCalls)
        assertEquals(2, handlerCalls)
    }

    @Test
    fun `any number of repeated calls still run the cleaners and the handler once`(): TestResult = runTest {
        val cleaner = RecordingCleaner()
        val manager = SessionManager(
            cleaners = listOf(cleaner),
            dispatchers = TestAppDispatchers(testScheduler),
            sessionEpoch = SessionEpoch(),
        )
        var handlerCalls = 0
        manager.setForceLogoutHandler(owner = "owner") { handlerCalls++ }

        repeat(5) { manager.forceLogout() }

        assertEquals(1, cleaner.cleanCalls)
        assertEquals(1, handlerCalls)
    }

    @Test
    fun `forceLogout runs again once a new session has started`(): TestResult = runTest {
        val cleaner = RecordingCleaner()
        val epoch: SessionEpoch = SessionEpoch()
        val manager = SessionManager(
            cleaners = listOf(cleaner),
            dispatchers = TestAppDispatchers(testScheduler),
            sessionEpoch = epoch,
        )
        var handlerCalls = 0
        manager.setForceLogoutHandler(owner = "owner") { handlerCalls++ }

        manager.forceLogout()
        epoch.sessionStarted() // the user signs in again
        manager.forceLogout()

        assertEquals(2, cleaner.cleanCalls)
        assertEquals(2, handlerCalls)
    }

    @Test
    fun `every session is ended exactly once over several sign-in and sign-out rounds`(): TestResult = runTest {
        val cleaner = RecordingCleaner()
        val epoch: SessionEpoch = SessionEpoch()
        val manager = SessionManager(
            cleaners = listOf(cleaner),
            dispatchers = TestAppDispatchers(testScheduler),
            sessionEpoch = epoch,
        )
        var handlerCalls = 0
        manager.setForceLogoutHandler(owner = "owner") { handlerCalls++ }

        repeat(3) {
            epoch.sessionStarted()
            manager.forceLogout()
            manager.forceLogout() // a second party noticing the same end
        }

        assertEquals(3, cleaner.cleanCalls)
        assertEquals(3, handlerCalls)
    }

    @Test
    fun `starting a session with no logout before it changes nothing`(): TestResult = runTest {
        val cleaner = RecordingCleaner()
        val epoch: SessionEpoch = SessionEpoch()
        val manager = SessionManager(
            cleaners = listOf(cleaner),
            dispatchers = TestAppDispatchers(testScheduler),
            sessionEpoch = epoch,
        )

        epoch.sessionStarted()
        epoch.sessionStarted() // a token rotation saves the session again
        manager.forceLogout()

        assertEquals(1, cleaner.cleanCalls)
    }

    @Test
    fun `a session that starts while a logout is running is still logged out later`(): TestResult = runTest {
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        var cleanCalls = 0
        val slowCleaner = object : SessionCleaner {
            override suspend fun clean() {
                cleanCalls++
                if (cleanCalls == 1) {
                    entered.complete(Unit)
                    gate.await()
                }
            }
        }
        val epoch: SessionEpoch = SessionEpoch()
        val manager = SessionManager(
            cleaners = listOf(slowCleaner),
            dispatchers = TestAppDispatchers(testScheduler),
            sessionEpoch = epoch,
        )
        manager.setForceLogoutHandler(owner = "owner") {}

        val firstLogout: Deferred<Unit> = async { manager.forceLogout() }
        entered.await() // the first logout is now parked inside its cleaner
        epoch.sessionStarted() // a sign-in lands mid-logout
        gate.complete(Unit)
        firstLogout.await()
        manager.forceLogout() // the new session's own logout

        assertEquals(2, cleanCalls)
    }

    @Test
    fun `a logout that found no handler to navigate with does not count as ended`(): TestResult = runTest {
        val cleaner = RecordingCleaner()
        val manager = SessionManager(
            cleaners = listOf(cleaner),
            dispatchers = TestAppDispatchers(testScheduler),
            sessionEpoch = SessionEpoch(),
        )

        manager.forceLogout() // the shell has not registered its handler yet
        var handlerCalls = 0
        manager.setForceLogoutHandler(owner = "owner") { handlerCalls++ }
        manager.forceLogout() // the user is still on an authenticated screen: this call must get them out

        assertEquals(1, handlerCalls)
        assertEquals(2, cleaner.cleanCalls, "cleaners are idempotent by contract; re-running them is harmless")
    }

    @Test
    fun `a logout whose navigation handler threw does not count as ended`(): TestResult = runTest {
        val manager = SessionManager(
            cleaners = emptyList(),
            dispatchers = TestAppDispatchers(testScheduler),
            sessionEpoch = SessionEpoch(),
        )
        manager.setForceLogoutHandler(owner = "owner") { error("navigation failed") }
        assertFailsWith<IllegalStateException> { manager.forceLogout() }

        var handlerCalls = 0
        manager.setForceLogoutHandler(owner = "owner") { handlerCalls++ }
        manager.forceLogout()

        assertEquals(1, handlerCalls)
    }

    @Test
    fun `clearForceLogoutHandler only clears when the caller still owns it`() = runTest {
        val manager = SessionManager(cleaners = emptyList(), dispatchers = TestAppDispatchers(testScheduler))
        var invoked = false
        manager.setForceLogoutHandler(owner = "new-owner") { invoked = true }

        // A stale owner's clear (e.g. the old Activity's onDispose racing a new one's onCreate)
        // must be ignored.
        manager.clearForceLogoutHandler(owner = "stale-owner")
        manager.forceLogout()

        assertTrue(invoked)
    }

    @Test
    fun `clearForceLogoutHandler by the current owner removes the handler`() = runTest {
        val manager = SessionManager(cleaners = emptyList(), dispatchers = TestAppDispatchers(testScheduler))
        var invoked = false
        manager.setForceLogoutHandler(owner = "owner") { invoked = true }

        manager.clearForceLogoutHandler(owner = "owner")
        manager.forceLogout()

        assertFalse(invoked)
    }
}
