package com.example.template

import com.example.template.core.logger.crash.CrashFileWriter // feature:crash-capture:line
import com.example.template.core.logger.crash.IosCrashFileWriter // feature:crash-capture:line
import com.example.template.core.logger.crash.installCrashHandler // feature:crash-capture:line
import com.example.template.core.network.AppConfig
import com.example.template.core.network.storage.AppStorageConfig
import com.example.template.core.push.IosPushBridge
import com.example.template.core.push.PushEventBus
import com.example.template.di.AppStartup
import com.example.template.di.platformModule
import com.example.template.di.resolveAppConfig
import io.github.jamal_wia.kmptoolkit.storage.createKeyValueStorage
import org.koin.mp.KoinPlatform

/**
 * The process-wide half of the iOS start-up: Koin, the outbox engine, the push bridge.
 *
 * `AppDelegate.didFinishLaunching` calls [start] on every launch — including a background one for the
 * outbox's BGTask, where no scene connects and `MainViewController` is never built. `MainViewController`
 * calls it too; whichever comes second returns at once. Swift: `IosAppStartup.shared.start()`.
 */
object IosAppStartup {

    fun start() {
        if (KoinPlatform.getKoinOrNull() != null) return
        // feature:crash-capture:begin
        CrashFileWriter.instance = IosCrashFileWriter()
        installCrashHandler()
        // feature:crash-capture:end
        val config: AppConfig = resolveAppConfig(createKeyValueStorage(AppStorageConfig))
        AppStartup.start(config = config, platformModule = platformModule)
        // Bound at launch, so a push delivered to a background launch reaches the bus too.
        IosPushBridge.bind(KoinPlatform.getKoin().get<PushEventBus>())
    }
}
