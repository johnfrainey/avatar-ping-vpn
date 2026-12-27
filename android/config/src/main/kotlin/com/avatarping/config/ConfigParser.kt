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
import java.io.ByteArrayOutputStream
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID

sealed class ParseResult {
    data class Success(val profile: ServerProfile) : ParseResult()
    data class Failure(val reason: String, val preservedFields: Map<String, String> = emptyMap()) : ParseResult()
}

/**
 * Strict Kotlin configuration parser for VLESS, VMess, Trojan, Shadowsocks (SIP002 & legacy),
 * SOCKS, HTTP/HTTPS proxy share links, and full Xray JSON configurations.
 *
 * Compatibility guarantees:
 * - Never silently converts an unsupported protocol, transport, or security mode into a different one.
 * - Preserves unknown query parameters / JSON fields inside [ServerProfile.extraFields].
 * - Uses strict RFC 3986 percent-decoding so literal '+' characters in passwords, paths, or
 *   REALITY public keys are never corrupted into spaces.
 * - Splits fragments before URI parsing so unencoded spaces/brackets/pipes in remarks work safely.
 * - Strips square brackets from IPv6 literals to match the official Xray-core JSON schema.
 */
object ConfigParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val knownXrayOutboundProtocols = setOf(
        "vless", "vmess", "trojan", "shadowsocks", "socks", "http",
        "freedom", "blackhole", "dns", "loopback", "wireguard"
    )

    fun parse(rawInput: String, groupName: String = "Default", subscriptionId: String? = null): ParseResult {
        val trimmed = rawInput.removePrefix("\uFEFF").trim()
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
            else -> {
                val scheme = trimmed.substringBefore("://", "").lowercase().takeIf { it.isNotBlank() && it.length < 24 }
                val msg = if (scheme != null) {
                    "Unsupported protocol scheme '$scheme://'. Refusing to convert it to another protocol."
                } else {
                    "Unsupported configuration format."
                }
                ParseResult.Failure(msg, scheme?.let { mapOf("scheme" to it) }.orEmpty())
            }
        }
    }

    private fun parseVless(raw: String, groupName: String, subscriptionId: String?): ParseResult = runCatching {
        val (base, rawFragment) = splitFragment(raw)
        val uri = URI(base)
        val uuid = uri.rawUserInfo?.let(::percentDecode)?.takeIf { it.isNotBlank() }
            ?: return ParseResult.Failure("VLESS URI is missing UUID.")
        val host = uri.host?.removeSurrounding("[", "]")?.takeIf { it.isNotBlank() }
            ?: return ParseResult.Failure("VLESS URI is missing server address.")
        val port = uri.port.takeIf { it in 1..65535 }
            ?: return ParseResult.Failure("VLESS URI has invalid or missing port.")
        val params = parseQueryParams(uri.rawQuery)
        val name = percentDecode(rawFragment).ifBlank { "$host:$port" }

        val knownKeys = setOf(
            "type", "security", "encryption", "flow", "sni", "alpn", "fp", "pbk", "sid", "spx",
            "path", "host", "serviceName", "mode", "headerType", "authority", "allowInsecure", "insecure"
        )
        val extra = params.filterKeys { it !in knownKeys }
        val warnings = mutableListOf<String>()

        val transport = parseTransportStrict(params["type"])
            ?: return ParseResult.Failure(
                "Unsupported transport '${params["type"]}'. Preserved without converting to TCP.",
                extra + mapOf("type" to params["type"].orEmpty())
            )
        val security = parseSecurityStrict(params["security"])
            ?: return ParseResult.Failure(
                "Unsupported security mode '${params["security"]}'. Refusing to downgrade security.",
                extra + mapOf("security" to params["security"].orEmpty())
            )

        val encryption = params["encryption"]?.takeIf { it.isNotBlank() } ?: "none"
        if (encryption != "none") {
            return ParseResult.Failure(
                "Unsupported VLESS encryption '$encryption'. Official Xray-core VLESS requires 'none'.",
                extra + mapOf("encryption" to encryption)
            )
        }

        if (security == SecurityType.REALITY && params["pbk"].isNullOrBlank()) {
            return ParseResult.Failure("VLESS REALITY link is missing public key (pbk).")
        }

        val flow = params["flow"]?.takeIf { it.isNotBlank() }
        if (flow != null && security == SecurityType.NONE) {
            warnings += "VLESS flow '$flow' is normally used with TLS or REALITY."
        }
        if (extra.isNotEmpty()) {
            warnings += "Preserved ${extra.size} extra parameter(s): ${extra.keys.sorted().joinToString(", ")}."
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
            encryption = encryption,
            flow = flow,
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
        ConfigValidator.validate(profile)?.let { return ParseResult.Failure(it, extra) }
        ParseResult.Success(profile)
    }.getOrElse { ParseResult.Failure("Failed to parse VLESS link: ${it.message}") }

    private fun parseVmess(raw: String, groupName: String, subscriptionId: String?): ParseResult = runCatching {
        val payload = raw.substringAfter("://").trim()
        val decoded = decodeBase64Flexible(payload)
            ?: return ParseResult.Failure("VMess payload is not valid Base64.")
        val obj = json.parseToJsonElement(decoded).jsonObject

        val host = obj["add"]?.jsonPrimitive?.contentOrNull?.removeSurrounding("[", "]")?.takeIf { it.isNotBlank() }
            ?: return ParseResult.Failure("VMess JSON is missing 'add' address.")
        val port = obj["port"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            ?: obj["port"]?.jsonPrimitive?.intOrNull
            ?: return ParseResult.Failure("VMess JSON has invalid port.")
        val uuid = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: return ParseResult.Failure("VMess JSON is missing 'id' UUID.")
        val name = obj["ps"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "$host:$port"

        val knownKeys = setOf(
            "v", "ps", "add", "port", "id", "aid", "scy", "net", "type", "host", "path",
            "tls", "sni", "alpn", "fp", "pbk", "sid", "spx", "insecure", "allowInsecure"
        )
        val extra = obj.entries
            .filter { it.key !in knownKeys }
            .associate { it.key to it.value.toString() }
        val warnings = mutableListOf<String>()

        val netRaw = obj["net"]?.jsonPrimitive?.contentOrNull
        val transport = parseTransportStrict(netRaw)
            ?: return ParseResult.Failure(
                "Unsupported VMess transport '$netRaw'. Preserved without converting to TCP.",
                extra + mapOf("net" to netRaw.orEmpty())
            )

        val tlsRaw = obj["tls"]?.jsonPrimitive?.contentOrNull?.lowercase()?.trim()
        val security = when (tlsRaw) {
            null, "", "none" -> SecurityType.NONE
            "tls" -> SecurityType.TLS
            "reality" -> SecurityType.REALITY
            else -> return ParseResult.Failure(
                "Unsupported VMess security '$tlsRaw'. Refusing to downgrade security.",
                extra + mapOf("tls" to tlsRaw)
            )
        }

        if (extra.isNotEmpty()) {
            warnings += "Preserved ${extra.size} extra VMess field(s): ${extra.keys.sorted().joinToString(", ")}."
        }

        val alpnList = when (val alpnEl = obj["alpn"]) {
            null -> emptyList()
            else -> runCatching { alpnEl.jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull } }
                .getOrElse {
                    alpnEl.jsonPrimitive.contentOrNull
                        ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
                }
        }

        val allowInsecure = obj["allowInsecure"]?.jsonPrimitive?.contentOrNull?.let { it == "1" || it.equals("true", true) }
            ?: obj["insecure"]?.jsonPrimitive?.contentOrNull?.let { it == "1" || it.equals("true", true) }
            ?: false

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
            alpn = alpnList,
            fingerprint = obj["fp"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            allowInsecure = allowInsecure,
            realityPublicKey = obj["pbk"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            realityShortId = obj["sid"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            realitySpiderX = obj["spx"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            wsPath = if (transport == TransportType.WEBSOCKET) obj["path"]?.jsonPrimitive?.contentOrNull else null,
            wsHost = if (transport == TransportType.WEBSOCKET) obj["host"]?.jsonPrimitive?.contentOrNull else null,
            grpcServiceName = if (transport == TransportType.GRPC) obj["path"]?.jsonPrimitive?.contentOrNull else null,
            grpcMode = if (transport == TransportType.GRPC) obj["type"]?.jsonPrimitive?.contentOrNull?.takeIf { it == "multi" } ?: "gun" else null,
            grpcAuthority = if (transport == TransportType.GRPC) obj["host"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } else null,
            httpUpgradePath = if (transport == TransportType.HTTP_UPGRADE) obj["path"]?.jsonPrimitive?.contentOrNull else null,
            httpUpgradeHost = if (transport == TransportType.HTTP_UPGRADE) obj["host"]?.jsonPrimitive?.contentOrNull else null,
            tcpHeaderType = if (transport == TransportType.TCP) obj["type"]?.jsonPrimitive?.contentOrNull else null,
            tcpHeaderHost = if (transport == TransportType.TCP) obj["host"]?.jsonPrimitive?.contentOrNull else null,
            tcpHeaderPath = if (transport == TransportType.TCP) obj["path"]?.jsonPrimitive?.contentOrNull else null,
            extraFields = extra,
            warnings = warnings
        )
        ConfigValidator.validate(profile)?.let { return ParseResult.Failure(it, extra) }
        ParseResult.Success(profile)
    }.getOrElse { ParseResult.Failure("Failed to parse VMess link: ${it.message}") }

    private fun parseTrojan(raw: String, groupName: String, subscriptionId: String?): ParseResult = runCatching {
        val (base, rawFragment) = splitFragment(raw)
        val uri = URI(base)
        val password = uri.rawUserInfo?.let(::percentDecode)?.takeIf { it.isNotBlank() }
            ?: return ParseResult.Failure("Trojan URI is missing password.")
        val host = uri.host?.removeSurrounding("[", "]")?.takeIf { it.isNotBlank() }
            ?: return ParseResult.Failure("Trojan URI is missing server address.")
        val port = uri.port.takeIf { it in 1..65535 }
            ?: return ParseResult.Failure("Trojan URI has invalid or missing port.")
        val params = parseQueryParams(uri.rawQuery)
        val name = percentDecode(rawFragment).ifBlank { "$host:$port" }

        val knownKeys = setOf("type", "security", "sni", "alpn", "fp", "pbk", "sid", "spx", "path", "host", "serviceName", "mode", "authority", "allowInsecure", "insecure", "headerType", "flow")
        val extra = params.filterKeys { it !in knownKeys }
        val warnings = mutableListOf<String>()

        val transport = parseTransportStrict(params["type"])
            ?: return ParseResult.Failure(
                "Unsupported Trojan transport '${params["type"]}'. Preserved without converting to TCP.",
                extra + mapOf("type" to params["type"].orEmpty())
            )
        val security = parseSecurityStrict(params["security"] ?: "tls")
            ?: return ParseResult.Failure(
                "Unsupported Trojan security '${params["security"]}'. Refusing to downgrade security.",
                extra + mapOf("security" to params["security"].orEmpty())
            )

        if (extra.isNotEmpty()) {
            warnings += "Preserved ${extra.size} extra parameter(s): ${extra.keys.sorted().joinToString(", ")}."
        }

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
            realitySpiderX = params["spx"]?.takeIf { it.isNotBlank() },
            wsPath = if (transport == TransportType.WEBSOCKET) params["path"] else null,
            wsHost = if (transport == TransportType.WEBSOCKET) params["host"] else null,
            grpcServiceName = if (transport == TransportType.GRPC) params["serviceName"] else null,
            grpcMode = if (transport == TransportType.GRPC) params["mode"] ?: "gun" else null,
            grpcAuthority = if (transport == TransportType.GRPC) params["authority"]?.takeIf { it.isNotBlank() } else null,
            httpUpgradePath = if (transport == TransportType.HTTP_UPGRADE) params["path"] else null,
            httpUpgradeHost = if (transport == TransportType.HTTP_UPGRADE) params["host"] else null,
            extraFields = extra,
            warnings = warnings
        )
        ConfigValidator.validate(profile)?.let { return ParseResult.Failure(it, extra) }
        ParseResult.Success(profile)
    }.getOrElse { ParseResult.Failure("Failed to parse Trojan link: ${it.message}") }

    private fun parseShadowsocks(raw: String, groupName: String, subscriptionId: String?): ParseResult = runCatching {
        val (base, rawFragment) = splitFragment(raw)
        val withoutScheme = base.substringAfter("://")
        val name = percentDecode(rawFragment)
        val queryString = withoutScheme.substringAfter("?", "")
        val mainPart = withoutScheme.substringBefore("?")
        val params = parseQueryParams(queryString)

        val method: String
        val password: String
        val host: String
        val port: Int

        if (mainPart.contains("@")) {
            val userInfoRaw = mainPart.substringBefore("@")
            val hostPort = mainPart.substringAfter("@")
            val decodedUser = if (userInfoRaw.contains(":")) {
                percentDecode(userInfoRaw)
            } else {
                decodeBase64Flexible(percentDecode(userInfoRaw))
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

        if (!params["plugin"].isNullOrBlank()) {
            return ParseResult.Failure(
                "Shadowsocks SIP003 plugin '${params["plugin"]}' is not natively supported by Xray-core without external plugin binary. Preserved safely.",
                params
            )
        }

        val finalName = name.ifBlank { "$host:$port" }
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
            extraFields = params
        )
        ConfigValidator.validate(profile)?.let { return ParseResult.Failure(it, params) }
        ParseResult.Success(profile)
    }.getOrElse { ParseResult.Failure("Failed to parse Shadowsocks link: ${it.message}") }

    private fun parseSocks(raw: String, groupName: String, subscriptionId: String?): ParseResult = runCatching {
        val (base, rawFragment) = splitFragment(raw)
        val uri = URI(base)
        val host = uri.host?.removeSurrounding("[", "]")?.takeIf { it.isNotBlank() }
            ?: return ParseResult.Failure("SOCKS URI is missing host.")
        val port = uri.port.takeIf { it in 1..65535 } ?: return ParseResult.Failure("SOCKS URI has invalid port.")
        var username: String? = null
        var password: String? = null
        uri.rawUserInfo?.takeIf { it.isNotBlank() }?.let { rawInfo ->
            val decoded = if (rawInfo.contains(":")) percentDecode(rawInfo) else decodeBase64Flexible(rawInfo) ?: percentDecode(rawInfo)
            if (decoded.contains(":")) {
                username = decoded.substringBefore(":")
                password = decoded.substringAfter(":")
            } else {
                username = decoded
            }
        }
        val name = percentDecode(rawFragment).ifBlank { "$host:$port" }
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
        val (base, rawFragment) = splitFragment(raw)
        val uri = URI(base)
        val hasPathOrSub = !uri.rawPath.isNullOrBlank() && uri.rawPath != "/"
        if (hasPathOrSub && uri.port == -1 && uri.rawUserInfo.isNullOrBlank()) {
            return ParseResult.Failure(
                "This URL looks like a subscription link rather than an HTTP proxy. Add it in the Subscriptions screen."
            )
        }
        val host = uri.host?.removeSurrounding("[", "]")?.takeIf { it.isNotBlank() }
            ?: return ParseResult.Failure("HTTP proxy URI is missing host.")
        val port = uri.port.takeIf { it in 1..65535 }
            ?: if (uri.scheme.equals("https", true)) 443 else 80
        var username: String? = null
        var password: String? = null
        uri.rawUserInfo?.takeIf { it.isNotBlank() }?.let { rawInfo ->
            val decoded = percentDecode(rawInfo)
            username = decoded.substringBefore(":")
            password = if (decoded.contains(":")) decoded.substringAfter(":") else null
        }
        val name = percentDecode(rawFragment).ifBlank { "$host:$port" }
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

        if (protocolStr !in knownXrayOutboundProtocols) {
            return ParseResult.Failure(
                "Unsupported Xray outbound protocol '$protocolStr'. Refusing to import or alter it.",
                mapOf("outboundProtocol" to protocolStr)
            )
        }

        val remarks = root["remarks"]?.jsonPrimitive?.contentOrNull
            ?: primary["tag"]?.jsonPrimitive?.contentOrNull
            ?: "Xray JSON Config"

        val (address, port) = extractAddressPort(primary)
        val extra = mutableMapOf("outboundProtocol" to protocolStr)
        val warnings = mutableListOf<String>()
        if (root.containsKey("routing") && raw.contains("geoip:") || raw.contains("geosite:")) {
            warnings += "Raw JSON references geoip:/geosite: databases; ensure geoip.dat/geosite.dat exist in xray-assets/."
        }
        val profile = ServerProfile(
            id = UUID.randomUUID().toString(),
            name = remarks,
            protocol = Protocol.RAW_JSON,
            address = address.removeSurrounding("[", "]"),
            port = port,
            countryCode = Formatters.inferCountryCodeFromName(remarks),
            groupName = groupName,
            subscriptionId = subscriptionId,
            rawJson = raw,
            extraFields = extra,
            warnings = warnings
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

    private fun parseTransportStrict(rawType: String?): TransportType? {
        return when (rawType?.lowercase()?.trim()?.ifBlank { "tcp" }) {
            null, "tcp", "raw" -> TransportType.TCP
            "ws", "websocket" -> TransportType.WEBSOCKET
            "grpc" -> TransportType.GRPC
            "httpupgrade" -> TransportType.HTTP_UPGRADE
            else -> null
        }
    }

    private fun parseSecurityStrict(rawSecurity: String?): SecurityType? {
        return when (rawSecurity?.lowercase()?.trim()?.ifBlank { "none" }) {
            null, "none" -> SecurityType.NONE
            "tls" -> SecurityType.TLS
            "reality" -> SecurityType.REALITY
            else -> null
        }
    }

    private fun splitFragment(raw: String): Pair<String, String> {
        val idx = raw.indexOf('#')
        return if (idx >= 0) raw.substring(0, idx) to raw.substring(idx + 1)
        else raw to ""
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        return rawQuery.split("&")
            .mapNotNull { pair ->
                if (pair.isBlank()) return@mapNotNull null
                val idx = pair.indexOf('=')
                if (idx == -1) percentDecode(pair) to ""
                else percentDecode(pair.substring(0, idx)) to percentDecode(pair.substring(idx + 1))
            }
            .toMap()
    }

    /**
     * Strict RFC 3986 percent-decoding that does NOT turn literal '+' characters into spaces.
     */
    fun percentDecode(value: String): String {
        if (value.isEmpty() || !value.contains('%')) return value
        val out = ByteArrayOutputStream(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '%' && i + 2 < value.length) {
                val hex = value.substring(i + 1, i + 3)
                val byteVal = hex.toIntOrNull(16)
                if (byteVal != null) {
                    out.write(byteVal)
                    i += 3
                    continue
                }
            }
            out.write(ch.toString().toByteArray(StandardCharsets.UTF_8))
            i++
        }
        return String(out.toByteArray(), StandardCharsets.UTF_8)
    }

    private fun splitHostPort(hostPort: String): Pair<String, Int>? {
        return if (hostPort.startsWith("[")) {
            val closeBracket = hostPort.indexOf(']')
            if (closeBracket <= 1) return null
            val host = hostPort.substring(1, closeBracket)
            val portStr = hostPort.substring(closeBracket + 1)
            if (!portStr.startsWith(":")) return null
            val port = portStr.substring(1).toIntOrNull() ?: return null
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
        val cleaned = input.removePrefix("\uFEFF").trim().replace("\n", "").replace("\r", "").replace(" ", "")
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
