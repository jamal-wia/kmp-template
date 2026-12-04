package com.example.template.core.push

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * A push that reached the app: delivered while it ran, or tapped from a notification ([wasTapped]).
 * [data] is the payload's data part; route on its keys (a `type`, an id), never on the visible text.
 */
data class PushMessage(
    val data: Map<String, String>,
    val wasTapped: Boolean,
)

/**
 * The one stream of incoming pushes, fed by `AppFirebaseMessagingService` / the notification tap on
 * Android and by [IosPushBridge] on iOS.
 *
 * A channel, not a shared flow: a push tapped on a cold start arrives before any screen exists, and a
 * shared flow drops what nobody collects yet. So there is exactly ONE collector — the app root, which
 * routes each message (opens a screen, tells a feature to refresh). Up to [BUFFER] messages wait for it.
 */
class PushEventBus {
    private val events: Channel<PushMessage> =
        Channel(capacity = BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val messages: Flow<PushMessage> = events.receiveAsFlow()

    fun emit(message: PushMessage) {
        events.trySend(message)
    }

    private companion object {
        const val BUFFER: Int = 16
    }
}
