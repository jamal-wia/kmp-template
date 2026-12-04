package com.example.template.core.designsystem.component.skeleton

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import com.example.template.core.designsystem.theme.AppTheme

private const val PULSE_MILLIS: Int = 900
private const val MIN_ALPHA: Float = 0.4f

/**
 * A pulsing placeholder in the shape of content that is still loading. Size it like the real content
 * (`Modifier.fillMaxWidth().height(20.dp)` for a line of text) so nothing jumps when it arrives.
 *
 * The alpha is read in the draw phase (`graphicsLayer { }`), so the pulse never recomposes.
 */
@Composable
fun AppSkeleton(
    modifier: Modifier = Modifier,
    shape: Shape = AppTheme.shapes.small,
) {
    val pulse: State<Float> = rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 1f,
        targetValue = MIN_ALPHA,
        animationSpec = infiniteRepeatable(tween(PULSE_MILLIS, easing = LinearEasing), RepeatMode.Reverse),
        label = "skeletonAlpha",
    )
    Box(
        modifier = modifier
            .graphicsLayer { alpha = pulse.value }
            .background(AppTheme.colors.skeleton, shape),
    )
}
