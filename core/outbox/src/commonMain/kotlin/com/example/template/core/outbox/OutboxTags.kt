package com.example.template.core.outbox

/**
 * App-defined values of the outbox's opaque `tag` (`UploaderItem.tag`). The library never interprets
 * them; they exist so the app can wipe a set of items at once.
 */
object OutboxTags {

    /**
     * Work that belongs to the signed-in user and must not outlive the session: wiped on sign-out by
     * [OutboxSessionCleaner].
     * Its handlers can gate on [SignedInConstraintProvider.KEY]. // feature:signed-in-constraint:line
     * Work that must run AFTER a sign-out (revoking a push token) uses no tag.
     */
    const val SESSION: String = "session"
}
