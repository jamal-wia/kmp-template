package com.example.template.di

import androidx.room.Room
import com.example.template.core.analytics.AnalyticsLogger
import com.example.template.core.analytics.CrashReporter
import com.example.template.core.coroutines.AppDispatchers
import com.example.template.core.database.databaseFilePath
import com.example.template.core.database.withAppDefaults
import com.example.template.core.network.storage.AppStorageConfig
import com.example.template.core.network.storage.SecureStorageQualifier
import com.example.template.core.outbox.OutboxIosWiring
import com.example.template.core.platform.AppRestarter // feature:dev-menu:line
import com.example.template.core.platform.ConnectivityObserver
import com.example.template.core.platform.IosAppRestarter // feature:dev-menu:line
import com.example.template.core.platform.IosConnectivityObserver
import com.example.template.core.platform.IosUrlOpener // feature:url-opener:line
import com.example.template.core.platform.UrlOpener // feature:url-opener:line
import com.example.template.core.push.IosPushBridge
import com.example.template.core.push.PushTokenProvider
import com.example.template.database.AppDatabase
import com.example.template.database.AppDatabaseMigrations
import com.example.template.firebase.ForwardingAnalyticsLogger
import com.example.template.firebase.ForwardingCrashReporter
import io.github.jamal_wia.kmptoolkit.storage.KeyValueStorage
import io.github.jamal_wia.kmptoolkit.storage.createKeyValueStorage
import io.github.jamal_wia.kmptoolkit.storage.createSecureKeyValueStorage
import io.github.jamal_wia.kmptoolkit.systembars.SystemBarsController
import io.github.jamal_wia.kmptoolkit.systembars.createSystemBarsController
import io.github.jamal_wia.kmptoolkit.uploader.spi.WakeScheduler
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

actual val platformModule: Module = module {
    // single: RESOURCE — Opens the NSUserDefaults suite of the plain store.
    single {
        val storage: KeyValueStorage = createKeyValueStorage(AppStorageConfig)
        storage
    }
    // single: RESOURCE — Opens the Keychain service of the secure store.
    // Typed as the base type on purpose: consumers ask for KeyValueStorage under the qualifier, and Koin
    // registers a definition under the type its lambda returns (here SecureKeyValueStorage).
    single(SecureStorageQualifier) {
        val storage: KeyValueStorage = createSecureKeyValueStorage(AppStorageConfig)
        storage
    }
    // single: RESOURCE — Runs an NWPathMonitor for the life of the process.
    single { IosConnectivityObserver() } bind ConnectivityObserver::class
    factory { IosUrlOpener() } bind UrlOpener::class // feature:url-opener:line
    factory { IosAppRestarter() } bind AppRestarter::class // feature:dev-menu:line

    // single: STATE — Keeps `config`, the base configuration and the overrides of the system bars; resolvable as
    // SystemBarsController and as the IosSystemBarsController the Swift host reads.
    single { createSystemBarsController() } bind SystemBarsController::class

    // single: RESOURCE — Opens the app's Room database file; Room wants one instance per file.
    single {
        val dispatchers: AppDispatchers = get()
        Room.databaseBuilder<AppDatabase>(name = databaseFilePath())
            .withAppDefaults(dispatchers.io)
            .apply { AppDatabaseMigrations.forEach { migration -> addMigrations(migration) } }
            .build()
    }
    // The one wake of the process, shared with the Swift BGTask handler — see OutboxIosWiring.
    factory { OutboxIosWiring.wakeScheduler } bind WakeScheduler::class

    factory { IosPushBridge } bind PushTokenProvider::class
    factory { ForwardingAnalyticsLogger() } bind AnalyticsLogger::class
    factory { ForwardingCrashReporter() } bind CrashReporter::class
}
