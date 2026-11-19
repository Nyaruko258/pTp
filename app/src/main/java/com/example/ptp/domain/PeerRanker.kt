package com.example.ptp.domain

import com.example.ptp.composition.Peer
import com.example.ptp.data.Status
import com.example.ptp.data.TransferRecord
import java.util.concurrent.TimeUnit

/**
 * 设备推荐排序（自定义业务逻辑模块之二）。
 * 根据收藏、最近成功传输、历史成功次数、设备名完整度给出分数与推荐理由。
 */
data class RankedPeer(
    val peer: Peer,
    val score: Int,
    val reason: String,
    val favorite: Boolean
)

object PeerRanker {

    private const val FAVORITE_SCORE = 100
    private const val RECENT_SCORE = 40
    private const val RECENT_WINDOW_MS = 24 * 60 * 60 * 1000L
    private const val SUCCESS_WEIGHT = 5
    private const val SUCCESS_CAP = 30
    private const val NAME_SCORE = 5

    fun rank(
        peers: List<Peer>,
        history: List<TransferRecord>,
        favorites: Set<String>,
        now: Long = System.currentTimeMillis()
    ): List<RankedPeer> = peers.map { peer ->
        var score = 0
        val reasons = mutableListOf<String>()

        if (peer.address in favorites) {
            score += FAVORITE_SCORE
            reasons += "收藏"
        }

        val related = history.filter { it.peerAddress == peer.address && it.status == Status.SUCCESS }
        if (related.isNotEmpty()) {
            val recent = related.maxOf { it.finishedAt ?: it.startedAt }
            if (now - recent <= RECENT_WINDOW_MS) {
                score += RECENT_SCORE
                reasons += "最近传过"
            }
            score += (related.size * SUCCESS_WEIGHT).coerceAtMost(SUCCESS_CAP)
            reasons += "${related.size} 次成功"
        }

        if (peer.name.isNotBlank()) {
            score += NAME_SCORE
        } else {
            reasons += "设备名为空"
        }

        RankedPeer(
            peer = peer,
            score = score,
            reason = reasons.ifEmpty { listOf("可连接") }.joinToString(" · "),
            favorite = peer.address in favorites
        )
    }.sortedWith(
        compareByDescending<RankedPeer> { it.score }
            .thenBy { it.peer.name.lowercase() }
            .thenBy { it.peer.address }
    )
}
