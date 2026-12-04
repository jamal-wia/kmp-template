package com.example.template.core.session

/**
 * A single unit of cleanup that must run when the user's session ends (sign-out, a rejected refresh
 * token). One implementation per feature that holds local per-account state —
 * each registers itself in its own Koin module as a `SessionCleaner`. [SessionManager] collects
 * every bound instance via `getAll<SessionCleaner>()` and runs them all on [SessionManager.forceLogout].
 *
 * ### Contract
 * - Order is **not** guaranteed. Cleaners must be independent of each other.
 * - Must be idempotent — may run against an already-empty state (e.g. a stray double logout).
 * - **Must not make network calls.** A forced logout must complete even when the network is
 *   unreachable; cancelling in-flight local work is fine, initiating new traffic is not.
 * - Exceptions thrown from [clean] are caught by [SessionManager] and logged; they never block
 *   other cleaners or the logout itself.
 */
interface SessionCleaner {
    suspend fun clean()
}
