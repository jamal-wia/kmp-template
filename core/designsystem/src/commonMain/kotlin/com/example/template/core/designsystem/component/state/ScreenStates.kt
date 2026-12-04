package com.example.template.core.designsystem.component.state

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.example.template.core.designsystem.component.button.AppSecondaryButton
import com.example.template.core.designsystem.component.button.AppTextButton
import com.example.template.core.designsystem.resources.Res
import com.example.template.core.designsystem.resources.common_empty
import com.example.template.core.designsystem.resources.common_loading
import com.example.template.core.designsystem.resources.common_retry
import com.example.template.core.designsystem.theme.AppTheme
import com.example.template.core.testing.TestTags
import org.jetbrains.compose.resources.stringResource

/** A whole-screen spinner, announced to screen readers. */
@Composable
fun AppLoadingState(modifier: Modifier = Modifier) {
    val description: String = stringResource(Res.string.common_loading)
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(TestTags.Common.LOADING)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

/** A whole-screen error with a retry — for a screen that has nothing else to show. */
@Composable
fun AppErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(AppTheme.spacing.lg)
            .testTag(TestTags.Common.ERROR_STATE),
        verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.md, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = AppTheme.typography.bodyLarge,
            color = AppTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        AppSecondaryButton(
            text = stringResource(Res.string.common_retry),
            onClick = onRetry,
            modifier = Modifier.testTag(TestTags.Common.RETRY_BUTTON),
        )
    }
}

/** The empty-list state; [message] defaults to a generic "nothing here yet". */
@Composable
fun AppEmptyState(
    modifier: Modifier = Modifier,
    message: String = stringResource(Res.string.common_empty),
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(AppTheme.spacing.lg)
            .testTag(TestTags.Common.EMPTY_STATE),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            style = AppTheme.typography.bodyLarge,
            color = AppTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * The error of a list that already shows content — a failed refresh or next page: one line at the
 * bottom, the content stays.
 */
@Composable
fun AppInlineErrorFooter(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(AppTheme.spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = AppTheme.typography.bodyMedium,
            color = AppTheme.colors.error,
            textAlign = TextAlign.Center,
        )
        AppTextButton(text = stringResource(Res.string.common_retry), onClick = onRetry)
    }
}
