package com.example.ptp.dashboard.data

import com.example.ptp.dashboard.ui.CsvExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardDataTest {

    private fun record(
        id: String,
        status: Status,
        direction: Direction,
        size: Long,
        startedAt: Long,
        peerAddress: String = "peer-1",
        textContent: String? = null
    ) = TransferRecord(
        id = id,
        peerName = "peer",
        peerAddress = peerAddress,
        fileName = if (textContent != null) "文本消息" else "file.bin",
        sizeBytes = size,
        transmittedBytes = size,
        direction = direction,
        status = status,
        startedAt = startedAt,
        finishedAt = startedAt + 100,
        textContent = textContent
    )

    @Test
    fun summarizeAggregatesCoreMetrics() {
        val records = listOf(
            record("1", Status.SUCCESS, Direction.SEND, 100, 1000),
            record("2", Status.SUCCESS, Direction.RECEIVE, 200, 2000),
            record("3", Status.FAILED, Direction.SEND, 50, 3000),
            record("4", Status.RUNNING, Direction.SEND, 30, 4000, peerAddress = "peer-2")
        )
        val s = DashboardStats.summarize(records)
        assertEquals(4, s.transferCount)
        assertEquals(2, s.successCount)
        assertEquals(1, s.failedCount)
        assertEquals(1, s.runningCount)
        assertEquals(50, s.successRate) // 2/4 整数除法
        assertEquals(300L, s.totalBytes) // 只统计 SUCCESS
        assertEquals(3, s.sentCount)
        assertEquals(1, s.receivedCount)
        assertEquals(0, s.textCount)
        assertEquals(4, s.fileCount)
        assertEquals(2, s.activePeerCount)
    }

    @Test
    fun parseTransferRecordsFromJson() {
        val json = """
            [{"id":"1","peerName":"A","peerAddress":"aa","fileName":"f.bin",
              "sizeBytes":100,"transmittedBytes":100,"direction":"SEND","status":"SUCCESS",
              "startedAt":1000,"finishedAt":1100,"resumedBytes":0}]
        """.trimIndent()
        val records = parseTransferRecords(json)
        assertEquals(1, records.size)
        assertEquals("1", records[0].id)
        assertEquals(Status.SUCCESS, records[0].status)
        assertEquals(Direction.SEND, records[0].direction)
    }

    @Test
    fun parseEmptyJsonReturnsEmpty() {
        assertTrue(parseTransferRecords("").isEmpty())
        assertTrue(parseTransferRecords("[]").isEmpty())
    }

    @Test
    fun csvEscapesCommaAndQuote() {
        val r = record("1", Status.SUCCESS, Direction.SEND, 10, 1000).copy(
            peerName = "A,B", fileName = "含\"引号\".txt"
        )
        val csv = CsvExporter.transferCsv(listOf(r))
        assertTrue(csv.contains("\"A,B\""))
        assertTrue(csv.contains("\"含\"\"引号\"\".txt\""))
    }

    @Test
    fun dailySeriesCoversSevenDays() {
        val records = listOf(record("1", Status.SUCCESS, Direction.SEND, 10, System.currentTimeMillis()))
        val series = DashboardStats.dailySeries(records, System.currentTimeMillis(), 7)
        assertEquals(7, series.size)
        assertEquals(1, series.sumOf { it.count })
    }
}
