package com.avatarping.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.avatarping.core.model.AppLanguage
import com.avatarping.core.model.ConnectionState
import com.avatarping.core.model.ServerProfile
import com.avatarping.core.util.Formatters
import com.avatarping.ui.theme.AvatarPingColors
import com.avatarping.vpn.VpnRuntimeStatus

@Composable
fun DashboardScreen(
    @DrawableRes logoResId: Int,
    status: VpnRuntimeStatus,
    selectedServer: ServerProfile?,
    language: AppLanguage,
    onToggleConnection: () -> Unit,
    onOpenServers: () -> Unit,
    onOpenLogs: () -> Unit,
    appUpdateAvailable: Boolean = false,
    latestAppVersion: String? = null,
    onOpenAppUpdate: () -> Unit = {}
) {
    val isFa = language == AppLanguage.PERSIAN
    val scroll = rememberScrollState()

    val ringColor by animateColorAsState(
        targetValue = when (status.state) {
            ConnectionState.CONNECTED -> AvatarPingColors.ConnectedGreen
            ConnectionState.CONNECTING, ConnectionState.DISCONNECTING -> AvatarPingColors.RoyalBlue
            ConnectionState.ERROR -> AvatarPingColors.ErrorRed
            ConnectionState.DISCONNECTED -> AvatarPingColors.ElectricBlue
        },
        animationSpec = tween(350),
        label = "ringColor"
    )

    val pulseTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (status.state == ConnectionState.CONNECTING) 1.08f else 1.0f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulseScale"
    )

    val statusText = when (status.state) {
        ConnectionState.DISCONNECTED -> if (isFa) "قطع" else "Disconnected"
        ConnectionState.CONNECTING -> if (isFa) "در حال اتصال به هسته Xray..." else "Connecting via Xray-core..."
        ConnectionState.CONNECTED -> if (isFa) "متصل و امن" else "Connected"
        ConnectionState.DISCONNECTING -> if (isFa) "در حال قطع اتصال..." else "Disconnecting..."
        ConnectionState.ERROR -> if (isFa) "خطا در اتصال" else "Connection Error"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AvatarPingColors.DeepNavy)
            .verticalScroll(scroll)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(logoResId),
                    contentDescription = "AvatarPing",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(40.dp).clip(CircleShape)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text("AvatarPing", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (isFa) "سریع. امن. متصل." else "Fast. Secure. Connected.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AvatarPingColors.TextSecondary
                    )
                }
            }
            if (status.coreVersion.isNotBlank() && status.coreVersion != "unavailable") {
                Text(
                    text = "Xray ${status.coreVersion}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AvatarPingColors.TextSecondary
                )
            }
        }

        if (appUpdateAvailable && !latestAppVersion.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(16.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = AvatarPingColors.SurfaceDark),
                border = BorderStroke(1.dp, AvatarPingColors.ElectricBlue.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenAppUpdate)
            ) {
                Text(
                    text = if (isFa) {
                        "نسخه جدید $latestAppVersion منتشر شده است؛ برای دریافت بزنید."
                    } else {
                        "Version $latestAppVersion is available. Tap to update."
                    },
                    color = AvatarPingColors.ElectricBlue,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        // Large animated VPN connect/disconnect trigger.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(210.dp)
                .scale(pulseScale)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(ringColor.copy(alpha = 0.28f), Color.Transparent)
                    )
                )
                .clickable(
                    enabled = status.state != ConnectionState.CONNECTING &&
                        status.state != ConnectionState.DISCONNECTING,
                    onClick = onToggleConnection
                )
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(164.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(AvatarPingColors.SurfaceElevated, AvatarPingColors.SurfaceDark)
                        )
                    )
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(144.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(ringColor.copy(alpha = 0.25f), AvatarPingColors.AccentPurple.copy(alpha = 0.2f))
                            )
                        )
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.PowerSettingsNew,
                            contentDescription = statusText,
                            tint = ringColor,
                            modifier = Modifier.size(54.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = when (status.state) {
                                ConnectionState.CONNECTED -> if (isFa) "قطع" else "Disconnect"
                                ConnectionState.CONNECTING -> if (isFa) "لطفاً صبر کنید" else "Please wait"
                                else -> if (isFa) "اتصال" else "Connect"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = AvatarPingColors.TextPrimary
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = statusText,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = ringColor
        )

        status.error?.let { err ->
            Spacer(modifier = Modifier.height(10.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = AvatarPingColors.ErrorRed.copy(alpha = 0.14f)),
                border = BorderStroke(1.dp, AvatarPingColors.ErrorRed.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().clickable { onOpenLogs() }
            ) {
                Text(
                    text = if (isFa) err.persianMessage else err.englishMessage,
                    color = AvatarPingColors.TextPrimary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Selected server card
        Card(
            colors = CardDefaults.cardColors(containerColor = AvatarPingColors.SurfaceDark),
            border = BorderStroke(1.dp, AvatarPingColors.BorderDark),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().clickable { onOpenServers() }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    val flag = Formatters.countryCodeToFlagEmoji(selectedServer?.countryCode)
                    if (flag.isNotEmpty()) {
                        Text(flag, style = MaterialTheme.typography.headlineSmall)
                    } else {
                        Icon(Icons.Default.Public, contentDescription = null, tint = AvatarPingColors.ElectricBlue)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = selectedServer?.name ?: if (isFa) "انتخاب سرور" else "Select a server",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = selectedServer?.let {
                                "${it.protocol.displayName} · ${it.transport.displayName} · ${it.security.displayName}"
                            } ?: if (isFa) "برای افزودن یا انتخاب کلیک کنید" else "Tap to choose or import",
                            style = MaterialTheme.typography.bodySmall,
                            color = AvatarPingColors.TextSecondary
                        )
                    }
                }
                val activePing = status.activeLatencyMs ?: selectedServer?.latencyMs
                Text(
                    text = activePing?.let { "$it ms" } ?: if (isFa) "نامشخص" else "N/A",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (activePing != null) AvatarPingColors.ConnectedGreen else AvatarPingColors.TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Live throughput & session telemetry
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Default.ArrowUpward,
                label = if (isFa) "سرعت آپلود" else "Upload",
                value = Formatters.formatSpeed(status.traffic.uploadBytesPerSec),
                subValue = Formatters.formatBytes(status.traffic.sessionUploadedBytes)
            )
            MetricTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Default.ArrowDownward,
                label = if (isFa) "سرعت دانلود" else "Download",
                value = Formatters.formatSpeed(status.traffic.downloadBytesPerSec),
                subValue = Formatters.formatBytes(status.traffic.sessionDownloadedBytes)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Default.Schedule,
                label = if (isFa) "مدت اتصال" else "Session Time",
                value = Formatters.formatDuration(status.traffic.sessionDurationSec),
                subValue = if (status.state == ConnectionState.CONNECTED) {
                    if (isFa) "فعال" else "Active"
                } else {
                    if (isFa) "آماده" else "Idle"
                }
            )
            MetricTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Default.Public,
                label = if (isFa) "کل ترافیک نشست" else "Session Total",
                value = Formatters.formatBytes(status.traffic.sessionTotalBytes),
                subValue = if (isFa) "آپلود + دانلود" else "Up + Down"
            )
        }
    }
}

@Composable
private fun MetricTile(
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    subValue: String
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = AvatarPingColors.SurfaceDark),
        border = BorderStroke(1.dp, AvatarPingColors.BorderDark),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = AvatarPingColors.ElectricBlue, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.labelSmall, color = AvatarPingColors.TextSecondary)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(2.dp))
            Text(subValue, style = MaterialTheme.typography.bodySmall, color = AvatarPingColors.TextSecondary)
        }
    }
}
