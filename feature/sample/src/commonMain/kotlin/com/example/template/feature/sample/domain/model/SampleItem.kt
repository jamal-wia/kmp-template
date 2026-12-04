package com.example.template.feature.sample.domain.model

import androidx.compose.runtime.Immutable

/** One item of the sample list — the domain model the screens and use cases work with. */
@Immutable
data class SampleItem(
    val id: String,
    val title: String,
    val description: String,
    val isFavorite: Boolean,
)
