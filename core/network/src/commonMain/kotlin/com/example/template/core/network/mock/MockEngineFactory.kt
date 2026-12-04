package com.example.template.core.network.mock

import com.example.template.core.logger.TagLogger
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpStatusCode

private val mockLog: TagLogger = TagLogger("MockBackend")

/**
 * The in-process backend of a debug build with the mock switched on in the dev menu: every request goes
 * to the first [FeatureMockResponder] that matches it; an unmatched request answers 404 and is logged,
 * so a missing mock is visible rather than silent.
 */
fun buildMockEngine(responders: List<FeatureMockResponder>): MockEngine = MockEngine { request: HttpRequestData ->
    val responder: FeatureMockResponder? = responders.firstOrNull { it.matches(request) }
    if (responder != null) {
        with(responder) { respond(request) }
    } else {
        mockLog.w { "No mock responder for ${request.method.value} ${request.url.encodedPath}" }
        respondEmpty(HttpStatusCode.NotFound)
    }
}
