package com.example.template.di

import com.example.template.core.analytics.AnalyticsLogger
import com.example.template.core.analytics.AnalyticsSessionCleaner
import com.example.template.core.analytics.CrashReporter
import com.example.template.core.coroutines.AppDispatchers
import com.example.template.core.coroutines.ApplicationScope
import com.example.template.core.coroutines.DefaultAppDispatchers
import com.example.template.core.network.AppConfig
import com.example.template.core.network.DeviceHeadersProvider // feature:device-headers:line
import com.example.template.core.network.auth.HttpTokenRefreshApi
import com.example.template.core.network.auth.TokenRefreshApi
import com.example.template.core.network.auth.TokenRefreshCoordinator
import com.example.template.core.network.buildHttpClient
import com.example.template.core.network.buildRefreshHttpClient
import com.example.template.core.network.httpClientEngine // feature:image-loading:line
import com.example.template.core.network.mock.FeatureMockResponder // feature:mock-backend:line
import com.example.template.core.network.storage.DEVICE_ID_KEY // feature:device-headers:line
import com.example.template.core.network.storage.KeyValueTokenStorage
import com.example.template.core.network.storage.SecureStorageQualifier
import com.example.template.core.network.storage.TokenStorage
import com.example.template.core.outbox.NetworkConstraintProvider
import com.example.template.core.outbox.OutboxSessionCleaner
import com.example.template.core.outbox.RoomTransactionRunner
import com.example.template.core.outbox.SignedInConstraintProvider // feature:signed-in-constraint:line
import com.example.template.core.outbox.createOutboxEngine
import com.example.template.core.outbox.data.OutboxDao
import com.example.template.core.outbox.data.RoomOutboxStore
import com.example.template.core.platform.AppRestarter // feature:dev-menu:line
import com.example.template.core.platform.ConnectivityObserver
import com.example.template.core.push.PushEventBus
import com.example.template.core.session.SessionCleaner
import com.example.template.core.session.SessionEpoch
import com.example.template.core.session.SessionManager
import com.example.template.core.settings.AppSettingsRepository // feature:app-settings:line
import com.example.template.core.util.AppVersion
import com.example.template.database.AppDatabase
import com.example.template.devmenu.DevMenuConfigStore // feature:dev-menu:line
import com.example.template.devmenu.DevMenuController // feature:dev-menu:line
import com.example.template.feature.sample.SampleRoutes // feature:sample-feature:line
import com.example.template.feature.sample.di.sampleModule // feature:sample-feature:line
import com.example.template.feature.settings.di.settingsModule as settingsFeatureModule // feature:settings-feature:line
import com.example.template.navigation.AppRoutes // feature:sample-feature:line
import com.example.template.network.AppDeviceHeadersProvider // feature:device-headers:line
import com.example.template.push.PushRouter
import com.example.template.version.APP_VERSION_CODE
import com.example.template.version.APP_VERSION_NAME
import io.github.jamal_wia.kmptoolkit.storage.DeviceIdProvider // feature:device-headers:line
import io.github.jamal_wia.kmptoolkit.storage.KeyValueStorage
import io.github.jamal_wia.kmptoolkit.uploader.Uploader
import io.github.jamal_wia.kmptoolkit.uploader.UploaderEngine
import io.github.jamal_wia.kmptoolkit.uploader.UploaderHandler
import io.github.jamal_wia.kmptoolkit.uploader.spi.ConstraintProvider
import io.github.jamal_wia.kmptoolkit.uploader.spi.TransactionRunner
import io.github.jamal_wia.kmptoolkit.uploader.spi.UploaderStore
import io.github.jamal_wia.kmptoolkit.uploader.spi.WakeScheduler
import io.ktor.client.HttpClient
import org.koin.core.module.Module
import org.koin.core.qualifier.Qualifier
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.binds
import org.koin.dsl.module

/** The client without the `Auth` plugin that token refresh goes through. */
internal val RefreshHttpClient: Qualifier = named("refreshHttpClient")

// feature:image-loading:begin
/**
 * The client images load through: no `Auth` plugin and no device headers, because an image URL may
 * point at a third-party host (a CDN, a presigned storage link) that must not see either.
 */
internal val ImageHttpClient: Qualifier = named("imageHttpClient")
// feature:image-loading:end

/** What the process was started with, and the values derived from the build. */
private fun appModule(config: AppConfig): Module = module {
    factory { config }
    factory { AppVersion(name = APP_VERSION_NAME, code = APP_VERSION_CODE) }
    factory { DefaultAppDispatchers() } bind AppDispatchers::class
    // single: STATE — Keeps `coroutineContext`, the one process-lifetime SupervisorJob; a second instance would be a
    // second scope that nothing ever cancels.
    single {
        val dispatchers: AppDispatchers = get()
        ApplicationScope(dispatchers = dispatchers)
    }
    factory { AppRoutes() } bind SampleRoutes::class // feature:sample-feature:line
}

private val sessionModule: Module = module {
    // single: STATE — Keeps `count`, the session counter the token store bumps and SessionManager reads; with two
    // instances a finished logout could swallow the next session's.
    single { SessionEpoch() }
    // single: STATE — Keeps `state`, the current session every request reads; two instances would disagree on who
    // is signed in.
    single {
        val secureStorage: KeyValueStorage = get(SecureStorageQualifier)
        val sessionEpoch: SessionEpoch = get()
        KeyValueTokenStorage(kv = secureStorage, sessionEpoch = sessionEpoch)
    } bind TokenStorage::class
    // single: STATE — Keeps `onForceLogout` and `endedEpoch`; the root registers its handler on this instance, and a
    // second one would end sessions with nobody to navigate.
    single {
        val cleaners: List<SessionCleaner> = getAll()
        val dispatchers: AppDispatchers = get()
        val sessionEpoch: SessionEpoch = get()
        SessionManager(cleaners = cleaners, dispatchers = dispatchers, sessionEpoch = sessionEpoch)
    }
}

private val networkModule: Module = module {
    // feature:device-headers:begin
    factory {
        val storage: KeyValueStorage = get()
        DeviceIdProvider(storage = storage, key = DEVICE_ID_KEY)
    }
    factory {
        val appVersion: AppVersion = get()
        val deviceIdProvider: DeviceIdProvider = get()
        val pushTokenProvider: com.example.template.core.push.PushTokenProvider = get()
        val settings: AppSettingsRepository = get() // feature:app-settings:line
        AppDeviceHeadersProvider(
            appVersion = appVersion,
            deviceIdProvider = deviceIdProvider,
            pushTokenProvider = pushTokenProvider,
            settings = settings, // feature:app-settings:line
        )
    } bind DeviceHeadersProvider::class
    // feature:device-headers:end

    // single: RESOURCE — Owns an HttpClient and its connection pool.
    single(RefreshHttpClient) {
        val config: AppConfig = get()
        val deviceHeaders: DeviceHeadersProvider = get() // feature:device-headers:line
        val mockResponders: List<FeatureMockResponder> = getAll() // feature:mock-backend:line
        buildRefreshHttpClient(
            config = config,
            deviceHeaders = deviceHeaders, // feature:device-headers:line
            mockResponders = mockResponders, // feature:mock-backend:line
        )
    }
    factory {
        val client: HttpClient = get(RefreshHttpClient)
        val config: AppConfig = get()
        HttpTokenRefreshApi(client = client, baseUrl = config.baseUrl)
    } bind TokenRefreshApi::class
    // single: STATE — Keeps `mutex`, which serializes every refresh of the app; two coordinators could spend the
    // same refresh token twice.
    single {
        val tokenStorage: TokenStorage = get()
        val refreshApi: TokenRefreshApi = get()
        // Lazy: SessionManager collects every SessionCleaner, and some of them need the client this coordinator
        // is a dependency of.
        val sessionManager: Lazy<SessionManager> = inject()
        TokenRefreshCoordinator(tokenStorage = tokenStorage, refreshApi = refreshApi, sessionManager = sessionManager)
    }
    // single: RESOURCE — Owns the app's HttpClient and its connection pool.
    single {
        val config: AppConfig = get()
        val tokenStorage: TokenStorage = get()
        val coordinator: TokenRefreshCoordinator = get()
        val deviceHeaders: DeviceHeadersProvider = get() // feature:device-headers:line
        val mockResponders: List<FeatureMockResponder> = getAll() // feature:mock-backend:line
        buildHttpClient(
            config = config,
            tokenStorage = tokenStorage,
            tokenRefreshCoordinator = coordinator,
            deviceHeaders = deviceHeaders, // feature:device-headers:line
            mockResponders = mockResponders, // feature:mock-backend:line
        )
    }
    // feature:image-loading:begin

    // single: RESOURCE — Owns the image HttpClient and its connection pool.
    single(ImageHttpClient) { httpClientEngine {} }
    // feature:image-loading:end
}

// feature:app-settings:begin
private val settingsModule: Module = module {
    // single: STATE — Keeps `themeModeState` and `languageState`, which the root and the settings screen must share.
    single {
        val storage: KeyValueStorage = get()
        AppSettingsRepository(storage = storage)
    }
}
// feature:app-settings:end

private val analyticsModule: Module = module {
    factory {
        val analytics: AnalyticsLogger = get()
        val crashReporter: CrashReporter = get()
        AnalyticsSessionCleaner(analytics = analytics, crashReporter = crashReporter)
    } bind SessionCleaner::class
}

private val pushModule: Module = module {
    // single: STATE — Keeps `events`, the channel pushes wait in until the root collects them.
    single { PushEventBus() }
    factory { PushRouter() }
}

private val databaseModule: Module = module {
    factory {
        val database: AppDatabase = get()
        database.outboxDao()
    }
    // feature:sample-feature:begin
    factory {
        val database: AppDatabase = get()
        database.sampleItemDao()
    }
    // feature:sample-feature:end
}

private val outboxModule: Module = module {
    // single: STATE — Keeps `satisfied`, started eagerly on the application scope; the engine must see one flag.
    single {
        val connectivity: ConnectivityObserver = get()
        val scope: ApplicationScope = get()
        NetworkConstraintProvider(connectivityObserver = connectivity, scope = scope)
    } bind ConstraintProvider::class
    // feature:signed-in-constraint:begin

    // single: STATE — Keeps `satisfied`, started eagerly on the application scope; the engine must see one flag.
    single {
        val tokenStorage: TokenStorage = get()
        val scope: ApplicationScope = get()
        SignedInConstraintProvider(tokenStorage = tokenStorage, scope = scope)
    } bind ConstraintProvider::class
    // feature:signed-in-constraint:end
    factory {
        val dao: OutboxDao = get()
        RoomOutboxStore(dao = dao)
    } bind UploaderStore::class
    factory {
        val database: AppDatabase = get()
        RoomTransactionRunner(database = database)
    } bind TransactionRunner::class
    // single: LIBRARY — kmptoolkit-uploader registers the engine in the process-wide UploaderEngineRegistry, where
    // only one engine may own the platform wake; a second one would drain the same queue twice.
    single {
        val store: UploaderStore = get()
        val handlers: List<UploaderHandler<*>> = getAll()
        val scope: ApplicationScope = get()
        val constraints: List<ConstraintProvider> = getAll()
        val transactionRunner: TransactionRunner = get()
        val wakeScheduler: WakeScheduler = get()
        createOutboxEngine(
            store = store,
            handlers = handlers,
            scope = scope,
            constraintProviders = constraints,
            transactionRunner = transactionRunner,
            wakeScheduler = wakeScheduler,
        )
    } binds arrayOf(Uploader::class, UploaderEngine::class)
    factory {
        val uploader: Uploader = get()
        OutboxSessionCleaner(uploader = uploader)
    } bind SessionCleaner::class
}

// feature:dev-menu:begin
private val devMenuModule: Module = module {
    factory {
        val storage: KeyValueStorage = get()
        DevMenuConfigStore(storage = storage)
    }
    // single: STATE — Keeps `isOpenState`; the badge that opens the menu and the dialog must read one flag.
    single {
        val config: AppConfig = get()
        val store: DevMenuConfigStore = get()
        val restarter: AppRestarter = get()
        val sessionManager: SessionManager = get()
        DevMenuController(config = config, store = store, restarter = restarter, sessionManager = sessionManager)
    }
}
// feature:dev-menu:end

/** Every Koin module of the app, platform module first. A new feature adds its module here. */
fun appModules(config: AppConfig, platformModule: Module): List<Module> = listOf(
    platformModule,
    appModule(config),
    sessionModule,
    networkModule,
    settingsModule, // feature:app-settings:line
    analyticsModule,
    pushModule,
    databaseModule,
    outboxModule,
    devMenuModule, // feature:dev-menu:line
    sampleModule, // feature:sample-feature:line
    settingsFeatureModule, // feature:settings-feature:line
)
