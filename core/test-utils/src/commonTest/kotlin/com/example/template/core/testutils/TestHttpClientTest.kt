package com.example.template.core.testutils

import com.example.template.core.testutils.network.RequestLog
import com.example.template.core.testutils.network.TestJson
import com.example.template.core.testutils.network.bodyText
import com.example.template.core.testutils.network.fakeEngine
import com.example.template.core.testutils.network.inertEngine
import com.example.template.core.testutils.network.pairEngine
import com.example.template.core.testutils.network.respondJson
import com.example.template.core.testutils.network.respondStatus
import com.example.template.core.testutils.network.respondingEngine
import com.example.template.core.testutils.network.testHttpClient
import com.example.template.core.testutils.network.unreachableEngine
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Serializable
private data class Ack(val success: String, val message: String)

class TestHttpClientTest {

    private val url: String = "https://test.local/ping"

    @Test
    fun `expectSuccess is off by default so a 4xx comes back as a response to inspect`() = runTest {
        val client: HttpClient = testHttpClient(respondingEngine(HttpStatusCode.NotFound, "{}"))

        val response: HttpResponse = client.get(url)

        assertEquals(HttpStatusCode.NotFound, response.status)
    }

    @Test
    fun `expectSuccess true makes a 4xx throw as the production client does`() = runTest {
        val client: HttpClient = testHttpClient(respondingEngine(HttpStatusCode.NotFound, "{}"), expectSuccess = true)

        assertFailsWith<ClientRequestException> { client.get(url) }
    }

    @Test
    fun `no json means no content negotiation so the body arrives as raw text`() = runTest {
        val client: HttpClient = testHttpClient(respondingEngine(body = """{"success":"true"}"""))

        assertEquals("""{"success":"true"}""", client.get(url).bodyAsText())
    }

    @Test
    fun `passing a json installs content negotiation and the body deserializes`() = runTest {
        val client: HttpClient = testHttpClient(
            respondingEngine(body = """{"success":"true","message":"ok","extra":"ignored"}"""),
            json = TestJson,
        )

        val ack: Ack = client.get(url).body()

        assertEquals("true", ack.success)
        assertEquals("ok", ack.message)
    }

    @Test
    fun `jsonDefaultContentType stamps every request and without it nothing is stamped`() = runTest {
        val stamped = RequestLog()
        testHttpClient(fakeEngine(stamped) { respondJson("{}") }, jsonDefaultContentType = true)
            .post(url) { setBody("{}") }
        assertEquals(ContentType.Application.Json, stamped.single().body.contentType)

        // Without the flag Ktor types a String body as text/plain — which is how a fixture that
        // looks like JSON reaches an endpoint that then refuses to parse it.
        val bare = RequestLog()
        testHttpClient(fakeEngine(bare) { respondJson("{}") }).post(url) { setBody("{}") }
        assertEquals(ContentType.Text.Plain, bare.single().body.contentType?.withoutParameters())
    }

    @Test
    fun `configure runs last so it can override everything above it`() = runTest {
        val client: HttpClient = testHttpClient(
            respondingEngine(HttpStatusCode.NotFound),
            expectSuccess = true,
            configure = { expectSuccess = false },
        )

        assertEquals(HttpStatusCode.NotFound, client.get(url).status)
    }

    // ── RequestLog ──────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the log records every request in order and single fails when there is not exactly one`() = runTest {
        val log = RequestLog()
        val client: HttpClient = testHttpClient(fakeEngine(log) { respondJson("{}") })

        assertNull(log.last)
        assertFailsWith<NoSuchElementException> { log.single() }

        client.get("https://test.local/a")
        client.get("https://test.local/b")

        assertEquals(2, log.size)
        assertEquals(listOf("/a", "/b"), log.requests.map { it.url.encodedPath })
        assertEquals("/b", log.last?.url?.encodedPath)
        assertFailsWith<IllegalArgumentException> { log.single() }
    }

    @Test
    fun `clearing the log lets an assertion talk about what happened since`() = runTest {
        val log = RequestLog()
        val client: HttpClient = testHttpClient(fakeEngine(log) { respondJson("{}") })
        client.get("https://test.local/a")

        log.clear()
        client.get("https://test.local/b")

        assertEquals("/b", log.single().url.encodedPath)
    }

    @Test
    fun `a log can be attached to a bespoke handler without giving up either`() = runTest {
        val log = RequestLog()
        var calls = 0
        val client: HttpClient = testHttpClient(
            fakeEngine(log) {
                calls++
                if (calls > 1) respondStatus(HttpStatusCode.InternalServerError) else respondJson("{}")
            },
        )

        assertEquals(HttpStatusCode.OK, client.get(url).status)
        assertEquals(HttpStatusCode.InternalServerError, client.get(url).status)
        assertEquals(2, log.size)
    }

    // ── Engines ─────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `respondJson declares the content type that content negotiation needs`() = runTest {
        val client: HttpClient = testHttpClient(respondingEngine(body = "{}"))

        val response: HttpResponse = client.get(url)

        assertEquals(
            ContentType.Application.Json.toString(),
            response.headers[HttpHeaders.ContentType],
        )
    }

    @Test
    fun `pairEngine answers with the status and body its handler chose for that request`() = runTest {
        val client: HttpClient = testHttpClient(
            pairEngine { request ->
                if (request.url.encodedPath == "/missing") {
                    HttpStatusCode.NotFound to "{}"
                } else {
                    HttpStatusCode.OK to """{"ok":"true"}"""
                }
            },
        )

        assertEquals(HttpStatusCode.NotFound, client.get("https://test.local/missing").status)
        assertEquals("""{"ok":"true"}""", client.get("https://test.local/found").bodyAsText())
    }

    @Test
    fun `the inert engine answers everything with 200 and an empty body`() = runTest {
        val client: HttpClient = testHttpClient(inertEngine())

        val response: HttpResponse = client.get(url)

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("", response.bodyAsText())
    }

    @Test
    fun `the unreachable engine throws rather than answering an error status`() = runTest {
        // A network that is not there is not the same as a server that said no, and the code under
        // test is allowed to tell them apart.
        val client: HttpClient = testHttpClient(unreachableEngine("no route to host"))

        val failure: IllegalStateException = assertFailsWith { client.get(url) }

        assertEquals("no route to host", failure.message)
    }

    @Test
    fun `respondStatus sends an error through Ktor's error path and a success as an empty body`() = runTest {
        val ok: HttpClient = testHttpClient(fakeEngine { respondStatus(HttpStatusCode.NoContent) })
        assertEquals(HttpStatusCode.NoContent, ok.get(url).status)

        val bad: HttpClient = testHttpClient(fakeEngine { respondStatus(HttpStatusCode.Forbidden) })
        assertEquals(HttpStatusCode.Forbidden, bad.get(url).status)
    }

    // ── bodyText ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `bodyText reads a text body`() = runTest {
        val log = RequestLog()
        val client: HttpClient = testHttpClient(fakeEngine(log) { respondJson("{}") })

        client.post(url) {
            contentType(ContentType.Application.Json)
            setBody("""{"a":"1"}""")
        }

        assertEquals("""{"a":"1"}""", log.single().bodyText())
    }

    @Test
    fun `bodyText reads a byte-array body`() = runTest {
        val log = RequestLog()
        val client: HttpClient = testHttpClient(fakeEngine(log) { respondJson("{}") })

        client.post(url) { setBody("bytes".encodeToByteArray()) }

        assertEquals("bytes", log.single().bodyText())
    }

    @Test
    fun `bodyText drains a streamed body concurrently with its writer`() = runTest {
        // The branch the shared helper exists for, and the one the previous version of this test
        // missed: a ByteArray body takes the one-line path, so the concurrent drain never ran. A
        // multipart body is written through a channel, and reading it only after the writer finishes
        // deadlocks on that channel's bounded buffer once the body outgrows it — which is every real
        // file upload.
        val log = RequestLog()
        val client: HttpClient = testHttpClient(fakeEngine(log) { respondJson("{}") })
        val payload: ByteArray = ByteArray(200_000) { 'x'.code.toByte() }

        client.post(url) {
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append("name", "recording")
                        append(
                            "file",
                            payload,
                            Headers.build {
                                append(HttpHeaders.ContentDisposition, "filename=\"a.wav\"")
                            },
                        )
                    },
                ),
            )
        }

        val body: String = log.single().bodyText()
        assertTrue(body.contains("recording"), "the text part is missing from the drained body")
        assertTrue(body.contains("a.wav"), "the file part's headers are missing from the drained body")
        assertTrue(body.length > payload.size, "the streamed payload was not drained in full")
    }

    @Test
    fun `bodyText reads an empty body as the empty string`() = runTest {
        val log = RequestLog()
        val client: HttpClient = testHttpClient(fakeEngine(log) { respondJson("{}") })

        client.get(url)

        assertTrue(log.single().bodyText().isEmpty())
    }
}
