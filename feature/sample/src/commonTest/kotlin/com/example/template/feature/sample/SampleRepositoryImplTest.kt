package com.example.template.feature.sample

import com.example.template.core.outbox.OutboxTags
import com.example.template.core.testutils.mockClient
import com.example.template.core.util.ApiErrorKind
import com.example.template.feature.sample.data.SampleRepositoryImpl
import com.example.template.feature.sample.data.local.SampleItemEntity
import com.example.template.feature.sample.data.outbox.SampleFavoriteHandler
import com.example.template.feature.sample.data.outbox.SampleFavoritePayload
import com.example.template.feature.sample.data.remote.SampleApi
import com.example.template.feature.sample.domain.model.SampleItem
import io.github.jamal_wia.kmptoolkit.uploader.ConflictPolicy
import io.github.jamal_wia.kmptoolkit.uploader.UploaderItem
import io.github.jamal_wia.kmptoolkit.uploader.UploaderItemState
import io.github.jamal_wia.kmptoolkit.uploader.spi.TransactionRunner
import io.github.jamal_wia.kmptoolkit.uploader.testing.FakeUploader
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SampleRepositoryImplTest {

    private val twoItemsJson: String =
        """[{"id":"a","title":"A","description":"first"},{"id":"b","title":"B","description":"second","isFavorite":true}]"""

    private fun api(status: HttpStatusCode = HttpStatusCode.OK, body: String = twoItemsJson): SampleApi =
        SampleApi(
            mockClient {
                if (status.value >= 400) {
                    respondError(status)
                } else {
                    respond(body, status, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
                }
            },
        )

    private fun repository(
        api: SampleApi = api(),
        dao: FakeSampleItemDao = FakeSampleItemDao(),
        uploader: FakeUploader = FakeUploader(),
    ): SampleRepositoryImpl = SampleRepositoryImpl(
        api = api,
        dao = dao,
        uploader = uploader,
        favoriteHandler = SampleFavoriteHandler(api),
        transactionRunner = TransactionRunner.Direct,
    )

    @Test
    fun `a successful refresh replaces the cache in server order`() = runTest {
        val dao = FakeSampleItemDao(listOf(SampleItemEntity("old", "Old", "gone", false, 0)))
        val repository: SampleRepositoryImpl = repository(dao = dao)

        assertNull(repository.refresh())

        val items: List<SampleItem> = repository.observeItems().first()
        assertEquals(listOf("a", "b"), items.map { it.id })
        assertEquals(listOf(false, true), items.map { it.isFavorite })
    }

    @Test
    fun `a failed refresh reports the kind and keeps the cache`() = runTest {
        val cached = SampleItemEntity("a", "A", "cached", false, 0)
        val dao = FakeSampleItemDao(listOf(cached))
        val repository: SampleRepositoryImpl = repository(api = api(HttpStatusCode.ServiceUnavailable), dao = dao)

        assertEquals(ApiErrorKind.SERVER, repository.refresh())
        assertEquals(listOf(cached), dao.rows.value)
    }

    @Test
    fun `a favorite still queued wins over the server's stale value`() = runTest {
        val uploader = FakeUploader()
        val handler = SampleFavoriteHandler(api())
        uploader.emitObserved(
            listOf(
                UploaderItem(
                    id = "q1",
                    type = handler.type,
                    payload = handler.encodePayload(SampleFavoritePayload(itemId = "a", isFavorite = true)),
                    schemaVersion = handler.schemaVersion,
                    uniqueKey = "a",
                    orderingKey = "a",
                    tag = OutboxTags.SESSION,
                    state = UploaderItemState.PENDING,
                    attempts = 0,
                    nextRunAtEpochMillis = 0,
                    createdAtEpochMillis = 0,
                    lastError = null,
                ),
            ),
        )
        val repository: SampleRepositoryImpl = repository(uploader = uploader)

        repository.refresh()

        assertEquals(true, repository.observeItem("a").first()?.isFavorite)
    }

    @Test
    fun `setting a favorite writes locally and queues one change per item`() = runTest {
        val dao = FakeSampleItemDao(listOf(SampleItemEntity("a", "A", "x", false, 0)))
        val uploader = FakeUploader()
        val repository: SampleRepositoryImpl = repository(dao = dao, uploader = uploader)

        repository.setFavorite(id = "a", isFavorite = true)

        assertEquals(true, dao.rows.value.single().isFavorite)
        val queued: FakeUploader.Enqueued = uploader.enqueued.single()
        assertEquals(SampleFavoritePayload(itemId = "a", isFavorite = true), queued.payload)
        assertEquals("a", queued.uniqueKey)
        assertEquals(OutboxTags.SESSION, queued.tag)
        assertEquals(ConflictPolicy.REPLACE, queued.conflictPolicy)
    }
}
