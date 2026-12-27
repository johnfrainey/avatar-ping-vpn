package com.avatarping.config

import com.avatarping.core.model.AppSettings
import com.avatarping.core.model.Protocol
import com.avatarping.core.model.SecurityType
import com.avatarping.core.model.ServerProfile
import com.avatarping.core.model.TransportType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Generates real Xray-core configuration JSON matching the official Xray schema.
 * Supports VLESS, VMess, Trojan, Shadowsocks, SOCKS, HTTP, TCP/WS/gRPC/HTTPUpgrade,
 * TLS, REALITY, XTLS Vision, DNS routing, sniffing, stats counters, and optional fragment dialer.
 */
object XrayJsonBuilder {
    private val prettyJson = Json { prettyPrint = true }

    fun buildClientConfig(
        profile: ServerProfile,
        settings: AppSettings,
        includeLocalInbounds: Boolean = true
    ): String {
        if (profile.protocol == Protocol.RAW_JSON && !profile.rawJson.isNullOrBlank()) {
            return profile.rawJson!!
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
                    add(buildJsonObject {
                        put("type", "field")
                        putJsonArray("ip") {
                            add(JsonPrimitive("geoip:private"))
                        }
                        put("outboundTag", "direct")
                    })
                }
            }
        }
        return prettyJson.encodeToString(JsonObject.serializer(), root)
    }

    private fun buildInbounds(settings: AppSettings): JsonArray = buildJsonArray {
        add(buildJsonObject {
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
        })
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
