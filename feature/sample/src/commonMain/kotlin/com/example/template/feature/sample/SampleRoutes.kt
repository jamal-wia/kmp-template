package com.example.template.feature.sample

import io.github.jamal_wia.decomposenavigator.config.ScreenConfig // feature:settings-feature:line

/**
 * Where the sample feature leads outside itself. The app binds it: a feature never imports another
 * feature's screens, so features stay independent and build in parallel.
 */
interface SampleRoutes {
    fun settings(): ScreenConfig // feature:settings-feature:line
}
