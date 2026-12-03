package com.example.ptp.domain

import com.example.ptp.data.Direction
import com.example.ptp.data.Status
import com.example.ptp.data.TransferRecord
import org.junit.Assert.assertEquals
import org.junit.Test

class TransferStatsTest {

    private fun record(id: String, status: Status, size: Long) = TransferRecord(
        id = id,
        peerName = "peer",
        peerAddress = "aa",
        fileName = "f.bin",
        sizeBytes = size,
        transmittedBytes = size,
        direction = Direction.SEND,
        status = status,
        startedAt = 0L
    )

    @Test
    fun emptyRecordsYieldZeroStats() {
        val s = computeTransferStats(emptyList())
        assertEquals(0, s.total)
        assertEquals(0, s.success)
        assertEquals(0, s.failed)
        assertEquals(0L, s.totalBytes)
    }

    @Test
    fun countsStatusAndBytes() {
        val records = listOf(
            record("1", Status.SUCCESS, 100),
            record("2", Status.SUCCESS, 200),
            record("3", Status.FAILED, 50),
            record("4", Status.RUNNING, 30)
        )
        val s = computeTransferStats(records)
        assertEquals(4, s.total)
        assertEquals(2, s.success)
        assertEquals(1, s.failed)
        assertEquals(380L, s.totalBytes)
    }
}
