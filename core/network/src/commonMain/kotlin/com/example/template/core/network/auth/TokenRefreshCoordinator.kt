package com.example.template.core.network.auth

import com.example.template.core.logger.TagLogger
import com.example.template.core.network.storage.AuthSession
import com.example.template.core.network.storage.TokenStorage
import com.example.template.core.session.SessionManager
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The single owner of token refresh. Every 401-recovery path goes through [refresh], so two callers
 * can never refresh concurrently: one [Mutex] serializes them, and the second caller finds the token
 * already rotated and reuses it without a second round-trip.
 *
 * @param sessionManager lazy on purpose: `SessionManager` collects every `SessionCleaner`, some of
 *   which (transitively) need the HTTP client this coordinator is a dependency of. Resolving it at
 *   construction closes that cycle; resolving it on the rejection path does not.
 */
class TokenRefreshCoordinator(
    private val tokenStorage: TokenStorage,
    private val refreshApi: TokenRefreshApi,
    private val sessionManager: Lazy<SessionManager>,
) {
    private val log: TagLogger = TagLogger("TokenRefresh")
    private val mutex: Mutex = Mutex()

    /**
     * Refreshes the access token, single-flight.
     *
     * @param knownStaleAccessToken the token the caller just saw rejected. If storage already holds a
     *   different one, a concurrent caller rotated it, and that session is returned with no call.
     * @param expected the session the caller belongs to; `null` = the caller has none to protect. When
     *   storage holds another session (signed out, someone else signed in), the answer is `null` at
     *   once: that session's tokens are neither handed out nor spent.
     * @return the fresh session, or `null` when there is none, the refresh failed, or the session ended
     *   meanwhile. Storage is cleared, and the session ended through [SessionManager.forceLogout], only
     *   when the backend rejects the refresh token of the session storage still holds.
     */
    suspend fun refresh(knownStaleAccessToken: String?, expected: SessionBinding? = null): AuthSession? {
        var sessionRejected = false
        val result: AuthSession? = mutex.withLock {
            val stored: AuthSession? = tokenStorage.session.value
            when {
                stored == null -> null

                expected != null && !expected.isSameSessionAs(SessionBinding.of(stored)) -> {
                    log.d { "Caller's session is no longer the stored one — not refreshing" }
                    null
                }

                stored.accessToken != knownStaleAccessToken -> {
                    log.d { "Token already refreshed by another caller — reusing" }
                    stored
                }

                else -> when (val outcome: RefreshResult = refreshApi.refresh(stored)) {
                    is RefreshResult.Refreshed -> {
                        // The session may have ended, or been replaced by a new sign-in, while the request
                        // was on the wire; saving would resurrect or overwrite it.
                        if (stillHolds(stored)) {
                            tokenStorage.save(outcome.session)
                            outcome.session
                        } else {
                            log.w { "Session ended during refresh — discarding the rotated tokens" }
                            null
                        }
                    }

                    RefreshResult.Rejected -> {
                        // Only the session this token belonged to is over. If storage moved on meanwhile,
                        // clearing now would wipe — and end — the NEXT session.
                        if (stillHolds(stored)) {
                            tokenStorage.clear()
                            sessionRejected = true
                        }
                        null
                    }

                    RefreshResult.Failed -> {
                        log.w { "Token refresh failed transiently — keeping the session" }
                        null
                    }
                }
            }
        }
        // Outside the mutex: ending the session runs every cleaner and navigates, and a concurrent caller
        // waiting on this lock only needs to learn that its session is gone.
        if (sessionRejected) {
            sessionManager.value.forceLogout()
        }
        return result
    }

    /** Compared by refresh token: it changes with every rotation and every sign-in. */
    private fun stillHolds(session: AuthSession): Boolean =
        tokenStorage.session.value?.refreshToken == session.refreshToken
}
