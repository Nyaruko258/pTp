package com.example.ptp.domain

import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 传输业务规则（自定义业务逻辑模块）：分块大小、断点续传偏移、进度/剩余时间估算、
 * 重试退避、文件大小格式化。纯函数，方便单元测试。
 */
object TransferPlanner {

    const val MIN_CHUNK = 8 * 1024
    const val MAX_CHUNK = 256 * 1024

    /**
     * 分块大小：文件越大块越大，减少协议开销；同时限制在 8KB~256KB，
     * 避免单帧过大占用内存、过小导致 syscall 过多。
     */
    fun chunkSize(fileSize: Long): Int {
        val bySize = (fileSize / 64).toInt()
        return bySize.coerceIn(MIN_CHUNK, MAX_CHUNK)
    }

    /**
     * 断点续传偏移：已有 .part 长度在 (0, total) 之间时从该处继续；
     * 否则（没有/已完整/超过总长）从 0 开始。
     */
    fun resumeOffset(existingBytes: Long, totalBytes: Long): Long {
        if (totalBytes <= 0L) return 0L
        return if (existingBytes in 1 until totalBytes) existingBytes else 0L
    }

    /** 断点续传进度百分比（0~100） */
    fun resumePercent(existingBytes: Long, totalBytes: Long): Int {
        if (totalBytes <= 0L) return 0
        return ((resumeOffset(existingBytes, totalBytes) * 100) / totalBytes).toInt().coerceIn(0, 100)
    }

    /** 按已传字节与耗时估算剩余时间（毫秒），未知返回 -1 */
    fun etaMillis(done: Long, total: Long, elapsedMs: Long): Long {
        if (done <= 0L || total <= 0L || elapsedMs <= 0L || done >= total) return -1L
        val speedPerMs = done.toDouble() / elapsedMs
        if (speedPerMs <= 0.0) return -1L
        return ((total - done) / speedPerMs).toLong()
    }

    /** 实时速度（字节/秒） */
    fun speedBytesPerSecond(done: Long, elapsedMs: Long): Long {
        if (elapsedMs <= 0L) return 0L
        return (done * 1000.0 / elapsedMs).toLong()
    }

    /** 重试退避：200ms 起，指数增长，最多 5s */
    fun backoffMillis(attempt: Int): Long {
        val safe = attempt.coerceIn(0, 10)
        return min(5_000L, (200.0 * 2.0.pow(safe)).toLong())
    }

    /** 是否需要重试 */
    fun shouldRetry(attempt: Int, maxAttempts: Int = 5): Boolean = attempt < maxAttempts

    /** 人读文件大小 */
    fun humanSize(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> String.format(Locale.US, "%.2f GB", bytes / 1024.0 / 1024.0 / 1024.0)
        bytes >= 1024L * 1024 -> String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
        bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    /** 人读时长 */
    fun humanDuration(ms: Long): String {
        if (ms <= 0L) return "-"
        val totalSeconds = (ms / 1000.0).roundToInt()
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return if (minutes > 0) "${minutes}分${seconds}秒" else "${seconds}秒"
    }

    /** 剩余空间是否足够（留 5MB 余量） */
    fun hasEnoughSpace(dir: File, needBytes: Long): Boolean {
        val usable = runCatching { dir.usableSpace }.getOrDefault(0L)
        return usable <= 0L || usable > needBytes + 5L * 1024 * 1024
    }

    /** 分块数（用于进度粒度/统计） */
    fun chunkCount(fileSize: Long): Int {
        if (fileSize <= 0L) return 0
        return max(1, (fileSize / chunkSize(fileSize)).toInt() + 1)
    }
}
