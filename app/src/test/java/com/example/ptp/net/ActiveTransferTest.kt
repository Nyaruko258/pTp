package com.example.ptp.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActiveTransferTest {

    @Test
    fun percentBounded() {
        assertEquals(0, ActiveTransfer("f", 0, 0, false).percent)
        assertEquals(50, ActiveTransfer("f", 500, 1000, false).percent)
        assertEquals(100, ActiveTransfer("f", 2000, 1000, false).percent)
    }

    @Test
    fun zeroElapsedYieldsNoSpeedAndUnknownEta() {
        val t = ActiveTransfer("f", 500, 1000, false, System.currentTimeMillis())
        assertEquals(0L, t.speedBytesPerSecond)
        assertEquals(-1L, t.etaMillis)
    }

    @Test
    fun speedAndEtaComputedFromElapsed() {
        // 10 秒传 500/1000 字节 → 速度约 50 B/s，剩约 10 秒（容忍计时误差）
        val now = System.currentTimeMillis()
        val t = ActiveTransfer("f", 500, 1000, false, now - 10_000)
        assertTrue("speed=${t.speedBytesPerSecond}", t.speedBytesPerSecond in 49L..50L)
        assertTrue("eta=${t.etaMillis}", t.etaMillis in 9_900L..10_100L)
    }
}
