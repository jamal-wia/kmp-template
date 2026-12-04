package com.example.template.core.testutils.network

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.engine.mock.respondOk
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.io.readByteArray

/**
 * Records into [log] (when given), then answers with [handler].
 *
 * Ktor answers on `Dispatchers.IO` unless told otherwise, so a test that waits for the answer with `runCurrent()` or
 * `advanceUntilIdle()` races a real thread. Pass a test dispatcher of the test's scheduler as [dispatcher] and the
 * answer is delivered by the scheduler, in the round that asks for it (README_FLAKY_TESTS.md, F-W2).
 */
fun fakeEngine(
    log: RequestLog? = null,
    dispatcher: CoroutineDispatcher? = null,
    handler: MockRequestHandler,
): HttpClientEngine = MockEngine(
    MockEngineConfig().apply {
        this.dispatcher = dispatcher
        addHandler { request: HttpRequestData ->
            log?.record(request)
            handler(request)
        }
    },
)

/** Answers every request with [status] and [body], declared as JSON. */
fun respondingEngine(
    status: HttpStatusCode = HttpStatusCode.OK,
    body: String = "",
    log: RequestLog? = null,
    dispatcher: CoroutineDispatcher? = null,
): HttpClientEngine = fakeEngine(log, dispatcher) { respondJson(body, status) }

/** Answers each request with whatever [handler] returns for it — the status/body pair shape. */
fun pairEngine(
    log: RequestLog? = null,
    dispatcher: CoroutineDispatcher? = null,
    handler: suspend (HttpRequestData) -> Pair<HttpStatusCode, String>,
): HttpClientEngine = fakeEngine(log, dispatcher) { request: HttpRequestData ->
    val (status: HttpStatusCode, body: String) = handler(request)
    respondJson(body, status)
}

/** Answers every request with `200 OK` and an empty body. */
fun inertEngine(): HttpClientEngine = MockEngine { respondOk() }

/**
 * Fails every request by throwing [message] from inside the engine.
 *
 * The network being *unreachable* is not the same as the server answering an error, and the code
 * under test is allowed to tell them apart — so this throws rather than returning a 5xx.
 */
fun unreachableEngine(message: String): HttpClientEngine = MockEngine { error(message) }

/**
 * Responds with [body] and [status], declaring `Content-Type: application/json`.
 *
 * The header is not decoration: without it `ContentNegotiation` does not deserialize the body, and the
 * test fails somewhere that does not mention the header at all.
 *
 * Only for bodies that really are JSON. A `204` with no content, or an image, keeps its own `respond`.
 */
fun MockRequestHandleScope.respondJson(
    body: String,
    status: HttpStatusCode = HttpStatusCode.OK,
): HttpResponseData = respond(
    content = body,
    status = status,
    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
)

/** Responds with [status] and no body — an error status through Ktor's own error path. */
fun MockRequestHandleScope.respondStatus(status: HttpStatusCode): HttpResponseData =
    if (status.isSuccess()) respond(content = "", status = status) else respondError(status)

private fun HttpStatusCode.isSuccess(): Boolean = value in SUCCESS_RANGE

private val SUCCESS_RANGE: IntRange = 200..299

/**
 * The request's body as text, whatever shape it arrived in.
 *
 * The superset of the four private copies in the suite, so one import serves a plain JSON body, a
 * byte array and a streamed multipart upload alike. A multipart body is drained **concurrently** with
 * the writer: reading it after `writeTo` returns deadlocks on the channel's bounded buffer once the
 * body is larger than the buffer, which is exactly the case a file-upload test exercises.
 *
 * A body of some other shape reads as `""` rather than throwing. Where the body's *type* is itself the
 * assertion, the existing `as TextContent` cast says so better than this does — keep it.
 */
suspend fun HttpRequestData.bodyText(): String = when (val content: OutgoingContent = body) {
    is TextContent -> content.text
    is OutgoingContent.ByteArrayContent -> content.bytes().decodeToString()
    is OutgoingContent.WriteChannelContent -> coroutineScope {
        val channel: ByteChannel = ByteChannel()
        launch {
            content.writeTo(channel)
            channel.flushAndClose()
        }
        channel.readRemaining().readByteArray().decodeToString()
    }

    else -> ""
}
