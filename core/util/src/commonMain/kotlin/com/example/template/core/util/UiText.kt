package com.example.template.core.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Immutable
sealed interface UiText {

    @Immutable
    data class Resource(val resource: StringResource) : UiText

    @Immutable
    data class Raw(val value: String) : UiText

    /**
     * A localized sentence with holes in it — a date, a name, a number. The translation owns the wording
     * AND where the value sits in it, which is the whole point: word order differs between languages.
     */
    @Immutable
    data class Formatted(val resource: StringResource, val args: List<Any>) : UiText
}

// The spread is unavoidable: the resource takes its values as a vararg, and a list handed over whole
// formats as its own text — the date came out inside square brackets. The copy is of one or two values.
@Suppress("SpreadOperator")
@Composable
fun UiText.asString(): String = when (this) {
    is UiText.Resource -> stringResource(resource)
    is UiText.Raw -> value
    is UiText.Formatted -> stringResource(resource, *args.toTypedArray())
}

/**
 * Non-Composable string resolution. Use from data-layer flows (notification
 * sources, background workers) where the @Composable variant is unavailable.
 */
@Suppress("SpreadOperator")
suspend fun UiText.resolveString(): String = when (this) {
    is UiText.Resource -> getString(resource)
    is UiText.Raw -> value
    is UiText.Formatted -> getString(resource, *args.toTypedArray())
}
