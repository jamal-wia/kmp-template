package com.example.template.core.outbox

import com.example.template.core.coroutines.ApplicationScope
import com.example.template.core.logger.AppLogging
import io.github.jamal_wia.kmptoolkit.uploader.UploaderEngine
import io.github.jamal_wia.kmptoolkit.uploader.UploaderEngineRegistry
import io.github.jamal_wia.kmptoolkit.uploader.UploaderHandler
import io.github.jamal_wia.kmptoolkit.uploader.createUploaderEngine
import io.github.jamal_wia.kmptoolkit.uploader.spi.ConstraintProvider
import io.github.jamal_wia.kmptoolkit.uploader.spi.TransactionRunner
import io.github.jamal_wia.kmptoolkit.uploader.spi.UploaderStore
import io.github.jamal_wia.kmptoolkit.uploader.spi.WakeScheduler

/** The log tag of everything the outbox and its platform wake write. */
const val OUTBOX_LOG_TAG: String = "Outbox"

/**
 * Builds the outbox engine and publishes it to [UploaderEngineRegistry], where the platform wake
 * workers (WorkManager, BGTaskScheduler) find it outside any Koin scope. Start it with
 * [UploaderEngine.start] once Koin is up — the app does that in its start-up.
 */
fun createOutboxEngine(
    store: UploaderStore,
    handlers: List<UploaderHandler<*>>,
    scope: ApplicationScope,
    constraintProviders: List<ConstraintProvider>,
    transactionRunner: TransactionRunner,
    wakeScheduler: WakeScheduler,
): UploaderEngine =
    createUploaderEngine(
        store = store,
        handlers = handlers,
        scope = scope,
        constraintProviders = constraintProviders,
        transactionRunner = transactionRunner,
        wakeScheduler = wakeScheduler,
        logger = AppLogging.loggerFactory.logger(OUTBOX_LOG_TAG),
    ).also { engine: UploaderEngine -> UploaderEngineRegistry.register(engine) }
