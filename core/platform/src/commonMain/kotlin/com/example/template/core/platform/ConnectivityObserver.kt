package com.example.template.core.platform

import kotlinx.coroutines.flow.StateFlow

/**
 * Whether the device can reach the network right now. Only the boolean is exposed.
 *
 * Implementations, bound by the app's platform module: `AndroidConnectivityObserver`
 * (`ConnectivityManager.NetworkCallback`) and `IosConnectivityObserver` (`NWPathMonitor`).
 *
 * Starts at `true`, so an offline banner does not flash on cold start before the platform reports; the
 * first platform callback overrides it.
 */
interface ConnectivityObserver {
    val isOnline: StateFlow<Boolean>
}
