package com.avatarping.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.avatarping.core.model.AppLanguage
import com.avatarping.core.model.ServerProfile
import com.avatarping.core.model.ServerSortMode
import com.avatarping.core.util.Formatters
import com.avatarping.ui.theme.AvatarPingColors

@Composable
fun ServerListScreen(
    servers: List<ServerProfile>,
    selectedServerId: String?,
    testingServerIds: Set<String>,
    language: AppLanguage,
    onSelectServer: (ServerProfile) -> Unit,
    onToggleFavorite: (ServerProfile) -> Unit,
    onRenameServer: (ServerProfile, String) -> Unit,
    onDuplicateServer: (ServerProfile) -> Unit,
    onDeleteServer: (ServerProfile) -> Unit,
    onPingServer: (ServerProfile) -> Unit,
    onPingAllAndSelectFastest: () -> Unit,
    onOpenAddConfig: () -> Unit,
    onOpenQrScanner: () -> Unit
) {
    val isFa = language == AppLanguage.PERSIAN
    var query by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf(ServerSortMode.PING) }
    var renameTarget by remember { mutableStateOf<ServerProfile?>(null) }
    var renameText by remember { mutableStateOf("") }

    val filtered = remember(servers, query, favoritesOnly, sortMode) {
        val base = servers.filter { srv ->
            (!favoritesOnly || srv.isFavorite) &&
                (query.isBlank() || srv.name.contains(query, true) || srv.address.contains(query, true) || srv.groupName.contains(query, true))
        }
        when (sortMode) {
            ServerSortMode.PING -> base.sortedBy { it.latencyMs ?: Int.MAX_VALUE }
            ServerSortMode.NAME -> base.sortedBy { it.name.lowercase() }
            ServerSortMode.FAVORITES_FIRST -> base.sortedWith(compareByDescending<ServerProfile> { it.isFavorite }.thenBy { it.latencyMs ?: Int.MAX_VALUE })
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AvatarPingColors.DeepNavy)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isFa) "سرورها (${servers.size})" else "Servers (${servers.size})",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Row {
                IconButton(onClick = onPingAllAndSelectFastest) {
                    Icon(Icons.Default.Speed, contentDescription = if (isFa) "تست همه و انتخاب سریع‌ترین" else "Test all & pick fastest", tint = AvatarPingColors.ElectricBlue)
                }
                IconButton(onClick = onOpenQrScanner) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = if (isFa) "اسکن QR" else "Scan QR")
                }
                IconButton(onClick = onOpenAddConfig) {
                    Icon(Icons.Default.Add, contentDescription = if (isFa) "افزودن پیکربندی" else "Add config")
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(if (isFa) "جستجو نام یا آدرس سرور..." else "Search server name or address...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = sortMode == ServerSortMode.PING,
                onClick = { sortMode = ServerSortMode.PING },
                label = { Text(if (isFa) "پینگ" else "Ping") }
            )
            FilterChip(
                selected = sortMode == ServerSortMode.NAME,
                onClick = { sortMode = ServerSortMode.NAME },
                label = { Text(if (isFa) "الفبا" else "A–Z") }
            )
            FilterChip(
                selected = favoritesOnly,
                onClick = { favoritesOnly = !favoritesOnly },
                label = { Text(if (isFa) "علاقه‌مندی" else "Favorites") }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (filtered.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (isFa) "هنوز سروری اضافه نشده است." else "No servers match your filter.",
                    color = AvatarPingColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = onOpenAddConfig) {
                    Text(if (isFa) "افزودن اولین پیکربندی" else "Add first configuration")
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(filtered, key = { it.id }) { server ->
                    val isSelected = server.id == selectedServerId
                    val isTesting = server.id in testingServerIds
                    Card(
                        colors = CardDefaults.cardColors(containerColor = AvatarPingColors.SurfaceDark),
                        border = BorderStroke(
                            if (isSelected) 1.5.dp else 1.dp,
                            if (isSelected) AvatarPingColors.ElectricBlue else AvatarPingColors.BorderDark
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().clickable { onSelectServer(server) }
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    val flag = Formatters.countryCodeToFlagEmoji(server.countryCode)
                                    if (flag.isNotEmpty()) {
                                        Text(flag, style = MaterialTheme.typography.titleLarge)
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Column {
                                        Text(
                                            text = server.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${server.protocol.displayName} · ${server.transport.displayName} · ${server.groupName}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AvatarPingColors.TextSecondary
                                        )
                                    }
                                }
                                Text(
                                    text = when {
                                        isTesting -> if (isFa) "تست..." else "Testing..."
                                        server.latencyMs != null -> "${server.latencyMs} ms"
                                        else -> if (isFa) "نامشخص" else "Unavailable"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = when {
                                        isTesting -> AvatarPingColors.ElectricBlue
                                        server.latencyMs != null && server.latencyMs!! < 200 -> AvatarPingColors.ConnectedGreen
                                        server.latencyMs != null -> AvatarPingColors.WarningAmber
                                        else -> AvatarPingColors.TextSecondary
                                    }
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                horizontalArrangement = Arrangement.End
                            ) {
                                IconButton(onClick = { onPingServer(server) }) {
                                    Icon(Icons.Default.Speed, contentDescription = "Ping", tint = AvatarPingColors.TextSecondary)
                                }
                                IconButton(onClick = { onToggleFavorite(server) }) {
                                    Icon(
                                        if (server.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        contentDescription = "Favorite",
                                        tint = if (server.isFavorite) AvatarPingColors.AccentPurple else AvatarPingColors.TextSecondary
                                    )
                                }
                                IconButton(onClick = {
                                    renameTarget = server
                                    renameText = server.name
                                }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Rename", tint = AvatarPingColors.TextSecondary)
                                }
                                IconButton(onClick = { onDuplicateServer(server) }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate", tint = AvatarPingColors.TextSecondary)
                                }
                                IconButton(onClick = { onDeleteServer(server) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = AvatarPingColors.ErrorRed)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(if (isFa) "تغییر نام سرور" else "Rename Server") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenameServer(target, renameText)
                    renameTarget = null
                }) {
                    Text(if (isFa) "ذخیره" else "Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text(if (isFa) "انصراف" else "Cancel")
                }
            }
        )
    }
}
