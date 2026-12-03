package com.example.ptp.domain

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.SecretKey
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 传输加密与配对码的密码学构件（纯 Kotlin，无 Android 依赖，可单测）。
 *
 * 方案：EC-DH（P-256）交换共享密钥 → 配对码 = 共享密钥 SHA-256 指纹的 6 位数字
 * → 双方核对配对码一致（防中间人）→ 用共享密钥派生 AES-256-CTR 流加密密钥与方向 IV。
 *
 * CTR 流加密让上层帧协议无需改动，直接在 socket 流上包一层 CipherStream。
 */
object Crypto {

    private const val CURVE = "secp256r1"
    private const val IV_BYTES = 16

    /** 方向标记：组主发送方向 / 组员发送方向，保证两个方向的计数器不重叠 */
    const val DIRECTION_A = 0x01.toByte()
    const val DIRECTION_B = 0x02.toByte()

    /** 生成 EC 密钥对 */
    fun generateKeyPair(): KeyPair {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec(CURVE))
        return gen.generateKeyPair()
    }

    /** ECDH 共享密钥 */
    fun deriveSharedSecret(privateKey: PrivateKey, peerPublicKey: PublicKey): ByteArray {
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(privateKey)
        agreement.doPhase(peerPublicKey, true)
        return agreement.generateSecret()
    }

    /** 从 X.509 编码还原公钥 */
    fun decodePublicKey(encoded: ByteArray): PublicKey =
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(encoded))

    /** 配对码：共享密钥 SHA-256 指纹 → 6 位数字 */
    fun pairCode(sharedSecret: ByteArray): String {
        val d = MessageDigest.getInstance("SHA-256").digest(sharedSecret)
        val v = ((d[0].toInt() and 0xFF) shl 16) or
                ((d[1].toInt() and 0xFF) shl 8) or
                (d[2].toInt() and 0xFF)
        return (v % 1_000_000).toString().padStart(6, '0')
    }

    /** 派生 AES-256 密钥（32 字节） */
    fun deriveAesKey(sharedSecret: ByteArray): SecretKey {
        val d = MessageDigest.getInstance("SHA-256").digest(sharedSecret + "ptp-aes".toByteArray())
        return SecretKeySpec(d, "AES")
    }

    /** 派生某方向的 IV（16 字节） */
    fun deriveIv(sharedSecret: ByteArray, direction: Byte): IvParameterSpec {
        val d = MessageDigest.getInstance("SHA-256").digest(sharedSecret + byteArrayOf(direction))
        return IvParameterSpec(d.copyOf(IV_BYTES))
    }

    /** AES-CTR 加密流 Cipher */
    fun encryptCipher(key: SecretKey, iv: IvParameterSpec): Cipher =
        Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, iv) }

    /** AES-CTR 解密流 Cipher */
    fun decryptCipher(key: SecretKey, iv: IvParameterSpec): Cipher =
        Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, iv) }
}
