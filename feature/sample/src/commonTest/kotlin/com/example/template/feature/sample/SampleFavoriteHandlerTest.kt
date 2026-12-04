package com.example.template.feature.sample

import com.example.template.core.testutils.fixedClient
import com.example.template.core.testutils.mockClient
import com.example.template.feature.sample.data.outbox.SampleFavoriteHandler
import com.example.template.feature.sample.data.outbox.SampleFavoritePayload
import com.example.template.feature.sample.data.remote.SampleApi
import io.github.jamal_wia.kmptoolkit.uploader.AttemptContext
import io.github.jamal_wia.kmptoolkit.uploader.AttemptResult
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class SampleFavoriteHandlerTest {

    private val payload: SampleFavoritePayload = SampleFavoritePayload(itemId = "a", isFavorite = true)
    private val context: AttemptContext = AttemptContext(id = "q1", attempts = 0, uniqueKey = "a", orderingKey = "a")

    private suspend fun attemptWith(status: HttpStatusCode): AttemptResult =
        SampleFavoriteHandler(SampleApi(fixedClient(status, ""))).execute(context, payload)

    @Test
    fun `an accepted change is delivered`() = runTest {
        assertEquals(AttemptResult.Success, attemptWith(HttpStatusCode.NoContent))
    }

    @Test
    fun `a change the server refuses is dropped rather than retried forever`() = runTest {
        assertIs<AttemptResult.Drop>(attemptWith(HttpStatusCode.NotFound))
    }

    @Test
    fun `a server failure is retried`() = runTest {
        assertIs<AttemptResult.Retry>(attemptWith(HttpStatusCode.ServiceUnavailable))
    }

    @Test
    fun `no connection is retried`() = runTest {
        val handler = SampleFavoriteHandler(SampleApi(mockClient { throw kotlinx.io.IOException("offline") }))

        assertIs<AttemptResult.Retry>(handler.execute(context, payload))
    }

    @Test
    fun `a stored payload decodes back to itself`() {
        val handler = SampleFavoriteHandler(SampleApi(fixedClient(HttpStatusCode.OK, "")))

        assertEquals(payload, handler.decodePayload(handler.encodePayload(payload)))
    }
}
