package com.example.ptp

import com.example.ptp.composition.P2pTransfer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * 加密通道往返：验证 EC-DH 握手、配对码一致、AES-CTR 加密传输。
 */
class P2pTransferSecureTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Test(timeout = 90_000)
    fun encryptedRoundTrip() {
        val port = 18997
        val serverDir = Files.createTempDirectory("ptp-sec-server").toFile()
        val clientDir = Files.createTempDirectory("ptp-sec-client").toFile()

        val serverCode = CountDownLatch(1)
        val clientCode = CountDownLatch(1)
        val serverPaired = CountDownLatch(1)
        val clientPaired = CountDownLatch(1)
        val serverCodeRef = AtomicReference<String>()
        val clientCodeRef = AtomicReference<String>()
        val textLatch = CountDownLatch(1)
        val fileLatch = CountDownLatch(1)
        val receivedText = AtomicReference<String>()
        val receivedFile = AtomicReference<File>()

        val server = P2pTransfer(
            scope = scope,
            saveDir = serverDir,
            port = port,
            onText = {
                receivedText.set(it)
                textLatch.countDown()
            },
            onFileReceived = { file, _, _ ->
                receivedFile.set(file)
                fileLatch.countDown()
            },
            onPairCode = {
                serverCodeRef.set(it)
                serverCode.countDown()
            },
            onPaired = { serverPaired.countDown() }
        )
        val client = P2pTransfer(
            scope = scope,
            saveDir = clientDir,
            port = port,
            onPairCode = {
                clientCodeRef.set(it)
                clientCode.countDown()
            },
            onPaired = { clientPaired.countDown() }
        )

        server.startServer()
        client.connect("127.0.0.1")

        // 双方握手拿到一致的配对码
        assertTrue("服务端未拿到配对码", serverCode.await(10, TimeUnit.SECONDS))
        assertTrue("客户端未拿到配对码", clientCode.await(10, TimeUnit.SECONDS))
        assertEquals(serverCodeRef.get(), clientCodeRef.get())
        assertEquals(6, serverCodeRef.get()!!.length)

        // 双方确认配对 → 加密启用
        server.confirmPairing()
        client.confirmPairing()
        assertTrue("服务端未完成配对", serverPaired.await(10, TimeUnit.SECONDS))
        assertTrue("客户端未完成配对", clientPaired.await(10, TimeUnit.SECONDS))

        // 文本往返
        assertTrue(runBlocking { client.sendText("加密消息") })
        assertTrue(textLatch.await(5, TimeUnit.SECONDS))
        assertEquals("加密消息", receivedText.get())

        // 文件往返（含 SHA-256 校验）
        val source = File(clientDir, "secure.bin")
        val payload = ByteArray(128 * 1024).also { Random(7).nextBytes(it) }
        source.writeBytes(payload)
        assertTrue(runBlocking { client.sendFile(source).ok })
        assertTrue(fileLatch.await(20, TimeUnit.SECONDS))
        assertArrayEquals(payload, receivedFile.get()!!.readBytes())

        server.close()
        client.close()
        scope.cancel()
    }
}
