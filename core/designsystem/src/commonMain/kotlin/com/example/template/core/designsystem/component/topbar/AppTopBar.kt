package com.example.template.core.designsystem.component.topbar

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import com.example.template.core.designsystem.resources.Res
import com.example.template.core.designsystem.resources.common_back
import com.example.template.core.designsystem.resources.ic_arrow_back
import com.example.template.core.designsystem.theme.AppTheme
import com.example.template.core.testing.TestTags
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The screen header: a centred title, a back arrow when [onBack] is given, and [actions] at the end.
 * The arrow points the reading direction's way back — mirrored in RTL.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    CenterAlignedTopAppBar(
        title = {
            Text(text = title, style = AppTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        modifier = modifier,
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack, modifier = Modifier.testTag(TestTags.Common.BACK_BUTTON)) {
                    val mirror: Float = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
                    Icon(
                        painter = painterResource(Res.drawable.ic_arrow_back),
                        contentDescription = stringResource(Res.string.common_back),
                        modifier = Modifier.scale(scaleX = mirror, scaleY = 1f),
                    )
                }
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor = AppTheme.colors.background,
            titleContentColor = AppTheme.colors.textPrimary,
        ),
    )
}
