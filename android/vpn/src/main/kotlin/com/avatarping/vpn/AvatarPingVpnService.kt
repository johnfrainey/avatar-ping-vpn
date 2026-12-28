package com.avatarping.vpn

import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.avatarping.config.XrayJsonBuilder
import com.avatarping.core.model.ConnectionState
import com.avatarping.core.model.LogLevel
import com.avatarping.core.model.RoutingMode
import com.avatarping.core.model.ServerProfile
import com.avatarping.core.model.TrafficRecord
import com.avatarping.core.model.TrafficSnapshot
import com.avatarping.core.model.VpnError
import com.avatarping.domain.repository.LogRepository
import com.avatarping.domain.repository.ServerRepository
import com.avatarping.domain.repository.SettingsRepository
import com.avatarping.domain.repository.TrafficRepository
import com.avatarping.xray.SocketProtectorCallback
import com.avatarping.xray.XrayEngine
import com.avatarping.xray.XrayEventCallback
import hev.htproxy.TProxyService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Production Android VpnService integrating official Xray-core (via libxraybridge.aar)
 * and hev-socks5-tunnel (via libhev-socks5-tunnel.so).
 *
 * Host app wires dependencies through [VpnServiceDependencies] in Application.onCreate().
 */
object VpnServiceDependencies {
    lateinit var serverRepository: ServerRepository
    lateinit var settingsRepository: SettingsRepository
    lateinit var logRepository: LogRepository
    lateinit var trafficRepository: TrafficRepository
    lateinit var xrayEngine: XrayEngine
    lateinit var mainActivityClass: Class<*>
    var notificationIconResId: Int = android.R.drawable.ic_lock_lock
}

class AvatarPingVpnService : VpnService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tunInterface: ParcelFileDescriptor? = null
    private var statsJob: Job? = null
    private var connectJob: Job? = null
    private var healthCheckJob: Job? = null
    private var networkMonitor: NetworkChangeMonitor? = null
    private var tunnelStarted: Boolean = false
    private var sessionStartTimeMs: Long = 0L
    private var activeServer: ServerProfile? = null
    private var activeOutboundTag: String = "proxy"
    private var lastUplinkBytes: Long = 0L
    private var lastDownlinkBytes: Long = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                // Cancel any in-flight connect attempt FIRST so a slow probe can never
                // transition state back to CONNECTED after the user pressed Disconnect.
                connectJob?.cancel()
                connectJob = null
                healthCheckJob?.cancel()
                healthCheckJob = null
                networkMonitor?.stop()
                networkMonitor = null
                VpnStateMachine.transitionToDisconnecting()
                serviceScope.launch { stopVpnInternal(stopServiceSelf = true) }
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                val requestedServerId = intent?.getStringExtra(EXTRA_SERVER_ID)
                promoteToForeground()
                connectJob?.cancel()
                connectJob = serviceScope.launch { startVpnInternal(requestedServerId) }
                return START_STICKY
            }
            else -> return START_NOT_STICKY
        }
    }

    override fun onRevoke() {
        connectJob?.cancel()
        connectJob = null
        healthCheckJob?.cancel()
        healthCheckJob = null
        networkMonitor?.stop()
        networkMonitor = null
        VpnStateMachine.transitionToDisconnecting()
        serviceScope.launch {
            VpnServiceDependencies.logRepository.log(
                LogLevel.WARN,
                "VpnService",
                "VPN permission revoked by system"
            )
            stopVpnInternal(stopServiceSelf = true)
        }
        super.onRevoke()
    }

    override fun onDestroy() {
        networkMonitor?.stop()
        statsJob?.cancel()
        connectJob?.cancel()
        healthCheckJob?.cancel()
        teardownTunnelAndCoreSync()
        serviceScope.cancel()
        super.onDestroy()
    }

    private class RecoveryFailure : Exception()

    private suspend fun startVpnInternal(requestedServerId: String?, recovering: Boolean = false) {
        suspend fun failStart(error: VpnError) {
            if (recovering) {
                teardownTunnelAndCoreSync()
                throw RecoveryFailure()
            }
            failWithError(error)
        }
        statsJob?.cancel()
        statsJob = null
        networkMonitor?.stop()
        networkMonitor = null
        healthCheckJob?.cancel()
        healthCheckJob = null

        val deps = VpnServiceDependencies
        val settings = deps.settingsRepository.getCurrentSettings()
        val serverId = requestedServerId ?: settings.selectedServerId
        val server = serverId?.let { deps.serverRepository.getServerById(it) }

        if (server == null) {
            failStart(VpnError.NoServerSelected)
            return
        }

        VpnStateMachine.transitionToConnecting(server.id, server.name, server.countryCode)
        updateNotification()

        if (!deps.xrayEngine.isNativeAvailable) {
            deps.logRepository.log(
                LogLevel.ERROR,
                "XrayEngine",
                "Native libxraybridge.aar is not bundled or failed to load"
            )
            failStart(VpnError.NativeLibraryMissing)
            return
        }

        if (!TProxyService.ensureLoaded()) {
            deps.logRepository.log(
                LogLevel.ERROR,
                "TunBridge",
                "Native libhev-socks5-tunnel.so failed to load"
            )
            failStart(VpnError.NativeLibraryMissing)
            return
        }

        // Stop any previous session before establishing a new tunnel.
        teardownTunnelAndCoreSync()

        try {
            // 1. Initialize Xray-core environment & asset directory.
            val assetDir = File(filesDir, "xray-assets").absolutePath
            deps.xrayEngine.initEnvironment(assetDir, xudpBaseKey = "").onFailure { err ->
                failStart(VpnError.EngineStartFailed(err.message ?: "initEnvironment failed"))
                return
            }

            // 2. Bind VpnService.protect(fd) BEFORE starting Xray sockets to prevent routing loops.
            deps.xrayEngine.registerSocketProtector(object : SocketProtectorCallback {
                override fun protectSocket(fd: Int): Boolean = protect(fd)
            }).onFailure { err ->
                failStart(VpnError.EngineStartFailed(err.message ?: "protect binding failed"))
                return
            }

            // 3. Build & normalize real Xray JSON config (also normalizes RAW_JSON ports & stats).
            val built = XrayJsonBuilder.buildClientConfigWithMeta(
                profile = server,
                settings = settings,
                includeLocalInbounds = true
            )
            activeOutboundTag = built.primaryOutboundTag

            deps.xrayEngine.validateConfig(built.configJson).onFailure { err ->
                failStart(VpnError.ConfigInvalid(err.message ?: "validation failed"))
                return
            }

            // 4. Start Xray-core engine.
            val startResult = deps.xrayEngine.start(built.configJson, object : XrayEventCallback {
                override fun onStateChanged(state: String, detail: String) {
                    serviceScope.launch {
                        deps.logRepository.log(LogLevel.INFO, "XrayCore", "State: $state $detail".trim())
                    }
                }

                override fun onLog(level: String, message: String) {
                    val parsed = runCatching { LogLevel.valueOf(level.uppercase()) }.getOrDefault(LogLevel.INFO)
                    serviceScope.launch {
                        deps.logRepository.log(parsed, "XrayCore", message)
                    }
                }
            })
            if (startResult.isFailure) {
                failStart(
                    VpnError.EngineStartFailed(startResult.exceptionOrNull()?.message ?: "unknown error")
                )
                return
            }

            // 5. Establish Android VpnService TUN interface.
            val pfd = establishTun(
                mtu = settings.mtu,
                primaryDns = settings.primaryDns,
                secondaryDns = settings.secondaryDns,
                enableIpv6 = settings.enableIpv6,
                routingMode = settings.routingMode,
                selectedPackages = settings.selectedAppPackages
            )
            if (pfd == null) {
                failStart(VpnError.TunEstablishFailed)
                return
            }
            tunInterface = pfd

            // 6. Start hev-socks5-tunnel to bridge TUN packets into Xray's actual SOCKS5 port.
            val yamlFile = writeHevTunConfig(
                socksPort = built.socksPort,
                mtu = settings.mtu,
                enableIpv6 = settings.enableIpv6
            )
            runCatching {
                TProxyService.TProxyStartService(yamlFile.absolutePath, pfd.fd)
                tunnelStarted = true
            }.onFailure { err ->
                failStart(VpnError.EngineStartFailed("hev-socks5-tunnel failed: ${err.message}"))
                return
            }

            // 7. CRITICAL: Never emit CONNECTED until a real HTTPS probe succeeds through Xray-core.
            val probeResult = deps.xrayEngine.measureActiveDelay(
                targetUrl = settings.connectivityTestUrl,
                timeoutMs = 8000L
            )
            currentCoroutineContext().ensureActive()
            if (probeResult.isFailure) {
                val detail = probeResult.exceptionOrNull()?.message ?: "timeout"
                deps.logRepository.log(
                    LogLevel.ERROR,
                    "ConnectivityProbe",
                    "Real probe failed: $detail"
                )
                failStart(VpnError.ConnectivityCheckFailed(detail))
                return
            }

            val rttMs = probeResult.getOrThrow().toInt()
            activeServer = server
            sessionStartTimeMs = System.currentTimeMillis()
            lastUplinkBytes = 0L
            lastDownlinkBytes = 0L

            deps.serverRepository.updateLatency(server.id, rttMs)
            VpnStateMachine.transitionToConnected(rttMs, deps.xrayEngine.coreVersion)
            deps.logRepository.log(
                LogLevel.INFO,
                "VpnService",
                "Connected to '${server.name}' (Xray ${deps.xrayEngine.coreVersion}, RTT ${rttMs}ms)"
            )
            updateNotification()

            startTrafficPolling()
            startNetworkMonitor(settings.autoReconnect)
            startHealthCheck(settings.autoReconnect)
        } catch (ce: CancellationException) {
            teardownTunnelAndCoreSync()
            throw ce
        }
    }

    private suspend fun stopVpnInternal(stopServiceSelf: Boolean) {
        VpnStateMachine.transitionToDisconnecting()
        updateNotification()

        statsJob?.cancel()
        statsJob = null
        healthCheckJob?.cancel()
        healthCheckJob = null
        networkMonitor?.stop()
        networkMonitor = null

        val server = activeServer
        val snapshot = VpnStateMachine.status.value.traffic
        if (server != null && snapshot.sessionDurationSec > 0L) {
            VpnServiceDependencies.trafficRepository.recordSession(
                TrafficRecord(
                    timestamp = System.currentTimeMillis(),
                    serverId = server.id,
                    serverName = server.name,
                    uploadedBytes = snapshot.sessionUploadedBytes,
                    downloadedBytes = snapshot.sessionDownloadedBytes,
                    durationSec = snapshot.sessionDurationSec
                )
            )
        }
        activeServer = null

        teardownTunnelAndCoreSync()
        VpnStateMachine.transitionToDisconnected()

        if (stopServiceSelf) {
            withContext(Dispatchers.Main) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private suspend fun failWithError(error: VpnError) {
        teardownTunnelAndCoreSync()
        VpnStateMachine.transitionToError(error)
        updateNotification()
        VpnServiceDependencies.logRepository.log(LogLevel.ERROR, "VpnService", error.englishMessage)
        withContext(Dispatchers.Main) {
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
        }
    }

    private fun establishTun(
        mtu: Int,
        primaryDns: String,
        secondaryDns: String,
        enableIpv6: Boolean,
        routingMode: RoutingMode,
        selectedPackages: Set<String>
    ): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("AvatarPing")
            .setMtu(mtu.coerceIn(1280, 1500))
            .addAddress("198.18.0.1", 30)
            .addRoute("0.0.0.0", 0)
            .addDnsServer(primaryDns.ifBlank { "1.1.1.1" })

        if (secondaryDns.isNotBlank() && secondaryDns != primaryDns) {
            builder.addDnsServer(secondaryDns)
        }

        if (enableIpv6) {
            builder.addAddress("fd00::1", 126)
            builder.addRoute("::", 0)
        }

        // Always exclude our own package so Xray outbound sockets never loop back.
        runCatching { builder.addDisallowedApplication(packageName) }

        when (routingMode) {
            RoutingMode.GLOBAL -> Unit
            RoutingMode.BYPASS_SELECTED -> {
                selectedPackages.forEach { pkg ->
                    if (pkg != packageName) runCatching { builder.addDisallowedApplication(pkg) }
                }
            }
            RoutingMode.ONLY_SELECTED -> {
                selectedPackages.forEach { pkg ->
                    if (pkg != packageName) runCatching { builder.addAllowedApplication(pkg) }
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        return runCatching { builder.establish() }.getOrNull()
    }

    private fun writeHevTunConfig(socksPort: Int, mtu: Int, enableIpv6: Boolean): File {
        val file = File(cacheDir, "hevtun.yml")
        val lines = buildList {
            add("tunnel:")
            add("  name: tun0")
            add("  mtu: ${mtu.coerceIn(1280, 1500)}")
            add("  multi-queue: false")
            add("  ipv4: 198.18.0.1")
            if (enableIpv6) add("  ipv6: 'fd00::1'")
            add("  icmp: 'off'")
            add("socks5:")
            add("  port: $socksPort")
            add("  address: 127.0.0.1")
            add("  udp: 'udp'")
            add("misc:")
            add("  task-stack-size: 81920")
            add("  connect-timeout: 5000")
            add("  read-write-timeout: 60000")
            add("  log-level: warn")
        }
        file.writeText(lines.joinToString("\n"))
        return file
    }

    private fun startTrafficPolling() {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            while (isActive && tunnelStarted) {
                delay(1000L)
                val xrayCounters = VpnServiceDependencies.xrayEngine.queryTrafficCounters(activeOutboundTag)
                var currentUp = xrayCounters.outboundUplinkBytes
                var currentDown = xrayCounters.outboundDownlinkBytes

                // Fallback to native hev-socks5-tunnel interface counters if Xray stats are unavailable.
                if (currentUp == 0L && currentDown == 0L) {
                    val tunStats = runCatching { TProxyService.TProxyGetStats() }.getOrNull()
                    if (tunStats != null && tunStats.size >= 4) {
                        currentUp = tunStats[1]
                        currentDown = tunStats[3]
                    }
                }

                val upSpeed = (currentUp - lastUplinkBytes).coerceAtLeast(0L)
                val downSpeed = (currentDown - lastDownlinkBytes).coerceAtLeast(0L)
                lastUplinkBytes = currentUp
                lastDownlinkBytes = currentDown
                val durationSec = ((System.currentTimeMillis() - sessionStartTimeMs) / 1000L).coerceAtLeast(0L)

                VpnStateMachine.updateTraffic(
                    TrafficSnapshot(
                        uploadBytesPerSec = upSpeed,
                        downloadBytesPerSec = downSpeed,
                        sessionUploadedBytes = currentUp,
                        sessionDownloadedBytes = currentDown,
                        sessionDurationSec = durationSec
                    )
                )
                updateNotification()
            }
        }
    }

    private fun startNetworkMonitor(autoReconnect: Boolean) {
        networkMonitor?.stop()
        networkMonitor = NetworkChangeMonitor(this) {
            if (!autoReconnect) return@NetworkChangeMonitor
            serviceScope.launch {
                val active = activeServer ?: return@launch
                VpnServiceDependencies.logRepository.log(
                    LogLevel.INFO,
                    "Network",
                    "Underlying network changed; verifying tunnel reachability"
                )
                val settings = VpnServiceDependencies.settingsRepository.getCurrentSettings()
                val check = VpnServiceDependencies.xrayEngine.measureActiveDelay(
                    settings.connectivityTestUrl,
                    timeoutMs = 5000L
                )
                if (check.isFailure) {
                    scheduleReconnect(active.id, "Tunnel probe failed after network switch")
                }
            }
        }.also { it.start() }
    }

    private fun startHealthCheck(autoReconnect: Boolean) {
        healthCheckJob?.cancel()
        if (!autoReconnect) return

        healthCheckJob = serviceScope.launch {
            var consecutiveFailures = 0
            while (
                isActive &&
                tunnelStarted &&
                VpnStateMachine.status.value.state == ConnectionState.CONNECTED
            ) {
                delay(HEALTH_CHECK_INTERVAL_MS)
                if (!isActive || !tunnelStarted) break

                val server = activeServer ?: break
                val settings = VpnServiceDependencies.settingsRepository.getCurrentSettings()
                val result = VpnServiceDependencies.xrayEngine.measureActiveDelay(
                    targetUrl = settings.connectivityTestUrl,
                    timeoutMs = HEALTH_CHECK_TIMEOUT_MS
                )
                if (result.isSuccess) {
                    consecutiveFailures = 0
                    continue
                }

                consecutiveFailures++
                VpnServiceDependencies.logRepository.log(
                    LogLevel.WARN,
                    "ConnectivityMonitor",
                    "Tunnel health check failed ($consecutiveFailures/$HEALTH_CHECK_FAILURE_LIMIT): " +
                        (result.exceptionOrNull()?.message ?: "unknown error")
                )
                if (consecutiveFailures >= HEALTH_CHECK_FAILURE_LIMIT) {
                    scheduleReconnect(server.id, "Repeated tunnel health checks failed")
                    break
                }
            }
        }
    }

    @Synchronized
    private fun scheduleReconnect(serverId: String, reason: String) {
        if (VpnStateMachine.status.value.state != ConnectionState.CONNECTED) return
        if (connectJob?.isActive == true) return

        healthCheckJob?.cancel()
        healthCheckJob = null
        connectJob = serviceScope.launch {
            var retryDelay = RECONNECT_INITIAL_DELAY_MS
            while (isActive) {
                try {
                    VpnServiceDependencies.logRepository.log(LogLevel.WARN, "Network", "$reason; restarting tunnel")
                    startVpnInternal(serverId, recovering = true)
                    return@launch
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    teardownTunnelAndCoreSync()
                    VpnServiceDependencies.logRepository.log(
                        LogLevel.WARN, "Network",
                        "Reconnect failed; retrying in ${retryDelay / 1000}s"
                    )
                }
                delay(retryDelay)
                retryDelay = (retryDelay * 2).coerceAtMost(RECONNECT_MAX_DELAY_MS)
            }
        }
    }

    @Synchronized
    private fun teardownTunnelAndCoreSync() {
        if (tunnelStarted) {
            runCatching { TProxyService.TProxyStopService() }
            tunnelStarted = false
        }
        runCatching { tunInterface?.close() }
        tunInterface = null
        runCatching { VpnServiceDependencies.xrayEngine.stop() }
        runCatching { VpnServiceDependencies.xrayEngine.clearSocketProtector() }
    }

    private fun promoteToForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                VpnNotificationFactory.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(VpnNotificationFactory.NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
        manager.notify(VpnNotificationFactory.NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): android.app.Notification {
        val launchIntent = PendingIntent.getActivity(
            this,
            100,
            Intent(this, VpnServiceDependencies.mainActivityClass),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            101,
            Intent(this, AvatarPingVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return VpnNotificationFactory.build(
            context = this,
            status = VpnStateMachine.status.value,
            launchIntent = launchIntent,
            disconnectActionIntent = stopIntent,
            smallIconResId = VpnServiceDependencies.notificationIconResId
        )
    }

    companion object {
        const val ACTION_START = "com.avatarping.vpn.ACTION_START"
        const val ACTION_STOP = "com.avatarping.vpn.ACTION_STOP"
        const val EXTRA_SERVER_ID = "extra_server_id"
        private const val HEALTH_CHECK_INTERVAL_MS = 30_000L
        private const val HEALTH_CHECK_TIMEOUT_MS = 8_000L
        private const val HEALTH_CHECK_FAILURE_LIMIT = 4
        private const val RECONNECT_INITIAL_DELAY_MS = 2_000L
        private const val RECONNECT_MAX_DELAY_MS = 60_000L
    }
}

