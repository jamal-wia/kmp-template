package com.example.template.core.designsystem.component.badge

import androidx.compose.material3.Badge
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.template.core.designsystem.theme.AppTheme

private const val MAX_SHOWN: Int = 99

/** An unread counter. Nothing is drawn for zero; above 99 it reads "99+". */
@Composable
fun AppCountBadge(count: Int, modifier: Modifier = Modifier) {
    if (count <= 0) return
    Badge(
        modifier = modifier,
        containerColor = AppTheme.colors.error,
        contentColor = AppTheme.colors.onError,
    ) {
        Text(if (count > MAX_SHOWN) "$MAX_SHOWN+" else count.toString())
    }
}
