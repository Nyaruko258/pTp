package com.example.ptp.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferPlannerTest {

    @Test
    fun chunkSizeWithinBounds() {
        assertEquals(TransferPlanner.MIN_CHUNK, TransferPlanner.chunkSize(0))
        assertEquals(TransferPlanner.MIN_CHUNK, TransferPlanner.chunkSize(1024))
        assertTrue(TransferPlanner.chunkSize(10L * 1024 * 1024) <= TransferPlanner.MAX_CHUNK)
        assertTrue(TransferPlanner.chunkSize(10L * 1024 * 1024) >= TransferPlanner.MIN_CHUNK)
    }

    @Test
    fun resumeOffsetRules() {
        assertEquals(0L, TransferPlanner.resumeOffset(0, 1000))
        assertEquals(300L, TransferPlanner.resumeOffset(300, 1000))
        assertEquals(0L, TransferPlanner.resumeOffset(1000, 1000))
        assertEquals(0L, TransferPlanner.resumeOffset(2000, 1000))
        assertEquals(0L, TransferPlanner.resumeOffset(10, 0))
    }

    @Test
    fun resumePercent() {
        assertEquals(0, TransferPlanner.resumePercent(0, 1000))
        assertEquals(50, TransferPlanner.resumePercent(500, 1000))
        assertEquals(0, TransferPlanner.resumePercent(1000, 1000))
    }

    @Test
    fun etaAndSpeed() {
        // 10 秒传了 500/1000，剩 500，预计还要 10 秒
        assertEquals(10_000L, TransferPlanner.etaMillis(500, 1000, 10_000))
        assertEquals(-1L, TransferPlanner.etaMillis(1000, 1000, 10_000))
        assertEquals(50L, TransferPlanner.speedBytesPerSecond(500, 10_000))
    }

    @Test
    fun backoffGrowsAndCaps() {
        assertEquals(200L, TransferPlanner.backoffMillis(0))
        assertEquals(400L, TransferPlanner.backoffMillis(1))
        assertTrue(TransferPlanner.backoffMillis(10) <= 5_000L)
        assertTrue(TransferPlanner.shouldRetry(0, 3))
        assertFalse(TransferPlanner.shouldRetry(3, 3))
    }

    @Test
    fun humanSizeFormatting() {
        assertEquals("512 B", TransferPlanner.humanSize(512))
        assertEquals("1.0 KB", TransferPlanner.humanSize(1024))
        assertEquals("1.0 MB", TransferPlanner.humanSize(1024L * 1024))
    }
}
