package com.avatarping.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.avatarping.core.model.ConnectionState
import com.avatarping.core.util.Formatters

object VpnNotificationFactory {
    const val CHANNEL_ID = "avatarping_vpn_channel"
    const val NOTIFICATION_ID = 4201

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AvatarPing VPN Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent notification for active AvatarPing VPN tunnel"
                setShowBadge(false)
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    fun build(
        context: Context,
        status: VpnRuntimeStatus,
        launchIntent: PendingIntent?,
        disconnectActionIntent: PendingIntent,
        smallIconResId: Int = android.R.drawable.ic_lock_lock
    ): Notification {
        ensureChannel(context)
        val title = when (status.state) {
            ConnectionState.CONNECTING -> "AvatarPing · در حال اتصال..."
            ConnectionState.CONNECTED -> "AvatarPing · متصل به ${status.activeServerName ?: "سرور"}"
            ConnectionState.DISCONNECTING -> "AvatarPing · در حال قطع اتصال..."
            ConnectionState.ERROR -> "AvatarPing · خطا در اتصال"
            ConnectionState.DISCONNECTED -> "AvatarPing · قطع"
        }

        val text = if (status.state == ConnectionState.CONNECTED) {
            "↑ ${Formatters.formatSpeed(status.traffic.uploadBytesPerSec)}  ·  " +
                "↓ ${Formatters.formatSpeed(status.traffic.downloadBytesPerSec)}  ·  " +
                Formatters.formatDuration(status.traffic.sessionDurationSec)
        } else {
            status.error?.persianMessage ?: status.activeServerName ?: "Xray-core VPN"
        }

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(smallIconResId)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(status.state == ConnectionState.CONNECTED || status.state == ConnectionState.CONNECTING)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(launchIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "قطع اتصال",
                disconnectActionIntent
            )
            .build()
    }
}
