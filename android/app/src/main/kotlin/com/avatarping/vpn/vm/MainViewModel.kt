package com.avatarping.vpn.vm

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.avatarping.config.ConfigParser
import com.avatarping.config.ParseResult
import com.avatarping.config.XrayJsonBuilder
import com.avatarping.core.model.AppSettings
import com.avatarping.core.model.ConnectionState
import com.avatarping.core.model.LogEntry
import com.avatarping.core.model.LogLevel
import com.avatarping.core.model.ServerProfile
import com.avatarping.core.model.Subscription
import com.avatarping.core.model.TrafficRecord
import com.avatarping.core.model.VpnError
import com.avatarping.domain.repository.LogRepository
import com.avatarping.domain.repository.ServerRepository
import com.avatarping.domain.repository.SettingsRepository
import com.avatarping.domain.repository.SubscriptionRepository
import com.avatarping.domain.repository.TrafficRepository
import com.avatarping.vpn.BuildConfig
import com.avatarping.vpn.AvatarPingVpnService
import com.avatarping.vpn.VpnRuntimeStatus
import com.avatarping.vpn.VpnStateMachine
import com.avatarping.xray.XrayEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject

data class AppUpdateStatus(
    val isChecking: Boolean = false,
    val latestVersion: String? = null,
    val downloadUrl: String? = null,
    val updateAvailable: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val serverRepository: ServerRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val settingsRepository: SettingsRepository,
    private val logRepository: LogRepository,
    private val trafficRepository: TrafficRepository,
    private val xrayEngine: XrayEngine
) : ViewModel() {

    val vpnStatus: StateFlow<VpnRuntimeStatus> = VpnStateMachine.status

    val servers: StateFlow<List<ServerProfile>> = serverRepository.observeServers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val subscriptions: StateFlow<List<Subscription>> = subscriptionRepository.observeSubscriptions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val logs: StateFlow<List<LogEntry>> = logRepository.observeLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trafficHistory: StateFlow<List<TrafficRecord>> = trafficRepository.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _testingServerIds = MutableStateFlow<Set<String>>(emptySet())
    val testingServerIds: StateFlow<Set<String>> = _testingServerIds.asStateFlow()

    private val _appUpdateStatus = MutableStateFlow(AppUpdateStatus())
    val appUpdateStatus: StateFlow<AppUpdateStatus> = _appUpdateStatus.asStateFlow()

    val coreVersion: String
        get() = xrayEngine.coreVersion

    init {
        checkForUpdates()
    }

    fun checkForUpdates() {
        if (_appUpdateStatus.value.isChecking) return
        _appUpdateStatus.value = _appUpdateStatus.value.copy(isChecking = true, error = null)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val connection = URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection
                val release = try {
                    connection.connectTimeout = 10_000
                    connection.readTimeout = 10_000
                    connection.setRequestProperty("Accept", "application/vnd.github+json")
                    connection.setRequestProperty("User-Agent", "AvatarPing-Android")
                    if (connection.responseCode !in 200..299) {
                        throw IOException("GitHub release lookup failed (HTTP ${connection.responseCode})")
                    }

                    val json = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val releaseJson = JSONObject(json)
                    val latestVersion = releaseJson.optString("tag_name").removePrefix("v")
                    if (latestVersion.isBlank()) throw IOException("Latest GitHub release has no version tag.")
                    val releasePage = releaseJson.optString("html_url")
                        .takeIf { it.startsWith("https://", ignoreCase = true) }
                        ?: throw IOException("Latest GitHub release has no valid release URL.")
                    val assets = releaseJson.optJSONArray("assets")
                    val apkAssets = (0 until (assets?.length() ?: 0)).mapNotNull { index ->
                        assets?.optJSONObject(index)?.let { asset ->
                            asset.optString("name") to asset.optString("browser_download_url")
                        }
                    }.filter { (name, url) ->
                        name.endsWith(".apk", ignoreCase = true) &&
                            url.startsWith("https://", ignoreCase = true)
                    }
                    val apk = apkAssets.firstOrNull { (name, _) -> name.equals("app-release.apk", true) }
                        ?: apkAssets.firstOrNull { (name, _) -> name.contains("release", true) }

                    Pair(latestVersion, apk?.second ?: releasePage)
                } finally {
                    connection.disconnect()
                }

                val latestVersion = release.first
                _appUpdateStatus.value = AppUpdateStatus(
                    latestVersion = latestVersion,
                    downloadUrl = release.second,
                    updateAvailable = AppVersionComparator.isNewer(latestVersion, BuildConfig.VERSION_NAME)
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _appUpdateStatus.value = _appUpdateStatus.value.copy(
                    isChecking = false,
                    error = error.message ?: "Unable to check for updates."
                )
            }
        }
    }

    fun startVpnService(explicitServerId: String? = null) {
        val currentSettings = settings.value
        val selectedId = explicitServerId ?: currentSettings.selectedServerId ?: servers.value.firstOrNull()?.id
        if (selectedId == null) {
            VpnStateMachine.transitionToError(VpnError.NoServerSelected)
            return
        }
        val intent = Intent(appContext, AvatarPingVpnService::class.java).apply {
            action = AvatarPingVpnService.ACTION_START
            putExtra(AvatarPingVpnService.EXTRA_SERVER_ID, selectedId)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.startForegroundService(intent)
        } else {
            appContext.startService(intent)
        }
    }

    fun stopVpnService() {
        val intent = Intent(appContext, AvatarPingVpnService::class.java).apply {
            action = AvatarPingVpnService.ACTION_STOP
        }
        appContext.startService(intent)
    }

    fun selectServer(profile: ServerProfile) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(selectedServerId = profile.id) }
            if (vpnStatus.value.state == ConnectionState.CONNECTED) {
                startVpnService(profile.id)
            }
        }
    }

    fun importRawConfig(rawText: String, groupName: String): String? {
        return when (val result = ConfigParser.parse(rawText, groupName)) {
            is ParseResult.Success -> {
                viewModelScope.launch {
                    serverRepository.upsertServer(result.profile)
                    if (settings.value.selectedServerId == null) {
                        settingsRepository.update { it.copy(selectedServerId = result.profile.id) }
                    }
                    logRepository.log(
                        LogLevel.INFO,
                        "Config",
                        "Imported ${result.profile.protocol.displayName} server '${result.profile.name}'"
                    )
                }
                null
            }
            is ParseResult.Failure -> result.reason
        }
    }

    fun toggleFavorite(profile: ServerProfile) {
        viewModelScope.launch { serverRepository.setFavorite(profile.id, !profile.isFavorite) }
    }

    fun renameServer(profile: ServerProfile, newName: String) {
        viewModelScope.launch { serverRepository.renameServer(profile.id, newName) }
    }

    fun duplicateServer(profile: ServerProfile) {
        viewModelScope.launch { serverRepository.duplicateServer(profile.id) }
    }

    fun deleteServer(profile: ServerProfile) {
        viewModelScope.launch {
            serverRepository.deleteServer(profile.id)
            if (settings.value.selectedServerId == profile.id) {
                settingsRepository.update { it.copy(selectedServerId = null) }
            }
        }
    }

    fun pingServer(profile: ServerProfile) {
        if (profile.id in _testingServerIds.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _testingServerIds.value = _testingServerIds.value + profile.id
            try {
                if (!xrayEngine.isNativeAvailable) {
                    serverRepository.updateLatency(profile.id, null)
                    logRepository.log(LogLevel.WARN, "Ping", "Xray native library unavailable; cannot test latency.")
                    return@launch
                }
                val currentSettings = settingsRepository.getCurrentSettings()
                val probeJson = XrayJsonBuilder.buildClientConfig(
                    profile = profile,
                    settings = currentSettings,
                    includeLocalInbounds = false
                )
                val result = xrayEngine.measureOutboundDelay(
                    configJson = probeJson,
                    targetUrl = currentSettings.connectivityTestUrl,
                    timeoutMs = 5000L
                )
                val latency = result.getOrNull()?.toInt()
                serverRepository.updateLatency(profile.id, latency)
            } finally {
                _testingServerIds.value = _testingServerIds.value - profile.id
            }
        }
    }

    fun pingAllAndSelectFastest() {
        viewModelScope.launch(Dispatchers.IO) {
            val all = serverRepository.getAllServers()
            if (all.isEmpty() || !xrayEngine.isNativeAvailable) return@launch
            val currentSettings = settingsRepository.getCurrentSettings()
            var fastestId: String? = null
            var fastestMs = Int.MAX_VALUE

            for (server in all) {
                _testingServerIds.value = _testingServerIds.value + server.id
                try {
                    val probeJson = XrayJsonBuilder.buildClientConfig(server, currentSettings, includeLocalInbounds = false)
                    val ms = xrayEngine.measureOutboundDelay(probeJson, currentSettings.connectivityTestUrl, 4500L)
                        .getOrNull()?.toInt()
                    serverRepository.updateLatency(server.id, ms)
                    if (ms != null && ms < fastestMs) {
                        fastestMs = ms
                        fastestId = server.id
                    }
                } finally {
                    _testingServerIds.value = _testingServerIds.value - server.id
                }
            }

            if (fastestId != null) {
                settingsRepository.update { it.copy(selectedServerId = fastestId) }
                logRepository.log(LogLevel.INFO, "Ping", "Auto-selected fastest server (${fastestMs}ms)")
            }
        }
    }

    fun addSubscription(name: String, url: String) {
        viewModelScope.launch { subscriptionRepository.addSubscription(name, url) }
    }

    fun refreshSubscription(sub: Subscription) {
        viewModelScope.launch { subscriptionRepository.refreshSubscription(sub.id) }
    }

    fun refreshAllSubscriptions() {
        viewModelScope.launch { subscriptionRepository.refreshAll() }
    }

    fun toggleSubscriptionAutoRefresh(sub: Subscription, enabled: Boolean) {
        viewModelScope.launch { subscriptionRepository.updateAutoRefresh(sub.id, enabled, sub.updateIntervalHours) }
    }

    fun deleteSubscription(sub: Subscription) {
        viewModelScope.launch { subscriptionRepository.deleteSubscription(sub.id, deleteServers = true) }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    fun clearLogs() {
        viewModelScope.launch { logRepository.clearLogs() }
    }

    fun clearTrafficHistory() {
        viewModelScope.launch { trafficRepository.clearHistory() }
    }

    fun clearCache() {
        viewModelScope.launch(Dispatchers.IO) {
            appContext.cacheDir.deleteRecursively()
            logRepository.log(LogLevel.INFO, "Settings", "Application cache cleared")
        }
    }

    private companion object {
        const val LATEST_RELEASE_API = "https://api.github.com/repos/johnfrainey/avatar-ping-vpn/releases/latest"
    }
}
