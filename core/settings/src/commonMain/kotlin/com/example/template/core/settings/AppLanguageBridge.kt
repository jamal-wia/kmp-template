package com.example.template.core.settings

import io.github.jamal_wia.kmptoolkit.language.AppLanguageCatalog
import io.github.jamal_wia.kmptoolkit.language.createAppLanguageCatalog
import io.github.jamal_wia.kmptoolkit.language.AppLanguage as ToolkitAppLanguage

/**
 * This language as kmptoolkit-language's value type — the one door between the two. The library owns
 * applying a language to the platform; display names and plural flags stay on [AppLanguage].
 */
fun AppLanguage.toLibrary(): ToolkitAppLanguage =
    code?.let { ToolkitAppLanguage(code = it, isLtr = isLtr) } ?: ToolkitAppLanguage.System

/**
 * This language with [AppLanguage.System] resolved against the languages the app offers: the device's
 * language if it is one of them, [fallback] otherwise. Read it before anything that needs a real
 * language — the reading direction, a translation. Resolved on every call, so a device language change
 * needs no restart.
 */
fun AppLanguage.resolved(catalog: AppLanguageCatalog = SupportedLanguages): ToolkitAppLanguage =
    catalog.resolve(toLibrary())

/** The language a device set to an unsupported one reads the app in. */
private val fallback: AppLanguage = AppLanguage.English

private val SupportedLanguages: AppLanguageCatalog by lazy {
    createAppLanguageCatalog(
        supported = AppLanguage.entries.filter { it != AppLanguage.System }.map { it.toLibrary() },
        fallback = fallback.toLibrary(),
    )
}
