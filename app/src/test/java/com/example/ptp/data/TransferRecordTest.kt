package com.example.ptp.data

import org.junit.Assert.assertEquals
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

    @Test
    fun resumePercentComputedAndBounded() {
        val base = TransferRecord(
            id = "1", peerName = "p", peerAddress = "a", fileName = "f.bin",
            sizeBytes = 1000, transmittedBytes = 1000, direction = Direction.SEND,
            status = Status.SUCCESS, startedAt = 0L, resumedBytes = 500
        )
        assertEquals(50, base.resumePercent)
        assertEquals(0, base.copy(resumedBytes = 0).resumePercent)
        assertEquals(0, base.copy(sizeBytes = 0).resumePercent)
        assertEquals(100, base.copy(resumedBytes = 2000).resumePercent)
    }
}
