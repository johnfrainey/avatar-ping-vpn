package com.avatarping.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.avatarping.core.model.AppLanguage
import com.avatarping.core.model.LogEntry
import com.avatarping.core.model.LogLevel
import com.avatarping.ui.theme.AvatarPingColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsScreen(
    logs: List<LogEntry>,
    language: AppLanguage,
    onClearLogs: () -> Unit
) {
    val isFa = language == AppLanguage.PERSIAN
    val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    Column(
        modifier = Modifier.fillMaxSize().background(AvatarPingColors.DeepNavy).padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isFa) "گزارش اتصال (بدون نمایش کلیدها)" else "Connection Logs (Redacted)",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = onClearLogs) {
                Icon(Icons.Default.DeleteSweep, contentDescription = "Clear logs")
            }
        }

        if (logs.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (isFa) "هنوز گزارشی ثبت نشده است." else "No logs recorded yet.",
                    color = AvatarPingColors.TextSecondary
                )
            }
        } else {
            LazyColumn {
                items(logs, key = { it.id }) { entry ->
                    val levelColor = when (entry.level) {
                        LogLevel.ERROR -> AvatarPingColors.ErrorRed
                        LogLevel.WARN -> AvatarPingColors.WarningAmber
                        LogLevel.INFO -> AvatarPingColors.ElectricBlue
                        LogLevel.DEBUG -> AvatarPingColors.TextSecondary
                    }
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text(
                            text = "${timeFormat.format(Date(entry.timestamp))} · ${entry.level.name} · ${entry.source}",
                            style = MaterialTheme.typography.labelSmall,
                            color = levelColor,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = entry.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = AvatarPingColors.TextPrimary,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    HorizontalDivider(color = AvatarPingColors.BorderDark)
                }
            }
        }
    }
}
