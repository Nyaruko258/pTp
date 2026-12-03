package com.example.ptp.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import javax.crypto.CipherOutputStream

class CryptoTest {

    @Test
    fun sharedSecretIsSymmetric() {
        val a = Crypto.generateKeyPair()
        val b = Crypto.generateKeyPair()
        val ab = Crypto.deriveSharedSecret(a.private, b.public)
        val ba = Crypto.deriveSharedSecret(b.private, a.public)
        assertArrayEquals(ab, ba)
        assertTrue(ab.size >= 32)
    }

    @Test
    fun differentPeersProduceDifferentSecret() {
        val a = Crypto.generateKeyPair()
        val b = Crypto.generateKeyPair()
        val c = Crypto.generateKeyPair()
        val ab = Crypto.deriveSharedSecret(a.private, b.public)
        val ac = Crypto.deriveSharedSecret(a.private, c.public)
        assertNotEquals(ab.toList(), ac.toList())
    }

    @Test
    fun pairCodeIsSixDigitsAndConsistent() {
        val a = Crypto.generateKeyPair()
        val b = Crypto.generateKeyPair()
        val secret = Crypto.deriveSharedSecret(a.private, b.public)
        val code = Crypto.pairCode(secret)
        assertEquals(6, code.length)
        assertTrue(code.all { it.isDigit() })
        assertEquals(code, Crypto.pairCode(secret))
    }

    @Test
    fun publicKeyRoundTripsThroughEncoding() {
        val key = Crypto.generateKeyPair()
        val encoded = key.public.encoded
        val decoded = Crypto.decodePublicKey(encoded)
        assertArrayEquals(encoded, decoded.encoded)
    }

    @Test
    fun aesCtrRoundTrip() {
        val a = Crypto.generateKeyPair()
        val b = Crypto.generateKeyPair()
        val secret = Crypto.deriveSharedSecret(a.private, b.public)
        val key = Crypto.deriveAesKey(secret)
        assertEquals(32, key.encoded.size)

        val iv = Crypto.deriveIv(secret, Crypto.DIRECTION_A)
        val enc = Crypto.encryptCipher(key, iv)
        val dec = Crypto.decryptCipher(key, iv)

        // 流式加密：明文 -> CipherOutputStream -> 密文
        val plain = "你好，pTp 加密通道".toByteArray(Charsets.UTF_8)
        val cipherBytes = ByteArrayOutputStream().apply {
            CipherOutputStream(this, enc).use { it.write(plain) }
        }.toByteArray()

        // 流式解密：密文 -> CipherInputStream 等价（这里直接按块解密验证 Cipher 可用）
        val decrypted = ByteArrayOutputStream().apply {
            javax.crypto.CipherInputStream(cipherBytes.inputStream(), dec).use { input ->
                input.copyTo(this)
            }
        }.toByteArray()

        assertArrayEquals(plain, decrypted)
    }

    @Test
    fun differentDirectionIvsDiffer() {
        val a = Crypto.generateKeyPair()
        val b = Crypto.generateKeyPair()
        val secret = Crypto.deriveSharedSecret(a.private, b.public)
        val ivA = Crypto.deriveIv(secret, Crypto.DIRECTION_A)
        val ivB = Crypto.deriveIv(secret, Crypto.DIRECTION_B)
        assertNotEquals(ivA.iv.toList(), ivB.iv.toList())
    }
}
