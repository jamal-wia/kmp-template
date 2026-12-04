package com.example.template.core.network

import com.example.template.core.testutils.fixedClient
import com.example.template.core.testutils.mockClient
import com.example.template.core.util.ApiErrorKind
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponsePipeline
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Serializable
private data class Sample(val id: String, val name: String)

/**
 * `ApiResult.wrap` is the universal Ktor adapter every feature API class layers on top of
. The contract:
 *
 * - 2xx body → `Success(decoded)`.
 * - 4xx/5xx with our error envelope → `Failure(status, ApiError)`.
 * - 4xx/5xx with garbage body → `Failure(status, error = null)`.
 * - Network throw → `NetworkError(cause)`.
 * - Unit-typed call ignores body and just looks at the status.
 */
class ApiResultWrapTest {

    @Test
    fun `2xx with json body decodes into Success`() = runTest {
        val client = fixedClient(
            HttpStatusCode.OK,
            """{"id":"abc","name":"Ivan"}"""
        )
        val result: ApiResult<Sample> = wrap { client.get("/x") }
        val success = assertIs<ApiResult.Success<Sample>>(result)
        assertEquals("abc", success.value.id)
        assertEquals("Ivan", success.value.name)
    }

    @Test
    fun `Unit-typed wrap returns Success Unit on 204`() = runTest {
        val client = fixedClient(HttpStatusCode.NoContent, "")
        val result: ApiResult<Unit> = wrap { client.get("/x") }
        assertIs<ApiResult.Success<Unit>>(result)
    }

    @Test
    fun `4xx with our error envelope decodes into Failure with code+message`() = runTest {
        val envelope = """{"error":{"code":"INVALID_CREDENTIALS","message":"Bad login"}}"""
        val client = fixedClient(HttpStatusCode.Unauthorized, envelope)
        val result: ApiResult<Sample> = wrap { client.get("/x") }
        val failure = assertIs<ApiResult.Failure>(result)
        assertEquals(HttpStatusCode.Unauthorized, failure.status)
        assertEquals("INVALID_CREDENTIALS", failure.error?.code)
        assertEquals("Bad login", failure.error?.message)
    }

    @Test
    fun `4xx with non-envelope body still produces Failure with null error`() = runTest {
        val client = fixedClient(
            HttpStatusCode.InternalServerError,
            "<html>oops</html>",
            io.ktor.http.ContentType.Text.Html
        )
        val result: ApiResult<Sample> = wrap { client.get("/x") }
        val failure = assertIs<ApiResult.Failure>(result)
        // Caller still gets the status code so it can map to a generic 500 message.
        assertEquals(HttpStatusCode.InternalServerError, failure.status)
    }

    @Test
    fun `wrapNullable maps a 4xx with non-envelope body to Failure with null error`(): TestResult = runTest {
        val client: HttpClient = fixedClient(
            HttpStatusCode.BadGateway,
            "<html>oops</html>",
            io.ktor.http.ContentType.Text.Html,
        )
        val result: ApiResult<Sample?> = wrapNullable { client.get("/x") }
        val failure: ApiResult.Failure = assertIs<ApiResult.Failure>(result)
        assertEquals(HttpStatusCode.BadGateway, failure.status)
        assertNull(failure.error)
    }

    @Test
    fun `network failure returns NetworkError carrying the cause`() = runTest {
        val client = mockClient { throw RuntimeException("connection refused") }
        val result: ApiResult<Sample> = wrap { client.get("/x") }
        val net = assertIs<ApiResult.NetworkError>(result)
        assertNotNull(net.cause)
        assertTrue(net.cause.message?.contains("connection refused") == true)
    }

    @Test
    fun `a lost connection reads as no connection`(): TestResult = runTest {
        val client: HttpClient = mockClient { throw kotlinx.io.IOException("connection reset") }
        val net: ApiResult.NetworkError = assertIs(wrap<Sample> { client.get("/x") })
        assertFalse(net.malformedResponse)
        assertEquals(ApiErrorKind.NO_CONNECTION, net.errorKind())
    }

    /** A 2xx whose body misses a required field is a contract drift, not a lost connection. */
    @Test
    fun `a 2xx body missing a required field reads as an unreadable answer`(): TestResult = runTest {
        val client: HttpClient = fixedClient(HttpStatusCode.OK, """{"id":"abc"}""")
        val net: ApiResult.NetworkError = assertIs(wrap<Sample> { client.get("/x") })
        assertTrue(net.malformedResponse, "cause was ${net.cause}")
        assertEquals(ApiErrorKind.MALFORMED_RESPONSE, net.errorKind())
    }

    @Test
    fun `a 2xx body that is not JSON at all reads as an unreadable answer`(): TestResult = runTest {
        val client: HttpClient = fixedClient(HttpStatusCode.OK, """{"id":"abc","name":""")
        val net: ApiResult.NetworkError = assertIs(wrap<Sample> { client.get("/x") })
        assertTrue(net.malformedResponse, "cause was ${net.cause}")
    }

    @Test
    fun `wrapNullable reads a 2xx body missing a required field as an unreadable answer`(): TestResult = runTest {
        val client: HttpClient = fixedClient(HttpStatusCode.OK, """{"name":"Ivan"}""")
        val net: ApiResult.NetworkError = assertIs(wrapNullable<Sample> { client.get("/x") })
        assertEquals(ApiErrorKind.MALFORMED_RESPONSE, net.errorKind())
    }

    @Test
    fun `mapSuccess reads a wire value that is not a number as an unreadable answer`() {
        val mapped: ApiResult<Int> = ApiResult.Success("many").mapSuccess { it.toInt() }
        val net: ApiResult.NetworkError = assertIs(mapped)
        assertTrue(net.malformedResponse)
        assertEquals(ApiErrorKind.MALFORMED_RESPONSE, net.errorKind())
    }

    @Test
    fun `a serialization failure deep in the cause chain is still an unreadable answer`() {
        val deep: Exception = kotlinx.serialization.SerializationException("x")
        val wrapped: Exception = IllegalStateException("outer", RuntimeException("mid", deep))
        assertTrue(ApiResult.NetworkError(wrapped).malformedResponse)
        assertFalse(ApiResult.NetworkError(RuntimeException("dns fail")).malformedResponse)
    }

    /** A cause chain that loops back on itself (an exception whose `cause` is itself) ends the walk, not the app. */
    @Test
    fun `a looping cause chain is classified without hanging`() {
        val looping: Exception = object : Exception("loop") {
            override val cause: Throwable get() = this
        }
        assertFalse(ApiResult.NetworkError(looping).malformedResponse)
    }

    @Test
    fun `coroutine cancellation propagates instead of becoming NetworkError`() = runTest {
        val client = mockClient { throw CancellationException("scope cancelled") }
        assertFailsWith<CancellationException> {
            wrap<Sample> { client.get("/x") }
        }
    }

    @Test
    fun `wrap ends a call cancelled while its error body is read instead of reporting a Failure`(): TestResult =
        runTest {
            val client: HttpClient = errorBodyThatNeverArrives()
            var outcome: ApiResult<Sample>? = null

            val call: Job = launch { outcome = wrap<Sample> { client.get("/x") } }
            errorBodyReading.await()
            call.cancelAndJoin()

            assertNull(outcome, "a cancelled call must not go on with a result (it would overwrite fresher state)")
            assertTrue(call.isCancelled)
        }

    @Test
    fun `wrapNullable ends a call cancelled while its error body is read instead of reporting a Failure`(): TestResult =
        runTest {
            val client: HttpClient = errorBodyThatNeverArrives()
            var outcome: ApiResult<Sample?>? = null

            val call: Job = launch { outcome = wrapNullable<Sample> { client.get("/x") } }
            errorBodyReading.await()
            call.cancelAndJoin()

            assertNull(outcome, "a cancelled call must not go on with a result (it would overwrite fresher state)")
            assertTrue(call.isCancelled)
        }

    private val errorBodyReading: CompletableDeferred<Unit> = CompletableDeferred()

    /**
     * A 409 whose error envelope is still being read when the caller is cancelled (a newer request superseded it,
     * the screen closed): decoding the body suspends until the cancellation arrives.
     */
    private fun errorBodyThatNeverArrives(): HttpClient {
        val client: HttpClient = fixedClient(
            HttpStatusCode.Conflict,
            """{"error":{"code":"PATIENT_BUSY","message":"busy"}}""",
        )
        client.responsePipeline.intercept(HttpResponsePipeline.Receive) {
            errorBodyReading.complete(Unit)
            awaitCancellation()
        }
        return client
    }
}

class ApiErrorKindTest {

    @Test
    fun `statuses map to their kinds`() {
        assertEquals(ApiErrorKind.UNAUTHORIZED, ApiResult.Failure(HttpStatusCode.Unauthorized, null).errorKind())
        assertEquals(ApiErrorKind.FORBIDDEN, ApiResult.Failure(HttpStatusCode.Forbidden, null).errorKind())
        assertEquals(ApiErrorKind.NOT_FOUND, ApiResult.Failure(HttpStatusCode.NotFound, null).errorKind())
        assertEquals(ApiErrorKind.CLIENT, ApiResult.Failure(HttpStatusCode.Conflict, null).errorKind())
        assertEquals(ApiErrorKind.SERVER, ApiResult.Failure(HttpStatusCode.ServiceUnavailable, null).errorKind())
    }

    @Test
    fun `a success has no error kind`() {
        assertNull(ApiResult.Success(1).errorKind())
    }
}
