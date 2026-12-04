package com.example.template.feature.sample.data.remote

import kotlinx.serialization.Serializable

/** The wire shape of an item. Wire DTOs stay in `data/remote`; nothing above the data layer sees them. */
@Serializable
data class SampleItemDto(
    val id: String,
    val title: String,
    val description: String,
    val isFavorite: Boolean = false,
)

@Serializable
data class FavoriteRequest(val isFavorite: Boolean)
