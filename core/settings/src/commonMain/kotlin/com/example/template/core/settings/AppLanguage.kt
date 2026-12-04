package com.example.template.core.settings

/**
 * The languages the app offers. Adding one is: an entry here, a `values-<code>/strings.xml` in every
 * module with Compose resources.
 * `LocaleStringsParityTest` must go green. // feature:locale-parity-test:line
 *
 * @param key what is persisted; never change an existing one.
 * @param code the BCP-47 language code; `null` for [System].
 * @param displayName the language's own name for itself, shown in the picker untranslated.
 * @param isLtr the reading direction.
 * @param hasCldrPluralRules whether CLDR — and therefore Compose Resources — knows how to pick a plural
 *   form for this language. A language without rules cannot go through `pluralStringResource` at all
 *   (it throws).
 *   See `appPluralStringResource` in the design system. // feature:plural-fallback:line
 *   No default on purpose: a wrong `true` is a crash in that language, so whoever adds a language must look
 *   the answer up.
 */
enum class AppLanguage(
    val key: String,
    val code: String?,
    val displayName: String,
    val isLtr: Boolean,
    val hasCldrPluralRules: Boolean,
) {
    System(key = "system", code = null, displayName = "System", isLtr = true, hasCldrPluralRules = false),
    English(key = "en", code = "en", displayName = "English", isLtr = true, hasCldrPluralRules = true),
    Russian(key = "ru", code = "ru", displayName = "Русский", isLtr = true, hasCldrPluralRules = true),
    Arabic(key = "ar", code = "ar", displayName = "العربية", isLtr = false, hasCldrPluralRules = true),
    ;

    companion object {
        fun fromKey(key: String?): AppLanguage = entries.firstOrNull { it.key == key } ?: System

        /**
         * Whether Compose Resources can select a plural form for [languageCode], as the resource
         * environment reports it. An unrecognized code — a device language with [System] selected — is
         * treated as having no rules: guessing wrong that way costs a singular form, guessing wrong the
         * other way takes the screen down.
         */
        fun hasPluralRulesFor(languageCode: String): Boolean {
            // java.util.Locale reports Indonesian under the pre-1989 "in" below Android 15.
            val code: String = if (languageCode == "in") "id" else languageCode
            return entries.firstOrNull { it.code == code }?.hasCldrPluralRules ?: false
        }
    }
}
