package com.avatarping.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.avatarping.core.model.AppLanguage
import com.avatarping.core.model.AppSettings
import com.avatarping.core.model.RoutingMode
import com.avatarping.ui.theme.AvatarPingColors

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onClearCache: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val isFa = settings.language == AppLanguage.PERSIAN
    var primaryDns by remember(settings.primaryDns) { mutableStateOf(settings.primaryDns) }
    var secondaryDns by remember(settings.secondaryDns) { mutableStateOf(settings.secondaryDns) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AvatarPingColors.DeepNavy)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = if (isFa) "تنظیمات" else "Settings",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(if (isFa) "زبان برنامه" else "Language")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onUpdateSettings { it.copy(language = AppLanguage.PERSIAN) } }) {
                    Text("فارسی")
                }
                OutlinedButton(onClick = { onUpdateSettings { it.copy(language = AppLanguage.ENGLISH) } }) {
                    Text("English")
                }
            }
        }

        ToggleRow(if (isFa) "پوسته تاریک" else "Dark Theme", settings.darkTheme) { v ->
            onUpdateSettings { it.copy(darkTheme = v) }
        }
        ToggleRow(if (isFa) "اتصال خودکار" else "Auto-connect", settings.autoConnect) { v ->
            onUpdateSettings { it.copy(autoConnect = v) }
        }
        ToggleRow(if (isFa) "اتصال مجدد پس از اختلال اتصال" else "Auto-reconnect after connection loss", settings.autoReconnect) { v ->
            onUpdateSettings { it.copy(autoReconnect = v) }
        }
        ToggleRow(if (isFa) "شروع هنگام روشن شدن دستگاه" else "Start on Boot", settings.startOnBoot) { v ->
            onUpdateSettings { it.copy(startOnBoot = v) }
        }
        ToggleRow(if (isFa) "پشتیبانی IPv6" else "Enable IPv6", settings.enableIpv6) { v ->
            onUpdateSettings { it.copy(enableIpv6 = v) }
        }
        ToggleRow(if (isFa) "Sniffing برای مسیریابی دقیق" else "Enable Traffic Sniffing", settings.enableSniffing) { v ->
            onUpdateSettings { it.copy(enableSniffing = v) }
        }
        ToggleRow(if (isFa) "TCP Fragmentation (در صورت پشتیبانی)" else "TCP Fragmentation (if supported)", settings.enableFragmentation) { v ->
            onUpdateSettings { it.copy(enableFragmentation = v) }
        }

        HorizontalDivider(color = AvatarPingColors.BorderDark)

        Text(if (isFa) "تنظیمات DNS" else "DNS Settings", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = primaryDns,
            onValueChange = { primaryDns = it },
            label = { Text(if (isFa) "DNS اصلی" else "Primary DNS") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = secondaryDns,
            onValueChange = { secondaryDns = it },
            label = { Text(if (isFa) "DNS دوم" else "Secondary DNS") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = {
            onUpdateSettings { it.copy(primaryDns = primaryDns.trim(), secondaryDns = secondaryDns.trim()) }
        }) {
            Text(if (isFa) "ذخیره DNS" else "Save DNS")
        }

        HorizontalDivider(color = AvatarPingColors.BorderDark)

        Text(if (isFa) "مسیریابی برنامه‌ها" else "Per-App VPN Routing", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RoutingMode.entries.forEach { mode ->
                val label = when (mode) {
                    RoutingMode.GLOBAL -> if (isFa) "همه برنامه‌ها" else "Global"
                    RoutingMode.BYPASS_SELECTED -> if (isFa) "دور زدن انتخاب‌شده" else "Bypass"
                    RoutingMode.ONLY_SELECTED -> if (isFa) "فقط انتخاب‌شده" else "Only Selected"
                }
                OutlinedButton(onClick = { onUpdateSettings { it.copy(routingMode = mode) } }) {
                    Text(label)
                }
            }
        }

        Text(
            text = if (isFa)
                "توضیح Kill-Switch: در اندروید، قفل واقعی بدون نشت ترافیک باید از طریق تنظیمات سیستم (Settings > VPN > AvatarPing > Block connections without VPN) فعال شود."
            else
                "Kill-Switch Note: True leak-proof kill-switch on Android is enforced by the OS under Settings > VPN > AvatarPing > Always-on VPN & Block connections without VPN.",
            style = MaterialTheme.typography.bodySmall,
            color = AvatarPingColors.TextSecondary
        )

        Spacer(modifier = Modifier.height(6.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onClearCache, modifier = Modifier.weight(1f)) {
                Text(if (isFa) "پاک کردن حافظه موقت" else "Clear Cache")
            }
            OutlinedButton(onClick = onOpenAbout, modifier = Modifier.weight(1f)) {
                Text(if (isFa) "درباره AvatarPing" else "About AvatarPing")
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
