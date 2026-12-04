package com.example.template.core.session

import com.example.template.core.coroutines.AppDispatchers
import com.example.template.core.logger.ConsoleLoggable
import com.example.template.core.logger.logE
import com.example.template.core.logger.logW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Orchestrates ending a user session. [forceLogout] runs every registered [SessionCleaner]
 * (concurrently, each individually timeout-bounded so one stuck cleaner can never block sign-out),
 * then dispatches the registered navigation handler on the main thread.
 *
 * Whoever ends a session — the sign-out button, the token-refresh coordinator after the backend
 * rejects the refresh token — calls [forceLogout].
 * The dev menu does too. // feature:dev-menu:line
 * The app shell registers the navigation handler (back to the start screen) through [setForceLogoutHandler].
 *
 * **A session ends once.** Several parties can notice the same dead session — the token-refresh
 * coordinator after the backend rejects the refresh token, then a launch screen or a screen watching
 * the token store — and each calls [forceLogout]. Only the first does the work: after a logout that ran
 * to the end, further calls are no-ops until [SessionEpoch.sessionStarted] says a new session exists. "The token
 * store is empty" cannot stand in for that: the sign-out button and the refresh coordinator clear the
 * tokens BEFORE calling here, so an empty store is exactly what a first, legitimate logout sees.
 */
class SessionManager(
    private val cleaners: List<SessionCleaner>,
    private val dispatchers: AppDispatchers,
    /**
     * Told about every session start by the token store; the shells bind one instance to both. `null`
     * turns "a session ends once" OFF — every [forceLogout] runs, as it did before the epoch existed. That
     * is the deliberate default: a shell or test that forgets the wiring falls back to a repeated logout
     * (harmless, cleaners are idempotent) and never to a skipped one.
     */
    private val sessionEpoch: SessionEpoch? = null,
) : ConsoleLoggable {
    private val mutex: Mutex = Mutex()
    private var isLoggingOut = false

    /** The [SessionEpoch.current] a completed logout ended; guarded by [mutex]. `null` until one has. */
    private var endedEpoch: Long? = null
    private var onForceLogout: (() -> Unit)? = null

    /**
     * Identity of whoever currently owns [onForceLogout]. Used to fence [clearForceLogoutHandler]:
     * see its doc.
     */
    private var handlerOwner: Any? = null

    /**
     * Register the sign-out navigation handler, owned by [owner]. The latest caller always wins —
     * its handler and ownership replace any previous one.
     */
    fun setForceLogoutHandler(owner: Any, handler: () -> Unit) {
        onForceLogout = handler
        handlerOwner = owner
        isLoggingOut = false
    }

    /**
     * Clear the handler — but ONLY if [owner] still owns it. During an Activity/Composition
     * recreation the NEW owner may register its handler before the OLD one's teardown runs;
     * without this fence the old owner's late clear would wipe the new handler. A stale owner's
     * clear is ignored.
     */
    fun clearForceLogoutHandler(owner: Any) {
        if (handlerOwner == owner) {
            onForceLogout = null
            handlerOwner = null
        }
    }

    /**
     * Ends the current session: every [SessionCleaner], then the navigation handler.
     *
     * Idempotent per session, see the class comment: a call while a logout is running, or after one
     * that ran to the end and before the next [SessionEpoch.sessionStarted], returns immediately. A logout that
     * did NOT reach a navigation handler (none registered yet — the shell registers it on first
     * composition) does not count as ended, so the next call still gets the user out.
     */
    suspend fun forceLogout() {
        // Read under the lock and BEFORE the cleaners: a sign-in that lands while they run belongs to the
        // NEXT session, and must not be swallowed by the "already ended" mark this logout leaves.
        val epoch: Long? = mutex.withLock {
            if (isLoggingOut) return
            val current: Long? = sessionEpoch?.current
            if (current != null && endedEpoch == current) {
                logW { "Force logout skipped — this session already ended" }
                return
            }
            isLoggingOut = true
            current
        }
        logW { "Force logout triggered — running ${cleaners.size} cleaner(s)" }
        // Logout is a must-complete operation: it is launched from a screen's own coroutineScope,
        // which dies if the component is destroyed mid-flight (e.g. the logout navigation itself
        // tears down the calling screen). Without NonCancellable, a cancelled caller could skip
        // the `finally` guard reset below (mutex.withLock suspends) and wedge isLoggingOut at
        // `true`, silently no-op-ing every later logout attempt.
        withContext(NonCancellable) {
            var navigated = false
            try {
                supervisorScope {
                    cleaners.map { cleaner -> async { runCleaner(cleaner) } }.awaitAll()
                }

                withContext(dispatchers.main) {
                    val handler: (() -> Unit)? = onForceLogout
                    if (handler != null) {
                        handler.invoke()
                        navigated = true
                    } else {
                        logW { "forceLogout reached navigation with no handler registered — skipping" }
                    }
                }
            } finally {
                mutex.withLock {
                    isLoggingOut = false
                    if (navigated && epoch != null) endedEpoch = epoch
                }
            }
        }
    }

    /** Runs one cleaner, bounded by [CLEANER_TIMEOUT_MS] and isolated so it can never fail logout. */
    private suspend fun runCleaner(cleaner: SessionCleaner) {
        val name: String = cleaner::class.simpleName ?: "Unknown"
        try {
            val finished: Unit? = withTimeoutOrNull(CLEANER_TIMEOUT_MS) { cleaner.clean() }
            if (finished == null) {
                logW { "SessionCleaner $name timed out after ${CLEANER_TIMEOUT_MS}ms — skipping" }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logE(e) { "SessionCleaner $name failed" }
        }
    }

    private companion object {
        /**
         * Upper bound on a single [SessionCleaner]. Cleaners are fast local wipes (database
         * deletes, key-value removals); this only bites when one stalls, so logout proceeds
         * within a bounded delay instead of hanging forever.
         */
        const val CLEANER_TIMEOUT_MS = 5_000L
    }
}
