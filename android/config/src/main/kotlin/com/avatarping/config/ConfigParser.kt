package com.avatarping.config

import com.avatarping.core.model.Protocol
import com.avatarping.core.model.SecurityType
import com.avatarping.core.model.ServerProfile
import com.avatarping.core.model.TransportType
import com.avatarping.core.util.Formatters
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID

sealed class ParseResult {
    data class Success(val profile: ServerProfile) : ParseResult()
    data class Failure(val reason: String) : ParseResult()
}

/**
 * Pure Kotlin parser supporting VLESS, VMess, Trojan, Shadowsocks (SIP002 & legacy),
 * SOCKS, HTTP proxy share links, and full Xray JSON configurations.
 * Preserves unknown query parameters in [ServerProfile.extraFields] and surfaces warnings
 * instead of silently discarding unsupported fields.
 */
object ConfigParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(rawInput: String, groupName: String = "Default", subscriptionId: String? = null): ParseResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ParseResult.Failure("Configuration input is empty.")

        return when {
            trimmed.startsWith("{") -> parseXrayJson(trimmed, groupName, subscriptionId)
            trimmed.startsWith("vless://", ignoreCase = true) -> parseVless(trimmed, groupName, subscriptionId)
            trimmed.startsWith("vmess://", ignoreCase = true) -> parseVmess(trimmed, groupName, subscriptionId)
            trimmed.startsWith("trojan://", ignoreCase = true) -> parseTrojan(trimmed, groupName, subscriptionId)
            trimmed.startsWith("ss://", ignoreCase = true) -> parseShadowsocks(trimmed, groupName, subscriptionId)
            trimmed.startsWith("socks://", ignoreCase = true) ||
                trimmed.startsWith("socks5://", ignoreCase = true) -> parseSocks(trimmed, groupName, subscriptionId)
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> parseHttpProxy(trimmed, groupName, subscriptionId)
            else -> ParseResult.Failure("Unsupported URI scheme or configuration format.")
        }
    }

    private fun parseVless(raw: String, groupName: String, subscriptionId: String?): ParseResult = runCatching {
        val uri = URI(raw)
        val uuid = uri.userInfo?.takeIf { it.isNotBlank() }
            ?: return ParseResult.Failure("VLESS URI is missing UUID.")
        val host = uri.host ?: return ParseResult.Failure("VLESS URI is missing server address.")
        val port = uri.port.takeIf { it in 1..65535 }
            ?: return ParseResult.Failure("VLESS URI has invalid or missing port.")
        val params = parseQueryParams(uri.rawQuery)
        val name = decodeFragment(uri.rawFragment).ifBlank { "$host:$port" }

        val knownKeys = setOf(
            "type", "security", "encryption", "flow", "sni", "alpn", "fp", "pbk", "sid", "spx",
            "path", "host", "serviceName", "mode", "headerType", "authority", "allowInsecure", "insecure"
        )
        val extra = params.filterKeys { it !in knownKeys }
        val warnings = mutableListOf<String>()

        val transport = parseTransport(params["type"], warnings)
        val security = parseSecurity(params["security"], warnings)

        if (security == SecurityType.REALITY && params["pbk"].isNullOrBlank()) {
            return ParseResult.Failure("VLESS REALITY link is missing public key (pbk).")
        }

        val profile = ServerProfile(
            id = UUID.randomUUID().toString(),
            name = name,
            protocol = Protocol.VLESS,
            address = host,
            port = port,
            countryCode = Formatters.inferCountryCodeFromName(name),
            groupName = groupName,
            subscriptionId = subscriptionId,
            uuid = uuid,
            encryption = params["encryption"] ?: "none",
            flow = params["flow"]?.takeIf { it.isNotBlank() },
            security = security,
            transport = transport,
            sni = params["sni"]?.takeIf { it.isNotBlank() },
            alpn = params["alpn"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
            fingerprint = params["fp"]?.takeIf { it.isNotBlank() },
            allowInsecure = params["allowInsecure"] == "1" || params["insecure"] == "1",
            realityPublicKey = params["pbk"]?.takeIf { it.isNotBlank() },
            realityShortId = params["sid"]?.takeIf { it.isNotBlank() },
            realitySpiderX = params["spx"]?.takeIf { it.isNotBlank() },
            wsPath = if (transport == TransportType.WEBSOCKET) params["path"] else null,
            wsHost = if (transport == TransportType.WEBSOCKET) params["host"] else null,
            grpcServiceName = if (transport == TransportType.GRPC) params["serviceName"] else null,
            grpcMode = if (transport == TransportType.GRPC) params["mode"] ?: "gun" else null,
            grpcAuthority = if (transport == TransportType.GRPC) params["authority"]?.takeIf { it.isNotBlank() } else null,
            httpUpgradePath = if (transport == TransportType.HTTP_UPGRADE) params["path"] else null,
            httpUpgradeHost = if (transport == TransportType.HTTP_UPGRADE) params["host"] else null,
            tcpHeaderType = if (transport == TransportType.TCP) params["headerType"] else null,
            tcpHeaderHost = if (transport == TransportType.TCP) params["host"] else null,
            tcpHeaderPath = if (transport == TransportType.TCP) params["path"] else null,
            extraFields = extra,
            warnings = warnings
        )
        ConfigValidator.validate(profile)?.let { return ParseResult.Failure(it) }
        ParseResult.Success(profile)
    }.getOrElse { ParseResult.Failure("Failed to parse VLESS link: ${it.message}") }

    private fun parseVmess(raw: String, groupName: String, subscriptionId: String?): ParseResult = runCatching {
        val payload = raw.substringAfter("://").trim()
        val decoded = decodeBase64Flexible(payload)
            ?: return ParseResult.Failure("VMess payload is not valid Base64.")
        val obj = json.parseToJsonElement(decoded).jsonObject

        val host = obj["add"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: return ParseResult.Failure("VMess JSON is missing 'add' address.")
        val port = obj["port"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            ?: obj["port"]?.jsonPrimitive?.intOrNull
            ?: return ParseResult.Failure("VMess JSON has invalid port.")
        val uuid = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: return ParseResult.Failure("VMess JSON is missing 'id' UUID.")
        val name = obj["ps"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "$host:$port"
        val warnings = mutableListOf<String>()
        val transport = parseTransport(obj["net"]?.jsonPrimitive?.contentOrNull, warnings)
        val security = when (obj["tls"]?.jsonPrimitive?.contentOrNull?.lowercase()) {
            "tls" -> SecurityType.TLS
            "reality" -> SecurityType.REALITY
            else -> SecurityType.NONE
        }

        val knownKeys = setOf("v", "ps", "add", "port", "id", "aid", "scy", "net", "type", "host", "path", "tls", "sni", "alpn", "fp", "pbk", "sid", "spx", "insecure")
        val extra = obj.entries
            .filter { it.key !in knownKeys }
            .associate { it.key to it.value.toString() }

        val profile = ServerProfile(
            id = UUID.randomUUID().toString(),
            name = name,
            protocol = Protocol.VMESS,
            address = host,
            port = port,
            countryCode = Formatters.inferCountryCodeFromName(name),
            groupName = groupName,
            subscriptionId = subscriptionId,
            uuid = uuid,
            alterId = obj["aid"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
            encryption = obj["scy"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "auto",
            security = security,
            transport = transport,
            sni = obj["sni"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            alpn = obj["alpn"]?.jsonPrimitive?.contentOrNull
                ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
            fingerprint = obj["fp"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            allowInsecure = obj["insecure"]?.jsonPrimitive?.contentOrNull == "1",
            realityPublicKey = obj["pbk"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            realityShortId = obj["sid"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            wsPath = if (transport == TransportType.WEBSOCKET) obj["path"]?.jsonPrimitive?.contentOrNull else null,
            wsHost = if (transport == TransportType.WEBSOCKET) obj["host"]?.jsonPrimitive?.contentOrNull else null,
            grpcServiceName = if (transport == TransportType.GRPC) obj["path"]?.jsonPrimitive?.contentOrNull else null,
            httpUpgradePath = if (transport == TransportType.HTTP_UPGRADE) obj["path"]?.jsonPrimitive?.contentOrNull else null,
            httpUpgradeHost = if (transport == TransportType.HTTP_UPGRADE) obj["host"]?.jsonPrimitive?.contentOrNull else null,
            tcpHeaderType = if (transport == TransportType.TCP) obj["type"]?.jsonPrimitive?.contentOrNull else null,
            tcpHeaderHost = if (transport == TransportType.TCP) obj["host"]?.jsonPrimitive?.contentOrNull else null,
            tcpHeaderPath = if (transport == TransportType.TCP) obj["path"]?.jsonPrimitive?.contentOrNull else null,
            extraFields = extra,
            warnings = warnings
        )
        ConfigValidator.validate(profile)?.let { return ParseResult.Failure(it) }
        ParseResult.Success(profile)
    }.getOrElse { ParseResult.Failure("Failed to parse VMess link: ${it.message}") }

    private fun parseTrojan(raw: String, groupName: String, subscriptionId: String?): ParseResult = runCatching {
        val uri = URI(raw)
        val password = uri.rawUserInfo?.let { urlDecode(it) }?.takeIf { it.isNotBlank() }
            ?: return ParseResult.Failure("Trojan URI is missing password.")
        val host = uri.host ?: return ParseResult.Failure("Trojan URI is missing server address.")
        val port = uri.port.takeIf { it in 1..65535 }
            ?: return ParseResult.Failure("Trojan URI has invalid or missing port.")
        val params = parseQueryParams(uri.rawQuery)
        val name = decodeFragment(uri.rawFragment).ifBlank { "$host:$port" }
        val warnings = mutableListOf<String>()
        val transport = parseTransport(params["type"], warnings)
        val security = parseSecurity(params["security"] ?: "tls", warnings)

        val knownKeys = setOf("type", "security", "sni", "alpn", "fp", "pbk", "sid", "spx", "path", "host", "serviceName", "mode", "authority", "allowInsecure", "insecure", "headerType", "flow")
        val profile = ServerProfile(
            id = UUID.randomUUID().toString(),
            name = name,
            protocol = Protocol.TROJAN,
            address = host,
            port = port,
            countryCode = Formatters.inferCountryCodeFromName(name),
            groupName = groupName,
            subscriptionId = subscriptionId,
            password = password,
            flow = params["flow"]?.takeIf { it.isNotBlank() },
            security = security,
            transport = transport,
            sni = params["sni"]?.takeIf { it.isNotBlank() } ?: host,
            alpn = params["alpn"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
            fingerprint = params["fp"]?.takeIf { it.isNotBlank() },
            allowInsecure = params["allowInsecure"] == "1" || params["insecure"] == "1",
            realityPublicKey = params["pbk"]?.takeIf { it.isNotBlank() },
            realityShortId = params["sid"]?.takeIf { it.isNotBlank() },
            wsPath = if (transport == TransportType.WEBSOCKET) params["path"] else null,
            wsHost = if (transport == TransportType.WEBSOCKET) params["host"] else null,
            grpcServiceName = if (transport == TransportType.GRPC) params["serviceName"] else null,
            grpcMode = if (transport == TransportType.GRPC) params["mode"] ?: "gun" else null,
            grpcAuthority = if (transport == TransportType.GRPC) params["authority"]?.takeIf { it.isNotBlank() } else null,
            httpUpgradePath = if (transport == TransportType.HTTP_UPGRADE) params["path"] else null,
            httpUpgradeHost = if (transport == TransportType.HTTP_UPGRADE) params["host"] else null,
            extraFields = params.filterKeys { it !in knownKeys },
            warnings = warnings
        )
        ConfigValidator.validate(profile)?.let { return ParseResult.Failure(it) }
        ParseResult.Success(profile)
    }.getOrElse { ParseResult.Failure("Failed to parse Trojan link: ${it.message}") }

    private fun parseShadowsocks(raw: String, groupName: String, subscriptionId: String?): ParseResult = runCatching {
        val withoutScheme = raw.substringAfter("://")
        val fragmentPart = withoutScheme.substringAfter("#", "")
        val name = decodeFragment(fragmentPart)
        val beforeFragment = withoutScheme.substringBefore("#")
        val queryString = beforeFragment.substringAfter("?", "")
        val mainPart = beforeFragment.substringBefore("?")
        val params = parseQueryParams(queryString)

        val method: String
        val password: String
        val host: String
        val port: Int

        if (mainPart.contains("@")) {
            // SIP002 format: ss://base64(method:password)@host:port
            val userInfoRaw = mainPart.substringBefore("@")
            val hostPort = mainPart.substringAfter("@")
            val decodedUser = if (userInfoRaw.contains(":")) {
                urlDecode(userInfoRaw)
            } else {
                decodeBase64Flexible(urlDecode(userInfoRaw))
                    ?: return ParseResult.Failure("Shadowsocks userinfo is invalid Base64.")
            }
            val sep = decodedUser.indexOf(':')
            if (sep <= 0) return ParseResult.Failure("Shadowsocks credentials must be method:password.")
            method = decodedUser.substring(0, sep)
            password = decodedUser.substring(sep + 1)
            val parsedHostPort = splitHostPort(hostPort)
                ?: return ParseResult.Failure("Shadowsocks host:port is invalid.")
            host = parsedHostPort.first
            port = parsedHostPort.second
        } else {
            // Legacy format: ss://base64(method:password@host:port)
            val decoded = decodeBase64Flexible(mainPart)
                ?: return ParseResult.Failure("Legacy Shadowsocks URI is invalid Base64.")
            val atIndex = decoded.lastIndexOf('@')
            if (atIndex <= 0) return ParseResult.Failure("Legacy Shadowsocks payload missing '@'.")
            val creds = decoded.substring(0, atIndex)
            val hostPort = decoded.substring(atIndex + 1)
            val sep = creds.indexOf(':')
            if (sep <= 0) return ParseResult.Failure("Shadowsocks credentials must be method:password.")
            method = creds.substring(0, sep)
            password = creds.substring(sep + 1)
            val parsedHostPort = splitHostPort(hostPort)
                ?: return ParseResult.Failure("Shadowsocks host:port is invalid.")
            host = parsedHostPort.first
            port = parsedHostPort.second
        }

        val finalName = name.ifBlank { "$host:$port" }
        val warnings = mutableListOf<String>()
        if (params.containsKey("plugin")) {
            warnings += "Shadowsocks SIP003 plugin parameter preserved in extraFields; verify Xray-core compatibility."
        }
        val profile = ServerProfile(
            id = UUID.randomUUID().toString(),
            name = finalName,
            protocol = Protocol.SHADOWSOCKS,
            address = host,
            port = port,
            countryCode = Formatters.inferCountryCodeFromName(finalName),
            groupName = groupName,
            subscriptionId = subscriptionId,
            method = method,
            password = password,
            extraFields = params,
            warnings = warnings
        )
        ConfigValidator.validate(profile)?.let { return ParseResult.Failure(it) }
        ParseResult.Success(profile)
    }.getOrElse { ParseResult.Failure("Failed to parse Shadowsocks link: ${it.message}") }

    private fun parseSocks(raw: String, groupName: String, subscriptionId: String?): ParseResult = runCatching {
        val uri = URI(raw)
        val host = uri.host ?: return ParseResult.Failure("SOCKS URI is missing host.")
        val port = uri.port.takeIf { it in 1..65535 } ?: return ParseResult.Failure("SOCKS URI has invalid port.")
        var username: String? = null
        var password: String? = null
        uri.rawUserInfo?.takeIf { it.isNotBlank() }?.let { rawInfo ->
            val decoded = if (rawInfo.contains(":")) urlDecode(rawInfo) else decodeBase64Flexible(rawInfo) ?: urlDecode(rawInfo)
            if (decoded.contains(":")) {
                username = decoded.substringBefore(":")
                password = decoded.substringAfter(":")
            } else {
                username = decoded
            }
        }
        val name = decodeFragment(uri.rawFragment).ifBlank { "$host:$port" }
        val profile = ServerProfile(
            id = UUID.randomUUID().toString(),
            name = name,
            protocol = Protocol.SOCKS,
            address = host,
            port = port,
            countryCode = Formatters.inferCountryCodeFromName(name),
            groupName = groupName,
            subscriptionId = subscriptionId,
            username = username,
            password = password,
            extraFields = parseQueryParams(uri.rawQuery)
        )
        ConfigValidator.validate(profile)?.let { return ParseResult.Failure(it) }
        ParseResult.Success(profile)
    }.getOrElse { ParseResult.Failure("Failed to parse SOCKS link: ${it.message}") }

    private fun parseHttpProxy(raw: String, groupName: String, subscriptionId: String?): ParseResult = runCatching {
        val uri = URI(raw)
        val hasPathOrSub = !uri.rawPath.isNullOrBlank() && uri.rawPath != "/"
        if (hasPathOrSub && uri.port == -1 && uri.rawUserInfo.isNullOrBlank()) {
            return ParseResult.Failure(
                "This URL looks like a subscription link rather than an HTTP proxy. Add it in the Subscriptions screen."
            )
        }
        val host = uri.host ?: return ParseResult.Failure("HTTP proxy URI is missing host.")
        val port = uri.port.takeIf { it in 1..65535 }
            ?: if (uri.scheme.equals("https", true)) 443 else 80
        var username: String? = null
        var password: String? = null
        uri.rawUserInfo?.takeIf { it.isNotBlank() }?.let { rawInfo ->
            val decoded = urlDecode(rawInfo)
            username = decoded.substringBefore(":")
            password = if (decoded.contains(":")) decoded.substringAfter(":") else null
        }
        val name = decodeFragment(uri.rawFragment).ifBlank { "$host:$port" }
        val profile = ServerProfile(
            id = UUID.randomUUID().toString(),
            name = name,
            protocol = Protocol.HTTP,
            address = host,
            port = port,
            countryCode = Formatters.inferCountryCodeFromName(name),
            groupName = groupName,
            subscriptionId = subscriptionId,
            username = username,
            password = password,
            security = if (uri.scheme.equals("https", true)) SecurityType.TLS else SecurityType.NONE,
            sni = if (uri.scheme.equals("https", true)) host else null,
            extraFields = parseQueryParams(uri.rawQuery)
        )
        ConfigValidator.validate(profile)?.let { return ParseResult.Failure(it) }
        ParseResult.Success(profile)
    }.getOrElse { ParseResult.Failure("Failed to parse HTTP proxy link: ${it.message}") }

    private fun parseXrayJson(raw: String, groupName: String, subscriptionId: String?): ParseResult = runCatching {
        val root = json.parseToJsonElement(raw).jsonObject
        val outbounds = root["outbounds"]?.jsonArray
            ?: return ParseResult.Failure("Xray JSON is missing 'outbounds' array.")
        val primary = outbounds.firstOrNull()?.jsonObject
            ?: return ParseResult.Failure("Xray JSON 'outbounds' array is empty.")
        val protocolStr = primary["protocol"]?.jsonPrimitive?.contentOrNull?.lowercase()
            ?: return ParseResult.Failure("Primary outbound is missing 'protocol'.")
        val remarks = root["remarks"]?.jsonPrimitive?.contentOrNull
            ?: primary["tag"]?.jsonPrimitive?.contentOrNull
            ?: "Xray JSON Config"

        val (address, port) = extractAddressPort(primary)
        val profile = ServerProfile(
            id = UUID.randomUUID().toString(),
            name = remarks,
            protocol = Protocol.RAW_JSON,
            address = address,
            port = port,
            countryCode = Formatters.inferCountryCodeFromName(remarks),
            groupName = groupName,
            subscriptionId = subscriptionId,
            rawJson = raw,
            extraFields = mapOf("outboundProtocol" to protocolStr)
        )
        ParseResult.Success(profile)
    }.getOrElse { ParseResult.Failure("Invalid Xray JSON: ${it.message}") }

    private fun extractAddressPort(outbound: JsonObject): Pair<String, Int> {
        val settings = outbound["settings"]?.jsonObject ?: return "custom-json" to 443
        val vnext = settings["vnext"]?.jsonArray?.firstOrNull()?.jsonObject
        if (vnext != null) {
            val addr = vnext["address"]?.jsonPrimitive?.contentOrNull ?: "custom-json"
            val port = vnext["port"]?.jsonPrimitive?.intOrNull ?: 443
            return addr to port
        }
        val servers = settings["servers"]?.jsonArray?.firstOrNull()?.jsonObject
        if (servers != null) {
            val addr = servers["address"]?.jsonPrimitive?.contentOrNull ?: "custom-json"
            val port = servers["port"]?.jsonPrimitive?.intOrNull ?: 443
            return addr to port
        }
        return "custom-json" to 443
    }

    private fun parseTransport(rawType: String?, warnings: MutableList<String>): TransportType {
        return when (rawType?.lowercase()?.ifBlank { "tcp" }) {
            null, "tcp", "raw" -> TransportType.TCP
            "ws", "websocket" -> TransportType.WEBSOCKET
            "grpc" -> TransportType.GRPC
            "httpupgrade" -> TransportType.HTTP_UPGRADE
            else -> {
                warnings += "Unsupported transport '$rawType' requested; defaulting to TCP and preserving original field."
                TransportType.TCP
            }
        }
    }

    private fun parseSecurity(rawSecurity: String?, warnings: MutableList<String>): SecurityType {
        return when (rawSecurity?.lowercase()?.ifBlank { "none" }) {
            null, "none" -> SecurityType.NONE
            "tls" -> SecurityType.TLS
            "reality" -> SecurityType.REALITY
            else -> {
                warnings += "Unsupported security '$rawSecurity' requested; defaulting to none."
                SecurityType.NONE
            }
        }
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        return rawQuery.split("&")
            .mapNotNull { pair ->
                if (pair.isBlank()) return@mapNotNull null
                val idx = pair.indexOf('=')
                if (idx == -1) urlDecode(pair) to ""
                else urlDecode(pair.substring(0, idx)) to urlDecode(pair.substring(idx + 1))
            }
            .toMap()
    }

    private fun decodeFragment(rawFragment: String?): String {
        if (rawFragment.isNullOrBlank()) return ""
        return urlDecode(rawFragment)
    }

    private fun urlDecode(value: String): String =
        URLDecoder.decode(value, StandardCharsets.UTF_8.name())

    private fun splitHostPort(hostPort: String): Pair<String, Int>? {
        return if (hostPort.startsWith("[")) {
            val closeBracket = hostPort.indexOf(']')
            if (closeBracket <= 1) return null
            val host = hostPort.substring(1, closeBracket)
            val port = hostPort.substring(closeBracket + 1).removePrefix(":").toIntOrNull() ?: return null
            if (port !in 1..65535) return null
            host to port
        } else {
            val colon = hostPort.lastIndexOf(':')
            if (colon <= 0) return null
            val host = hostPort.substring(0, colon)
            val port = hostPort.substring(colon + 1).toIntOrNull() ?: return null
            if (port !in 1..65535) return null
            host to port
        }
    }

    fun decodeBase64Flexible(input: String): String? {
        val cleaned = input.trim().replace("\n", "").replace("\r", "").replace(" ", "")
        if (cleaned.isEmpty()) return null
        val padded = when (cleaned.length % 4) {
            2 -> "$cleaned=="
            3 -> "$cleaned="
            else -> cleaned
        }
        return runCatching {
            String(Base64.getUrlDecoder().decode(padded), StandardCharsets.UTF_8)
        }.recoverCatching {
            String(Base64.getDecoder().decode(padded), StandardCharsets.UTF_8)
        }.getOrNull()
    }
}
