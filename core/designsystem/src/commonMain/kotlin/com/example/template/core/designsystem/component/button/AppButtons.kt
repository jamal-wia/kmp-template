package com.example.template.core.designsystem.component.button

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.template.core.designsystem.theme.AppTheme

/**
 * The screen's main action. [isLoading] replaces the label with a spinner and blocks clicks, so a
 * double tap cannot send a request twice. The height is a minimum: a long label at a large font scale
 * wraps instead of clipping.
 */
@Composable
fun AppPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !isLoading,
        shape = AppTheme.shapes.large,
        modifier = modifier.heightIn(min = AppTheme.sizes.control),
    ) {
        ButtonContent(text = text, isLoading = isLoading)
    }
}

/** A secondary action next to [AppPrimaryButton]: outlined, same size. */
@Composable
fun AppSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled && !isLoading,
        shape = AppTheme.shapes.large,
        modifier = modifier.heightIn(min = AppTheme.sizes.control),
    ) {
        ButtonContent(text = text, isLoading = isLoading)
    }
}

/** A low-emphasis action: a link-like button with no container. */
@Composable
fun AppTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = AppTheme.sizes.minTouchTarget),
    ) {
        Text(text = text, style = AppTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ButtonContent(text: String, isLoading: Boolean) {
    if (isLoading) {
        CircularProgressIndicator(
            modifier = Modifier.size(AppTheme.sizes.iconMedium),
            color = LocalContentColor.current,
            strokeWidth = 2.dp,
        )
    } else {
        Text(text = text, style = AppTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}
