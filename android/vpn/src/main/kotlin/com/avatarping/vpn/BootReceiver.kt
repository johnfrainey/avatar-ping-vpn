package com.avatarping.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Starts AvatarPingVpnService on device boot ONLY when the user enabled Start on Boot
 * AND VPN consent has already been granted via VpnService.prepare().
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = VpnServiceDependencies.settingsRepository.getCurrentSettings()
                if (!settings.startOnBoot || settings.selectedServerId == null) return@launch
                if (VpnService.prepare(context) != null) return@launch

                val serviceIntent = Intent(context, AvatarPingVpnService::class.java).apply {
                    action = AvatarPingVpnService.ACTION_START
                    putExtra(AvatarPingVpnService.EXTRA_SERVER_ID, settings.selectedServerId)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
