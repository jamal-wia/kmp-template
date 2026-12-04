package com.example.template.core.designsystem.util

import androidx.compose.runtime.Composable
import com.example.template.core.settings.AppLanguage
import com.example.template.core.util.pluralOrSingleFormStringResource
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource

/**
 * The app's only way to show a plural string. Compose Resources' `pluralStringResource` throws for a
 * language CLDR has no plural rules for; such a language renders [singleForm] instead. Every plural
 * resource therefore comes with a single-form string covering every quantity.
 */
@Composable
fun appPluralStringResource(
    plural: PluralStringResource,
    singleForm: StringResource,
    quantity: Int,
    vararg formatArgs: Any,
): String = pluralOrSingleFormStringResource(
    plural = plural,
    singleForm = singleForm,
    quantity = quantity,
    hasPluralRulesFor = AppLanguage::hasPluralRulesFor,
    formatArgs = formatArgs,
)
