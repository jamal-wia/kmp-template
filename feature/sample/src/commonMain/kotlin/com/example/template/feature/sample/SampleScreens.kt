package com.example.template.feature.sample

import com.example.template.feature.sample.presentation.detail.SampleDetailComponent
import com.example.template.feature.sample.presentation.list.SampleListComponent
import io.github.jamal_wia.decomposenavigator.ScreenConfigRegistry
import io.github.jamal_wia.decomposenavigator.screen

/** Registers the feature's screens in the app's screen registry. */
fun ScreenConfigRegistry.Builder.sampleScreens() {
    screen(::SampleListComponent)
    screen(::SampleDetailComponent)
}
