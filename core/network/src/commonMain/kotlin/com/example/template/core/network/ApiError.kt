package com.example.template.core.network

import kotlinx.serialization.Serializable

/**
 * The backend's error envelope: `{"error": {"code": "...", "message": "..."}}`. Adjust to your
 * backend's shape in one place — [wrap] decodes it for every call.
 *
 * [code] is the machine-readable reason a screen branches on; [message] is for logs, never shown
 * as-is to the user (it is not localized).
 */
@Serializable
data class ApiErrorEnvelope(val error: ApiError? = null)

@Serializable
data class ApiError(
    val code: String? = null,
    val message: String? = null,
)
