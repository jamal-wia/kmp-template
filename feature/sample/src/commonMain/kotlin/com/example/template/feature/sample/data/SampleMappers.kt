package com.example.template.feature.sample.data

import com.example.template.feature.sample.data.local.SampleItemEntity
import com.example.template.feature.sample.data.remote.SampleItemDto
import com.example.template.feature.sample.domain.model.SampleItem

internal fun SampleItemDto.toEntity(position: Int): SampleItemEntity = SampleItemEntity(
    id = id,
    title = title,
    description = description,
    isFavorite = isFavorite,
    position = position,
)

internal fun SampleItemEntity.toDomain(): SampleItem = SampleItem(
    id = id,
    title = title,
    description = description,
    isFavorite = isFavorite,
)
