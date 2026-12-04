package com.example.template.feature.sample.domain

import com.example.template.core.util.ApiErrorKind
import com.example.template.feature.sample.domain.model.SampleItem
import kotlinx.coroutines.flow.Flow

/**
 * The sample feature's data, offline-first: the database is the source of truth the screens observe,
 * the network only refreshes it. A screen shows what is cached at once and replaces it when a refresh
 * lands.
 */
interface SampleRepository {
    fun observeItems(): Flow<List<SampleItem>>
    fun observeItem(id: String): Flow<SampleItem?>

    /** Fetches the list and replaces the cache. `null` on success, the reason otherwise. */
    suspend fun refresh(): ApiErrorKind?

    /** Flips the flag locally at once and queues the change for the backend (the outbox). */
    suspend fun setFavorite(id: String, isFavorite: Boolean)
}
