package com.example.ptp.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 验证传输记录 JSON 序列化往返，尤其是 resumedBytes 字段不丢失 */
class TransferStoreTest {

    @Test
    fun roundTripPreservesResumedBytes() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val file = File.createTempFile("ptp-store", ".json")
            // 删掉 createTempFile 的空文件，让 persist 重新创建，便于准确判断写入完成
            file.delete()
            val store = TransferStore(file, scope)
            store.upsert(
                TransferRecord(
                    id = "1", peerName = "peer", peerAddress = "aa", fileName = "f.bin",
                    sizeBytes = 1000, transmittedBytes = 1000, direction = Direction.RECEIVE,
                    status = Status.SUCCESS, startedAt = 100L, finishedAt = 200L,
                    sha256 = "abc", resumedBytes = 500
                )
            )
            // 内存状态应同步可见
            assertEquals(500L, store.records.value.first().resumedBytes)
            // persist 异步落盘，轮询等待文件写入
            waitUntil(5_000) { file.exists() && file.readText().contains("resumedBytes") }

            // 重新加载验证 resumedBytes 被正确反序列化
            val store2 = TransferStore(file, scope)
            store2.load()
            waitUntil(5_000) { store2.state.value is StoreState.Ready }
            val loaded = store2.records.value.first()
            assertEquals(500L, loaded.resumedBytes)
            assertEquals("abc", loaded.sha256)
            file.delete()
        } finally {
            scope.cancel()
        }
    }

    private fun waitUntil(timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(20)
        }
        throw AssertionError("等待超时")
    }
}
