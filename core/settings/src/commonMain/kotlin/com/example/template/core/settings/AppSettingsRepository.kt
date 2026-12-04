package com.example.template.core.settings

import io.github.jamal_wia.kmptoolkit.language.AppLanguageHolder
import io.github.jamal_wia.kmptoolkit.language.createAppLanguageHolder
import io.github.jamal_wia.kmptoolkit.storage.KeyValueStorage
import io.github.jamal_wia.kmptoolkit.storage.getStringOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The user's app-level settings, persisted in the plain key-value store so they survive process death,
 * and published as [StateFlow]s so the root recomposes the moment one changes.
 *
 * @param languageHolder applies the language to the platform. Constructing the default one applies the
 *   stored language at once — before any screen exists — so the very first frame is in the user's
 *   language. Tests pass a holder that records instead, because the real one changes the process-wide
 *   default locale.
 */
class AppSettingsRepository(
    private val storage: KeyValueStorage,
    languageHolder: AppLanguageHolder? = null,
) {

    private val themeModeState: MutableStateFlow<ThemeMode> =
        MutableStateFlow(ThemeMode.fromKey(storage.getStringOrNull(KEY_THEME_MODE)))
    val themeMode: StateFlow<ThemeMode> = themeModeState.asStateFlow()

    private val languageState: MutableStateFlow<AppLanguage> =
        MutableStateFlow(AppLanguage.fromKey(storage.getStringOrNull(KEY_LANGUAGE)))
    val language: StateFlow<AppLanguage> = languageState.asStateFlow()

    private val platformLanguage: AppLanguageHolder =
        languageHolder ?: createAppLanguageHolder(initialLanguage = languageState.value.toLibrary())

    fun setThemeMode(value: ThemeMode) {
        if (themeModeState.value == value) return
        themeModeState.value = value
        storage.put(KEY_THEME_MODE, value.key)
    }

    fun setLanguage(value: AppLanguage) {
        // Applied on every call, the current language included: the platform default is process-wide
        // state the OS may have moved since. Publishing and persisting stay change-only.
        platformLanguage.setLanguage(value.toLibrary())
        if (languageState.value == value) return
        languageState.value = value
        storage.put(KEY_LANGUAGE, value.key)
    }

    private companion object {
        const val KEY_THEME_MODE: String = "settings.theme_mode"
        const val KEY_LANGUAGE: String = "settings.language"
    }
}
