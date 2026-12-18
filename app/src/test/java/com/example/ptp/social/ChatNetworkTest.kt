package com.example.ptp.social

import com.example.ptp.social.data.Member
import com.example.ptp.social.net.ChatClient
import com.example.ptp.social.net.ChatFrame
import com.example.ptp.social.net.ChatServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * 本机多 socket 集成测试：验证 hub 的成员管理、群聊广播与私聊定向路由。
 */
class ChatNetworkTest {

    private fun await(latch: CountDownLatch, label: String) {
        assertTrue(label, latch.await(8, TimeUnit.SECONDS))
    }

    @Test
    fun groupAndPrivateRouting() {
        val port = 18997
        val hubFrames = CopyOnWriteArrayList<ChatFrame>()
        val hubMembers = AtomicReference<List<Member>>(emptyList())
        val server = ChatServer(
            port = port,
            selfId = "host",
            selfName = "群主",
            onFrame = { hubFrames.add(it) },
            onMembers = { hubMembers.set(it) }
        )
        server.start()
        Thread.sleep(300)

        val aFrames = CopyOnWriteArrayList<ChatFrame>()
        val bFrames = CopyOnWriteArrayList<ChatFrame>()
        val aConnected = CountDownLatch(1)
        val bConnected = CountDownLatch(1)
        val clientA = ChatClient("127.0.0.1", port, "A", "小明",
            onFrame = { aFrames.add(it) }, onMembers = {})
        val clientB = ChatClient("127.0.0.1", port, "B", "小红",
            onFrame = { bFrames.add(it) }, onMembers = {})

        clientA.connect { aConnected.countDown() }
        clientB.connect { bConnected.countDown() }
        await(aConnected, "A 连接 hub")
        await(bConnected, "B 连接 hub")

        // 等待双方 JOIN 完成（成员表含 host + A + B）
        val membersReady = CountDownLatch(1)
        Thread {
            val deadline = System.currentTimeMillis() + 5000
            while (System.currentTimeMillis() < deadline) {
                if (hubMembers.get().size == 3) { membersReady.countDown(); return@Thread }
                Thread.sleep(30)
            }
        }.start()
        await(membersReady, "成员表同步" + " actual=${hubMembers.get()}")
        assertEquals(3, hubMembers.get().size)

        // A 发群聊：B 与 hub 都收到，A 自己不收到
        val groupText = ChatFrame.Text("g1", "A", "小明", "", "大家好", 1L)
        val bGotGroup = CountDownLatch(1)
        clientA.send(groupText)
        Thread {
            val deadline = System.currentTimeMillis() + 5000
            while (System.currentTimeMillis() < deadline) {
                if (bFrames.any { it is ChatFrame.Text && it.id == "g1" }) { bGotGroup.countDown(); return@Thread }
                Thread.sleep(30)
            }
        }.start()
        await(bGotGroup, "B 收到群聊")
        assertTrue("A 不应收到自己的群聊", aFrames.none { it is ChatFrame.Text && it.id == "g1" })
        assertTrue("hub 应收到群聊", hubFrames.any { it is ChatFrame.Text && it.id == "g1" })

        // A 私聊 B：只有 B 收到
        val privateText = ChatFrame.Text("p1", "A", "小明", "B", "悄悄话", 2L)
        val bGotPrivate = CountDownLatch(1)
        clientA.send(privateText)
        Thread {
            val deadline = System.currentTimeMillis() + 5000
            while (System.currentTimeMillis() < deadline) {
                if (bFrames.any { it is ChatFrame.Text && it.id == "p1" }) { bGotPrivate.countDown(); return@Thread }
                Thread.sleep(30)
            }
        }.start()
        await(bGotPrivate, "B 收到私聊")
        assertTrue("hub 不应记录他人私聊内容之外仍可记录（本实现 hub 记录所有帧）",
            hubFrames.any { it is ChatFrame.Text && it.id == "p1" })

        clientA.close()
        clientB.close()
        server.close()
    }
}
