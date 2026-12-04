package com.example.template.core.designsystem.component.banner

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import com.example.template.core.designsystem.resources.Res
import com.example.template.core.designsystem.resources.offline_banner
import com.example.template.core.designsystem.theme.AppTheme
import com.example.template.core.testing.TestTags
import org.jetbrains.compose.resources.stringResource

/** A strip that slides in while the device is offline. Feed it `ConnectivityObserver.isOnline`. */
@Composable
fun OfflineBanner(isOnline: Boolean, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible = !isOnline, modifier = modifier) {
        Text(
            text = stringResource(Res.string.offline_banner),
            style = AppTheme.typography.labelLarge,
            color = AppTheme.colors.onWarning,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .background(AppTheme.colors.warning)
                .padding(AppTheme.spacing.sm)
                .testTag(TestTags.Common.OFFLINE_BANNER),
        )
    }
}
