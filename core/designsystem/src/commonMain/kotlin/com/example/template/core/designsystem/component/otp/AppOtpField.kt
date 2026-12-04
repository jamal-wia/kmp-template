package com.example.template.core.designsystem.component.otp

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.template.core.designsystem.theme.AppTheme

/**
 * A one-time-code field drawn as [length] cells. One hidden text field underneath, so paste, the
 * keyboard's SMS suggestion and backspace all work; anything that is not a digit is dropped and the
 * value never grows past [length]. [isError] outlines every cell in the error color.
 */
@Composable
fun AppOtpField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    length: Int = DEFAULT_LENGTH,
    isError: Boolean = false,
) {
    BasicTextField(
        value = value,
        onValueChange = { input: String -> onValueChange(input.filter(Char::isDigit).take(length)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = modifier,
        decorationBox = {
            Row(horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.sm)) {
                repeat(length) { index: Int ->
                    OtpCell(
                        char = value.getOrNull(index),
                        isFocused = index == value.length,
                        isError = isError,
                    )
                }
            }
        },
    )
}

@Composable
private fun OtpCell(char: Char?, isFocused: Boolean, isError: Boolean) {
    val borderColor: Color = when {
        isError -> AppTheme.colors.error
        isFocused -> AppTheme.colors.primary
        else -> AppTheme.colors.outline
    }
    Box(
        modifier = Modifier
            .size(width = 44.dp, height = AppTheme.sizes.control)
            .border(width = 1.dp, color = borderColor, shape = AppTheme.shapes.medium),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = char?.toString().orEmpty(), style = AppTheme.typography.headlineSmall)
    }
}

private const val DEFAULT_LENGTH: Int = 6
