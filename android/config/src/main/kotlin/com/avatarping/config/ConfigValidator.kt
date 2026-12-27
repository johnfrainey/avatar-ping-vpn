package com.avatarping.config

import com.avatarping.core.model.Protocol
import com.avatarping.core.model.SecurityType
import com.avatarping.core.model.ServerProfile

object ConfigValidator {
    private val supportedSsMethods = setOf(
        "aes-128-gcm", "aes-256-gcm", "chacha20-ietf-poly1305",
        "2022-blake3-aes-128-gcm", "2022-blake3-aes-256-gcm",
        "2022-blake3-chacha20-poly1305", "xchacha20-ietf-poly1305", "none", "plain"
    )

    private val supportedVmessCiphers = setOf(
        "auto", "aes-128-gcm", "chacha20-poly1305", "none", "zero"
    )

    private val supportedVlessFlows = setOf(
        "xtls-rprx-vision", "xtls-rprx-vision-udp443"
    )

    fun validate(profile: ServerProfile): String? {
        if (profile.protocol == Protocol.RAW_JSON) {
            return if (profile.rawJson.isNullOrBlank()) "Raw Xray JSON content is empty." else null
        }
        if (profile.address.isBlank()) return "Server address cannot be empty."
        if (profile.port !in 1..65535) return "Port must be between 1 and 65535."

        when (profile.protocol) {
            Protocol.VLESS -> {
                if (profile.uuid.isNullOrBlank()) return "VLESS requires a UUID."
                if (!profile.flow.isNullOrBlank() && profile.flow !in supportedVlessFlows) {
                    return "Unsupported VLESS flow '${profile.flow}'."
                }
            }
            Protocol.VMESS -> {
                if (profile.uuid.isNullOrBlank()) return "VMess requires a UUID."
                val cipher = profile.encryption?.lowercase() ?: "auto"
                if (cipher !in supportedVmessCiphers) {
                    return "Unsupported VMess security cipher '$cipher'."
                }
            }
            Protocol.TROJAN -> {
                if (profile.password.isNullOrBlank()) return "Trojan requires a password."
            }
            Protocol.SHADOWSOCKS -> {
                val method = profile.method?.lowercase()
                    ?: return "Shadowsocks requires an encryption method."
                if (method !in supportedSsMethods) {
                    return "Unsupported Shadowsocks method '$method'."
                }
                if (profile.password.isNullOrBlank()) return "Shadowsocks requires a password."
            }
            Protocol.SOCKS, Protocol.HTTP, Protocol.RAW_JSON -> Unit
        }

        if (profile.security == SecurityType.REALITY && profile.realityPublicKey.isNullOrBlank()) {
            return "REALITY security requires a public key (pbk)."
        }

        return null
    }
}
