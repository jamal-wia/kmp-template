package com.example.template.feature.settings.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.template.core.coroutines.AppDispatchers
import com.example.template.core.settings.AppLanguage
import com.example.template.core.settings.ThemeMode
import com.example.template.core.util.AppVersion
import com.example.template.feature.settings.domain.AppSettings
import com.example.template.feature.settings.domain.ObserveAppSettingsUseCase
import com.example.template.feature.settings.domain.SetAppLanguageUseCase
import com.example.template.feature.settings.domain.SetThemeModeUseCase
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.essenty.lifecycle.coroutines.coroutineScope
import io.github.jamal_wia.decomposenavigator.RenderComponent
import io.github.jamal_wia.decomposenavigator.config.ScreenConfig
import io.github.jamal_wia.decomposenavigator.navigator.LiveNavigator
import io.github.jamal_wia.decomposenavigator.navigator.base.LocalEnclosingLineNavigator
import io.github.jamal_wia.decomposenavigator.navigator.impl.LineNavigator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

@Serializable
data object SettingsScreenConfig : ScreenConfig

@Immutable
data class SettingsState(
    val themeMode: ThemeMode = ThemeMode.System,
    val language: AppLanguage = AppLanguage.System,
    val appVersion: String = "",
)

class SettingsComponent(
    @Suppress("UNUSED_PARAMETER") config: SettingsScreenConfig,
    componentContext: ComponentContext,
) : RenderComponent, KoinComponent, ComponentContext by componentContext {

    private val observeSettings: ObserveAppSettingsUseCase by inject()
    private val setThemeMode: SetThemeModeUseCase by inject()
    private val setLanguage: SetAppLanguageUseCase by inject()
    private val appVersion: AppVersion by inject()
    private val dispatchers: AppDispatchers by inject()

    private val scope: CoroutineScope = coroutineScope(SupervisorJob() + dispatchers.main)
    private val navigator: LiveNavigator<LineNavigator> = LiveNavigator(scope, dispatchers.main)

    private val mutableState: MutableStateFlow<SettingsState> =
        MutableStateFlow(SettingsState(appVersion = "${appVersion.name} (${appVersion.code})"))
    val state: StateFlow<SettingsState> = mutableState.asStateFlow()

    init {
        scope.launch {
            observeSettings().collect { settings: AppSettings ->
                mutableState.value = mutableState.value.copy(
                    themeMode = settings.themeMode,
                    language = settings.language,
                )
            }
        }
    }

    fun onThemeModeSelected(mode: ThemeMode) {
        setThemeMode(mode)
    }

    fun onLanguageSelected(language: AppLanguage) {
        setLanguage(language)
    }

    fun onBack() {
        navigator.navigate { it.pop() }
    }

    @Composable
    override fun Render() {
        navigator.publish(LocalEnclosingLineNavigator)
        val current: State<SettingsState> = state.collectAsStateWithLifecycle()
        SettingsContent(
            state = current.value,
            onThemeModeSelected = ::onThemeModeSelected,
            onLanguageSelected = ::onLanguageSelected,
            onBack = ::onBack,
        )
    }
}
