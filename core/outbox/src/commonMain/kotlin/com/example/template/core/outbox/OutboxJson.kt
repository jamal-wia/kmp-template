package com.example.template.core.outbox

import kotlinx.serialization.json.Json

/**
 * How a queued payload is written to and read from the outbox table. Storage, not the wire: payloads
 * are the app's own records. There is no naming strategy, so persisted keys are the Kotlin property
 * names — renaming a payload property strands every row already holding it. `ignoreUnknownKeys` plus a
 * defaulted property lets a payload gain a field without parking the rows written before it.
 */
val OutboxJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}
