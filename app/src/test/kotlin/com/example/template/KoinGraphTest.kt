package com.example.template

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.template.core.analytics.AnalyticsLogger
import com.example.template.core.analytics.CrashReporter
import com.example.template.core.network.AppConfig
import com.example.template.core.network.storage.TokenStorage
import com.example.template.core.push.PushEventBus
import com.example.template.core.push.PushTokenProvider
import com.example.template.core.session.SessionCleaner
import com.example.template.core.session.SessionManager
import com.example.template.core.settings.AppSettingsRepository // feature:app-settings:line
import com.example.template.core.testutils.coroutines.MainDispatcherRule
import com.example.template.database.AppDatabase
import com.example.template.devmenu.DevMenuController // feature:dev-menu:line
import com.example.template.di.ImageHttpClient // feature:image-loading:line
import com.example.template.di.appModules
import com.example.template.di.platformModule
import com.example.template.feature.sample.domain.usecase.ObserveSampleItemsUseCase // feature:sample-feature:line
import com.example.template.feature.sample.domain.usecase.ToggleFavoriteUseCase // feature:sample-feature:line
import com.example.template.feature.settings.domain.ObserveAppSettingsUseCase // feature:settings-feature:line
import com.example.template.push.PushRouter
import io.github.jamal_wia.kmptoolkit.systembars.SystemBarsController
import io.github.jamal_wia.kmptoolkit.uploader.Uploader
import io.github.jamal_wia.kmptoolkit.uploader.UploaderEngine
import io.ktor.client.HttpClient
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.module.Module
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

/**
 * The whole production graph resolves: every module, the platform one included, wired the way the app
 * starts it. A missing binding, a binding registered under the wrong type, or a cycle fails here instead of
 * at launch. Only what the JVM cannot run is replaced: the bundled-SQLite database.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApplication::class)
class KoinGraphTest {
    @get:Rule(order = -1000)
    val mainLeakGuard: MainDispatcherRule = MainDispatcherRule()


    private val jvmOverrides: Module = module {
        single {
            Room.inMemoryDatabaseBuilder<AppDatabase>(ApplicationProvider.getApplicationContext())
                .allowMainThreadQueries()
                .build()
        }
    }

    private fun startGraph(): Koin = startKoin {
        androidContext(ApplicationProvider.getApplicationContext())
        modules(
            appModules(
                config = AppConfig(baseUrl = "https://api.example.com", isDebugBuild = true, isMockEnabled = true),
                platformModule = platformModule,
            ) + jvmOverrides,
        )
    }.koin

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun `every entry point of the graph resolves`() {
        val koin: Koin = startGraph()

        koin.get<HttpClient>()
        koin.get<TokenStorage>()
        koin.get<SessionManager>()
        koin.get<Uploader>()
        koin.get<AppSettingsRepository>() // feature:app-settings:line
        koin.get<PushEventBus>()
        koin.get<DevMenuController>() // feature:dev-menu:line
        koin.get<ObserveSampleItemsUseCase>() // feature:sample-feature:line
        koin.get<ToggleFavoriteUseCase>() // feature:sample-feature:line
        koin.get<ObserveAppSettingsUseCase>() // feature:settings-feature:line
        // What the app root and MainApplication ask for directly.
        koin.get<SystemBarsController>()
        koin.get<HttpClient>(ImageHttpClient) // feature:image-loading:line
        koin.get<UploaderEngine>()
        koin.get<AnalyticsLogger>()
        koin.get<CrashReporter>()
        koin.get<PushTokenProvider>()
        koin.get<PushRouter>()
    }

    @Test
    fun `sign-out reaches the cleaners of every layer`() {
        val koin: Koin = startGraph()

        val cleaners: List<String> = koin.getAll<SessionCleaner>().map { it::class.simpleName.orEmpty() }

        assertTrue("OutboxSessionCleaner" in cleaners, "cleaners: $cleaners")
        assertTrue("SampleSessionCleaner" in cleaners, "cleaners: $cleaners") // feature:sample-feature:line
        assertTrue("AnalyticsSessionCleaner" in cleaners, "cleaners: $cleaners")
    }
}
