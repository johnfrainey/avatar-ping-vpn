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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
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
    language: AppLanguage
) {
    val isFa = language == AppLanguage.PERSIAN
    Column(
        modifier = Modifier.fillMaxSize().background(AvatarPingColors.DeepNavy).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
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
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "App Version: $appVersion\nXray-core: $coreVersion\nPackage: com.avatarping.vpn",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = AvatarPingColors.TextSecondary
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = if (isFa)
                "قدرت‌گرفته از هسته رسمی Xray-core و hev-socks5-tunnel بر بستر Android VpnService با رمزنگاری کلیدها از طریق Android Keystore."
            else
                "Powered by official Xray-core and hev-socks5-tunnel over Android VpnService with Android Keystore AES-256-GCM encryption.",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
            color = AvatarPingColors.TextSecondary
        )
    }
}
