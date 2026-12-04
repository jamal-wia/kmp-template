package com.example.template.core.designsystem.component.sheet

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.template.core.designsystem.theme.AppTheme

/**
 * A modal bottom sheet in the app's colors. Opens fully expanded by default — a half-open sheet on a
 * short screen hides the very action the user opened it for.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        containerColor = AppTheme.colors.surface,
        contentColor = AppTheme.colors.onSurface,
    ) {
        content()
        // The sheet draws behind the navigation bar; its last row must not.
        Spacer(Modifier.navigationBarsPadding())
    }
}
