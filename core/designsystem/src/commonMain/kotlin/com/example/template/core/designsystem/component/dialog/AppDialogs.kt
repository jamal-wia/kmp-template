package com.example.template.core.designsystem.component.dialog

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.example.template.core.designsystem.theme.AppTheme
import com.example.template.core.testing.TestTags

/**
 * A yes/no question before an action — sign out, delete. [confirmColor] marks a destructive action
 * (pass `AppTheme.colors.error`). The test tags default to the shared ones; a screen with two dialogs
 * passes its own.
 */
@Composable
fun AppConfirmDialog(
    message: String,
    confirmText: String,
    dismissText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    confirmColor: Color = AppTheme.colors.primary,
    confirmTestTag: String = TestTags.Common.CONFIRM_DIALOG_CONFIRM,
    dismissTestTag: String = TestTags.Common.CONFIRM_DIALOG_DISMISS,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier.testTag(TestTags.Common.CONFIRM_DIALOG),
        title = title?.let { text: String -> { Text(text) } },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag(confirmTestTag)) {
                Text(confirmText, color = confirmColor)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag(dismissTestTag)) {
                Text(dismissText)
            }
        },
    )
}

/** A message with a single acknowledgement — an outcome the user must see before going on. */
@Composable
fun AppMessageDialog(
    message: String,
    buttonText: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = title?.let { text: String -> { Text(text) } },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(buttonText) }
        },
    )
}
