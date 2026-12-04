package com.example.template.feature.sample.presentation.list

import androidx.compose.runtime.Immutable
import com.example.template.core.util.ApiErrorKind
import com.example.template.core.util.EmptyImmutableList
import com.example.template.core.util.ImmutableList
import com.example.template.feature.sample.domain.model.SampleItem

/**
 * Everything the list screen draws. One immutable value, replaced with `copy` — never mutated.
 *
 * @param isLoaded whether the cache has answered at least once; before that the screen shows a
 *   spinner rather than "empty".
 * @param error the last refresh failure; shown over an empty list as a full-screen error, under a
 *   non-empty one as a footer.
 */
@Immutable
data class SampleListState(
    val items: ImmutableList<SampleItem> = EmptyImmutableList,
    val isLoaded: Boolean = false,
    val isRefreshing: Boolean = false,
    val error: ApiErrorKind? = null,
)
