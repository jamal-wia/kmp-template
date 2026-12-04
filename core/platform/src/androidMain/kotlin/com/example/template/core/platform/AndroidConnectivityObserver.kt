package com.example.template.core.platform

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet

/**
 * Backed by [ConnectivityManager.NetworkCallback] on the default network. Picks up Wi-Fi ↔
 * Cellular handovers without polling. Tracks all networks the system reports as validated
 * (`NET_CAPABILITY_VALIDATED`) — anything that has internet capability and passed the
 * captive-portal probe — and emits true while the set is non-empty.
 */
class AndroidConnectivityObserver(context: Context) : ConnectivityObserver {

    private val cm: ConnectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val state: MutableStateFlow<Boolean> = MutableStateFlow(true)
    override val isOnline: StateFlow<Boolean> = state.asStateFlow()

    // Updated atomically: nothing here relies on which thread the system delivers the callbacks on.
    private val available: MutableStateFlow<Set<Network>> = MutableStateFlow(emptySet())

    init {
        val request: NetworkRequest = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            .build()
        cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                available.update { networks: Set<Network> -> networks + network }
                state.value = true
            }

            override fun onLost(network: Network) {
                val empty: Boolean = available.updateAndGet { networks: Set<Network> -> networks - network }.isEmpty()
                if (empty) state.value = false
            }
        })
    }
}
