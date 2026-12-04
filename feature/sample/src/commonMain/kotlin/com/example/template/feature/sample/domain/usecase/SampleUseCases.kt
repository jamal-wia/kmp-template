package com.example.template.feature.sample.domain.usecase

import com.example.template.core.util.ApiErrorKind
import com.example.template.feature.sample.domain.SampleRepository
import com.example.template.feature.sample.domain.model.SampleItem
import kotlinx.coroutines.flow.Flow

/**
 * The use cases of the sample feature: one operation each, invoked like a function. A component talks
 * to use cases, never to the repository — so a rule that spans repositories, or a check before a call,
 * has one obvious home, and a screen's test fakes exactly what the screen uses.
 */
class ObserveSampleItemsUseCase(private val repository: SampleRepository) {
    operator fun invoke(): Flow<List<SampleItem>> = repository.observeItems()
}

class ObserveSampleItemUseCase(private val repository: SampleRepository) {
    operator fun invoke(id: String): Flow<SampleItem?> = repository.observeItem(id)
}

class RefreshSampleItemsUseCase(private val repository: SampleRepository) {
    suspend operator fun invoke(): ApiErrorKind? = repository.refresh()
}

class ToggleFavoriteUseCase(private val repository: SampleRepository) {
    suspend operator fun invoke(item: SampleItem) {
        repository.setFavorite(id = item.id, isFavorite = !item.isFavorite)
    }
}
