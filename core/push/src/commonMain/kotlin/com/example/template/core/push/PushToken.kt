package com.example.template.core.push

/**
 * This device's push address. [type] tells the backend which service to send through: an FCM token on
 * Android (and on iOS when Firebase Messaging is configured), a raw APNs device token on iOS otherwise.
 */
data class PushToken(val value: String, val type: PushTokenType)

enum class PushTokenType { FCM, APNS }

/** Where the current push token comes from. `null` = none yet, or push is not configured. */
interface PushTokenProvider {
    suspend fun currentToken(): PushToken?
}

/** The provider of a build with push not configured. */
class NoPushTokenProvider : PushTokenProvider {
    override suspend fun currentToken(): PushToken? = null
}
