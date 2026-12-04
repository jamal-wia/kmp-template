package com.example.template.feature.settings.domain

import com.example.template.core.settings.AppLanguage
import com.example.template.core.settings.AppSettingsRepository
import com.example.template.core.settings.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** The user's current choices, as the settings screen shows them. */
data class AppSettings(val themeMode: ThemeMode, val language: AppLanguage)

class ObserveAppSettingsUseCase(private val repository: AppSettingsRepository) {
    operator fun invoke(): Flow<AppSettings> =
        combine(repository.themeMode, repository.language) { theme: ThemeMode, language: AppLanguage ->
            AppSettings(themeMode = theme, language = language)
        }
}

class SetThemeModeUseCase(private val repository: AppSettingsRepository) {
    operator fun invoke(mode: ThemeMode) {
        repository.setThemeMode(mode)
    }
}

class SetAppLanguageUseCase(private val repository: AppSettingsRepository) {
    operator fun invoke(language: AppLanguage) {
        repository.setLanguage(language)
    }
}
