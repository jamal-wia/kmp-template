package com.example.template.core.designsystem.component.text

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/**
 * This size read as if it were sp: scaled by exactly what the system font size does to text, including
 * Android 14's non-linear scaling of larger sizes.
 *
 * For a box that exists to hold text — a badge, a numbered disc — sized in dp at the default font scale.
 * A plain dp box does not grow while its text does, and the text gets cut; one sized through this grows
 * by the same factor, so a box that holds its text at 100% holds it at every font size.
 */
fun Dp.scaledLikeText(density: Density): Dp =
    if (isSpecified) with(density) { value.sp.toDp() } else this

/**
 * This style with its sizes held at what they are at the default font scale: the text ignores the system
 * font size.
 *
 * Only for text that is part of a graphic of fixed size — the initials inside an avatar, a mark inside a
 * status dot — where the graphic does not grow and growing text would spill out of it. Ordinary reading
 * text must keep following the font size.
 */
fun TextStyle.withoutFontScale(density: Density): TextStyle = copy(
    fontSize = fontSize.withoutFontScale(density),
    lineHeight = lineHeight.withoutFontScale(density),
    letterSpacing = letterSpacing.withoutFontScale(density),
)

private fun TextUnit.withoutFontScale(density: Density): TextUnit =
    if (isSp) with(density) { value.dp.toSp() } else this
