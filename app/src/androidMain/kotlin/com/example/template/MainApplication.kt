package com.example.template

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.res.Resources // feature:app-settings:line
import android.os.Build
import com.example.template.core.logger.crash.AndroidCrashFileWriter // feature:crash-capture:line
import com.example.template.core.logger.crash.CrashFileWriter // feature:crash-capture:line
import com.example.template.core.logger.crash.installCrashHandler // feature:crash-capture:line
import com.example.template.core.network.AppConfig
import com.example.template.core.network.storage.AppStorageConfig
import com.example.template.core.settings.AppSettingsRepository // feature:app-settings:line
import com.example.template.core.settings.toLibrary // feature:app-settings:line
import com.example.template.di.AppStartup
import com.example.template.di.platformModule
import com.example.template.di.resolveAppConfig
import io.github.jamal_wia.kmptoolkit.language.LocalizedApplicationResources // feature:app-settings:line
import io.github.jamal_wia.kmptoolkit.storage.createKeyValueStorage
import io.github.jamal_wia.kmptoolkit.systembars.SystemBarsController
import org.koin.android.ext.koin.androidContext
import org.koin.mp.KoinPlatform

class MainApplication : Application() {

    // feature:app-settings:begin
    /**
     * Serves this Application's resources in the app language rather than the device's: Android rebuilds
     * the process locale from the Application's resources on every configuration change that does not
     * recreate the Activity, which would quietly put the process back on the device language.
     */
    private val localizedResources: LocalizedApplicationResources = LocalizedApplicationResources()

    override fun getResources(): Resources = localizedResources.resourcesOf(baseContext)
    // feature:app-settings:end

    override fun onCreate() {
        super.onCreate()

        // feature:crash-capture:begin
        // Before Koin, so a crash during DI setup is recorded too.
        CrashFileWriter.instance = AndroidCrashFileWriter(filesDir.absolutePath)
        installCrashHandler()
        // feature:crash-capture:end

        val config: AppConfig = resolveAppConfig(createKeyValueStorage(this, AppStorageConfig))
        AppStartup.start(config = config, platformModule = platformModule) {
            androidContext(this@MainApplication)
        }

        // feature:app-settings:begin
        val settings: AppSettingsRepository = KoinPlatform.getKoin().get()
        localizedResources.readLanguageFrom { settings.language.value.toLibrary() }
        // feature:app-settings:end

        // Resolved now, not on first use: it learns which activity is on screen from the activity-resumed
        // callback, and the first composition runs after MainActivity has already resumed.
        KoinPlatform.getKoin().get<SystemBarsController>()

        createDefaultNotificationChannel()
    }

    /**
     * The channel FCM posts background notifications to (named in the manifest's
     * `default_notification_channel_id`). Its name is frozen at creation, in the language of that moment.
     */
    private fun createDefaultNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager: NotificationManager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            getString(R.string.notification_channel_default_id),
            getString(R.string.notification_channel_default_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        manager.createNotificationChannel(channel)
    }
}
