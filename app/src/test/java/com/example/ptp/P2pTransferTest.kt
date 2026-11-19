package com.example.ptp

import com.example.ptp.composition.P2pTransfer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class P2pTransferTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Test(timeout = 60_000)
    fun textAndFileRoundTrip() {
        val port = 18994
        val serverDir = Files.createTempDirectory("ptp-server").toFile()
        val clientDir = Files.createTempDirectory("ptp-client").toFile()

        val textLatch = CountDownLatch(1)
        val fileLatch = CountDownLatch(1)
        val receivedText = AtomicReference<String>()
        val receivedFile = AtomicReference<File>()

        val server = P2pTransfer(
            saveDir = serverDir,
            scope = scope,
            port = port,
            onText = {
                receivedText.set(it)
                textLatch.countDown()
            },
            onFile = {
                receivedFile.set(it)
                fileLatch.countDown()
            }
        )
        val client = P2pTransfer(saveDir = clientDir, scope = scope, port = port)

        server.startServer()
        client.connect("127.0.0.1")

        waitUntil(10_000) { client.isConnected() && server.isConnected() }

        // 文本
        assertTrue(runBlocking { client.sendText("你好, pTp") })
        assertTrue("没有收到文本", textLatch.await(5, TimeUnit.SECONDS))
        assertEquals("你好, pTp", receivedText.get())

        // 文件（256KB 随机内容）
        val source = File(clientDir, "sample.bin")
        val payload = ByteArray(256 * 1024).also { java.util.Random(42).nextBytes(it) }
        source.writeBytes(payload)

        assertTrue(runBlocking { client.sendFile(source) })
        assertTrue("没有收到文件", fileLatch.await(10, TimeUnit.SECONDS))

        val saved = receivedFile.get()
        assertNotNull(saved)
        assertEquals("sample.bin", saved!!.name)
        assertArrayEquals(payload, saved.readBytes())

        server.close()
        client.close()
        scope.cancel()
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
