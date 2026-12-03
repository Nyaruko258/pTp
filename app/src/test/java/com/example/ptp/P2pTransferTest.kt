package com.example.ptp

import com.example.ptp.composition.P2pTransfer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * 用本机回环跑两个实例，验证文本与文件（含 SHA-256 校验）的往返传输。
 */
class P2pTransferTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Test(timeout = 90_000)
    fun textAndFileRoundTrip() {
        val port = 18995
        val serverDir = Files.createTempDirectory("ptp-server").toFile()
        val clientDir = Files.createTempDirectory("ptp-client").toFile()

        val textLatch = CountDownLatch(1)
        val fileLatch = CountDownLatch(1)
        val receivedText = AtomicReference<String>()
        val receivedFile = AtomicReference<File>()

        val server = P2pTransfer(
            scope = scope,
            saveDir = serverDir,
            port = port,
            encryptionEnabled = false,
            onText = {
                receivedText.set(it)
                textLatch.countDown()
            },
            onFileReceived = { file, _, _ ->
                receivedFile.set(file)
                fileLatch.countDown()
            }
        )
        val client = P2pTransfer(scope = scope, saveDir = clientDir, port = port, encryptionEnabled = false)

        server.startServer()
        client.connect("127.0.0.1")

        waitUntil(10_000) { client.isConnected() && server.isConnected() }

        assertTrue(runBlocking { client.sendText("你好, pTp") })
        assertTrue("没有收到文本", textLatch.await(5, TimeUnit.SECONDS))
        assertEquals("你好, pTp", receivedText.get())

        val source = File(clientDir, "sample.bin")
        val payload = ByteArray(256 * 1024).also { Random(42).nextBytes(it) }
        source.writeBytes(payload)

        assertTrue(runBlocking { client.sendFile(source).ok })
        assertTrue("没有收到文件", fileLatch.await(20, TimeUnit.SECONDS))

        val saved = receivedFile.get()
        assertNotNull(saved)
        assertEquals("sample.bin", saved!!.name)
        assertArrayEquals(payload, saved.readBytes())

        server.close()
        client.close()
        scope.cancel()
    }

    @Test(timeout = 60_000)
    fun fileRejectedWhenShouldAcceptFalse() {
        val port = 18996
        val serverDir = Files.createTempDirectory("ptp-reject-server").toFile()
        val clientDir = Files.createTempDirectory("ptp-reject-client").toFile()

        val fileLatch = CountDownLatch(1)

        val server = P2pTransfer(
            scope = scope,
            saveDir = serverDir,
            port = port,
            encryptionEnabled = false,
            shouldAccept = { _, _ -> false },
            onFileReceived = { _, _, _ -> fileLatch.countDown() }
        )
        val client = P2pTransfer(scope = scope, saveDir = clientDir, port = port, encryptionEnabled = false)

        server.startServer()
        client.connect("127.0.0.1")
        waitUntil(10_000) { client.isConnected() && server.isConnected() }

        val source = File(clientDir, "reject.bin")
        source.writeBytes(ByteArray(1024) { 1 })

        // 接收方拒绝后发送方返回 false，且不会触发 onFileReceived、不落盘
        assertFalse(runBlocking { client.sendFile(source).ok })
        assertFalse("不应触发文件接收回调", fileLatch.await(2, TimeUnit.SECONDS))
        assertEquals(0, serverDir.listFiles()?.size ?: 0)

        server.close()
        client.close()
    }

    private fun waitUntil(timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(50)
        }
        throw AssertionError("等待超时")
    }
}
