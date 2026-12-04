package com.example.template.core.push

import kotlin.concurrent.Volatile

/**
 * The one push surface Swift talks to — `AppDelegate` calls [setToken] when APNs or Firebase
 * Messaging hands out a token, and [deliver] for every push received or tapped. Plain types only, so
 * nothing of Kotlin's leaks into the Swift signatures. Bound to the app's [PushEventBus] at start-up
 * ([bind]); a push delivered before that is dropped, which only happens before Koin starts.
 *
 * Swift: `IosPushBridge.shared.setToken(value: token, isFcm: false)`.
 */
object IosPushBridge : PushTokenProvider {

    // sync: CALLBACK — `token` is written by `setToken` from Swift's APNs and Firebase callbacks on a thread of
    // iOS's choosing and read by `currentToken` on a coroutine dispatcher; the Swift-facing setter is a plain
    // function, so no Mutex can be taken there.
    @Volatile
    private var token: PushToken? = null

    // sync: CALLBACK — `bus` is written by `bind` from the start-up path and read by `deliver`, which Swift's push
    // callbacks call on whatever thread iOS delivers them; both are plain functions, so no Mutex or dispatcher can
    // sit between them.
    @Volatile
    private var bus: PushEventBus? = null

    fun bind(eventBus: PushEventBus) {
        bus = eventBus
    }

    fun setToken(value: String, isFcm: Boolean) {
        token = PushToken(value = value, type = if (isFcm) PushTokenType.FCM else PushTokenType.APNS)
    }

    fun deliver(data: Map<String, String>, wasTapped: Boolean) {
        bus?.emit(PushMessage(data = data, wasTapped = wasTapped))
    }

    override suspend fun currentToken(): PushToken? = token
}
