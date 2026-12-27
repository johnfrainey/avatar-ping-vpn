package com.avatarping.subscription

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class SubscriptionParserTest {
    @Test
    fun parsesBase64SubscriptionWithMultipleLinks() {
        val plain = listOf(
            "vless://11111111-2222-3333-4444-555555555555@de.example.com:443?security=tls&type=tcp#Germany",
            "trojan://pass123@nl.example.com:443?security=tls&type=ws&path=/ws#Netherlands"
        ).joinToString("\n")
        val encoded = Base64.getEncoder().encodeToString(plain.toByteArray())
        val parsed = SubscriptionParser.parseBody(encoded, "MySub", "sub-1")
        assertEquals(2, parsed.servers.size)
        assertEquals(0, parsed.rejectedCount)
        assertEquals("sub-1", parsed.servers[0].subscriptionId)
        assertEquals("MySub", parsed.servers[1].groupName)
    }

    @Test
    fun parsesPlainTextSubscriptionAndTracksInvalidLines() {
        val plain = """
            # comment line
            vless://11111111-2222-3333-4444-555555555555@fi.example.com:443?security=tls#Finland
            invalid://broken-line
        """.trimIndent()
        val parsed = SubscriptionParser.parseBody(plain, "Direct", "sub-2")
        assertEquals(1, parsed.servers.size)
        assertEquals(1, parsed.rejectedCount)
        assertTrue(parsed.errors.isNotEmpty())
    }

    @Test
    fun parsesUserInfoHeader() {
        val future = (System.currentTimeMillis() / 1000L) + 86400
        val info = SubscriptionParser.parseUserInfoHeader("upload=100; download=250; total=1000; expire=$future")
        assertNotNull(info)
        assertEquals(100L, info?.uploadBytes)
        assertEquals(250L, info?.downloadBytes)
        assertEquals(1000L, info?.totalBytes)
        assertFalse(info!!.isExpired)
    }
}
