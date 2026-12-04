package com.example.template.core.designsystem.util

import com.example.template.core.designsystem.resources.Res
import com.example.template.core.designsystem.resources.error_client
import com.example.template.core.designsystem.resources.error_forbidden
import com.example.template.core.designsystem.resources.error_malformed_response
import com.example.template.core.designsystem.resources.error_no_connection
import com.example.template.core.designsystem.resources.error_not_found
import com.example.template.core.designsystem.resources.error_server
import com.example.template.core.designsystem.resources.error_unauthorized
import com.example.template.core.util.ApiErrorKind
import com.example.template.core.util.UiText

/** The localized message for a failed call, shared by every screen. */
fun ApiErrorKind.toUiText(): UiText = UiText.Resource(
    when (this) {
        ApiErrorKind.NO_CONNECTION -> Res.string.error_no_connection
        ApiErrorKind.MALFORMED_RESPONSE -> Res.string.error_malformed_response
        ApiErrorKind.UNAUTHORIZED -> Res.string.error_unauthorized
        ApiErrorKind.FORBIDDEN -> Res.string.error_forbidden
        ApiErrorKind.NOT_FOUND -> Res.string.error_not_found
        ApiErrorKind.CLIENT -> Res.string.error_client
        ApiErrorKind.SERVER -> Res.string.error_server
    },
)
