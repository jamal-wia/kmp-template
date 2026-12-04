package com.example.template.firebase

import android.content.Context
import com.example.template.core.analytics.AnalyticsLogger
import com.example.template.core.analytics.CrashReporter
import com.example.template.core.push.PushToken
import com.example.template.core.push.PushTokenProvider
import com.example.template.core.push.PushTokenType
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Whether Firebase is configured in this build: the google-services plugin turns
 * `app/google-services.json` into the resources FirebaseApp initialises from. Without the file no
 * FirebaseApp exists, and every Firebase call would throw — the platform module binds no-ops then.
 */
fun isFirebaseConfigured(context: Context): Boolean = FirebaseApp.getApps(context).isNotEmpty()

class FirebaseAnalyticsLogger(context: Context) : AnalyticsLogger {
    private val analytics: FirebaseAnalytics = FirebaseAnalytics.getInstance(context)

    override fun logEvent(name: String, params: Map<String, String>) {
        val bundle = android.os.Bundle()
        params.forEach { (key: String, value: String) -> bundle.putString(key, value) }
        analytics.logEvent(name, bundle)
    }

    override fun setUserId(id: String?) {
        analytics.setUserId(id)
    }

    override fun setUserProperty(name: String, value: String?) {
        analytics.setUserProperty(name, value)
    }
}

class FirebaseCrashReporter : CrashReporter {
    private val crashlytics: FirebaseCrashlytics = FirebaseCrashlytics.getInstance()

    override fun recordNonFatal(throwable: Throwable?, message: String) {
        crashlytics.log(message)
        crashlytics.recordException(throwable ?: NonFatalReport(message))
    }

    override fun log(message: String) {
        crashlytics.log(message)
    }

    override fun setUserId(id: String?) {
        crashlytics.setUserId(id.orEmpty())
    }
}

/** A non-fatal logged without a throwable: Crashlytics groups reports by stack, so it gets one here. */
private class NonFatalReport(message: String) : Exception(message)

class FirebasePushTokenProvider : PushTokenProvider {
    override suspend fun currentToken(): PushToken? = try {
        suspendCancellableCoroutine { continuation ->
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener { token: String? ->
                    continuation.resume(token?.let { PushToken(value = it, type = PushTokenType.FCM) })
                }
                .addOnFailureListener { continuation.resume(null) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
