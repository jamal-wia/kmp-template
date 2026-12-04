package com.example.template.di

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.example.template.MainActivity
import com.example.template.core.analytics.AnalyticsLogger
import com.example.template.core.analytics.CrashReporter
import com.example.template.core.analytics.NoOpAnalyticsLogger
import com.example.template.core.analytics.NoOpCrashReporter
import com.example.template.core.coroutines.AppDispatchers
import com.example.template.core.database.databaseFilePath
import com.example.template.core.database.withAppDefaults
import com.example.template.core.network.storage.AppStorageConfig
import com.example.template.core.network.storage.SecureStorageQualifier
import com.example.template.core.outbox.createOutboxWakeScheduler
import com.example.template.core.platform.AndroidAppRestarter // feature:dev-menu:line
import com.example.template.core.platform.AndroidConnectivityObserver
import com.example.template.core.platform.AndroidUrlOpener // feature:url-opener:line
import com.example.template.core.platform.AppRestarter // feature:dev-menu:line
import com.example.template.core.platform.ConnectivityObserver
import com.example.template.core.platform.UrlOpener // feature:url-opener:line
import com.example.template.core.push.NoPushTokenProvider
import com.example.template.core.push.PushTokenProvider
import com.example.template.database.AppDatabase
import com.example.template.database.AppDatabaseMigrations
import com.example.template.firebase.FirebaseAnalyticsLogger
import com.example.template.firebase.FirebaseCrashReporter
import com.example.template.firebase.FirebasePushTokenProvider
import com.example.template.firebase.isFirebaseConfigured
import io.github.jamal_wia.kmptoolkit.activity.ActivityAccess
import io.github.jamal_wia.kmptoolkit.activity.createActivityAccess
import io.github.jamal_wia.kmptoolkit.storage.KeyValueStorage
import io.github.jamal_wia.kmptoolkit.storage.createKeyValueStorage
import io.github.jamal_wia.kmptoolkit.storage.createSecureKeyValueStorage
import io.github.jamal_wia.kmptoolkit.systembars.createSystemBarsController
import org.koin.android.ext.koin.androidApplication
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

actual val platformModule: Module = module {
    // single: RESOURCE — Opens the SharedPreferences file of the plain store.
    single {
        val context: Context = androidContext()
        val storage: KeyValueStorage = createKeyValueStorage(context, AppStorageConfig)
        storage
    }
    // single: RESOURCE — Opens the Keystore-backed secure store; one owner of its key alias.
    single(SecureStorageQualifier) {
        val context: Context = androidContext()
        // Typed as the base type on purpose: consumers ask for KeyValueStorage under the qualifier, and Koin
        // registers a definition under the type its lambda returns (here SecureKeyValueStorage).
        val storage: KeyValueStorage = createSecureKeyValueStorage(context, AppStorageConfig)
        storage
    }
    // single: RESOURCE — Registers a ConnectivityManager callback for the life of the process.
    single {
        val context: Context = androidContext()
        AndroidConnectivityObserver(context = context)
    } bind ConnectivityObserver::class
    // feature:url-opener:begin
    factory {
        val context: Context = androidContext()
        AndroidUrlOpener(context = context)
    } bind UrlOpener::class
    // feature:url-opener:end
    // feature:dev-menu:begin
    factory {
        val context: Context = androidContext()
        AndroidAppRestarter(context = context)
    } bind AppRestarter::class
    // feature:dev-menu:end

    // single: RESOURCE — Registers activity lifecycle callbacks on the Application for the life of the process. Tracks
    // MainActivity only, so an activity launched on top (a picker, a sign-in flow) never receives this app's bars.
    single {
        val application: Application = androidApplication()
        createActivityAccess(application = application, isTracked = ::isMainActivity)
    }
    // single: STATE — Keeps `config`, the base configuration and the overrides of the system bars, re-applied to every
    // resumed MainActivity.
    single {
        val activityAccess: ActivityAccess = get()
        createSystemBarsController(activityAccess = activityAccess)
    }

    // single: RESOURCE — Opens the app's Room database file; Room wants one instance per file.
    single {
        val context: Context = androidContext()
        val dispatchers: AppDispatchers = get()
        Room.databaseBuilder<AppDatabase>(context = context, name = databaseFilePath(context))
            .withAppDefaults(dispatchers.io)
            .apply { AppDatabaseMigrations.forEach { migration -> addMigrations(migration) } }
            .build()
    }
    factory {
        val context: Context = androidContext()
        createOutboxWakeScheduler(context = context)
    }

    // Firebase when the build has a google-services.json, no-ops otherwise — see app/build.gradle.kts.
    factory {
        val context: Context = androidContext()
        if (isFirebaseConfigured(context)) FirebasePushTokenProvider() else NoPushTokenProvider()
    } bind PushTokenProvider::class
    // single: EXPENSIVE — Wraps FirebaseAnalytics.getInstance, resolved on every logged event.
    single {
        val context: Context = androidContext()
        if (isFirebaseConfigured(context)) FirebaseAnalyticsLogger(context = context) else NoOpAnalyticsLogger()
    } bind AnalyticsLogger::class
    // single: EXPENSIVE — Wraps FirebaseCrashlytics.getInstance, resolved on every logged error.
    single {
        val context: Context = androidContext()
        if (isFirebaseConfigured(context)) FirebaseCrashReporter() else NoOpCrashReporter()
    } bind CrashReporter::class
}

private fun isMainActivity(activity: android.app.Activity): Boolean = activity is MainActivity
