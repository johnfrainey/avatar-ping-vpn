package com.avatarping.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.avatarping.core.model.AppLanguage
import com.avatarping.ui.theme.AvatarPingColors

@Composable
fun AboutScreen(
    @DrawableRes logoResId: Int,
    coreVersion: String,
    appVersion: String,
    language: AppLanguage,
    isCheckingForUpdates: Boolean,
    latestAppVersion: String?,
    appUpdateAvailable: Boolean,
    updateCheckError: String?,
    onCheckForUpdates: () -> Unit,
    onOpenAppUpdate: () -> Unit
) {
    val isFa = language == AppLanguage.PERSIAN
    val uriHandler = LocalUriHandler.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AvatarPingColors.DeepNavy)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Image(
            painter = painterResource(logoResId),
            contentDescription = "AvatarPing Logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(116.dp).clip(CircleShape)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text("AvatarPing", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            text = if (isFa) "سریع. امن. متصل." else "Fast. Secure. Connected.",
            color = AvatarPingColors.ElectricBlue
        )
        Text(
            text = "App Version: $appVersion\nXray-core: $coreVersion\nPackage: com.avatarping.vpn",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = AvatarPingColors.TextSecondary
        )
        Text(
            text = if (isFa)
                "قدرت‌گرفته از هسته رسمی Xray-core و hev-socks5-tunnel بر بستر Android VpnService با رمزنگاری کلیدها از طریق Android Keystore."
            else
                "Powered by official Xray-core and hev-socks5-tunnel over Android VpnService with Android Keystore AES-256-GCM encryption.",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
            color = AvatarPingColors.TextSecondary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = when {
                isCheckingForUpdates -> if (isFa) "در حال بررسی بروزرسانی..." else "Checking for updates..."
                appUpdateAvailable && latestAppVersion != null -> {
                    if (isFa) "نسخه جدید $latestAppVersion در دسترس است." else "Version $latestAppVersion is available."
                }
                updateCheckError != null -> if (isFa) "بررسی بروزرسانی انجام نشد." else "Could not check for updates."
                else -> if (isFa) "اپلیکیشن به‌روز است." else "The app is up to date."
            },
            color = if (appUpdateAvailable) AvatarPingColors.ElectricBlue else AvatarPingColors.TextSecondary,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        if (updateCheckError != null) {
            Text(
                text = updateCheckError,
                color = AvatarPingColors.WarningAmber,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
        }
        OutlinedButton(onClick = onCheckForUpdates, enabled = !isCheckingForUpdates) {
            Text(if (isFa) "بررسی بروزرسانی" else "Check for updates")
        }
        if (appUpdateAvailable) {
            OutlinedButton(onClick = onOpenAppUpdate) {
                Text(if (isFa) "دریافت نسخه جدید" else "Download update")
            }
        }
        TextButton(onClick = { uriHandler.openUri(SUPPORT_TELEGRAM_URL) }) {
            Text(if (isFa) "پشتیبانی تلگرام" else "Telegram support")
        }
        TextButton(onClick = { uriHandler.openUri(TELEGRAM_CHANNEL_URL) }) {
            Text(if (isFa) "کانال تلگرام" else "Telegram channel")
        }
    }
}

private const val SUPPORT_TELEGRAM_URL = "https://t.me/avatar_ping"
private const val TELEGRAM_CHANNEL_URL = "https://t.me/avatarping"
