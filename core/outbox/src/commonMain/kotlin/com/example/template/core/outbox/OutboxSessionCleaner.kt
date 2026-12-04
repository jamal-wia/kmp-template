package com.example.template.core.outbox

import com.example.template.core.session.SessionCleaner
import io.github.jamal_wia.kmptoolkit.uploader.Uploader

/**
 * Sign-out wipe of the queue: items tagged [OutboxTags.SESSION] belong to the user who queued them and
 * must never replay under another account. [Uploader.cancelByTag] deletes the rows AND cancels an
 * upload already running for one. Untagged items survive — they exist to finish work owed after the
 * sign-out. Local only, as the [SessionCleaner] contract requires.
 */
class OutboxSessionCleaner(private val uploader: Uploader) : SessionCleaner {
    override suspend fun clean() {
        uploader.cancelByTag(OutboxTags.SESSION)
    }
}
