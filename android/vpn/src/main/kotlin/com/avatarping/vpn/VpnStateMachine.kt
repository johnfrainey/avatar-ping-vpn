package com.avatarping.vpn

import com.avatarping.core.model.ConnectionState
import com.avatarping.core.model.TrafficSnapshot
import com.avatarping.core.model.VpnError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VpnRuntimeStatus(
    val state: ConnectionState = ConnectionState.DISCONNECTED,
    val activeServerId: String? = null,
    val activeServerName: String? = null,
    val activeServerCountry: String? = null,
    val activeLatencyMs: Int? = null,
    val error: VpnError? = null,
    val traffic: TrafficSnapshot = TrafficSnapshot(),
    val coreVersion: String = ""
)

/**
 * Single source of truth for VPN connection state shared between
 * AvatarPingVpnService and ViewModels. Prevents illegal state transitions
 * and guarantees CONNECTED is only reached after engine start + probe success.
 */
object VpnStateMachine {
    private val _status = MutableStateFlow(VpnRuntimeStatus())
    val status: StateFlow<VpnRuntimeStatus> = _status.asStateFlow()

    @Synchronized
    fun transitionToConnecting(serverId: String, serverName: String, countryCode: String?) {
        _status.value = VpnRuntimeStatus(
            state = ConnectionState.CONNECTING,
            activeServerId = serverId,
            activeServerName = serverName,
            activeServerCountry = countryCode,
            error = null,
            traffic = TrafficSnapshot(),
            coreVersion = _status.value.coreVersion
        )
    }

    @Synchronized
    fun transitionToConnected(latencyMs: Int, coreVersion: String) {
        val current = _status.value
        if (current.state != ConnectionState.CONNECTING && current.state != ConnectionState.CONNECTED) {
            return
        }
        _status.value = current.copy(
            state = ConnectionState.CONNECTED,
            activeLatencyMs = latencyMs,
            error = null,
            coreVersion = coreVersion
        )
    }

    @Synchronized
    fun transitionToDisconnecting() {
        val current = _status.value
        if (current.state == ConnectionState.DISCONNECTED) return
        _status.value = current.copy(
            state = ConnectionState.DISCONNECTING,
            error = null
        )
    }

    @Synchronized
    fun transitionToDisconnected() {
        _status.value = VpnRuntimeStatus(
            state = ConnectionState.DISCONNECTED,
            coreVersion = _status.value.coreVersion
        )
    }

    @Synchronized
    fun transitionToError(error: VpnError) {
        val current = _status.value
        _status.value = current.copy(
            state = ConnectionState.ERROR,
            error = error,
            traffic = TrafficSnapshot()
        )
    }

    @Synchronized
    fun updateTraffic(snapshot: TrafficSnapshot) {
        val current = _status.value
        if (current.state == ConnectionState.CONNECTED) {
            _status.value = current.copy(traffic = snapshot)
        }
    }

    @Synchronized
    fun resetForTest() {
        _status.value = VpnRuntimeStatus()
    }
}
