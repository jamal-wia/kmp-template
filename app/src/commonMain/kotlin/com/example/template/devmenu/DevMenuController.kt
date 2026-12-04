package com.example.template.devmenu

import com.example.template.core.network.AppConfig
import com.example.template.core.network.auth.BackendHost
import com.example.template.core.platform.AppRestarter
import com.example.template.core.session.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The debug-only dev menu: switch the backend (a preset or a custom address), restart. Every entry point is
 * a no-op in a release build. It switches the in-process mock backend too. // feature:mock-backend:line
 *
 * Applying signs the user out first: a session of one backend is meaningless — or, worse, valid on a
 * different server — once the backend changes.
 */
class DevMenuController(
    private val config: AppConfig,
    private val store: DevMenuConfigStore,
    private val restarter: AppRestarter,
    private val sessionManager: SessionManager,
) {
    private val isOpenState: MutableStateFlow<Boolean> = MutableStateFlow(false)
    val isOpen: StateFlow<Boolean> = isOpenState.asStateFlow()

    val isAvailable: Boolean get() = config.isDebugBuild
    val currentBaseUrl: String get() = config.baseUrl
    val isMockEnabled: Boolean get() = config.isMockEnabled // feature:mock-backend:line

    fun open() {
        if (isAvailable) isOpenState.value = true
    }

    fun close() {
        isOpenState.value = false
    }

    fun isValidBaseUrl(url: String): Boolean = BackendHost.isAbsoluteBackendUrl(url)

    // feature:mock-backend:begin
    suspend fun applyAndRestart(baseUrl: String, mockEnabled: Boolean) {
        if (!isAvailable || !isValidBaseUrl(baseUrl)) return
        store.save(baseUrl = baseUrl, mockEnabled = mockEnabled)
    // feature:mock-backend:else
    // suspend fun applyAndRestart(baseUrl: String) {
    //     if (!isAvailable || !isValidBaseUrl(baseUrl)) return
    //     store.save(baseUrl = baseUrl)
    // feature:mock-backend:end
        sessionManager.forceLogout()
        restarter.restart()
    }

    suspend fun resetAndRestart() {
        if (!isAvailable) return
        store.reset()
        sessionManager.forceLogout()
        restarter.restart()
    }
}
