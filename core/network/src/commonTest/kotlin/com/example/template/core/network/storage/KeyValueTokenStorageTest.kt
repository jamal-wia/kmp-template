package com.example.template.core.network.storage

import io.github.jamal_wia.kmptoolkit.storage.KeyValueStorage
import io.github.jamal_wia.kmptoolkit.storage.StorageError
import io.github.jamal_wia.kmptoolkit.storage.StorageOperation
import io.github.jamal_wia.kmptoolkit.storage.StorageResult
import io.github.jamal_wia.kmptoolkit.storage.getStringOrNull
import io.github.jamal_wia.kmptoolkit.storage.testing.InMemoryKeyValueStorage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

// currentTime (virtual time) is how the tests see how long restore() kept retrying.
@OptIn(ExperimentalCoroutinesApi::class)
class KeyValueTokenStorageTest {

    private val session: AuthSession = AuthSession(
        userId = "user-1",
        accessToken = "access",
        refreshToken = "refresh",
        sessionId = "sid-1",
    )

    @Test
    fun `an empty store starts signed out`() {
        assertNull(KeyValueTokenStorage(InMemoryKeyValueStorage()).session.value)
    }

    @Test
    fun `a saved session is published and survives a restart over the same store`() {
        val backing = InMemoryKeyValueStorage()
        val storage = KeyValueTokenStorage(backing)

        storage.save(session)

        assertEquals(session, storage.session.value)
        assertEquals(session, KeyValueTokenStorage(backing).session.value)
    }

    @Test
    fun `clear signs out now and after a restart`() {
        val backing = InMemoryKeyValueStorage()
        val storage = KeyValueTokenStorage(backing)
        storage.save(session)

        storage.clear()

        assertNull(storage.session.value)
        assertNull(backing.getStringOrNull("auth.session"))
        assertNull(KeyValueTokenStorage(backing).session.value)
    }

    @Test
    fun `a stored value that is not a session reads as signed out`() {
        val backing = InMemoryKeyValueStorage()
        backing.put("auth.session", "not json")

        assertNull(KeyValueTokenStorage(backing).session.value)
    }

    @Test
    fun `an undecryptable session reads as signed out and its entry is removed`() {
        val backing = InMemoryKeyValueStorage()
        KeyValueTokenStorage(backing).save(session)
        backing.failNextOperationWith = StorageError.Undecryptable("auth.session")

        assertNull(KeyValueTokenStorage(backing).session.value)
        assertNull(backing.getStringOrNull("auth.session"), "the plaintext is gone for good; nothing to retry")
    }

    @Test
    fun `an undecryptable session is reported as discarded exactly once`() {
        val backing = InMemoryKeyValueStorage()
        KeyValueTokenStorage(backing).save(session)
        backing.failNextOperationWith = StorageError.Undecryptable("auth.session")
        val storage = KeyValueTokenStorage(backing)

        assertTrue(storage.takeDiscardedSession(), "the session ended without a sign-out; nobody was told")
        assertFalse(storage.takeDiscardedSession(), "one discard, one cleanup")
    }

    @Test
    fun `an undecryptable session found by restore is reported as discarded`(): TestResult = runTest {
        val backing = InMemoryKeyValueStorage()
        KeyValueTokenStorage(backing).save(session)
        val storage = KeyValueTokenStorage(UnavailableReads(backing, failures = 1))
        assertFalse(storage.takeDiscardedSession(), "nothing is known yet")
        backing.failNextOperationWith = StorageError.Undecryptable("auth.session")

        storage.restore()

        assertNull(storage.session.value)
        assertNull(backing.getStringOrNull("auth.session"))
        assertTrue(storage.takeDiscardedSession())
    }

    @Test
    fun `no discard is reported for an empty store or a readable session`() {
        val backing = InMemoryKeyValueStorage()
        assertFalse(KeyValueTokenStorage(backing).takeDiscardedSession())

        KeyValueTokenStorage(backing).save(session)
        assertFalse(KeyValueTokenStorage(backing).takeDiscardedSession())
    }

    @Test
    fun `a failed read or an unreadable value is not reported as a discarded session`() {
        val failing = InMemoryKeyValueStorage()
        KeyValueTokenStorage(failing).save(session)
        failing.failNextOperationWith = StorageError.OperationFailed(StorageOperation.GET, key = "auth.session")
        assertFalse(KeyValueTokenStorage(failing).takeDiscardedSession(), "an I/O failure destroyed nothing")

        val garbage = InMemoryKeyValueStorage()
        garbage.put("auth.session", "not json")
        assertFalse(KeyValueTokenStorage(garbage).takeDiscardedSession())
    }

    @Test
    fun `an unavailable store is not taken for signed out - restore publishes the session`(): TestResult = runTest {
        val backing = InMemoryKeyValueStorage()
        KeyValueTokenStorage(backing).save(session)
        val store = UnavailableReads(backing, failures = 2)

        val storage = KeyValueTokenStorage(store)
        assertNull(storage.session.value, "nothing is known yet")

        storage.restore()

        assertEquals(session, storage.session.value)
        assertEquals(0, store.failuresLeft)
    }

    @Test
    fun `a store that stays unavailable keeps the entry for the next launch`(): TestResult = runTest {
        val backing = InMemoryKeyValueStorage()
        KeyValueTokenStorage(backing).save(session)
        val delays: List<Duration> = KeyValueTokenStorage.DEFAULT_RESTORE_DELAYS
        val storage = KeyValueTokenStorage(UnavailableReads(backing, failures = Int.MAX_VALUE))

        storage.restore()

        assertNull(storage.session.value)
        assertEquals(delays.sumOf { it.inWholeMilliseconds }, currentTime, "gives up after the last delay")
        assertNotNull(backing.getStringOrNull("auth.session"))
        assertEquals(session, KeyValueTokenStorage(backing).session.value)
    }

    @Test
    fun `a save while the store was unavailable wins over the entry restore would read`(): TestResult = runTest {
        val backing = InMemoryKeyValueStorage()
        KeyValueTokenStorage(backing).save(session)
        val storage = KeyValueTokenStorage(UnavailableReads(backing, failures = 1))
        val newer: AuthSession = session.copy(accessToken = "newer")

        storage.save(newer)
        storage.restore()

        assertEquals(newer, storage.session.value)
    }

    @Test
    fun `a clear while the store was unavailable is not undone by restore`(): TestResult = runTest {
        val backing = InMemoryKeyValueStorage()
        KeyValueTokenStorage(backing).save(session)
        val storage = KeyValueTokenStorage(UnavailableReads(backing, failures = 1))

        storage.clear()
        storage.restore()

        assertNull(storage.session.value)
        assertNull(backing.getStringOrNull("auth.session"))
    }

    @Test
    fun `restore does nothing when the first read was answered`(): TestResult = runTest {
        val backing = InMemoryKeyValueStorage()
        val store = UnavailableReads(backing, failures = 0)
        val storage = KeyValueTokenStorage(store)
        backing.put("auth.session", "written behind the storage's back")

        storage.restore()

        assertNull(storage.session.value)
        assertEquals(0L, currentTime)
        assertEquals(1, store.reads, "only the construction read")
    }

    @Test
    fun `a failed write keeps the session for this run but does not leave the stale one for the next launch`() {
        val backing = InMemoryKeyValueStorage()
        val storage = KeyValueTokenStorage(backing)
        storage.save(session)
        val rotated: AuthSession = session.copy(accessToken = "access-2", refreshToken = "refresh-2")
        backing.failNextOperationWith = StorageError.OperationFailed(StorageOperation.PUT, "auth.session")

        storage.save(rotated)

        assertEquals(rotated, storage.session.value, "the in-memory pair is the current one")
        assertNull(backing.getStringOrNull("auth.session"), "the retired refresh token must not stay on disk")
        assertNull(KeyValueTokenStorage(backing).session.value)
    }

    @Test
    fun `a failed write of a new user session does not bring the previous user back`() {
        val backing = InMemoryKeyValueStorage()
        KeyValueTokenStorage(backing).save(session)
        val storage = KeyValueTokenStorage(backing)
        val otherUser: AuthSession = session.copy(userId = "user-2", accessToken = "a2", refreshToken = "r2")
        backing.failNextOperationWith = StorageError.Unavailable()

        storage.save(otherUser)

        assertNull(KeyValueTokenStorage(backing).session.value)
    }

    @Test
    fun `a failed remove still signs out after a restart`() {
        val backing = InMemoryKeyValueStorage()
        val storage = KeyValueTokenStorage(backing)
        storage.save(session)
        backing.failNextOperationWith = StorageError.OperationFailed(StorageOperation.REMOVE, "auth.session")

        storage.clear()

        assertNull(storage.session.value)
        assertNull(KeyValueTokenStorage(backing).session.value, "the session must not return on the next launch")
    }

    @Test
    fun `a sign-in after a clear whose remove failed is persisted normally`() {
        val backing = InMemoryKeyValueStorage()
        val storage = KeyValueTokenStorage(backing)
        storage.save(session)
        backing.failNextOperationWith = StorageError.OperationFailed(StorageOperation.REMOVE, "auth.session")
        storage.clear()
        val next: AuthSession = session.copy(userId = "user-2")

        storage.save(next)

        assertEquals(next, KeyValueTokenStorage(backing).session.value)
    }

    @Test
    fun `a save while restore waits between retries is not overwritten by the stored entry`(): TestResult = runTest {
        val backing = InMemoryKeyValueStorage()
        KeyValueTokenStorage(backing).save(session)
        // Construction read and restore's first re-read fail; restore then waits 250 ms before the next.
        val storage = KeyValueTokenStorage(
            UnavailableReads(backing, failures = 2),
            restoreDelays = listOf(0.milliseconds, 250.milliseconds, 500.milliseconds),
        )
        val newer: AuthSession = session.copy(accessToken = "newer", refreshToken = "refresh-newer")

        val restoring: Job = launch { storage.restore() }
        advanceTimeBy(100.milliseconds)
        assertTrue(restoring.isActive, "restore must be suspended between retries")
        storage.save(newer)
        advanceUntilIdle()

        assertTrue(restoring.isCompleted)
        assertEquals(newer, storage.session.value)
        assertEquals(newer, KeyValueTokenStorage(backing).session.value)
    }

    @Test
    fun `an undecryptable entry on a restore retry reads as signed out and ends the retries`(): TestResult = runTest {
        val backing = InMemoryKeyValueStorage()
        KeyValueTokenStorage(backing).save(session)
        val delays: List<Duration> = listOf(10.milliseconds, 250.milliseconds, 500.milliseconds)
        val store = UnavailableReads(backing, failures = 1)
        val storage = KeyValueTokenStorage(store, restoreDelays = delays)
        backing.failNextOperationWith = StorageError.Undecryptable("auth.session")

        storage.restore()

        assertNull(storage.session.value)
        assertNull(backing.getStringOrNull("auth.session"), "the plaintext is gone for good; nothing to retry")
        assertEquals(10L, currentTime, "the undecryptable read is an answer - no further retries")
        assertEquals(2, store.reads, "the construction read and one retry")
    }

    /** Answers the first [failures] reads with [StorageError.Unavailable], then delegates. */
    private class UnavailableReads(
        private val backing: KeyValueStorage,
        failures: Int,
    ) : KeyValueStorage by backing {
        var failuresLeft: Int = failures
            private set
        var reads: Int = 0
            private set

        override fun get(key: String): StorageResult<String?> {
            reads++
            if (failuresLeft > 0) {
                failuresLeft--
                return StorageResult.Failure(StorageError.Unavailable())
            }
            return backing.get(key)
        }
    }
}
