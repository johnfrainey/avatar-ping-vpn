package com.avatarping.subscription

import com.avatarping.config.ConfigParser
import com.avatarping.config.ParseResult
import com.avatarping.core.model.ServerProfile
import com.avatarping.core.security.LogRedactor

data class SubscriptionUserInfo(
    val uploadBytes: Long? = null,
    val downloadBytes: Long? = null,
    val totalBytes: Long? = null,
    val expireTimestampSec: Long? = null
) {
    val isExpired: Boolean
        get() = expireTimestampSec != null && expireTimestampSec > 0 &&
            (System.currentTimeMillis() / 1000L) > expireTimestampSec
}

data class ParsedSubscription(
    val servers: List<ServerProfile>,
    val rejectedCount: Int,
    val errors: List<String>
)

object SubscriptionParser {
    private val supportedSchemes = listOf(
        "vless://", "vmess://", "trojan://", "ss://", "socks://", "socks5://", "http://", "https://"
    )

    /**
     * Parses raw subscription bodies (plain share-link lines, Base64-encoded link lists
     * including URL-safe/unpadded Base64 with BOM/CRLF, or Xray JSON configs).
     * Never silently converts unsupported lines; records redacted rejection reasons.
     */
    fun parseBody(
        rawBody: String,
        groupName: String,
        subscriptionId: String
    ): ParsedSubscription {
        val trimmed = rawBody.removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) {
            return ParsedSubscription(emptyList(), 0, listOf("Subscription body is empty."))
        }

        val normalizedBody = if (looksLikePlainConfig(trimmed)) {
            trimmed
        } else {
            ConfigParser.decodeBase64Flexible(trimmed) ?: trimmed
        }.removePrefix("\uFEFF")

        if (normalizedBody.trim().startsWith("{")) {
            return when (val r = ConfigParser.parse(normalizedBody, groupName, subscriptionId)) {
                is ParseResult.Success -> ParsedSubscription(listOf(r.profile), 0, emptyList())
                is ParseResult.Failure -> ParsedSubscription(emptyList(), 1, listOf(LogRedactor.redact(r.reason)))
            }
        }

        val lines = normalizedBody.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("//") }
            .toList()

        val servers = mutableListOf<ServerProfile>()
        val errors = mutableListOf<String>()
        var rejected = 0

        for (line in lines) {
            when (val result = ConfigParser.parse(line, groupName, subscriptionId)) {
                is ParseResult.Success -> servers += result.profile
                is ParseResult.Failure -> {
                    rejected++
                    if (errors.size < 20) errors += LogRedactor.redact(result.reason)
                }
            }
        }

        return ParsedSubscription(servers, rejected, errors)
    }

    /**
     * Parses standard `Subscription-Userinfo` header, e.g.
     * `upload=1024; download=2048; total=1073741824; expire=1767225600`
     */
    fun parseUserInfoHeader(header: String?): SubscriptionUserInfo? {
        if (header.isNullOrBlank()) return null
        val map = header.split(";")
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null
                else part.substring(0, idx).trim().lowercase() to part.substring(idx + 1).trim().toLongOrNull()
            }
            .toMap()
        if (map.isEmpty()) return null
        return SubscriptionUserInfo(
            uploadBytes = map["upload"],
            downloadBytes = map["download"],
            totalBytes = map["total"],
            expireTimestampSec = map["expire"]
        )
    }

    private fun looksLikePlainConfig(body: String): Boolean {
        val lower = body.lowercase()
        return lower.startsWith("{") || supportedSchemes.any { lower.contains(it) }
    }
}
