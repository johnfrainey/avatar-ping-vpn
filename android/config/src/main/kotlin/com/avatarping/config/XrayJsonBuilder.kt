package com.avatarping.config

import com.avatarping.core.model.AppSettings
import com.avatarping.core.model.Protocol
import com.avatarping.core.model.SecurityType
import com.avatarping.core.model.ServerProfile
import com.avatarping.core.model.TransportType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

data class BuiltXrayConfig(
    val configJson: String,
    val primaryOutboundTag: String,
    val socksPort: Int
)

/**
 * Generates real Xray-core configuration JSON matching the official Xray schema.
 *
 * Key guarantees:
 * - Uses explicit private RFC1918/loopback/link-local CIDRs instead of `geoip:private`
 *   so Xray-core never crashes when `geoip.dat` is absent from app assets.
 * - Normalizes imported `RAW_JSON` profiles to ensure `stats`, `policy.system`, and a local
 *   UDP-enabled SOCKS5 inbound matching `hev-socks5-tunnel` are present when connecting.
 */
object XrayJsonBuilder {
    private val prettyJson = Json { prettyPrint = true; ignoreUnknownKeys = true }

    private val privateCidrs = listOf(
        "127.0.0.0/8",
        "10.0.0.0/8",
        "172.16.0.0/12",
        "192.168.0.0/16",
        "169.254.0.0/16",
        "::1/128",
        "fc00::/7",
        "fe80::/10"
    )

    fun buildClientConfig(
        profile: ServerProfile,
        settings: AppSettings,
        includeLocalInbounds: Boolean = true
    ): String = buildClientConfigWithMeta(profile, settings, includeLocalInbounds).configJson

    fun buildClientConfigWithMeta(
        profile: ServerProfile,
        settings: AppSettings,
        includeLocalInbounds: Boolean = true
    ): BuiltXrayConfig {
        if (profile.protocol == Protocol.RAW_JSON && !profile.rawJson.isNullOrBlank()) {
            return normalizeRawJson(profile.rawJson!!, settings, includeLocalInbounds)
        }

        val root = buildJsonObject {
            putJsonObject("log") {
                put("loglevel", "warning")
            }
            putJsonObject("stats") {}
            putJsonObject("policy") {
                putJsonObject("system") {
                    put("statsOutboundUplink", true)
                    put("statsOutboundDownlink", true)
                }
            }
            putJsonObject("dns") {
                putJsonArray("servers") {
                    add(JsonPrimitive(settings.primaryDns.ifBlank { "1.1.1.1" }))
                    add(JsonPrimitive(settings.secondaryDns.ifBlank { "8.8.8.8" }))
                }
                put("queryStrategy", if (settings.enableIpv6) "UseIP" else "UseIPv4")
            }
            if (includeLocalInbounds) {
                put("inbounds", buildInbounds(settings))
            } else {
                putJsonArray("inbounds") {}
            }
            putJsonArray("outbounds") {
                add(buildProxyOutbound(profile, settings))
                add(buildJsonObject {
                    put("tag", "direct")
                    put("protocol", "freedom")
                    putJsonObject("settings") {}
                })
                add(buildJsonObject {
                    put("tag", "block")
                    put("protocol", "blackhole")
                    putJsonObject("settings") {}
                })
                add(buildJsonObject {
                    put("tag", "dns-out")
                    put("protocol", "dns")
                })
                if (settings.enableFragmentation && profile.fragment != null) {
                    add(buildJsonObject {
                        put("tag", "fragment")
                        put("protocol", "freedom")
                        putJsonObject("settings") {
                            putJsonObject("fragment") {
                                put("packets", profile.fragment!!.packets)
                                put("length", profile.fragment!!.length)
                                put("interval", profile.fragment!!.interval)
                            }
                        }
                    })
                }
            }
            putJsonObject("routing") {
                put("domainStrategy", "IPIfNonMatch")
                putJsonArray("rules") {
                    if (includeLocalInbounds) {
                        add(buildJsonObject {
                            put("type", "field")
                            putJsonArray("inboundTag") {
                                add(JsonPrimitive("socks-in"))
                            }
                            put("port", "53")
                            put("outboundTag", "dns-out")
                        })
                    }
                    add(buildJsonObject {
                        put("type", "field")
                        putJsonArray("ip") {
                            privateCidrs.forEach { add(JsonPrimitive(it)) }
                        }
                        put("outboundTag", "direct")
                    })
                }
            }
        }
        return BuiltXrayConfig(
            configJson = prettyJson.encodeToString(JsonObject.serializer(), root),
            primaryOutboundTag = "proxy",
            socksPort = settings.socksPort
        )
    }

    private fun normalizeRawJson(
        rawJson: String,
        settings: AppSettings,
        includeLocalInbounds: Boolean
    ): BuiltXrayConfig {
        val parsed = runCatching { prettyJson.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return BuiltXrayConfig(rawJson, "proxy", settings.socksPort)

        val mutable = parsed.toMutableMap()

        // Ensure stats and outbound traffic policy are always enabled.
        if (!mutable.containsKey("stats")) {
            mutable["stats"] = buildJsonObject {}
        }
        val policyObj = mutable["policy"]?.let { runCatching { it.jsonObject.toMutableMap() }.getOrNull() }
            ?: mutableMapOf()
        val systemObj = policyObj["system"]?.let { runCatching { it.jsonObject.toMutableMap() }.getOrNull() }
            ?: mutableMapOf()
        systemObj["statsOutboundUplink"] = JsonPrimitive(true)
        systemObj["statsOutboundDownlink"] = JsonPrimitive(true)
        policyObj["system"] = JsonObject(systemObj)
        mutable["policy"] = JsonObject(policyObj)

        val primaryOutboundTag = parsed["outbounds"]
            ?.let { runCatching { it.jsonArray.firstOrNull()?.jsonObject }.getOrNull() }
            ?.get("tag")
            ?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
            ?: "proxy"

        val finalSocksPort = if (includeLocalInbounds) {
            val existingInbounds = parsed["inbounds"]
                ?.let { runCatching { it.jsonArray.toMutableList() }.getOrNull() }
                ?: mutableListOf<JsonElement>()
            val existingSocks = existingInbounds.firstOrNull { el ->
                runCatching { el.jsonObject["protocol"]?.jsonPrimitive?.contentOrNull?.equals("socks", true) == true }
                    .getOrDefault(false)
            }?.jsonObject
            val existingPort = existingSocks?.get("port")?.let { runCatching { it.jsonPrimitive.intOrNull }.getOrNull() }

            if (existingSocks != null && existingPort != null && existingPort in 1..65535) {
                existingPort
            } else {
                existingInbounds.add(0, buildSocksInbound(settings))
                mutable["inbounds"] = JsonArray(existingInbounds)
                settings.socksPort
            }
        } else {
            mutable["inbounds"] = buildJsonArray {}
            settings.socksPort
        }

        return BuiltXrayConfig(
            configJson = prettyJson.encodeToString(JsonObject.serializer(), JsonObject(mutable)),
            primaryOutboundTag = primaryOutboundTag,
            socksPort = finalSocksPort
        )
    }

    private fun buildSocksInbound(settings: AppSettings): JsonObject = buildJsonObject {
        put("tag", "socks-in")
        put("listen", "127.0.0.1")
        put("port", settings.socksPort)
        put("protocol", "socks")
        putJsonObject("settings") {
            put("auth", "noauth")
            put("udp", true)
        }
        if (settings.enableSniffing) {
            putJsonObject("sniffing") {
                put("enabled", true)
                putJsonArray("destOverride") {
                    add(JsonPrimitive("http"))
                    add(JsonPrimitive("tls"))
                    add(JsonPrimitive("quic"))
                }
                put("routeOnly", false)
            }
        }
    }

    private fun buildInbounds(settings: AppSettings): JsonArray = buildJsonArray {
        add(buildSocksInbound(settings))
        add(buildJsonObject {
            put("tag", "http-in")
            put("listen", "127.0.0.1")
            put("port", settings.httpPort)
            put("protocol", "http")
            putJsonObject("settings") {}
        })
    }

    private fun buildProxyOutbound(profile: ServerProfile, settings: AppSettings): JsonObject = buildJsonObject {
        put("tag", "proxy")
        put("protocol", when (profile.protocol) {
            Protocol.VLESS -> "vless"
            Protocol.VMESS -> "vmess"
            Protocol.TROJAN -> "trojan"
            Protocol.SHADOWSOCKS -> "shadowsocks"
            Protocol.SOCKS -> "socks"
            Protocol.HTTP -> "http"
            Protocol.RAW_JSON -> "freedom"
        })
        put("settings", buildOutboundSettings(profile))
        put("streamSettings", buildStreamSettings(profile, settings))
    }

    private fun buildOutboundSettings(profile: ServerProfile): JsonObject = when (profile.protocol) {
        Protocol.VLESS -> buildJsonObject {
            putJsonArray("vnext") {
                add(buildJsonObject {
                    put("address", profile.address)
                    put("port", profile.port)
                    putJsonArray("users") {
                        add(buildJsonObject {
                            put("id", profile.uuid.orEmpty())
                            put("encryption", profile.encryption ?: "none")
                            if (!profile.flow.isNullOrBlank()) {
                                put("flow", profile.flow)
                            }
                        })
                    }
                })
            }
        }
        Protocol.VMESS -> buildJsonObject {
            putJsonArray("vnext") {
                add(buildJsonObject {
                    put("address", profile.address)
                    put("port", profile.port)
                    putJsonArray("users") {
                        add(buildJsonObject {
                            put("id", profile.uuid.orEmpty())
                            put("alterId", profile.alterId)
                            put("security", profile.encryption ?: "auto")
                        })
                    }
                })
            }
        }
        Protocol.TROJAN -> buildJsonObject {
            putJsonArray("servers") {
                add(buildJsonObject {
                    put("address", profile.address)
                    put("port", profile.port)
                    put("password", profile.password.orEmpty())
                    if (!profile.flow.isNullOrBlank()) {
                        put("flow", profile.flow)
                    }
                })
            }
        }
        Protocol.SHADOWSOCKS -> buildJsonObject {
            putJsonArray("servers") {
                add(buildJsonObject {
                    put("address", profile.address)
                    put("port", profile.port)
                    put("method", profile.method ?: "aes-256-gcm")
                    put("password", profile.password.orEmpty())
                })
            }
        }
        Protocol.SOCKS, Protocol.HTTP -> buildJsonObject {
            putJsonArray("servers") {
                add(buildJsonObject {
                    put("address", profile.address)
                    put("port", profile.port)
                    if (!profile.username.isNullOrBlank()) {
                        putJsonArray("users") {
                            add(buildJsonObject {
                                put("user", profile.username)
                                put("pass", profile.password.orEmpty())
                            })
                        }
                    }
                })
            }
        }
        Protocol.RAW_JSON -> buildJsonObject {}
    }

    private fun buildStreamSettings(profile: ServerProfile, settings: AppSettings): JsonObject = buildJsonObject {
        put("network", profile.transport.network)
        put("security", profile.security.value)

        if (profile.security == SecurityType.TLS) {
            putJsonObject("tlsSettings") {
                put("allowInsecure", profile.allowInsecure)
                if (!profile.sni.isNullOrBlank()) {
                    put("serverName", profile.sni)
                }
                if (profile.alpn.isNotEmpty()) {
                    putJsonArray("alpn") {
                        profile.alpn.forEach { add(JsonPrimitive(it)) }
                    }
                }
                if (!profile.fingerprint.isNullOrBlank()) {
                    put("fingerprint", profile.fingerprint)
                }
            }
        }

        if (profile.security == SecurityType.REALITY) {
            putJsonObject("realitySettings") {
                put("show", false)
                put("fingerprint", profile.fingerprint ?: "chrome")
                if (!profile.sni.isNullOrBlank()) put("serverName", profile.sni)
                put("publicKey", profile.realityPublicKey.orEmpty())
                put("shortId", profile.realityShortId.orEmpty())
                put("spiderX", profile.realitySpiderX ?: "/")
            }
        }

        when (profile.transport) {
            TransportType.TCP -> {
                if (profile.tcpHeaderType == "http") {
                    putJsonObject("tcpSettings") {
                        putJsonObject("header") {
                            put("type", "http")
                            putJsonObject("request") {
                                putJsonArray("path") {
                                    add(JsonPrimitive(profile.tcpHeaderPath ?: "/"))
                                }
                                if (!profile.tcpHeaderHost.isNullOrBlank()) {
                                    putJsonObject("headers") {
                                        putJsonArray("Host") {
                                            add(JsonPrimitive(profile.tcpHeaderHost))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            TransportType.WEBSOCKET -> {
                putJsonObject("wsSettings") {
                    put("path", profile.wsPath ?: "/")
                    if (!profile.wsHost.isNullOrBlank()) {
                        putJsonObject("headers") {
                            put("Host", profile.wsHost)
                        }
                    }
                }
            }
            TransportType.GRPC -> {
                putJsonObject("grpcSettings") {
                    put("serviceName", profile.grpcServiceName.orEmpty())
                    put("multiMode", profile.grpcMode == "multi")
                    if (!profile.grpcAuthority.isNullOrBlank()) {
                        put("authority", profile.grpcAuthority)
                    }
                }
            }
            TransportType.HTTP_UPGRADE -> {
                putJsonObject("httpupgradeSettings") {
                    put("path", profile.httpUpgradePath ?: "/")
                    if (!profile.httpUpgradeHost.isNullOrBlank()) {
                        put("host", profile.httpUpgradeHost)
                    }
                }
            }
        }

        if (settings.enableFragmentation && profile.fragment != null) {
            putJsonObject("sockopt") {
                put("dialerProxy", "fragment")
            }
        }
    }
}
