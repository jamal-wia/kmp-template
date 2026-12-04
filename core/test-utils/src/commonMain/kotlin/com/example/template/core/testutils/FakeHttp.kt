package com.example.template.core.testutils

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.header
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json

/** The base URL [mockClient] resolves relative requests against. */
const val TEST_BASE_URL: String = "https://test.local"

/** The same JSON settings as the app's `AppJson`, repeated so this kit does not depend on `:core:network`. */
private val TestJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

/**
 * A Ktor client whose engine routes every request through [handler], configured like the app's client
 * (JSON, base URL, `expectSuccess = false`), so a feature's API class is tested unchanged.
 */
fun mockClient(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): HttpClient =
    HttpClient(MockEngine(handler)) {
        install(ContentNegotiation) { json(TestJson) }
        defaultRequest {
            url(TEST_BASE_URL)
            header(HttpHeaders.Accept, ContentType.Application.Json.toString())
        }
        expectSuccess = false
    }

/** The common case: every request is answered with [body] and [status]. */
fun fixedClient(
    status: HttpStatusCode,
    body: String,
    contentType: ContentType = ContentType.Application.Json,
): HttpClient = mockClient { _: HttpRequestData ->
    respond(content = body, status = status, headers = headersOf(HttpHeaders.ContentType, contentType.toString()))
}

/** What an API call put on the wire. */
class RecordedRequest(val path: String, val method: String, val body: String)

/**
 * Runs [call] against a client that answers every request with [responseJson] and returns what the
 * client sent. Mapping tests prove a DTO converts; this proves the API class actually sends it.
 */
suspend fun recordRequest(
    responseJson: String = "{}",
    status: HttpStatusCode = HttpStatusCode.OK,
    call: suspend (HttpClient) -> Unit,
): RecordedRequest {
    var recorded: RecordedRequest? = null
    val client: HttpClient = mockClient { request: HttpRequestData ->
        recorded = RecordedRequest(
            path = request.url.encodedPath,
            method = request.method.value,
            body = request.body.readUtf8(),
        )
        respond(
            content = responseJson,
            status = status,
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
        )
    }
    call(client)
    return requireNotNull(recorded) { "the call under test sent no request" }
}

/** Reads a mock request's body as UTF-8. */
suspend fun OutgoingContent.readUtf8(): String = when (this) {
    is OutgoingContent.ByteArrayContent -> bytes().decodeToString()
    is OutgoingContent.ReadChannelContent -> readFrom().readRemaining().readByteArray().decodeToString()
    else -> ""
}
