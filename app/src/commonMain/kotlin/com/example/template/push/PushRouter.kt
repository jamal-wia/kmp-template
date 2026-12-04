package com.example.template.push

import com.example.template.core.logger.TagLogger
import com.example.template.core.push.PushMessage

private val pushLog: TagLogger = TagLogger("Push")

/**
 * What a push does once it reaches the app — the single collector of `PushEventBus`, started by the app
 * root. Route on the payload's data keys: open a screen for a tapped push, tell a feature to refresh
 * for a silent one. The template only logs.
 */
internal class PushRouter {
    fun route(message: PushMessage) {
        pushLog.i { "Push received (tapped=${message.wasTapped}, keys=${message.data.keys})" }
    }
}
