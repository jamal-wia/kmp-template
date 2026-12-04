package com.example.template.core.session

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Counts the sessions this process has seen start. [SessionManager] ends a session once, and uses this
 * to tell "a second party noticing the session that already ended" from "a new session that needs its
 * own logout".
 *
 * A type of its own, shared by the token store (which reports a start) and the session manager (which
 * reads it), rather than a method on the manager: the manager collects every `SessionCleaner`, several
 * of which need the token store, so a store that called the manager would have to resolve that whole
 * graph in the middle of `save()` — at sign-in — and would close a dependency cycle. This one has no
 * dependencies.
 */
class SessionEpoch {
    private val count = MutableStateFlow(0L)

    /** The number of sessions started so far. */
    val current: Long get() = count.value

    /**
     * A session now exists: it was saved to the token store (a sign-in, a registration, a token
     * rotation). Thread-safe; the token store calls it from whichever thread saves.
     */
    fun sessionStarted() {
        count.update { it + 1 }
    }
}
