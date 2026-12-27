package com.avatarping.data.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

class KeystoreCipherTest {
    @Test
    fun aesGcmEnvelopeRoundTripsSensitiveConfigPayload() {
        val keyGen = KeyGenerator.getInstance("AES").apply { init(256, SecureRandom()) }
        val secretKey = keyGen.generateKey()
        val cipher = object : PayloadCipher {
            override fun encrypt(plaintext: String): String {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.ENCRYPT_MODE, secretKey)
                val iv = Base64.getEncoder().encodeToString(c.iv)
                val ct = Base64.getEncoder().encodeToString(c.doFinal(plaintext.toByteArray()))
                return "enc1:$iv:$ct"
            }

            override fun decrypt(ciphertext: String): String {
                val parts = ciphertext.split(":")
                val iv = Base64.getDecoder().decode(parts[1])
                val ct = Base64.getDecoder().decode(parts[2])
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
                return String(c.doFinal(ct))
            }
        }

        val sensitive = """{"uuid":"11111111-2222-3333-4444-555555555555","pbk":"SECRET_KEY"}"""
        val encrypted1 = cipher.encrypt(sensitive)
        val encrypted2 = cipher.encrypt(sensitive)
        assertNotEquals(sensitive, encrypted1)
        assertNotEquals(encrypted1, encrypted2)
        assertEquals(sensitive, cipher.decrypt(encrypted1))
        assertEquals(sensitive, cipher.decrypt(encrypted2))
    }
}
