package com.example.template.feature.sample

import com.example.template.feature.sample.data.local.SampleItemDao
import com.example.template.feature.sample.data.local.SampleItemEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** An in-memory DAO: the same contract as Room's, without a database. */
class FakeSampleItemDao(initial: List<SampleItemEntity> = emptyList()) : SampleItemDao {

    val rows: MutableStateFlow<List<SampleItemEntity>> = MutableStateFlow(initial)

    override fun observeAll(): Flow<List<SampleItemEntity>> = rows.map { list -> list.sortedBy { it.position } }

    override fun observeById(id: String): Flow<SampleItemEntity?> = rows.map { list -> list.firstOrNull { it.id == id } }

    override suspend fun insertAll(items: List<SampleItemEntity>) {
        val ids: Set<String> = items.map { it.id }.toSet()
        rows.value = rows.value.filterNot { it.id in ids } + items
    }

    override suspend fun setFavorite(id: String, isFavorite: Boolean) {
        rows.value = rows.value.map { if (it.id == id) it.copy(isFavorite = isFavorite) else it }
    }

    override suspend fun deleteAll() {
        rows.value = emptyList()
    }

    override suspend fun replaceAll(items: List<SampleItemEntity>) {
        rows.value = items
    }
}
