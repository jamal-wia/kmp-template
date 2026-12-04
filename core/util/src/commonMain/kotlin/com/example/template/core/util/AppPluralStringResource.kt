package com.example.template.core.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.intl.Locale
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The one place that calls Compose Resources' [pluralStringResource], which crashes outright for a
 * language CLDR has no plural rules for (Tajik, for one): its generated rule table has no entry, so
 * `PluralRuleList.getInstance` returns an empty list and `rules.first { it.appliesTo(quantity) }`
 * throws `NoSuchElementException` — synchronously out of the composable on Android, out of a
 * coroutine on iOS.
 *
 * Each app answers "does this language have rules?" from the languages it ships, so the question is
 * a parameter ([hasPluralRulesFor]) and each app wraps this in its own `appPluralStringResource`.
 * A language without rules renders [singleForm] — one string covering every quantity — and never
 * reaches the library's lookup.
 *
 * The active language is read the same way Compose Resources reads it — [Locale].current — so this
 * branch cannot disagree with the lookup it is guarding.
 */
@Composable
fun pluralOrSingleFormStringResource(
    plural: PluralStringResource,
    singleForm: StringResource,
    quantity: Int,
    hasPluralRulesFor: (languageCode: String) -> Boolean,
    vararg formatArgs: Any,
): String = if (hasPluralRulesFor(Locale.current.language)) {
    pluralStringResource(plural, quantity, *formatArgs)
} else {
    stringResource(singleForm, *formatArgs)
}
