package com.example.template.core.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.Network.nw_path_get_status
import platform.Network.nw_path_monitor_cancel
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_monitor_t
import platform.Network.nw_path_status_satisfied
import platform.darwin.dispatch_get_global_queue
import platform.darwin.DISPATCH_QUEUE_PRIORITY_BACKGROUND

/**
 * Backed by Apple's `NWPathMonitor` (Network framework). Monitors all interfaces and emits
 * `true` when the path's status is `nw_path_status_satisfied` (an interface can carry traffic),
 * `false` otherwise. The dispatch queue runs at background QoS — connectivity changes are not
 * latency-critical.
 */
@OptIn(ExperimentalForeignApi::class)
class IosConnectivityObserver : ConnectivityObserver {

    private val state: MutableStateFlow<Boolean> = MutableStateFlow(true)
    override val isOnline: StateFlow<Boolean> = state.asStateFlow()

    private val monitor: nw_path_monitor_t = nw_path_monitor_create()

    init {
        nw_path_monitor_set_queue(
            monitor,
            dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_BACKGROUND.toLong(), 0u),
        )
        nw_path_monitor_set_update_handler(monitor) { path ->
            state.value = nw_path_get_status(path) == nw_path_status_satisfied
        }
        nw_path_monitor_start(monitor)
    }

    /** Optional: callable from a teardown hook in tests; the singleton normally lives forever. */
    fun stop() {
        nw_path_monitor_cancel(monitor)
    }
}
