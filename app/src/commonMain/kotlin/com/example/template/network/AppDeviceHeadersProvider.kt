package com.example.template.network

import com.example.template.buildinfo.buildFlags
import com.example.template.core.network.DeviceHeadersProvider
import com.example.template.core.platform.DEVICE_MODEL
import com.example.template.core.platform.DEVICE_OS_VERSION
import com.example.template.core.platform.PLATFORM_NAME
import com.example.template.core.push.PushToken
import com.example.template.core.push.PushTokenProvider
import com.example.template.core.settings.AppSettingsRepository // feature:app-settings:line
import com.example.template.core.settings.resolved // feature:app-settings:line
import com.example.template.core.util.AppVersion
import io.github.jamal_wia.kmptoolkit.storage.DeviceIdProvider

/**
 * The metadata every backend request carries. Rename the headers to your backend's contract; a value
 * that is null or blank is not sent. Only the backend's own origin receives them (`installDeviceHeaders`).
 */
internal class AppDeviceHeadersProvider(
    private val appVersion: AppVersion,
    private val deviceIdProvider: DeviceIdProvider,
    private val pushTokenProvider: PushTokenProvider,
    private val settings: AppSettingsRepository, // feature:app-settings:line
) : DeviceHeadersProvider {

    override suspend fun headers(): Map<String, String?> {
        val pushToken: PushToken? = pushTokenProvider.currentToken()
        return mapOf(
            "X-App-Version" to appVersion.name,
            "X-App-Build" to appVersion.code.toString(),
            "X-App-Variant" to buildFlags.wireName,
            "X-Platform" to PLATFORM_NAME,
            "X-Os-Version" to DEVICE_OS_VERSION,
            "X-Device-Model" to DEVICE_MODEL,
            "X-Device-Id" to deviceIdProvider.current(),
            "X-Push-Token" to pushToken?.value,
            "X-Push-Token-Type" to pushToken?.type?.name,
            "Accept-Language" to settings.language.value.resolved().code, // feature:app-settings:line
        )
    }
}
