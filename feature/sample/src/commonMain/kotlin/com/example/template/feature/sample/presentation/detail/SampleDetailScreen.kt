package com.example.template.feature.sample.presentation.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.example.template.core.designsystem.component.button.AppPrimaryButton
import com.example.template.core.designsystem.component.state.AppEmptyState
import com.example.template.core.designsystem.component.state.AppLoadingState
import com.example.template.core.designsystem.component.topbar.AppTopBar
import com.example.template.core.designsystem.theme.AppPreviewTheme
import com.example.template.core.designsystem.theme.AppTheme
import com.example.template.core.testing.TestTags
import com.example.template.feature.sample.domain.model.SampleItem
import com.example.template.feature.sample.resources.Res
import com.example.template.feature.sample.resources.sample_detail_missing
import com.example.template.feature.sample.resources.sample_detail_title
import com.example.template.feature.sample.resources.sample_favorite_add
import com.example.template.feature.sample.resources.sample_favorite_remove
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.tooling.preview.Preview

@Composable
fun SampleDetailContent(
    state: SampleDetailState,
    onBack: () -> Unit,
    onFavoriteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.testTag(TestTags.SampleDetail.ROOT),
        containerColor = AppTheme.colors.background,
        topBar = { AppTopBar(title = stringResource(Res.string.sample_detail_title), onBack = onBack) },
    ) { padding ->
        val contentModifier: Modifier = Modifier.padding(padding).fillMaxSize()
        val item: SampleItem? = state.item
        when {
            item != null -> ItemDetails(item = item, onFavoriteClick = onFavoriteClick, modifier = contentModifier)
            state.isMissing -> AppEmptyState(
                modifier = contentModifier,
                message = stringResource(Res.string.sample_detail_missing),
            )
            else -> AppLoadingState(contentModifier)
        }
    }
}

@Composable
private fun ItemDetails(item: SampleItem, onFavoriteClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(AppTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.md),
    ) {
        Text(
            text = item.title,
            style = AppTheme.typography.headlineMediumSemiBold,
            color = AppTheme.colors.textPrimary,
            modifier = Modifier.testTag(TestTags.SampleDetail.TITLE),
        )
        Text(
            text = item.description,
            style = AppTheme.typography.bodyLarge,
            color = AppTheme.colors.textSecondary,
            modifier = Modifier.testTag(TestTags.SampleDetail.DESCRIPTION),
        )
        AppPrimaryButton(
            text = stringResource(favoriteLabel(item.isFavorite)),
            onClick = onFavoriteClick,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

internal fun favoriteLabel(isFavorite: Boolean): StringResource =
    if (isFavorite) Res.string.sample_favorite_remove else Res.string.sample_favorite_add

@Preview
@Composable
private fun SampleDetailContentPreview() {
    AppPreviewTheme {
        SampleDetailContent(
            state = SampleDetailState(
                item = SampleItem(id = "1", title = "First", description = "Details", isFavorite = false),
            ),
            onBack = {},
            onFavoriteClick = {},
        )
    }
}
