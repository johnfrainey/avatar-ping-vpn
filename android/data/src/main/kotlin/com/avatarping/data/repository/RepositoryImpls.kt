package com.avatarping.data.repository

import com.avatarping.core.model.LogEntry
import com.avatarping.core.model.LogLevel
import com.avatarping.core.model.ServerProfile
import com.avatarping.core.model.Subscription
import com.avatarping.core.model.TrafficRecord
import com.avatarping.core.security.LogRedactor
import com.avatarping.data.crypto.PayloadCipher
import com.avatarping.data.db.LogDao
import com.avatarping.data.db.LogEntity
import com.avatarping.data.db.ServerDao
import com.avatarping.data.db.ServerEntity
import com.avatarping.data.db.SubscriptionDao
import com.avatarping.data.db.SubscriptionEntity
import com.avatarping.data.db.TrafficDao
import com.avatarping.data.db.TrafficRecordEntity
import com.avatarping.domain.repository.LogRepository
import com.avatarping.domain.repository.ServerRepository
import com.avatarping.domain.repository.SubscriptionRepository
import com.avatarping.domain.repository.TrafficRepository
import com.avatarping.subscription.SubscriptionParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

class ServerRepositoryImpl(
    private val serverDao: ServerDao,
    private val cipher: PayloadCipher,
    private val logRepository: LogRepository
) : ServerRepository {
    private val json = Json { ignoreUnknownKeys = true }

    override fun observeServers(): Flow<List<ServerProfile>> =
        serverDao.observeAll().map { rows -> rows.mapNotNull(::toDomainOrNull) }

    override suspend fun getAllServers(): List<ServerProfile> =
        serverDao.getAll().mapNotNull(::toDomainOrNull)

    override suspend fun getServerById(id: String): ServerProfile? =
        serverDao.getById(id)?.let(::toDomainOrNull)

    override suspend fun upsertServer(profile: ServerProfile) {
        serverDao.upsert(toEntity(profile))
    }

    override suspend fun upsertServers(profiles: List<ServerProfile>) {
        serverDao.upsertAll(profiles.map(::toEntity))
    }

    override suspend fun replaceSubscriptionServers(subscriptionId: String, profiles: List<ServerProfile>) {
        serverDao.replaceForSubscription(subscriptionId, profiles.map(::toEntity))
    }

    override suspend fun deleteServer(id: String) {
        serverDao.deleteById(id)
    }

    override suspend fun duplicateServer(id: String): ServerProfile? {
        val existing = getServerById(id) ?: return null
        val copy = existing.copy(
            id = UUID.randomUUID().toString(),
            name = "${existing.name} (Copy)",
            subscriptionId = null,
            createdAt = System.currentTimeMillis(),
            latencyMs = null,
            lastTestedAt = null
        )
        upsertServer(copy)
        return copy
    }

    override suspend fun setFavorite(id: String, isFavorite: Boolean) {
        serverDao.updateFavorite(id, isFavorite)
    }

    override suspend fun renameServer(id: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        serverDao.updateName(id, trimmed)
        val existing = getServerById(id) ?: return
        upsertServer(existing.copy(name = trimmed))
    }

    override suspend fun updateLatency(id: String, latencyMs: Int?, testedAt: Long) {
        serverDao.updateLatency(id, latencyMs, testedAt)
    }

    private fun toEntity(profile: ServerProfile): ServerEntity {
        val payloadJson = json.encodeToString(ServerProfile.serializer(), profile)
        val encrypted = cipher.encrypt(payloadJson)
        return ServerEntity(
            id = profile.id,
            name = profile.name,
            protocol = profile.protocol.name,
            address = profile.address,
            port = profile.port,
            countryCode = profile.countryCode,
            groupName = profile.groupName,
            subscriptionId = profile.subscriptionId,
            isFavorite = profile.isFavorite,
            latencyMs = profile.latencyMs,
            lastTestedAt = profile.lastTestedAt,
            createdAt = profile.createdAt,
            encryptedPayload = encrypted
        )
    }

    private fun toDomainOrNull(entity: ServerEntity): ServerProfile? = runCatching {
        val decrypted = cipher.decrypt(entity.encryptedPayload)
        val decoded = json.decodeFromString(ServerProfile.serializer(), decrypted)
        decoded.copy(
            name = entity.name,
            isFavorite = entity.isFavorite,
            latencyMs = entity.latencyMs,
            lastTestedAt = entity.lastTestedAt
        )
    }.onFailure {
        // Avoid leaking secrets while recording decryption issues.
    }.getOrNull()
}

class SubscriptionRepositoryImpl(
    private val subscriptionDao: SubscriptionDao,
    private val serverRepository: ServerRepository,
    private val cipher: PayloadCipher,
    private val logRepository: LogRepository,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) : SubscriptionRepository {

    override fun observeSubscriptions(): Flow<List<Subscription>> =
        subscriptionDao.observeAll().map { rows -> rows.mapNotNull(::toDomainOrNull) }

    override suspend fun getSubscriptionById(id: String): Subscription? =
        subscriptionDao.getById(id)?.let(::toDomainOrNull)

    override suspend fun addSubscription(name: String, url: String): Result<Subscription> {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("https://", true) && !cleanUrl.startsWith("http://", true)) {
            return Result.failure(IllegalArgumentException("Subscription URL must use HTTPS (or HTTP)."))
        }
        val sub = Subscription(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { "Subscription" },
            url = cleanUrl
        )
        subscriptionDao.upsert(toEntity(sub))
        return refreshSubscription(sub.id)
    }

    override suspend fun refreshSubscription(id: String): Result<Subscription> = withContext(Dispatchers.IO) {
        val existing = getSubscriptionById(id)
            ?: return@withContext Result.failure(IllegalArgumentException("Subscription not found."))

        return@withContext runCatching {
            val request = Request.Builder()
                .url(existing.url)
                .header("User-Agent", "AvatarPing/1.0 Android")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code}")
                }
                val body = response.body?.string() ?: throw IOException("Empty response body")
                val userInfo = SubscriptionParser.parseUserInfoHeader(response.header("Subscription-Userinfo"))
                val parsed = SubscriptionParser.parseBody(body, existing.name, existing.id)

                if (parsed.servers.isEmpty()) {
                    throw IOException(
                        parsed.errors.firstOrNull() ?: "No valid server configurations found in subscription."
                    )
                }

                // Atomic replacement only AFTER valid configs are parsed; preserves old servers on failure.
                serverRepository.replaceSubscriptionServers(existing.id, parsed.servers)

                val updated = existing.copy(
                    lastUpdatedAt = System.currentTimeMillis(),
                    serverCount = parsed.servers.size,
                    lastError = if (parsed.rejectedCount > 0) {
                        "Skipped ${parsed.rejectedCount} unsupported/invalid entries"
                    } else null,
                    isExpired = userInfo?.isExpired ?: false,
                    uploadBytesUsed = userInfo?.uploadBytes,
                    downloadBytesUsed = userInfo?.downloadBytes,
                    totalBytesLimit = userInfo?.totalBytes,
                    expireTimestampSec = userInfo?.expireTimestampSec
                )
                subscriptionDao.upsert(toEntity(updated))
                logRepository.log(
                    LogLevel.INFO,
                    "Subscription",
                    "Updated '${existing.name}': ${parsed.servers.size} configs imported"
                )
                updated
            }
        }.onFailure { err ->
            val safeError = LogRedactor.redact(err.message ?: "Network error")
            subscriptionDao.upsert(toEntity(existing.copy(lastError = safeError)))
            logRepository.log(
                LogLevel.WARN,
                "Subscription",
                "Failed to update '${existing.name}': $safeError (previous configs preserved)"
            )
        }
    }

    override suspend fun refreshAll(): List<Result<Subscription>> {
        return subscriptionDao.getAll().map { refreshSubscription(it.id) }
    }

    override suspend fun updateAutoRefresh(id: String, enabled: Boolean, intervalHours: Int) {
        val existing = getSubscriptionById(id) ?: return
        subscriptionDao.upsert(
            toEntity(existing.copy(autoUpdateEnabled = enabled, updateIntervalHours = intervalHours.coerceAtLeast(1)))
        )
    }

    override suspend fun deleteSubscription(id: String, deleteServers: Boolean) {
        if (deleteServers) {
            val all = serverRepository.getAllServers().filter { it.subscriptionId == id }
            all.forEach { serverRepository.deleteServer(it.id) }
        }
        subscriptionDao.deleteById(id)
    }

    private fun toEntity(sub: Subscription): SubscriptionEntity = SubscriptionEntity(
        id = sub.id,
        name = sub.name,
        encryptedUrl = cipher.encrypt(sub.url),
        autoUpdateEnabled = sub.autoUpdateEnabled,
        updateIntervalHours = sub.updateIntervalHours,
        lastUpdatedAt = sub.lastUpdatedAt,
        serverCount = sub.serverCount,
        lastError = sub.lastError,
        isExpired = sub.isExpired,
        uploadBytesUsed = sub.uploadBytesUsed,
        downloadBytesUsed = sub.downloadBytesUsed,
        totalBytesLimit = sub.totalBytesLimit,
        expireTimestampSec = sub.expireTimestampSec
    )

    private fun toDomainOrNull(entity: SubscriptionEntity): Subscription? = runCatching {
        Subscription(
            id = entity.id,
            name = entity.name,
            url = cipher.decrypt(entity.encryptedUrl),
            autoUpdateEnabled = entity.autoUpdateEnabled,
            updateIntervalHours = entity.updateIntervalHours,
            lastUpdatedAt = entity.lastUpdatedAt,
            serverCount = entity.serverCount,
            lastError = entity.lastError,
            isExpired = entity.isExpired,
            uploadBytesUsed = entity.uploadBytesUsed,
            downloadBytesUsed = entity.downloadBytesUsed,
            totalBytesLimit = entity.totalBytesLimit,
            expireTimestampSec = entity.expireTimestampSec
        )
    }.getOrNull()
}

class LogRepositoryImpl(private val logDao: LogDao) : LogRepository {
    override fun observeLogs(): Flow<List<LogEntry>> = logDao.observeLogs().map { list ->
        list.map {
            LogEntry(
                id = it.id,
                timestamp = it.timestamp,
                level = runCatching { LogLevel.valueOf(it.level) }.getOrDefault(LogLevel.INFO),
                source = it.source,
                message = it.message
            )
        }
    }

    override suspend fun log(level: LogLevel, source: String, message: String) {
        val redacted = LogRedactor.redact(message)
        logDao.insert(
            LogEntity(
                timestamp = System.currentTimeMillis(),
                level = level.name,
                source = source,
                message = redacted
            )
        )
        logDao.trimOldLogs()
    }

    override suspend fun clearLogs() {
        logDao.clearAll()
    }
}

class TrafficRepositoryImpl(private val trafficDao: TrafficDao) : TrafficRepository {
    override fun observeHistory(): Flow<List<TrafficRecord>> = trafficDao.observeHistory().map { list ->
        list.map {
            TrafficRecord(
                id = it.id,
                timestamp = it.timestamp,
                serverId = it.serverId,
                serverName = it.serverName,
                uploadedBytes = it.uploadedBytes,
                downloadedBytes = it.downloadedBytes,
                durationSec = it.durationSec
            )
        }
    }

    override suspend fun recordSession(record: TrafficRecord) {
        trafficDao.insert(
            TrafficRecordEntity(
                timestamp = record.timestamp,
                serverId = record.serverId,
                serverName = record.serverName,
                uploadedBytes = record.uploadedBytes,
                downloadedBytes = record.downloadedBytes,
                durationSec = record.durationSec
            )
        )
    }

    override suspend fun clearHistory() {
        trafficDao.clearAll()
    }
}
