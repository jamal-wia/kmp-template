package com.example.template.feature.settings

import com.example.template.core.settings.AppLanguage
import com.example.template.core.settings.AppSettingsRepository
import com.example.template.core.settings.ThemeMode
import com.example.template.feature.settings.domain.AppSettings
import com.example.template.feature.settings.domain.ObserveAppSettingsUseCase
import com.example.template.feature.settings.domain.SetAppLanguageUseCase
import com.example.template.feature.settings.domain.SetThemeModeUseCase
import io.github.jamal_wia.kmptoolkit.language.AppLanguageHolder
import io.github.jamal_wia.kmptoolkit.storage.testing.InMemoryKeyValueStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import io.github.jamal_wia.kmptoolkit.language.AppLanguage as ToolkitAppLanguage

class SettingsUseCasesTest {

    private val noOpHolder: AppLanguageHolder = object : AppLanguageHolder {
        override val languageFlow: StateFlow<ToolkitAppLanguage> = MutableStateFlow(ToolkitAppLanguage.System)
        override fun setLanguage(language: ToolkitAppLanguage): Unit = Unit
    }

    @Test
    fun `a choice made is what the screen observes next`() = runTest {
        val repository = AppSettingsRepository(InMemoryKeyValueStorage(), noOpHolder)

        SetThemeModeUseCase(repository)(ThemeMode.Light)
        SetAppLanguageUseCase(repository)(AppLanguage.Arabic)

        assertEquals(
            AppSettings(themeMode = ThemeMode.Light, language = AppLanguage.Arabic),
            ObserveAppSettingsUseCase(repository)().first(),
        )
    }
}
