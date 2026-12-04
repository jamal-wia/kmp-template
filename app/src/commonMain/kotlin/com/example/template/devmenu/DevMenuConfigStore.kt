package com.example.template.devmenu

import com.example.template.network.BackendEnvironment
import com.example.template.core.network.auth.BackendHost
import io.github.jamal_wia.kmptoolkit.storage.KeyValueStorage
import io.github.jamal_wia.kmptoolkit.storage.getBooleanOr // feature:mock-backend:line
import io.github.jamal_wia.kmptoolkit.storage.getStringOrNull
import io.github.jamal_wia.kmptoolkit.storage.putBoolean // feature:mock-backend:line

/**
 * The dev menu's overrides of the backend address, persisted across restarts.
 * It keeps the mock backend switch as well. // feature:mock-backend:line
 *
 * `AppConfig` is an immutable snapshot built once at start-up, so a change here takes effect after the
 * restart the dev menu performs. The platform entry points read the overrides through a throwaway store
 * BEFORE Koin starts, so the first frame already runs on them. A release build never reads them.
 *
 * kmptoolkit-storage writes synchronously (`commit()`), which matters here: the process is killed right
 * after a write.
 */
class DevMenuConfigStore(private val storage: KeyValueStorage) {

    // feature:mock-backend:begin
    /**
     * A debug build starts on the mock backend until the dev menu switches it off, so a project fresh from
     * the template runs end to end with no server. A release build never uses it.
     */
    fun effectiveMockEnabled(isDebugBuild: Boolean): Boolean =
        isDebugBuild && storage.getBooleanOr(KEY_MOCK_ENABLED, default = true)
    // feature:mock-backend:end

    /**
     * The stored override when it is a usable absolute URL, the build's default otherwise. An unusable
     * stored value is ignored, not removed: `BackendHost` would refuse it at client construction, and a
     * persisted bad value would then crash every launch.
     */
    fun effectiveBaseUrl(isDebugBuild: Boolean): String {
        val default: String = BackendEnvironment.defaultFor(isDebugBuild).url
        if (!isDebugBuild) return default
        val stored: String = storage.getStringOrNull(KEY_BASE_URL)?.trim()?.trimEnd('/') ?: return default
        return if (BackendHost.isAbsoluteBackendUrl(stored)) stored else default
    }

    // feature:mock-backend:begin
    fun save(baseUrl: String, mockEnabled: Boolean) {
        storage.put(KEY_BASE_URL, baseUrl.trim().trimEnd('/'))
        storage.putBoolean(KEY_MOCK_ENABLED, mockEnabled)
    }

    fun reset() {
        storage.remove(KEY_BASE_URL)
        storage.remove(KEY_MOCK_ENABLED)
    }
    // feature:mock-backend:else
    // fun save(baseUrl: String) {
    //     storage.put(KEY_BASE_URL, baseUrl.trim().trimEnd('/'))
    // }
    //
    // fun reset() {
    //     storage.remove(KEY_BASE_URL)
    // }
    // feature:mock-backend:end

    private companion object {
        const val KEY_BASE_URL: String = "devmenu.base_url"
        const val KEY_MOCK_ENABLED: String = "devmenu.mock_enabled" // feature:mock-backend:line
    }
}
