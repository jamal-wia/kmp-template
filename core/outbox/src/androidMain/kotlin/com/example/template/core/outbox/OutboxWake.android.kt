package com.example.template.core.outbox

import android.content.Context
import com.example.template.core.logger.AppLogging
import io.github.jamal_wia.kmptoolkit.uploader.WorkManagerWakeConfig
import io.github.jamal_wia.kmptoolkit.uploader.createWorkManagerWakeScheduler
import io.github.jamal_wia.kmptoolkit.uploader.spi.WakeScheduler

/**
 * The Android wake: a persisted, network-gated WorkManager job that relaunches a killed process until
 * the queue is empty. Its worker finds the engine through `UploaderEngineRegistry`.
 */
fun createOutboxWakeScheduler(context: Context): WakeScheduler = createWorkManagerWakeScheduler(
    context = context,
    config = WorkManagerWakeConfig(uniqueWorkName = "outbox.wake"),
    logger = AppLogging.loggerFactory.logger(OUTBOX_LOG_TAG),
)
