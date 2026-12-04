package com.example.template.feature.sample.data

import com.example.template.core.network.ApiResult
import com.example.template.core.network.errorKind
import com.example.template.core.outbox.OutboxTags
import com.example.template.core.util.ApiErrorKind
import com.example.template.feature.sample.data.local.SampleItemDao
import com.example.template.feature.sample.data.local.SampleItemEntity
import com.example.template.feature.sample.data.outbox.SampleFavoriteHandler
import com.example.template.feature.sample.data.outbox.SampleFavoritePayload
import com.example.template.feature.sample.data.remote.SampleApi
import com.example.template.feature.sample.data.remote.SampleItemDto
import com.example.template.feature.sample.domain.SampleRepository
import com.example.template.feature.sample.domain.model.SampleItem
import io.github.jamal_wia.kmptoolkit.uploader.ConflictPolicy
import io.github.jamal_wia.kmptoolkit.uploader.Uploader
import io.github.jamal_wia.kmptoolkit.uploader.UploaderItem
import io.github.jamal_wia.kmptoolkit.uploader.spi.TransactionRunner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal class SampleRepositoryImpl(
    private val api: SampleApi,
    private val dao: SampleItemDao,
    private val uploader: Uploader,
    private val favoriteHandler: SampleFavoriteHandler,
    private val transactionRunner: TransactionRunner,
) : SampleRepository {

    override fun observeItems(): Flow<List<SampleItem>> =
        dao.observeAll().map { entities: List<SampleItemEntity> -> entities.map { it.toDomain() } }

    override fun observeItem(id: String): Flow<SampleItem?> =
        dao.observeById(id).map { entity: SampleItemEntity? -> entity?.toDomain() }

    override suspend fun refresh(): ApiErrorKind? = when (val result: ApiResult<List<SampleItemDto>> = api.getItems()) {
        is ApiResult.Success -> {
            val pending: Map<String, Boolean> = pendingFavorites()
            val entities: List<SampleItemEntity> = result.value.mapIndexed { index: Int, dto: SampleItemDto ->
                // A change still queued is newer than what the server just sent: the server has not seen it.
                dto.toEntity(position = index).let { entity: SampleItemEntity ->
                    pending[entity.id]?.let { entity.copy(isFavorite = it) } ?: entity
                }
            }
            dao.replaceAll(entities)
            null
        }

        else -> result.errorKind()
    }

    override suspend fun setFavorite(id: String, isFavorite: Boolean) {
        // The local write and the owed request commit together, or neither does.
        transactionRunner.inTransaction {
            dao.setFavorite(id = id, isFavorite = isFavorite)
            uploader.enqueue(
                handler = favoriteHandler,
                payload = SampleFavoritePayload(itemId = id, isFavorite = isFavorite),
                uniqueKey = id,
                tag = OutboxTags.SESSION,
                conflictPolicy = ConflictPolicy.REPLACE,
            )
        }
    }

    /** The latest queued value per item; the last one queued wins. */
    private suspend fun pendingFavorites(): Map<String, Boolean> =
        uploader.observe(favoriteHandler.type).first()
            .map { item: UploaderItem -> favoriteHandler.decodePayload(item.payload) }
            .associate { payload: SampleFavoritePayload -> payload.itemId to payload.isFavorite }
}
