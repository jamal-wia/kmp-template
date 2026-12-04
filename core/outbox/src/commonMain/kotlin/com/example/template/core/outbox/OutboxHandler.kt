package com.example.template.core.outbox

import io.github.jamal_wia.kmptoolkit.uploader.UploaderHandler
import kotlinx.serialization.KSerializer

/**
 * A kmptoolkit-uploader handler whose payload is stored with kotlinx.serialization in [OutboxJson].
 * Implement [payloadSerializer]; [type], `retryPolicy`, `constraintKeys`, `orderingKey` and `execute`
 * are kmptoolkit-uploader's contract. Bind each handler in its feature's Koin module with
 * `bind UploaderHandler::class` — the engine collects them all.
 */
interface OutboxHandler<P : Any> : UploaderHandler<P> {

    /** How a payload is stored. Changing what it produces changes what queued rows decode to. */
    val payloadSerializer: KSerializer<P>

    override fun encodePayload(payload: P): String = OutboxJson.encodeToString(payloadSerializer, payload)

    override fun decodePayload(raw: String): P = OutboxJson.decodeFromString(payloadSerializer, raw)
}
