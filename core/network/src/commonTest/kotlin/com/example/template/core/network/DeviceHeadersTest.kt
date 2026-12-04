package com.example.template.core.network

import com.example.template.core.testutils.readUtf8
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class DeviceHeadersTest {

    private val provider: DeviceHeadersProvider = object : DeviceHeadersProvider {
        override suspend fun headers(): Map<String, String?> =
            mapOf("X-Device-Id" to "device-1", "X-Absent" to null, "X-Empty" to " ")
    }

    private fun clientRecordingInto(requests: MutableList<HttpRequestData>): HttpClient =
        HttpClient(
            MockEngine { request: HttpRequestData ->
                requests += request
                request.body.readUtf8()
                respond(content = "", status = HttpStatusCode.OK)
            },
        ) {
            installDeviceHeaders(provider, backendBaseUrl = "https://api.example.com")
        }

    @Test
    fun `the backend receives the headers that have a value`() = runTest {
        val requests: MutableList<HttpRequestData> = mutableListOf()

        clientRecordingInto(requests).get("https://api.example.com/items")

        assertEquals("device-1", requests.single().headers["X-Device-Id"])
        assertNull(requests.single().headers["X-Absent"])
        assertFalse(requests.single().headers.contains("X-Empty"))
    }

    @Test
    fun `another host receives none of them`() = runTest {
        val requests: MutableList<HttpRequestData> = mutableListOf()

        clientRecordingInto(requests).get("https://cdn.example.com/file.pdf")

        assertNull(requests.single().headers["X-Device-Id"])
    }

    @Test
    fun `the backend on another port is another host`() = runTest {
        val requests: MutableList<HttpRequestData> = mutableListOf()

        clientRecordingInto(requests).get("https://api.example.com:8443/items")

        assertNull(requests.single().headers["X-Device-Id"])
    }
}
