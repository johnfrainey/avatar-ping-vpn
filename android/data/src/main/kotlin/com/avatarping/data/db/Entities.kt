package com.avatarping.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "servers",
    indices = [Index(value = ["subscriptionId"]), Index(value = ["isFavorite"])]
)
data class ServerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val protocol: String,
    val address: String,
    val port: Int,
    val countryCode: String?,
    val groupName: String,
    val subscriptionId: String?,
    val isFavorite: Boolean,
    val latencyMs: Int?,
    val lastTestedAt: Long?,
    val createdAt: Long,
    // Full ServerProfile serialized as JSON and encrypted via AndroidKeystoreCipher (AES-256-GCM).
    val encryptedPayload: String
)

@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
    @PrimaryKey val id: String,
    val name: String,
    // Subscription URL may contain secret tokens — encrypted via AndroidKeystoreCipher.
    val encryptedUrl: String,
    val autoUpdateEnabled: Boolean,
    val updateIntervalHours: Int,
    val lastUpdatedAt: Long?,
    val serverCount: Int,
    val lastError: String?,
    val isExpired: Boolean,
    val uploadBytesUsed: Long?,
    val downloadBytesUsed: Long?,
    val totalBytesLimit: Long?,
    val expireTimestampSec: Long?
)

@Entity(tableName = "traffic_history")
data class TrafficRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long,
    val serverId: String?,
    val serverName: String,
    val uploadedBytes: Long,
    val downloadedBytes: Long,
    val durationSec: Long
)

@Entity(tableName = "logs")
data class LogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long,
    val level: String,
    val source: String,
    val message: String
)
