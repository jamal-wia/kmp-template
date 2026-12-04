package com.example.template.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Verifies the transport-failure retry policy wired into [configureAppClient]
 * ([retryTransportFailures]): a request that fails because the network is unreachable
 * ([IOException] — Android `UnknownHostException` / iOS Darwin connection errors) is retried
 * [NETWORK_MAX_RETRIES] times, while non-transport failures fail fast.
 *
 * The real production back-off ([io.ktor.client.plugins.HttpRequestRetryConfig.exponentialDelay])
 * is overridden with a zero delay here so the test exercises the retry *count* and *predicate*
 * without sleeping.
 */
class NetworkRetryTest {

    /**
     * Builds a client whose engine throws [failure] for the first [failTimes] calls, then responds
     * `200 OK`. [attempts] counts every engine invocation (initial attempt + retries).
     */
    private fun retryingClient(
        failTimes: Int,
        failure: () -> Throwable,
        attempts: IntArray,
    ): HttpClient {
        val engine = MockEngine {
            attempts[0]++
            if (attempts[0] <= failTimes) throw failure()
            respond(content = "ok", status = HttpStatusCode.OK)
        }
        return HttpClient(engine) {
            install(HttpRequestRetry) {
                retryTransportFailures()
                // Production uses exponentialDelay(); collapse it to 0 so the test doesn't sleep.
                delayMillis { 0L }
            }
        }
    }

    @Test
    fun `network failure is retried and the request eventually succeeds`() = runTest {
        val attempts = intArrayOf(0)
        // Fail exactly NETWORK_MAX_RETRIES times, then succeed — the last retry must go through.
        val client: HttpClient =
            retryingClient(NETWORK_MAX_RETRIES, { IOException("Unable to resolve host") }, attempts)

        val response: HttpResponse = client.get("https://test.local/ping")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(
            NETWORK_MAX_RETRIES + 1,
            attempts[0],
            "expected ${NETWORK_MAX_RETRIES + 1} attempts (initial + $NETWORK_MAX_RETRIES retries)",
        )
    }

    @Test
    fun `retries are capped at NETWORK_MAX_RETRIES then the failure propagates`() = runTest {
        val attempts = intArrayOf(0)
        val client: HttpClient =
            retryingClient(Int.MAX_VALUE, { IOException("Unable to resolve host") }, attempts)

        assertFailsWith<IOException> { client.get("https://test.local/ping") }
        assertEquals(
            NETWORK_MAX_RETRIES + 1,
            attempts[0],
            "must stop after the initial attempt + $NETWORK_MAX_RETRIES retries",
        )
    }

    @Test
    fun `non-transport failures are not retried`() = runTest {
        val attempts = intArrayOf(0)
        // An IllegalStateException is not an IOException — it must NOT trigger a retry.
        val client: HttpClient =
            retryingClient(Int.MAX_VALUE, { IllegalStateException("bug, not a network error") }, attempts)

        assertFailsWith<IllegalStateException> { client.get("https://test.local/ping") }
        assertEquals(1, attempts[0], "non-network errors must fail on the first attempt")
    }
}
