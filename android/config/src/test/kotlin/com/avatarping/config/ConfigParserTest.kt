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
    fun parsesVlessRealityVisionLinkAndPreservesExtraFields() {
        val uri = "vless://11111111-2222-3333-4444-555555555555@de.example.com:443" +
            "?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.cloudflare.com" +
            "&fp=chrome&pbk=TEST+PUBLIC+KEY&sid=ab12&spx=/api&type=tcp&customFlag=1#Germany [DE]"
        val result = ConfigParser.parse(uri)
        assertTrue(result is ParseResult.Success)
        val p = (result as ParseResult.Success).profile
        assertEquals(Protocol.VLESS, p.protocol)
        assertEquals("de.example.com", p.address)
        assertEquals(443, p.port)
        assertEquals("xtls-rprx-vision", p.flow)
        assertEquals(SecurityType.REALITY, p.security)
        assertEquals("TEST+PUBLIC+KEY", p.realityPublicKey)
        assertEquals("ab12", p.realityShortId)
        assertEquals("/api", p.realitySpiderX)
        assertEquals("1", p.extraFields["customFlag"])
        assertEquals("Germany [DE]", p.name)
    }

    @Test
    fun parsesVlessIpv6WithoutBrackets() {
        val uri = "vless://11111111-2222-3333-4444-555555555555@[2001:db8::1]:443?security=tls&sni=ipv6.example.com&type=ws&path=/ws#IPv6"
        val result = ConfigParser.parse(uri)
        assertTrue(result is ParseResult.Success)
        val p = (result as ParseResult.Success).profile
        assertEquals("2001:db8::1", p.address)
        assertEquals(TransportType.WEBSOCKET, p.transport)
    }

    @Test
    fun rejectsUnsupportedTransportWithoutConvertingToTcp() {
        val uri = "vless://11111111-2222-3333-4444-555555555555@de.example.com:443?security=tls&type=xhttp#XHTTP"
        val result = ConfigParser.parse(uri)
        assertTrue(result is ParseResult.Failure)
        val f = result as ParseResult.Failure
        assertEquals("xhttp", f.preservedFields["type"])
    }

    @Test
    fun rejectsUnsupportedSecurityWithoutDowngradingToNone() {
        val uri = "vless://11111111-2222-3333-4444-555555555555@de.example.com:443?security=xtls&type=tcp#Legacy"
        val result = ConfigParser.parse(uri)
        assertTrue(result is ParseResult.Failure)
        assertEquals("xtls", (result as ParseResult.Failure).preservedFields["security"])
    }

    @Test
    fun rejectsUnsupportedProtocolScheme() {
        val result = ConfigParser.parse("hysteria2://secret@node.example.com:443/#Hy2")
        assertTrue(result is ParseResult.Failure)
        assertEquals("hysteria2", (result as ParseResult.Failure).preservedFields["scheme"])
    }

    @Test
    fun parsesVmessBase64WithAlpnArrayAndRejectsUnsupportedTls() {
        val vmessJson = """{"v":"2","ps":"Netherlands WS","add":"nl.example.com","port":"443","id":"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee","aid":"0","scy":"aes-128-gcm","net":"ws","type":"none","host":"cdn.example.com","path":"/ws","tls":"tls","sni":"nl.example.com","alpn":["h2","http/1.1"],"fp":"firefox"}"""
        val b64 = Base64.getEncoder().encodeToString(vmessJson.toByteArray())
        val result = ConfigParser.parse("vmess://$b64")
        assertTrue(result is ParseResult.Success)
        val p = (result as ParseResult.Success).profile
        assertEquals(Protocol.VMESS, p.protocol)
        assertEquals("aes-128-gcm", p.encryption)
        assertEquals(listOf("h2", "http/1.1"), p.alpn)
        assertEquals("firefox", p.fingerprint)

        val badVmess = """{"v":"2","ps":"Bad","add":"nl.example.com","port":443,"id":"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee","net":"tcp","tls":"xtls"}"""
        val badB64 = Base64.getEncoder().encodeToString(badVmess.toByteArray())
        assertTrue(ConfigParser.parse("vmess://$badB64") is ParseResult.Failure)
    }

    @Test
    fun parsesTrojanGrpcLinkWithAuthorityAndLiteralPlusPassword() {
        val uri = "trojan://pass+word@tr.example.com:8443?type=grpc&security=tls&sni=tr.example.com&serviceName=grpcSvc&authority=grpc.example.com#Turkey"
        val result = ConfigParser.parse(uri)
        assertTrue(result is ParseResult.Success)
        val p = (result as ParseResult.Success).profile
        assertEquals(Protocol.TROJAN, p.protocol)
        assertEquals("pass+word", p.password)
        assertEquals(TransportType.GRPC, p.transport)
        assertEquals("grpcSvc", p.grpcServiceName)
        assertEquals("grpc.example.com", p.grpcAuthority)
        val built = XrayJsonBuilder.buildClientConfig(p, AppSettings())
        assertTrue(built.contains("\"authority\": \"grpc.example.com\""))
    }

    @Test
    fun parsesShadowsocksSip002LegacyAndRejectsPlugin() {
        val userInfo = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("aes-256-gcm:my-secret-pw".toByteArray())
        val sip = ConfigParser.parse("ss://$userInfo@fi.example.com:8388#Finland%20SS")
        assertTrue(sip is ParseResult.Success)
        assertEquals("aes-256-gcm", (sip as ParseResult.Success).profile.method)

        val legacy = Base64.getEncoder().encodeToString("chacha20-ietf-poly1305:pw123@se.example.com:8388".toByteArray())
        assertTrue(ConfigParser.parse("ss://$legacy#Sweden") is ParseResult.Success)

        val pluginUri = "ss://$userInfo@fi.example.com:8388?plugin=obfs-local%3Bobfs%3Dhttp#Plugin"
        val pluginResult = ConfigParser.parse(pluginUri)
        assertTrue(pluginResult is ParseResult.Failure)
        assertTrue((pluginResult as ParseResult.Failure).preservedFields.containsKey("plugin"))
    }

    @Test
    fun parsesSocks5AndHttpsProxyAndRejectsSubscriptionUrl() {
        assertTrue(ConfigParser.parse("socks5://user:pass@127.0.0.1:1080#Local") is ParseResult.Success)
        val httpsProxy = ConfigParser.parse("https://user:pass@proxy.example.com:8443#TLSProxy")
        assertTrue(httpsProxy is ParseResult.Success)
        assertEquals(SecurityType.TLS, (httpsProxy as ParseResult.Success).profile.security)
        assertTrue(ConfigParser.parse("https://panel.example.com/sub/secret-token") is ParseResult.Failure)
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
    fun normalizesRawJsonAndRejectsUnsupportedRawOutbound() {
        val rawJson = """{"remarks":"Custom Xray","outbounds":[{"tag":"custom-out","protocol":"freedom"}]}"""
        val p = (ConfigParser.parse(rawJson) as ParseResult.Success).profile
        val meta = XrayJsonBuilder.buildClientConfigWithMeta(p, AppSettings(socksPort = 10818))
        assertEquals("custom-out", meta.primaryOutboundTag)
        assertEquals(10818, meta.socksPort)
        assertTrue(meta.configJson.contains("\"statsOutboundUplink\": true"))
        assertTrue(meta.configJson.contains("\"protocol\": \"socks\""))

        val unsupportedRaw = """{"outbounds":[{"protocol":"hysteria2"}]}"""
        assertTrue(ConfigParser.parse(unsupportedRaw) is ParseResult.Failure)
    }
}
