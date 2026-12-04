package com.example.template.core.designsystem.component.avatar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import com.example.template.core.designsystem.component.text.withoutFontScale
import com.example.template.core.designsystem.theme.AppTheme

/**
 * A round avatar: the person's initials, with the photo at [imageUrl] drawn over them once it loads.
 * The initials are what shows while loading, offline, or when there is no photo — never an empty
 * circle. Images go through the app's Coil singleton, which the app root configures.
 */
@Composable
fun UserAvatar(
    name: String,
    imageUrl: String?,
    modifier: Modifier = Modifier,
    size: Dp = AppTheme.sizes.avatar,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(AppTheme.colors.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        // The circle does not grow with the font size, so its letters must not either.
        Text(
            text = initialsOf(name),
            style = AppTheme.typography.titleMedium.withoutFontScale(LocalDensity.current),
            color = AppTheme.colors.onPrimaryContainer,
        )
        if (!imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = imageUrl,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Up to two letters: the first of the first two words. "Ada Lovelace" → "AL", "" → "?". */
internal fun initialsOf(name: String): String =
    name.trim()
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .take(2)
        .joinToString("") { word: String -> word.first().uppercase() }
        .ifEmpty { "?" }
