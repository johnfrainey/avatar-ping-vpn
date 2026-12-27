package com.avatarping.domain.repository

import com.avatarping.core.model.AppSettings
import com.avatarping.core.model.LogEntry
import com.avatarping.core.model.LogLevel
import com.avatarping.core.model.ServerProfile
import com.avatarping.core.model.Subscription
import com.avatarping.core.model.TrafficRecord
import kotlinx.coroutines.flow.Flow

interface ServerRepository {
    fun observeServers(): Flow<List<ServerProfile>>
    suspend fun getAllServers(): List<ServerProfile>
    suspend fun getServerById(id: String): ServerProfile?
    suspend fun upsertServer(profile: ServerProfile)
    suspend fun upsertServers(profiles: List<ServerProfile>)
    suspend fun replaceSubscriptionServers(subscriptionId: String, profiles: List<ServerProfile>)
    suspend fun deleteServer(id: String)
    suspend fun duplicateServer(id: String): ServerProfile?
    suspend fun setFavorite(id: String, isFavorite: Boolean)
    suspend fun renameServer(id: String, newName: String)
    suspend fun updateLatency(id: String, latencyMs: Int?, testedAt: Long = System.currentTimeMillis())
}

interface SubscriptionRepository {
    fun observeSubscriptions(): Flow<List<Subscription>>
    suspend fun getSubscriptionById(id: String): Subscription?
    suspend fun addSubscription(name: String, url: String): Result<Subscription>
    suspend fun refreshSubscription(id: String): Result<Subscription>
    suspend fun refreshAll(): List<Result<Subscription>>
    suspend fun updateAutoRefresh(id: String, enabled: Boolean, intervalHours: Int)
    suspend fun deleteSubscription(id: String, deleteServers: Boolean)
}

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun getCurrentSettings(): AppSettings
    suspend fun update(transform: (AppSettings) -> AppSettings)
}

interface LogRepository {
    fun observeLogs(): Flow<List<LogEntry>>
    suspend fun log(level: LogLevel, source: String, message: String)
    suspend fun clearLogs()
}

interface TrafficRepository {
    fun observeHistory(): Flow<List<TrafficRecord>>
    suspend fun recordSession(record: TrafficRecord)
    suspend fun clearHistory()
}
