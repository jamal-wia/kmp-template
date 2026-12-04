package com.example.template.core.testutils.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * The `Json` 46 of the suite's ContentNegotiation installs use.
 *
 * Deliberately **not** the production `JsonDefault`: a test that decodes a fixture through the lenient
 * instance and one that decodes it through the production instance are asking different questions,
 * and several tests exist precisely because the answers differ. A call site keeps naming the instance
 * it means.
 */
val TestJson: Json = Json { ignoreUnknownKeys = true }

/**
 * An [HttpClient] over [engine], configured the way the suite's own clients are.
 *
 * Every parameter defaults to the **bare** client, not to production's configuration:
 *
 * - [expectSuccess] stays `false`, which is Ktor's own default, and is only assigned when `true`.
 *   Production sets it, but a large group of tests exists to inspect a raw 4xx or 5xx response —
 *   defaulting it to `true` would turn each of those into a throwing test and change its verdict.
 * - [json] is `null`, meaning no `ContentNegotiation` at all. Several tests deliberately read a raw
 *   body; installing negotiation for them would change what the engine is asked for.
 * - [jsonDefaultContentType] installs `defaultRequest { contentType(Application.Json) }`, which the
 *   clients that mirror production carry and the rest do not.
 * - [configure] is the escape hatch for the two shapes that carry something else — a retry policy, the
 *   shared production configuration — applied last so it can override anything above.
 */
fun testHttpClient(
    engine: HttpClientEngine,
    json: Json? = null,
    expectSuccess: Boolean = false,
    jsonDefaultContentType: Boolean = false,
    configure: HttpClientConfig<*>.() -> Unit = {},
): HttpClient = HttpClient(engine) {
    if (expectSuccess) this.expectSuccess = true
    json?.let { instance: Json -> install(ContentNegotiation) { json(instance) } }
    if (jsonDefaultContentType) defaultRequest { contentType(ContentType.Application.Json) }
    configure()
}

/** A client that answers everything with `200 OK` and an empty body, for a dependency nothing asserts on. */
fun inertHttpClient(): HttpClient = testHttpClient(inertEngine())
