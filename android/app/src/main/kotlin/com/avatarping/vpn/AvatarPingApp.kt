package com.avatarping.vpn

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.os.Build
import com.avatarping.core.model.LogLevel
import com.avatarping.domain.repository.LogRepository
import com.avatarping.domain.repository.ServerRepository
import com.avatarping.domain.repository.SettingsRepository
import com.avatarping.domain.repository.TrafficRepository
import com.avatarping.xray.XrayEngine
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class AvatarPingApp : Application() {
    @Inject lateinit var serverRepository: ServerRepository
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var logRepository: LogRepository
    @Inject lateinit var trafficRepository: TrafficRepository
    @Inject lateinit var xrayEngine: XrayEngine

    override fun onCreate() {
        super.onCreate()
        VpnNotificationFactory.ensureChannel(this)
        VpnServiceDependencies.serverRepository = serverRepository
        VpnServiceDependencies.settingsRepository = settingsRepository
        VpnServiceDependencies.logRepository = logRepository
        VpnServiceDependencies.trafficRepository = trafficRepository
        VpnServiceDependencies.xrayEngine = xrayEngine
        VpnServiceDependencies.mainActivityClass = MainActivity::class.java
        VpnServiceDependencies.notificationIconResId = R.drawable.ic_vpn_notification
        recordPreviousProcessExit()
    }

    private fun recordPreviousProcessExit() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching {
                val manager = getSystemService(ActivityManager::class.java)
                val exit = manager.getHistoricalProcessExitReasons(packageName, 0, 8)
                    .firstOrNull { it.processName == packageName } ?: return@runCatching
                val prefs = getSharedPreferences("process_exit_diagnostics", MODE_PRIVATE)
                if (exit.timestamp <= prefs.getLong("last_timestamp", 0L)) return@runCatching
                val reason = when (exit.reason) {
                    ApplicationExitInfo.REASON_CRASH -> "Java crash"
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash"
                    ApplicationExitInfo.REASON_ANR -> "Application not responding"
                    ApplicationExitInfo.REASON_LOW_MEMORY -> "Low memory"
                    ApplicationExitInfo.REASON_USER_REQUESTED -> "User or system requested stop"
                    ApplicationExitInfo.REASON_SIGNALED -> "Process killed by signal"
                    ApplicationExitInfo.REASON_EXIT_SELF -> "Process exited"
                    else -> "Android process exit"
                }
                logRepository.log(LogLevel.WARN, "AndroidExit",
                    "$reason (reason=${exit.reason}, status=${exit.status}, timestamp=${exit.timestamp})")
                prefs.edit().putLong("last_timestamp", exit.timestamp).apply()
            }
        }
    }
}
