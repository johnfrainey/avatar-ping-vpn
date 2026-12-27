package com.avatarping.core.model

import kotlinx.serialization.Serializable

enum class Protocol(val displayName: String, val scheme: String) {
    VLESS("VLESS", "vless"),
    VMESS("VMess", "vmess"),
    TROJAN("Trojan", "trojan"),
    SHADOWSOCKS("Shadowsocks", "ss"),
    SOCKS("SOCKS", "socks"),
    HTTP("HTTP", "http"),
    RAW_JSON("Xray JSON", "json")
}

enum class TransportType(val network: String, val displayName: String) {
    TCP("tcp", "TCP"),
    WEBSOCKET("ws", "WebSocket"),
    GRPC("grpc", "gRPC"),
    HTTP_UPGRADE("httpupgrade", "HTTPUpgrade")
}

enum class SecurityType(val value: String, val displayName: String) {
    NONE("none", "None"),
    TLS("tls", "TLS"),
    REALITY("reality", "REALITY")
}

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    DISCONNECTING,
    ERROR
}

enum class AppLanguage(val tag: String, val isRtl: Boolean) {
    PERSIAN("fa", true),
    ENGLISH("en", false)
}

enum class ServerSortMode {
    PING,
    NAME,
    FAVORITES_FIRST
}

enum class RoutingMode {
    GLOBAL,
    BYPASS_SELECTED,
    ONLY_SELECTED
}

@Serializable
data class FragmentConfig(
    val packets: String = "tlshello",
    val length: String = "100-200",
    val interval: String = "10-20"
)

@Serializable
data class ServerProfile(
    val id: String,
    val name: String,
    val protocol: Protocol,
    val address: String,
    val port: Int,
    val countryCode: String? = null,
    val groupName: String = "Default",
    val subscriptionId: String? = null,
    val isFavorite: Boolean = false,
    val latencyMs: Int? = null,
    val lastTestedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    // Sensitive connection fields — encrypted at rest by Android Keystore before DB storage.
    val uuid: String? = null,
    val password: String? = null,
    val username: String? = null,
    val encryption: String? = null,
    val method: String? = null,
    val flow: String? = null,
    val alterId: Int = 0,
    val security: SecurityType = SecurityType.NONE,
    val transport: TransportType = TransportType.TCP,
    val sni: String? = null,
    val alpn: List<String> = emptyList(),
    val fingerprint: String? = null,
    val allowInsecure: Boolean = false,
    val realityPublicKey: String? = null,
    val realityShortId: String? = null,
    val realitySpiderX: String? = null,
    val wsPath: String? = null,
    val wsHost: String? = null,
    val grpcServiceName: String? = null,
    val grpcMode: String? = null,
    val grpcAuthority: String? = null,
    val httpUpgradePath: String? = null,
    val httpUpgradeHost: String? = null,
    val tcpHeaderType: String? = null,
    val tcpHeaderHost: String? = null,
    val tcpHeaderPath: String? = null,
    val fragment: FragmentConfig? = null,
    val rawJson: String? = null,
    val extraFields: Map<String, String> = emptyMap(),
    val warnings: List<String> = emptyList()
)

@Serializable
data class Subscription(
    val id: String,
    val name: String,
    val url: String,
    val autoUpdateEnabled: Boolean = true,
    val updateIntervalHours: Int = 12,
    val lastUpdatedAt: Long? = null,
    val serverCount: Int = 0,
    val lastError: String? = null,
    val isExpired: Boolean = false,
    val uploadBytesUsed: Long? = null,
    val downloadBytesUsed: Long? = null,
    val totalBytesLimit: Long? = null,
    val expireTimestampSec: Long? = null
)

data class TrafficSnapshot(
    val uploadBytesPerSec: Long = 0L,
    val downloadBytesPerSec: Long = 0L,
    val sessionUploadedBytes: Long = 0L,
    val sessionDownloadedBytes: Long = 0L,
    val sessionDurationSec: Long = 0L
) {
    val sessionTotalBytes: Long
        get() = sessionUploadedBytes + sessionDownloadedBytes
}

data class TrafficRecord(
    val id: Long = 0L,
    val timestamp: Long,
    val serverId: String?,
    val serverName: String,
    val uploadedBytes: Long,
    val downloadedBytes: Long,
    val durationSec: Long
)

data class LogEntry(
    val id: Long = 0L,
    val timestamp: Long,
    val level: LogLevel,
    val source: String,
    val message: String
)

enum class LogLevel {
    DEBUG,
    INFO,
    WARN,
    ERROR
}

data class AppSettings(
    val language: AppLanguage = AppLanguage.PERSIAN,
    val darkTheme: Boolean = true,
    val autoConnect: Boolean = false,
    val autoReconnect: Boolean = true,
    val startOnBoot: Boolean = false,
    val primaryDns: String = "1.1.1.1",
    val secondaryDns: String = "8.8.8.8",
    val enableIpv6: Boolean = false,
    val enableSniffing: Boolean = true,
    val enableFragmentation: Boolean = false,
    val routingMode: RoutingMode = RoutingMode.GLOBAL,
    val selectedAppPackages: Set<String> = emptySet(),
    val connectivityTestUrl: String = "https://www.gstatic.com/generate_204",
    val socksPort: Int = 10808,
    val httpPort: Int = 10809,
    val mtu: Int = 1500,
    val killSwitchEnabled: Boolean = false,
    val selectedServerId: String? = null
)

sealed class VpnError(val persianMessage: String, val englishMessage: String) {
    data object NoServerSelected : VpnError(
        persianMessage = "هیچ سروری انتخاب نشده است. ابتدا یک پیکربندی را انتخاب کنید.",
        englishMessage = "No server selected. Please choose a configuration first."
    )
    data object PermissionDenied : VpnError(
        persianMessage = "مجوز سرویس VPN توسط کاربر تأیید نشد.",
        englishMessage = "VPN permission was denied by the user."
    )
    data object NativeLibraryMissing : VpnError(
        persianMessage = "کتابخانه بومی هسته Xray یا تونل TUN یافت نشد. نسخه APK را بررسی کنید.",
        englishMessage = "Native Xray-core or TUN tunnel library is missing from this APK build."
    )
    data class ConfigInvalid(val detail: String) : VpnError(
        persianMessage = "پیکربندی نامعتبر است: $detail",
        englishMessage = "Invalid configuration: $detail"
    )
    data class EngineStartFailed(val detail: String) : VpnError(
        persianMessage = "راه‌اندازی هسته Xray ناموفق بود: $detail",
        englishMessage = "Failed to start Xray-core: $detail"
    )
    data object TunEstablishFailed : VpnError(
        persianMessage = "ایجاد رابط شبکه TUN ناموفق بود.",
        englishMessage = "Failed to establish Android TUN interface."
    )
    data class ConnectivityCheckFailed(val detail: String) : VpnError(
        persianMessage = "تست اتصال واقعی از طریق سرور ناموفق بود: $detail",
        englishMessage = "Real connectivity probe through server failed: $detail"
    )
    data class Unknown(val detail: String) : VpnError(
        persianMessage = "خطای غیرمنتظره رخ داد: $detail",
        englishMessage = "Unexpected error occurred: $detail"
    )
}
