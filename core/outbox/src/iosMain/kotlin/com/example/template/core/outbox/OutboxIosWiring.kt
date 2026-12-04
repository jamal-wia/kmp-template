package com.example.template.core.outbox

import com.example.template.core.logger.AppLogging
import io.github.jamal_wia.kmptoolkit.uploader.BackgroundTaskWakeConfig
import io.github.jamal_wia.kmptoolkit.uploader.BackgroundTaskWakeScheduler
import io.github.jamal_wia.kmptoolkit.uploader.createBackgroundTaskWakeScheduler

/**
 * The iOS wake: a BGProcessingTask, opportunistic — iOS decides when, if ever, so the drain at launch
 * stays the primary path. The one instance of the process, reachable from Swift without Koin:
 * `AppDelegate` registers the BGTask handler for [BackgroundTaskWakeScheduler.taskIdentifier] before
 * `didFinishLaunching` returns, and Koin binds this same instance as the engine's `WakeScheduler`.
 *
 * The identifier must be listed under `BGTaskSchedulerPermittedIdentifiers` in `iosApp/Info.plist`;
 * kmptoolkit derives it from the bundle id as `<bundle id>.uploader.drain`.
 *
 * Swift: `OutboxIosWiring.shared.wakeScheduler.handleWake { drained in ... }`.
 */
object OutboxIosWiring {
    val wakeScheduler: BackgroundTaskWakeScheduler = createBackgroundTaskWakeScheduler(
        config = BackgroundTaskWakeConfig(),
        logger = AppLogging.loggerFactory.logger(OUTBOX_LOG_TAG),
    )
}
