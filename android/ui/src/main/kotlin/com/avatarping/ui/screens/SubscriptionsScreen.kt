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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.avatarping.core.model.Subscription
import com.avatarping.ui.theme.AvatarPingColors
import java.text.DateFormat
import java.util.Date

@Composable
fun SubscriptionsScreen(
    subscriptions: List<Subscription>,
    language: AppLanguage,
    onAddSubscription: (name: String, url: String) -> Unit,
    onRefreshSubscription: (Subscription) -> Unit,
    onRefreshAll: () -> Unit,
    onToggleAutoRefresh: (Subscription, Boolean) -> Unit,
    onDeleteSubscription: (Subscription) -> Unit
) {
    val isFa = language == AppLanguage.PERSIAN
    var showAddDialog by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().background(AvatarPingColors.DeepNavy).padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isFa) "اشتراک‌ها" else "Subscriptions",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Row {
                IconButton(onClick = onRefreshAll) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh all", tint = AvatarPingColors.ElectricBlue)
                }
                IconButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Add subscription")
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (subscriptions.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (isFa) "هیچ لینک اشتراکی ثبت نشده است." else "No subscriptions added yet.",
                    color = AvatarPingColors.TextSecondary
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(subscriptions, key = { it.id }) { sub ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = AvatarPingColors.SurfaceDark),
                        border = BorderStroke(1.dp, AvatarPingColors.BorderDark),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sub.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = if (isFa) "${sub.serverCount} پیکربندی" else "${sub.serverCount} configs",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AvatarPingColors.TextSecondary
                                    )
                                }
                                Row {
                                    IconButton(onClick = { onRefreshSubscription(sub) }) {
                                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = AvatarPingColors.ElectricBlue)
                                    }
                                    IconButton(onClick = { onDeleteSubscription(sub) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = AvatarPingColors.ErrorRed)
                                    }
                                }
                            }
                            sub.lastUpdatedAt?.let { ts ->
                                val formatted = DateFormat.getDateTimeInstance().format(Date(ts))
                                Text(
                                    text = if (isFa) "آخرین بروزرسانی: $formatted" else "Updated: $formatted",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AvatarPingColors.TextSecondary
                                )
                            }
                            if (sub.isExpired) {
                                Text(
                                    text = if (isFa) "اشتراک منقضی شده است." else "Subscription expired.",
                                    color = AvatarPingColors.WarningAmber,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            sub.lastError?.let { err ->
                                Text(
                                    text = err,
                                    color = AvatarPingColors.ErrorRed,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (isFa) "بروزرسانی خودکار" else "Auto refresh",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Switch(
                                    checked = sub.autoUpdateEnabled,
                                    onCheckedChange = { onToggleAutoRefresh(sub, it) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(if (isFa) "افزودن لینک اشتراک" else "Add Subscription") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text(if (isFa) "نام" else "Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text(if (isFa) "آدرس HTTPS اشتراک" else "HTTPS Subscription URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onAddSubscription(nameInput, urlInput)
                        nameInput = ""
                        urlInput = ""
                        showAddDialog = false
                    },
                    enabled = urlInput.isNotBlank()
                ) {
                    Text(if (isFa) "افزودن و دریافت" else "Add & Fetch")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text(if (isFa) "انصراف" else "Cancel")
                }
            }
        )
    }
}
