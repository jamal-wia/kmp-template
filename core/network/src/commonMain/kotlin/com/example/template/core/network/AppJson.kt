package com.example.template.core.network

import kotlinx.serialization.json.Json

/**
 * The one JSON configuration of the wire. `ignoreUnknownKeys`: a field the server adds does not break
 * an installed client. `explicitNulls = false`: an absent optional is not sent as `null`.
 */
val AppJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}
