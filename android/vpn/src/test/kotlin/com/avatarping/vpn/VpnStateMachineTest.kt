package com.avatarping.vpn

import com.avatarping.core.model.ConnectionState
import com.avatarping.core.model.TrafficSnapshot
import com.avatarping.core.model.VpnError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test

class VpnStateMachineTest {
    @Before
    fun setup() {
        VpnStateMachine.resetForTest()
    }

    @Test
    fun ignoresConnectedTransitionWhenNotConnecting() {
        VpnStateMachine.transitionToConnected(latencyMs = 42, coreVersion = "1.241231.0")
        assertEquals(ConnectionState.DISCONNECTED, VpnStateMachine.status.value.state)
    }

    @Test
    fun followsFullLifecycleTransitions() {
        VpnStateMachine.transitionToConnecting("srv-1", "Germany", "DE")
        assertEquals(ConnectionState.CONNECTING, VpnStateMachine.status.value.state)

        VpnStateMachine.transitionToConnected(latencyMs = 84, coreVersion = "1.241231.0")
        assertEquals(ConnectionState.CONNECTED, VpnStateMachine.status.value.state)
        assertEquals(84, VpnStateMachine.status.value.activeLatencyMs)

        VpnStateMachine.updateTraffic(
            TrafficSnapshot(
                uploadBytesPerSec = 1024,
                downloadBytesPerSec = 8192,
                sessionUploadedBytes = 5000,
                sessionDownloadedBytes = 25000,
                sessionDurationSec = 10
            )
        )
        assertEquals(30000L, VpnStateMachine.status.value.traffic.sessionTotalBytes)

        VpnStateMachine.transitionToDisconnecting()
        assertEquals(ConnectionState.DISCONNECTING, VpnStateMachine.status.value.state)

        VpnStateMachine.transitionToDisconnected()
        assertEquals(ConnectionState.DISCONNECTED, VpnStateMachine.status.value.state)
    }

    @Test
    fun recordsErrorStateWithPersianMessage() {
        VpnStateMachine.transitionToConnecting("srv-2", "Broken", null)
        VpnStateMachine.transitionToError(VpnError.ConnectivityCheckFailed("timeout"))
        assertEquals(ConnectionState.ERROR, VpnStateMachine.status.value.state)
        assertNotNull(VpnStateMachine.status.value.error?.persianMessage)
    }
}
