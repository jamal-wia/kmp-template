package com.example.template.core.network.mock

import com.example.template.core.network.AppJson
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf

/**
 * One feature's slice of the in-process mock backend: [buildMockEngine] hands a request to the first
 * responder whose [matches] says yes. Each feature binds its own responder in Koin
 * (`factory { SampleMockResponder() } bind FeatureMockResponder::class`), so the mock grows with the
 * features and the app can run with no backend at all.
 */
interface FeatureMockResponder {
    fun matches(request: HttpRequestData): Boolean
    suspend fun MockRequestHandleScope.respond(request: HttpRequestData): HttpResponseData
}

fun MockRequestHandleScope.respondJson(
    json: String,
    status: HttpStatusCode = HttpStatusCode.OK,
): HttpResponseData = respond(
    content = json,
    status = status,
    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
)

inline fun <reified T> MockRequestHandleScope.respondJson(
    value: T,
    status: HttpStatusCode = HttpStatusCode.OK,
): HttpResponseData = respondJson(AppJson.encodeToString(value), status)

fun MockRequestHandleScope.respondEmpty(status: HttpStatusCode = HttpStatusCode.NoContent): HttpResponseData =
    respond(content = "", status = status)

/** The backend's error envelope, see `ApiErrorEnvelope`. */
fun MockRequestHandleScope.respondError(
    status: HttpStatusCode,
    code: String,
    message: String,
): HttpResponseData = respondJson("""{"error":{"code":"$code","message":"$message"}}""", status = status)
