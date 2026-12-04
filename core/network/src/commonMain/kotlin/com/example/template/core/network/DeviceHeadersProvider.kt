package com.example.template.core.network

import com.example.template.core.network.auth.BackendHost
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.api.ClientPlugin
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.header

/**
 * The device and app metadata sent with every request to the backend: app version, platform, device
 * id, locale... The app shell implements it from what it can see; a header whose value is null or
 * blank is not sent.
 */
interface DeviceHeadersProvider {
    /** Header name → value. Suspending, because a value may have to be fetched. */
    suspend fun headers(): Map<String, String?>
}

/**
 * Attaches [provider]'s headers to every request **to the backend** and to no other host: the device
 * id and the other values identify this device, and a presigned storage link or any other URL the server
 * chose must not receive them — the same origin rule as the bearer token ([BackendHost]).
 *
 * Applied in a `Send` hook, once per HOP: Ktor copies headers onto a redirect's follow-up request, so
 * each hop has them removed first and put back only if that hop is for the backend.
 */
fun HttpClientConfig<*>.installDeviceHeaders(provider: DeviceHeadersProvider, backendBaseUrl: String) {
    install(DeviceHeadersPlugin) {
        this.provider = provider
        this.backendBaseUrl = backendBaseUrl
    }
}

private class DeviceHeadersConfig {
    var provider: DeviceHeadersProvider? = null
    var backendBaseUrl: String = ""
}

private val DeviceHeadersPlugin: ClientPlugin<DeviceHeadersConfig> = createClientPlugin(
    "DeviceHeaders",
    ::DeviceHeadersConfig,
) {
    val provider: DeviceHeadersProvider = requireNotNull(pluginConfig.provider) { "provider must be set" }
    val backendHost = BackendHost(pluginConfig.backendBaseUrl)

    on(Send) { request ->
        val headers: Map<String, String?> = provider.headers()
        headers.keys.forEach { name: String -> request.headers.remove(name) }
        if (backendHost.matches(request.url)) {
            headers.forEach { (name: String, value: String?) ->
                if (!value.isNullOrBlank()) request.header(name, value)
            }
        }
        proceed(request)
    }
}
