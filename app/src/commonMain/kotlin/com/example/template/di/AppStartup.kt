package com.example.template.di

import com.example.template.buildinfo.buildFlags
import com.example.template.core.analytics.CrashReporter // feature:crash-log-bridge:line
import com.example.template.core.analytics.CrashReporterLogSink // feature:crash-log-bridge:line
import com.example.template.core.logger.AppLogging // feature:crash-log-bridge:line
import com.example.template.core.logger.crash.logPreviousCrashIfAny // feature:crash-capture:line
import com.example.template.core.network.AppConfig
import com.example.template.devmenu.DevMenuConfigStore // feature:dev-menu:line
import io.github.jamal_wia.kmptoolkit.storage.KeyValueStorage
import io.github.jamal_wia.kmptoolkit.uploader.UploaderEngine
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.dsl.KoinAppDeclaration
import org.koin.mp.KoinPlatform
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * The [AppConfig] of this process: the build's defaults.
 * The dev menu's stored overrides go on top of them, in debug builds only. // feature:dev-menu:line
 * Read through a throwaway plain store, because it is needed before Koin exists. // feature:dev-menu:line
 */
@Suppress("UnusedParameter") // `plainStorage` serves the optional dev menu only
fun resolveAppConfig(plainStorage: KeyValueStorage): AppConfig {
    // feature:dev-menu:begin
    val store = DevMenuConfigStore(plainStorage)
    return AppConfig(
        baseUrl = store.effectiveBaseUrl(buildFlags.isDev),
        isDebugBuild = buildFlags.isDev,
        isMockEnabled = store.effectiveMockEnabled(buildFlags.isDev), // feature:mock-backend:line
    )
    // feature:dev-menu:else
    // return AppConfig(
    //     baseUrl = com.example.template.network.BackendEnvironment.defaultFor(buildFlags.isDev).url,
    //     isDebugBuild = buildFlags.isDev,
    // )
    // feature:dev-menu:end
}

/**
 * The process-wide start: Koin and the outbox engine.
 * It installs the crash reporter's log sink. // feature:crash-log-bridge:line
 * It logs the crash of the previous run. // feature:crash-capture:line
 * Idempotent — iOS reaches it both from the app delegate (every launch, background ones included) and
 * from the first scene; the second call finds everything up and returns.
 *
 * The caller installs the crash handler BEFORE this. // feature:crash-capture:line
 */
@OptIn(ExperimentalAtomicApi::class)
object AppStartup {

    // sync: ONCE — `started` is claimed by whichever of the iOS app delegate and the first scene calls `start`
    // first, both plain non-suspend entry points from Swift on possibly different threads, and the loser must
    // return at once, before any Koin work.
    private val started: AtomicBoolean = AtomicBoolean(false)

    fun start(config: AppConfig, platformModule: Module, platformDeclaration: KoinAppDeclaration = {}) {
        // Claimed before the work, not after: a start that throws must not be run again over a
        // half-built graph. The throw reaches the first caller, and the crash handler records it.
        if (!started.compareAndSet(expectedValue = false, newValue = true)) return
        if (KoinPlatform.getKoinOrNull() == null) {
            startKoin {
                platformDeclaration()
                modules(appModules(config, platformModule))
            }
        }
        val koin: Koin = KoinPlatform.getKoin()
        AppLogging.install(CrashReporterLogSink(koin.get<CrashReporter>())) // feature:crash-log-bridge:line
        logPreviousCrashIfAny() // feature:crash-capture:line
        // Drains whatever a previous process left in the outbox, and registers the engine for the wake.
        koin.get<UploaderEngine>().start()
    }
}
