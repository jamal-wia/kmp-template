package com.example.template.core.network

import com.example.template.core.util.ApiErrorKind
import io.ktor.http.HttpStatusCode

/** The [ApiErrorKind] of a failed result; `null` for a success. */
fun ApiResult<*>.errorKind(): ApiErrorKind? = when (this) {
    is ApiResult.Success -> null
    is ApiResult.NetworkError ->
        if (malformedResponse) ApiErrorKind.MALFORMED_RESPONSE else ApiErrorKind.NO_CONNECTION

    is ApiResult.Failure -> when {
        status == HttpStatusCode.Unauthorized -> ApiErrorKind.UNAUTHORIZED
        status == HttpStatusCode.Forbidden -> ApiErrorKind.FORBIDDEN
        status == HttpStatusCode.NotFound -> ApiErrorKind.NOT_FOUND
        status.value >= HttpStatusCode.InternalServerError.value -> ApiErrorKind.SERVER
        else -> ApiErrorKind.CLIENT
    }
}
