package com.avatarping.config

import com.avatarping.core.model.AppSettings
import com.avatarping.core.model.Protocol
import com.avatarping.core.model.SecurityType
import com.avatarping.core.model.TransportType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ConfigParserTest {
    @Test
    fun parsesVlessRealityVisionLink() {
        val uri = "vless://11111111-2222-3333-4444-555555555555@de.example.com:443" +
            "?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.cloudflare.com" +
            "&fp=chrome&pbk=TEST_PUBLIC_KEY_123&sid=ab12&type=tcp#Germany%20Reality"
        val result = ConfigParser.parse(uri)
        assertTrue(result is ParseResult.Success)
        val p = (result as ParseResult.Success).profile
        assertEquals(Protocol.VLESS, p.protocol)
        assertEquals("de.example.com", p.address)
        assertEquals(443, p.port)
        assertEquals("xtls-rprx-vision", p.flow)
        assertEquals(SecurityType.REALITY, p.security)
        assertEquals("TEST_PUBLIC_KEY_123", p.realityPublicKey)
        assertEquals("ab12", p.realityShortId)
        assertEquals("DE", p.countryCode)
        assertEquals("Germany Reality", p.name)
    }

    @Test
    fun parsesVmessBase64Link() {
        val vmessJson = """{"v":"2","ps":"Netherlands WS","add":"nl.example.com","port":"443","id":"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee","aid":"0","scy":"auto","net":"ws","type":"none","host":"cdn.example.com","path":"/ws","tls":"tls","sni":"nl.example.com"}"""
        val b64 = Base64.getEncoder().encodeToString(vmessJson.toByteArray())
        val result = ConfigParser.parse("vmess://$b64")
        assertTrue(result is ParseResult.Success)
        val p = (result as ParseResult.Success).profile
        assertEquals(Protocol.VMESS, p.protocol)
        assertEquals(TransportType.WEBSOCKET, p.transport)
        assertEquals(SecurityType.TLS, p.security)
        assertEquals("/ws", p.wsPath)
        assertEquals("cdn.example.com", p.wsHost)
        assertEquals("NL", p.countryCode)
    }

    @Test
    fun parsesTrojanGrpcLinkWithAuthority() {
        val uri = "trojan://secretpass@tr.example.com:8443?type=grpc&security=tls&sni=tr.example.com&serviceName=grpcSvc&authority=grpc.example.com#Turkey"
        val result = ConfigParser.parse(uri)
        assertTrue(result is ParseResult.Success)
        val p = (result as ParseResult.Success).profile
        assertEquals(Protocol.TROJAN, p.protocol)
        assertEquals(TransportType.GRPC, p.transport)
        assertEquals("grpcSvc", p.grpcServiceName)
        assertEquals("grpc.example.com", p.grpcAuthority)
        assertEquals("TR", p.countryCode)

        val built = XrayJsonBuilder.buildClientConfig(p, AppSettings())
        assertTrue(built.contains("\"authority\": \"grpc.example.com\""))
    }

    @Test
    fun parsesShadowsocksSip002Link() {
        val userInfo = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("aes-256-gcm:my-secret-pw".toByteArray())
        val uri = "ss://$userInfo@fi.example.com:8388#Finland%20SS"
        val result = ConfigParser.parse(uri)
        assertTrue(result is ParseResult.Success)
        val p = (result as ParseResult.Success).profile
        assertEquals(Protocol.SHADOWSOCKS, p.protocol)
        assertEquals("aes-256-gcm", p.method)
        assertEquals("my-secret-pw", p.password)
        assertEquals(8388, p.port)
        assertEquals("FI", p.countryCode)
    }

    @Test
    fun validatesAndBuildsXrayJsonWithoutGeoipDependency() {
        val uri = "vless://11111111-2222-3333-4444-555555555555@node.example.com:443?security=tls&type=httpupgrade&path=/up&host=node.example.com#Node"
        val p = (ConfigParser.parse(uri) as ParseResult.Success).profile
        val built = XrayJsonBuilder.buildClientConfig(p, AppSettings())
        assertTrue(built.contains("\"httpupgrade\""))
        assertTrue(built.contains("\"statsOutboundUplink\": true"))
        assertTrue(built.contains("\"192.168.0.0/16\""))
        assertTrue(built.contains("\"protocol\": \"dns\""))
        assertFalse(built.contains("geoip:private"))
    }

    @Test
    fun normalizesRawJsonForStatsTagAndSocksInbound() {
        val rawJson = """
            {
              "remarks": "Custom Xray",
              "outbounds": [{"tag": "custom-out", "protocol": "freedom"}]
            }
        """.trimIndent()
        val p = (ConfigParser.parse(rawJson) as ParseResult.Success).profile
        val meta = XrayJsonBuilder.buildClientConfigWithMeta(p, AppSettings(socksPort = 10818))
        assertEquals("custom-out", meta.primaryOutboundTag)
        assertEquals(10818, meta.socksPort)
        assertTrue(meta.configJson.contains("\"statsOutboundUplink\": true"))
        assertTrue(meta.configJson.contains("\"protocol\": \"socks\""))
    }

    @Test
    fun rejectsSubscriptionUrlInHttpProxyParser() {
        val result = ConfigParser.parse("https://panel.example.com/sub/secret-token")
        assertTrue(result is ParseResult.Failure)
    }

    @Test
    fun rejectsMalformedJson() {
        val result = ConfigParser.parse("{not-valid-json")
        assertTrue(result is ParseResult.Failure)
    }
}
