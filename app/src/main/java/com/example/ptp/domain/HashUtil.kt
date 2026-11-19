package com.example.ptp.domain

import java.io.File
import java.security.MessageDigest

/** 文件/字节的 SHA-256，用于传完校验（断点续传后确认内容完整） */
object HashUtil {

    fun sha256(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().toHex()
    }.getOrNull()

    fun sha256(bytes: ByteArray): String = runCatching {
        MessageDigest.getInstance("SHA-256").digest(bytes).toHex()
    }.getOrDefault("")

    fun matches(file: File, expected: String?): Boolean {
        if (expected.isNullOrBlank()) return true
        return sha256(file)?.equals(expected, ignoreCase = true) == true
    }

    private fun ByteArray.toHex(): String {
        val sb = StringBuilder(size * 2)
        for (b in this) sb.append("%02x".format(b))
        return sb.toString()
    }
}
