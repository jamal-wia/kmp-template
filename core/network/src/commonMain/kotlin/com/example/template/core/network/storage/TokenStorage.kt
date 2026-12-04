package com.example.template.core.network.storage

import com.example.template.core.logger.TagLogger
import com.example.template.core.session.SessionEpoch
import io.github.jamal_wia.kmptoolkit.storage.KeyValueStorage
import io.github.jamal_wia.kmptoolkit.storage.StorageError
import io.github.jamal_wia.kmptoolkit.storage.StorageResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Persistent storage for the auth session (token pair + identity). Backed by the store bound under
 * [SecureStorageQualifier] — kmptoolkit-storage's Keychain store on iOS and Keystore-encrypted
 * SharedPreferences on Android — so it survives an app restart without leaving the tokens readable at
 * rest.
 */
interface TokenStorage {
    val session: StateFlow<AuthSession?>
    fun save(session: AuthSession)
    fun clear()

    /**
     * Gives a session that could not be read when this storage was created — because the store was
     * not available yet, e.g. an iOS Keychain before the first unlock after a reboot, reached by a
     * process launched in the background — another chance before a screen decides the user is
     * signed out. Returns once the entry was read (then [session] carries it), once a [save] or
     * [clear] made the question moot, or once the retries ran out (then [session] stays `null` and
     * the entry stays in the store for the next launch). A no-op when the first read was answered.
     *
     * Call it from the launch decision (the start screen) before reading [session].
     */
    suspend fun restore() {}

    /**
     * Returns `true` exactly once after this storage threw away a stored session it could not
     * decrypt (a Keystore key destroyed by a device-lock change), `false` otherwise. The session ended
     * without anyone signing out, so the per-account state the [session]'s owner left behind — queued
     * uploads, drafts, settings — is still there; the launch decision (the start screen) calls this
     * after [restore] and, on `true`, runs the same session cleanup as a sign-out. The storage cannot
     * run that cleanup itself: the session manager depends on it, not the other way round.
     */
    fun takeDiscardedSession(): Boolean = false
}

/**
 * The signed-in session. Extend it with what your backend returns on sign-in (a role, expiry times...);
 * keep every new field defaulted so a session stored by an older build still decodes.
 *
 * @param sessionId the backend's id of this sign-in, when it has one — see `SessionBinding`.
 */
@Serializable
data class AuthSession(
    val userId: String,
    val accessToken: String,
    val refreshToken: String,
    val sessionId: String? = null,
)

/**
 * @param kv the secure store, bound under [SecureStorageQualifier]; never pass the plain store.
 * @param restoreDelays the pauses [restore] makes before each re-read of a store that was
 *   unavailable at construction; one re-read per element.
 * @param sessionEpoch told about every [save], as soon as the session is the current one, so a logout
 *   that already ran cannot make the NEXT session's logout a no-op. Here rather than at each sign-in
 *   call site: every session, whichever way it began, is saved through this class.
 */
class KeyValueTokenStorage(
    private val kv: KeyValueStorage,
    private val restoreDelays: List<Duration> = DEFAULT_RESTORE_DELAYS,
    private val sessionEpoch: SessionEpoch? = null,
) : TokenStorage {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    // Set by read() when it drops an undecryptable entry, consumed by takeDiscardedSession(). Declared
    // before `initial`, whose read() may set it.
    private val discardedSession: MutableStateFlow<Boolean> = MutableStateFlow(false)

    // Read once, up front: `state` needs its first value, and `pendingRestore` must know whether that
    // value is an answer or only "the store could not be asked".
    private val initial: Read = read()
    private val state = MutableStateFlow((initial as? Read.Answered)?.session)
    override val session: StateFlow<AuthSession?> = state.asStateFlow()

    // True while the only thing known about the stored session is that the store was unavailable.
    // Cleared by a save/clear — after either, the stored entry is no longer the session to restore.
    private val pendingRestore = MutableStateFlow(initial is Read.StoreUnavailable)

    // A failed write leaves the entry holding the session before this one — for a rotation, a refresh
    // token the backend has already retired; for a sign-in, possibly the previous user's session on a
    // shared device. Neither may come back on the next launch, so the stale entry is erased and the
    // next launch starts signed out instead. This process keeps [session] regardless: the in-memory
    // pair is the current one, and the next rotation writes it again. Not retried in place — a store
    // that just refused a write is not going to accept the same write a moment later.
    override fun save(session: AuthSession) {
        pendingRestore.value = false
        state.value = session
        // Right after publishing: observers see the session first, so a forceLogout in the instant between
        // these two lines would still count against the previous epoch. Not closable by reordering (either
        // order leaves a window on the other side), and no caller ends a session the moment it is saved.
        sessionEpoch?.sessionStarted()
        val written: StorageResult<Unit> = kv.put(KEY, json.encodeToString(AuthSession.serializer(), session))
        if (written is StorageResult.Failure) {
            log.e { "Session not persisted (${written.error.describe()}); erasing the stale entry" }
            erase()
        }
    }

    override fun clear() {
        pendingRestore.value = false
        state.value = null
        erase()
    }

    // Removes the stored session so the next launch reads "signed out". If the store refuses the
    // remove, the entry is overwritten with [SIGNED_OUT] — a value that reads back as no session (see
    // [decode]) — rather than left in place, where a sign-out would silently undo itself on the next
    // launch. A put is a different platform call from a remove (a Keychain update versus a delete), so
    // it is a genuine second chance, not the same call repeated. If both are refused there is nothing
    // left to try from here; the failure is logged.
    private fun erase() {
        val removed: StorageResult<Unit> = kv.remove(KEY)
        if (removed !is StorageResult.Failure) return
        log.w { "Session entry not removed (${removed.error.describe()}); overwriting it instead" }
        val overwritten: StorageResult<Unit> = kv.put(KEY, SIGNED_OUT)
        if (overwritten is StorageResult.Failure) {
            log.e { "Session entry neither removed nor overwritten (${overwritten.error.describe()})" }
        }
    }

    override suspend fun restore() {
        for (pause in restoreDelays) {
            if (!pendingRestore.value) return
            delay(pause)
            val read: Read = read()
            if (read is Read.Answered) {
                // Publish only if nothing saved or cleared meanwhile; `state` is still the `null` the
                // constructor put there in that case. The two compare-and-sets are not one atomic
                // step, but the only caller is the launch decision, before any sign-in or sign-out
                // can run.
                if (pendingRestore.compareAndSet(expect = true, update = false)) {
                    state.compareAndSet(expect = null, update = read.session)
                }
                return
            }
        }
    }

    override fun takeDiscardedSession(): Boolean = discardedSession.compareAndSet(expect = true, update = false)

    // Follows kmptoolkit-storage's guidance per error (docs/kmptoolkit-storage/03-guide.md):
    // - Unavailable: nothing is lost, the store just cannot be opened yet — do not treat it as "no
    //   session"; [restore] asks again.
    // - Undecryptable: the plaintext is gone for good (a Keystore key destroyed by a device-lock
    //   change) — remove the entry, the user signs in again, and the next read won't fail the same way.
    //   The launch decision learns of it through takeDiscardedSession() and runs the session cleanup.
    // - OperationFailed, or a value that is not a session: signed out; the next save overwrites it.
    private fun read(): Read = when (val result: StorageResult<String?> = kv.get(KEY)) {
        is StorageResult.Success -> Read.Answered(result.value?.let(::decode))
        is StorageResult.Failure -> when (result.error) {
            is StorageError.Unavailable -> Read.StoreUnavailable
            is StorageError.Undecryptable -> {
                // A failed remove is harmless here: the entry stays undecryptable, so the next read
                // lands in this branch again and still answers "signed out".
                kv.remove(KEY)
                discardedSession.value = true
                Read.Answered(null)
            }
            is StorageError.OperationFailed -> Read.Answered(null)
        }
    }

    // The error's type only — never its key or cause message, which could carry more than that.
    private fun StorageError.describe(): String = this::class.simpleName ?: "StorageError"

    private fun decode(raw: String): AuthSession? =
        runCatching { json.decodeFromString(AuthSession.serializer(), raw) }.getOrNull()

    private sealed interface Read {
        data class Answered(val session: AuthSession?) : Read
        data object StoreUnavailable : Read
    }

    companion object {
        private const val KEY = "auth.session"

        /** What [clear] writes when it cannot remove the entry: not JSON, so [decode] reads it as no session. */
        private const val SIGNED_OUT = ""

        private val log: TagLogger = TagLogger("TokenStorage")

        /** About four seconds in total — long enough for a Keychain to become available right after
         *  the first unlock, short enough that a store that stays unavailable doesn't hold the splash. */
        val DEFAULT_RESTORE_DELAYS: List<Duration> =
            listOf(0.milliseconds, 250.milliseconds, 500.milliseconds, 1_000.milliseconds, 2_000.milliseconds)
    }
}
