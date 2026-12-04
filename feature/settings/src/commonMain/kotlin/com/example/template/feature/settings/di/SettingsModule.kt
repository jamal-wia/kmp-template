package com.example.template.feature.settings.di

import com.example.template.core.settings.AppSettingsRepository
import com.example.template.feature.settings.domain.ObserveAppSettingsUseCase
import com.example.template.feature.settings.domain.SetAppLanguageUseCase
import com.example.template.feature.settings.domain.SetThemeModeUseCase
import org.koin.core.module.Module
import org.koin.dsl.module

val settingsModule: Module = module {
    factory {
        val repository: AppSettingsRepository = get()
        ObserveAppSettingsUseCase(repository = repository)
    }
    factory {
        val repository: AppSettingsRepository = get()
        SetThemeModeUseCase(repository = repository)
    }
    factory {
        val repository: AppSettingsRepository = get()
        SetAppLanguageUseCase(repository = repository)
    }
}
