package com.avatarping.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.avatarping.core.model.AppLanguage
import com.avatarping.core.model.TrafficRecord
import com.avatarping.core.util.Formatters
import com.avatarping.ui.theme.AvatarPingColors
import java.text.DateFormat
import java.util.Date

@Composable
fun TrafficStatsScreen(
    records: List<TrafficRecord>,
    language: AppLanguage,
    onClearHistory: () -> Unit
) {
    val isFa = language == AppLanguage.PERSIAN
    val totalUp = records.sumOf { it.uploadedBytes }
    val totalDown = records.sumOf { it.downloadedBytes }

    Column(
        modifier = Modifier.fillMaxSize().background(AvatarPingColors.DeepNavy).padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isFa) "آمار مصرف ترافیک" else "Traffic Statistics",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = onClearHistory) {
                Icon(Icons.Default.DeleteSweep, contentDescription = "Clear history")
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = AvatarPingColors.SurfaceDark),
            border = BorderStroke(1.dp, AvatarPingColors.BorderDark),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (isFa) "مجموع آپلود" else "Total Up", color = AvatarPingColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
                    Text(Formatters.formatBytes(totalUp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (isFa) "مجموع دانلود" else "Total Down", color = AvatarPingColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
                    Text(Formatters.formatBytes(totalDown), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (isFa) "کل" else "Combined", color = AvatarPingColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
                    Text(Formatters.formatBytes(totalUp + totalDown), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = AvatarPingColors.ElectricBlue)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(records, key = { it.id }) { item ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = AvatarPingColors.SurfaceDark),
                    border = BorderStroke(1.dp, AvatarPingColors.BorderDark),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(item.serverName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "${DateFormat.getDateTimeInstance().format(Date(item.timestamp))} · ${Formatters.formatDuration(item.durationSec)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = AvatarPingColors.TextSecondary
                        )
                        Text(
                            text = "↑ ${Formatters.formatBytes(item.uploadedBytes)}  ·  ↓ ${Formatters.formatBytes(item.downloadedBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = AvatarPingColors.ElectricBlue
                        )
                    }
                }
            }
        }
    }
}
