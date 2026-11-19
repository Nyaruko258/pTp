package com.example.ptp.domain

import com.example.ptp.composition.Peer
import com.example.ptp.data.Direction
import com.example.ptp.data.Status
import com.example.ptp.data.TransferRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PeerRankerTest {

    private val now = System.currentTimeMillis()

    private fun record(
        address: String,
        status: Status = Status.SUCCESS,
        finishedAt: Long = now
    ) = TransferRecord(
        id = "id-$address-${finishedAt}",
        peerName = "peer",
        peerAddress = address,
        fileName = "a.bin",
        sizeBytes = 100,
        transmittedBytes = 100,
        direction = Direction.SEND,
        status = status,
        startedAt = finishedAt,
        finishedAt = finishedAt
    )

    @Test
    fun favoritePeerRanksFirst() {
        val peers = listOf(
            Peer(address = "aa", name = "普通设备"),
            Peer(address = "bb", name = "收藏设备")
        )
        val ranked = PeerRanker.rank(peers, history = emptyList(), favorites = setOf("bb"), now = now)
        assertEquals("bb", ranked.first().peer.address)
        assertTrue(ranked.first().favorite)
        assertTrue(ranked.first().reason.contains("收藏"))
    }

    @Test
    fun recentlyTransferredPeerGetsBoost() {
        val peers = listOf(
            Peer(address = "aa", name = "旧设备"),
            Peer(address = "bb", name = "新设备")
        )
        val history = listOf(
            record("aa", finishedAt = now - 10L * 24 * 60 * 60 * 1000),
            record("bb", finishedAt = now - 60_000)
        )
        val ranked = PeerRanker.rank(peers, history, favorites = emptySet(), now = now)
        assertEquals("bb", ranked.first().peer.address)
        assertTrue(ranked.first().reason.contains("最近传过"))
    }

    @Test
    fun failedTransfersDoNotCount() {
        val peers = listOf(Peer(address = "aa", name = "设备"))
        val history = listOf(record("aa", status = Status.FAILED))
        val ranked = PeerRanker.rank(peers, history, emptySet(), now)
        assertTrue(!ranked.first().reason.contains("成功"))
    }
}
