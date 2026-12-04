package com.example.template.firebase

import com.example.template.core.logger.TagLogger
import com.example.template.core.push.PushEventBus
import com.example.template.core.push.PushMessage
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import org.koin.mp.KoinPlatform

/**
 * FCM's entry point. A push received while the app runs goes to `PushEventBus`; a notification push in
 * the background is shown by the system and arrives through the content intent when tapped
 * (`MainActivity.deliverNotificationTap`). A new token needs nothing here: the device headers read the
 * current token on every request.
 */
class AppFirebaseMessagingService : FirebaseMessagingService() {

    private val log: TagLogger = TagLogger("Push")

    override fun onMessageReceived(message: RemoteMessage) {
        KoinPlatform.getKoin().get<PushEventBus>().emit(PushMessage(data = message.data, wasTapped = false))
    }

    override fun onNewToken(token: String) {
        log.d { "FCM token rotated" }
    }
}
