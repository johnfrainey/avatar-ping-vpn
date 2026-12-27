package com.avatarping.vpn

import android.app.Application
import com.avatarping.domain.repository.LogRepository
import com.avatarping.domain.repository.ServerRepository
import com.avatarping.domain.repository.SettingsRepository
import com.avatarping.domain.repository.TrafficRepository
import com.avatarping.vpn.VpnNotificationFactory
import com.avatarping.vpn.VpnServiceDependencies
import com.avatarping.xray.XrayEngine
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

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
    }
}
