package com.example.ptp.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HashUtilTest {

    @Test
    fun sha256MatchesKnownVectors() {
        // SHA-256("") 标准值；首字节 0xe3 是负字节，能暴露旧的符号扩展 bug
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            HashUtil.sha256(ByteArray(0))
        )
        // SHA-256("abc")
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            HashUtil.sha256("abc".toByteArray(Charsets.UTF_8))
        )
    }

    @Test
    fun sha256OfFileMatchesBytes() {
        val file = File.createTempFile("hash", ".bin")
        // 0..255 覆盖所有字节值（含负字节）
        val data = ByteArray(256) { it.toByte() }
        file.writeBytes(data)
        try {
            assertEquals(HashUtil.sha256(data), HashUtil.sha256(file))
            assertTrue(HashUtil.matches(file, HashUtil.sha256(data)))
            assertFalse(HashUtil.matches(file, HashUtil.sha256(ByteArray(0))))
        } finally {
            file.delete()
        }
    }

    @Test
    fun matchesAllowsNullOrBlank() {
        val file = File.createTempFile("hash2", ".bin")
        file.writeBytes(ByteArray(4) { 1 })
        try {
            assertTrue(HashUtil.matches(file, null))
            assertTrue(HashUtil.matches(file, ""))
        } finally {
            file.delete()
        }
    }
}
