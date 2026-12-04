package com.example.template.core.network

import io.ktor.client.call.body
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException

/**
 * Outcome of a backend call. Separates an HTTP failure (the server answered 4xx/5xx, usually with the
 * error envelope) from a network failure (no usable answer at all), so feature code branches on the
 * cause without parsing exceptions. Cancellation is never wrapped: it propagates.
 */
sealed interface ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>
    data class Failure(val status: HttpStatusCode, val error: ApiError?) : ApiResult<Nothing>

    /**
     * No usable answer: no network, a timeout, a refused connection — or, when [malformedResponse] is
     * `true`, a 2xx whose body this client cannot read (a contract drift). The two read differently to
     * the user: a drift is not "no connection", and retrying will not fix it.
     */
    data class NetworkError(
        val cause: Throwable,
        val malformedResponse: Boolean = cause.isResponseDecodeFailure(),
    ) : ApiResult<Nothing>
}

/**
 * The 2xx body could not be decoded: kotlinx.serialization refused it (Ktor wraps the
 * [SerializationException], hence the walk down the causes). Transport failures never carry one.
 */
@PublishedApi
internal fun Throwable.isResponseDecodeFailure(): Boolean =
    generateSequence(this) { it.cause }
        .take(MAX_CAUSE_DEPTH) // a cyclic cause chain must not hang the classification
        .any { it is SerializationException }

private const val MAX_CAUSE_DEPTH: Int = 8

/**
 * Maps a successful payload — typically wire DTO → domain model. A [transform] that throws (a value
 * that does not parse) reports [ApiResult.NetworkError] with `malformedResponse = true`, exactly what a
 * malformed JSON body produces in [wrap]: nothing above the API layer sees a raw parse exception.
 */
inline fun <T, R> ApiResult<T>.mapSuccess(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Success -> try {
        ApiResult.Success(transform(value))
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        ApiResult.NetworkError(t, malformedResponse = true)
    }

    is ApiResult.Failure -> this
    is ApiResult.NetworkError -> this
}

/** Runs [call] and classifies its outcome. `Unit` as [T] skips reading the body. */
suspend inline fun <reified T> wrap(crossinline call: suspend () -> HttpResponse): ApiResult<T> =
    try {
        val response: HttpResponse = call()
        if (response.status.isSuccess()) {
            @Suppress("UNCHECKED_CAST")
            val body: T = if (T::class == Unit::class) Unit as T else response.body()
            ApiResult.Success(body)
        } else {
            ApiResult.Failure(response.status, errorEnvelopeOrNull(response)?.error)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        ApiResult.NetworkError(t)
    }

/** [wrap] for an endpoint that answers either a body (200) or nothing (204 → `Success(null)`). */
suspend inline fun <reified T : Any> wrapNullable(crossinline call: suspend () -> HttpResponse): ApiResult<T?> =
    try {
        val response: HttpResponse = call()
        when {
            response.status == HttpStatusCode.NoContent -> ApiResult.Success(null)
            response.status.isSuccess() -> ApiResult.Success(response.body<T>())
            else -> ApiResult.Failure(response.status, errorEnvelopeOrNull(response)?.error)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        ApiResult.NetworkError(t)
    }

/**
 * The error envelope of a non-2xx answer, or null when the body is not one (a proxy's HTML page, an
 * empty body). A cancellation while reading it propagates — `runCatching` would swallow it and let a
 * cancelled call report an error.
 */
@PublishedApi
internal suspend fun errorEnvelopeOrNull(response: HttpResponse): ApiErrorEnvelope? = try {
    response.body<ApiErrorEnvelope>()
} catch (e: CancellationException) {
    throw e
} catch (_: Throwable) {
    null
}
