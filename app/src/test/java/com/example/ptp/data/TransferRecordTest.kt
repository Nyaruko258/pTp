package com.example.ptp.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferRecordTest {

    private fun record(textContent: String?) = TransferRecord(
        id = "1",
        peerName = "peer",
        peerAddress = "aa",
        fileName = if (textContent != null) "文本消息" else "file.bin",
        sizeBytes = 10,
        transmittedBytes = 10,
        direction = Direction.SEND,
        status = Status.SUCCESS,
        startedAt = 0L,
        textContent = textContent
    )

    @Test
    fun isTextTrueOnlyWhenTextContentPresent() {
        assertTrue(record("你好").isText())
        assertFalse(record(null).isText())
    }
}
