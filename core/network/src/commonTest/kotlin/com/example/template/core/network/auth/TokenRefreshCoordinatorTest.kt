package com.example.template.core.network.auth

import com.example.template.core.network.storage.AuthSession
import com.example.template.core.network.storage.KeyValueTokenStorage
import com.example.template.core.network.storage.TokenStorage
import com.example.template.core.session.SessionCleaner
import com.example.template.core.session.SessionManager
import com.example.template.core.testutils.TestAppDispatchers
import io.github.jamal_wia.kmptoolkit.storage.testing.InMemoryKeyValueStorage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class TokenRefreshCoordinatorTest {

    private val signedIn: AuthSession = AuthSession(userId = "u1", accessToken = "a1", refreshToken = "r1", sessionId = "s1")
    private val rotated: AuthSession = signedIn.copy(accessToken = "a2", refreshToken = "r2")

    private class ScriptedRefreshApi(var outcome: RefreshResult) : TokenRefreshApi {
        val calls: MutableList<AuthSession> = mutableListOf()
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun refresh(session: AuthSession): RefreshResult {
            calls += session
            gate?.await()
            return outcome
        }
    }

    private class CountingCleaner : SessionCleaner {
        var runs: Int = 0
        override suspend fun clean() {
            runs++
        }
    }

    private fun storageWith(session: AuthSession?): TokenStorage =
        KeyValueTokenStorage(InMemoryKeyValueStorage()).also { storage -> session?.let(storage::save) }

    private fun sessionManager(cleaner: CountingCleaner): SessionManager =
        SessionManager(cleaners = listOf(cleaner), dispatchers = TestAppDispatchers())

    @Test
    fun `a successful refresh saves and returns the rotated session`() = runTest {
        val storage: TokenStorage = storageWith(signedIn)
        val api = ScriptedRefreshApi(RefreshResult.Refreshed(rotated))
        val coordinator = TokenRefreshCoordinator(storage, api, lazyOf(sessionManager(CountingCleaner())))

        val result: AuthSession? = coordinator.refresh(knownStaleAccessToken = "a1")

        assertEquals(rotated, result)
        assertEquals(rotated, storage.session.value)
        assertEquals(listOf(signedIn), api.calls)
    }

    @Test
    fun `a token already rotated by another caller is reused without a call`() = runTest {
        val storage: TokenStorage = storageWith(rotated)
        val api = ScriptedRefreshApi(RefreshResult.Failed)
        val coordinator = TokenRefreshCoordinator(storage, api, lazyOf(sessionManager(CountingCleaner())))

        val result: AuthSession? = coordinator.refresh(knownStaleAccessToken = "a1")

        assertSame(storage.session.value, result)
        assertEquals(emptyList(), api.calls)
    }

    @Test
    fun `two concurrent callers refresh once`() = runTest {
        val storage: TokenStorage = storageWith(signedIn)
        val api = ScriptedRefreshApi(RefreshResult.Refreshed(rotated)).apply { gate = CompletableDeferred() }
        val coordinator = TokenRefreshCoordinator(storage, api, lazyOf(sessionManager(CountingCleaner())))

        val first = async { coordinator.refresh(knownStaleAccessToken = "a1") }
        val second = async { coordinator.refresh(knownStaleAccessToken = "a1") }
        api.gate?.complete(Unit)

        assertEquals(rotated, first.await())
        assertEquals(rotated, second.await())
        assertEquals(1, api.calls.size)
    }

    @Test
    fun `a rejected refresh token clears storage and ends the session`() = runTest {
        val storage: TokenStorage = storageWith(signedIn)
        val cleaner = CountingCleaner()
        val coordinator = TokenRefreshCoordinator(
            storage,
            ScriptedRefreshApi(RefreshResult.Rejected),
            lazyOf(sessionManager(cleaner)),
        )

        assertNull(coordinator.refresh(knownStaleAccessToken = "a1"))
        assertNull(storage.session.value)
        assertEquals(1, cleaner.runs)
    }

    @Test
    fun `a transient failure keeps the session`() = runTest {
        val storage: TokenStorage = storageWith(signedIn)
        val cleaner = CountingCleaner()
        val coordinator = TokenRefreshCoordinator(
            storage,
            ScriptedRefreshApi(RefreshResult.Failed),
            lazyOf(sessionManager(cleaner)),
        )

        assertNull(coordinator.refresh(knownStaleAccessToken = "a1"))
        assertEquals(signedIn, storage.session.value)
        assertEquals(0, cleaner.runs)
    }

    @Test
    fun `a caller of another session gets nothing and spends nothing`() = runTest {
        val storage: TokenStorage = storageWith(signedIn)
        val api = ScriptedRefreshApi(RefreshResult.Refreshed(rotated))
        val coordinator = TokenRefreshCoordinator(storage, api, lazyOf(sessionManager(CountingCleaner())))

        val result: AuthSession? = coordinator.refresh(
            knownStaleAccessToken = "a1",
            expected = SessionBinding(userId = "someone-else", sid = null),
        )

        assertNull(result)
        assertEquals(emptyList(), api.calls)
    }

    @Test
    fun `a rotation landing after a sign-out is discarded`() = runTest {
        val storage: TokenStorage = storageWith(signedIn)
        val api = ScriptedRefreshApi(RefreshResult.Refreshed(rotated)).apply { gate = CompletableDeferred() }
        val coordinator = TokenRefreshCoordinator(storage, api, lazyOf(sessionManager(CountingCleaner())))

        val pending = async { coordinator.refresh(knownStaleAccessToken = "a1") }
        storage.clear()
        api.gate?.complete(Unit)

        assertNull(pending.await())
        assertNull(storage.session.value)
    }

    @Test
    fun `nothing stored means nothing to refresh`() = runTest {
        val api = ScriptedRefreshApi(RefreshResult.Refreshed(rotated))
        val coordinator = TokenRefreshCoordinator(storageWith(null), api, lazyOf(sessionManager(CountingCleaner())))

        assertNull(coordinator.refresh(knownStaleAccessToken = null))
        assertEquals(emptyList(), api.calls)
    }
}
