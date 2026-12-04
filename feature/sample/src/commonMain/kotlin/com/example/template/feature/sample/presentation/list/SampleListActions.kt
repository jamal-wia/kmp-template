package com.example.template.feature.sample.presentation.list

import com.example.template.feature.sample.domain.model.SampleItem

/**
 * What the list screen can be asked to do. Every callback defaults to doing nothing, so a preview or a
 * test passes only the ones it exercises.
 */
class SampleListActions(
    val onRefresh: () -> Unit = {},
    val onItemClick: (SampleItem) -> Unit = {},
    val onFavoriteClick: (SampleItem) -> Unit = {},
    val onSettingsClick: () -> Unit = {}, // feature:settings-feature:line
)
