package com.example.template.feature.settings

import com.example.template.feature.settings.presentation.SettingsComponent
import io.github.jamal_wia.decomposenavigator.ScreenConfigRegistry
import io.github.jamal_wia.decomposenavigator.screen

/** Registers the feature's screens in the app's screen registry. */
fun ScreenConfigRegistry.Builder.settingsScreens() {
    screen(::SettingsComponent)
}
