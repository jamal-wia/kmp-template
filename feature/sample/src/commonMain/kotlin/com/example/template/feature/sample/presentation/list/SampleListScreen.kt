package com.example.template.feature.sample.presentation.list

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.example.template.core.designsystem.component.state.AppEmptyState
import com.example.template.core.designsystem.component.state.AppErrorState
import com.example.template.core.designsystem.component.state.AppInlineErrorFooter
import com.example.template.core.designsystem.component.state.AppLoadingState
import com.example.template.core.designsystem.component.topbar.AppTopBar
import com.example.template.core.designsystem.resources.ic_settings
import com.example.template.core.designsystem.theme.AppPreviewTheme
import com.example.template.core.designsystem.theme.AppTheme
import com.example.template.core.designsystem.util.toUiText
import com.example.template.core.testing.TestTags
import com.example.template.core.util.ApiErrorKind
import com.example.template.core.util.asString
import com.example.template.core.util.immutableListOf
import com.example.template.feature.sample.domain.model.SampleItem
import com.example.template.feature.sample.presentation.detail.favoriteLabel
import com.example.template.feature.sample.resources.Res
import com.example.template.feature.sample.resources.sample_list_title
import com.example.template.feature.sample.resources.sample_settings // feature:settings-feature:line
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.example.template.core.designsystem.resources.Res as DesignRes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SampleListContent(
    state: SampleListState,
    actions: SampleListActions,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.testTag(TestTags.SampleList.ROOT),
        containerColor = AppTheme.colors.background,
        topBar = {
            AppTopBar(
                title = stringResource(Res.string.sample_list_title),
                // feature:settings-feature:begin
                actions = {
                    IconButton(
                        onClick = actions.onSettingsClick,
                        modifier = Modifier.testTag(TestTags.SampleList.SETTINGS_BUTTON),
                    ) {
                        Icon(
                            painter = painterResource(DesignRes.drawable.ic_settings),
                            contentDescription = stringResource(Res.string.sample_settings),
                        )
                    }
                },
                // feature:settings-feature:end
            )
        },
    ) { padding ->
        val contentModifier: Modifier = Modifier.padding(padding).fillMaxSize()
        val error: ApiErrorKind? = state.error
        when {
            state.items.isEmpty() && (!state.isLoaded || state.isRefreshing) -> AppLoadingState(contentModifier)
            state.items.isEmpty() && error != null ->
                AppErrorState(
                    message = error.toUiText().asString(),
                    onRetry = actions.onRefresh,
                    modifier = contentModifier,
                )

            else -> PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = actions.onRefresh,
                modifier = contentModifier,
            ) {
                if (state.items.isEmpty()) {
                    AppEmptyState()
                } else {
                    ItemList(state = state, actions = actions)
                }
            }
        }
    }
}

@Composable
private fun ItemList(state: SampleListState, actions: SampleListActions) {
    val error: ApiErrorKind? = state.error
    LazyColumn(modifier = Modifier.fillMaxSize().testTag(TestTags.SampleList.LIST)) {
        items(items = state.items, key = { item: SampleItem -> item.id }) { item: SampleItem ->
            ItemRow(
                item = item,
                onClick = { actions.onItemClick(item) },
                onFavoriteClick = { actions.onFavoriteClick(item) },
                modifier = Modifier.animateItem(),
            )
            HorizontalDivider(color = AppTheme.colors.outlineVariant)
        }
        if (error != null) {
            item(key = "error-footer") {
                AppInlineErrorFooter(message = error.toUiText().asString(), onRetry = actions.onRefresh)
            }
        }
    }
}

@Composable
private fun ItemRow(
    item: SampleItem,
    onClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = AppTheme.spacing.md, vertical = AppTheme.spacing.smMd)
            .testTag(TestTags.SampleList.item(item.id)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.md),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = item.title, style = AppTheme.typography.titleMedium, color = AppTheme.colors.textPrimary)
            Text(
                text = item.description,
                style = AppTheme.typography.bodyMedium,
                color = AppTheme.colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(onClick = onFavoriteClick) {
            Text(stringResource(favoriteLabel(item.isFavorite)))
        }
    }
}

@Preview
@Composable
private fun SampleListContentPreview() {
    AppPreviewTheme {
        SampleListContent(
            state = SampleListState(
                items = immutableListOf(
                    SampleItem(id = "1", title = "First", description = "A description", isFavorite = true),
                    SampleItem(id = "2", title = "Second", description = "Another description", isFavorite = false),
                ),
                isLoaded = true,
                error = ApiErrorKind.NO_CONNECTION,
            ),
            actions = SampleListActions(),
        )
    }
}
