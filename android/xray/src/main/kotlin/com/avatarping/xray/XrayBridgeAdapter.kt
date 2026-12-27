package com.avatarping.xray

import com.avatarping.core.security.LogRedactor
import xraybridge.Controller
import xraybridge.EventListener
import xraybridge.SocketProtector
import xraybridge.Xraybridge

/**
 * Direct adapter around the gomobile-generated `xraybridge` package built from
 * official `github.com/xtls/xray-core`.
 */
class XrayBridgeAdapter : XrayEngine {
    @Volatile
    private var controller: Controller? = null

    override val isNativeAvailable: Boolean
        get() = runCatching { Xraybridge.getVersion().isNotEmpty() }.getOrDefault(false)

    override val coreVersion: String
        get() = runCatching { Xraybridge.getVersion() }.getOrDefault("unavailable")

    override val isRunning: Boolean
        get() = controller?.isRunning == true

    override fun initEnvironment(assetDir: String, xudpBaseKey: String): Result<Unit> = runCatching {
        Xraybridge.initEnv(assetDir, xudpBaseKey)
    }

    override fun registerSocketProtector(protector: SocketProtectorCallback): Result<Unit> = runCatching {
        Xraybridge.registerSocketProtector(object : SocketProtector {
            override fun protectSocket(fd: Long): Boolean {
                return protector.protectSocket(fd.toInt())
            }
        })
    }

    override fun clearSocketProtector() {
        runCatching { Xraybridge.clearSocketProtector() }
    }

    override fun validateConfig(configJson: String): Result<Unit> = runCatching {
        Xraybridge.validateConfig(configJson)
    }

    override fun start(configJson: String, callback: XrayEventCallback): Result<Unit> = runCatching {
        val listener = object : EventListener {
            override fun onStateChanged(state: String?, detail: String?) {
                callback.onStateChanged(state.orEmpty(), LogRedactor.redact(detail.orEmpty()))
            }

            override fun onLog(level: String?, message: String?) {
                callback.onLog(level ?: "INFO", LogRedactor.redact(message.orEmpty()))
            }
        }
        val ctrl = Xraybridge.newController(listener)
        ctrl.start(configJson)
        controller = ctrl
    }

    override fun stop(): Result<Unit> = runCatching {
        val active = controller
        controller = null
        active?.stop()
    }

    override fun queryTrafficCounters(outboundTag: String): XrayTrafficCounters {
        val active = controller ?: return XrayTrafficCounters(0L, 0L)
        val tag = outboundTag.ifBlank { "proxy" }
        return XrayTrafficCounters(
            outboundUplinkBytes = active.queryStats("outbound>>>$tag>>>traffic>>>uplink"),
            outboundDownlinkBytes = active.queryStats("outbound>>>$tag>>>traffic>>>downlink")
        )
    }

    override fun measureActiveDelay(targetUrl: String, timeoutMs: Long): Result<Long> = runCatching {
        val active = controller ?: error("Xray-core is not running")
        val delay = active.measureActiveDelay(targetUrl, timeoutMs)
        if (delay <= 0L) error("Probe returned invalid latency")
        delay
    }

    override fun measureOutboundDelay(
        configJson: String,
        targetUrl: String,
        timeoutMs: Long
    ): Result<Long> = runCatching {
        val delay = Xraybridge.measureOutboundDelay(configJson, targetUrl, timeoutMs)
        if (delay <= 0L) error("Probe returned invalid latency")
        delay
    }
}
