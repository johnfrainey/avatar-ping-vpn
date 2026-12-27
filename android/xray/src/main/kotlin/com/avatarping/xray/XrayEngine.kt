package com.avatarping.xray

interface XrayEventCallback {
    fun onStateChanged(state: String, detail: String)
    fun onLog(level: String, message: String)
}

interface SocketProtectorCallback {
    fun protectSocket(fd: Int): Boolean
}

data class XrayTrafficCounters(
    val outboundUplinkBytes: Long,
    val outboundDownlinkBytes: Long
)

/**
 * Abstraction over the compiled official XTLS/Xray-core Go bridge.
 * Never simulates success: every operation delegates to real Xray-core native code.
 */
interface XrayEngine {
    val isNativeAvailable: Boolean
    val coreVersion: String
    val isRunning: Boolean

    fun initEnvironment(assetDir: String, xudpBaseKey: String): Result<Unit>
    fun registerSocketProtector(protector: SocketProtectorCallback): Result<Unit>
    fun clearSocketProtector()
    fun validateConfig(configJson: String): Result<Unit>
    fun start(configJson: String, callback: XrayEventCallback): Result<Unit>
    fun stop(): Result<Unit>
    fun queryTrafficCounters(outboundTag: String = "proxy"): XrayTrafficCounters
    fun measureActiveDelay(targetUrl: String, timeoutMs: Long): Result<Long>
    fun measureOutboundDelay(configJson: String, targetUrl: String, timeoutMs: Long): Result<Long>
}
