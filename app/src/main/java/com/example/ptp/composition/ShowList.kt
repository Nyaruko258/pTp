package com.example.ptp.composition

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.ptp.R
import com.example.ptp.domain.RankedPeer

/** 发现的设备 */
data class Peer(
    val address: String,
    val name: String
)

/**
 * 设备列表：展示推荐分数/理由，点击连接，长按收藏。
 */
class PeerAdapter(
    private val onConnect: (Peer) -> Unit,
    private val onToggleFavorite: (Peer) -> Unit
) : ListAdapter<RankedPeer, PeerAdapter.ViewHolder>(DIFF) {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.peerName)
        val address: TextView = view.findViewById(R.id.peerAddress)
        val reason: TextView = view.findViewById(R.id.peerReason)
        val favorite: TextView = view.findViewById(R.id.peerFavorite)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_peer, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = getItem(position)
        holder.name.text = item.peer.name.ifBlank { "(未知设备)" }
        holder.address.text = item.peer.address
        holder.reason.text = "推荐：${item.reason}"
        holder.favorite.text = if (item.favorite) "★" else "☆"

        holder.itemView.setOnClickListener { onConnect(item.peer) }
        holder.favorite.setOnClickListener { onToggleFavorite(item.peer) }
        holder.itemView.setOnLongClickListener {
            onToggleFavorite(item.peer)
            true
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<RankedPeer>() {
            override fun areItemsTheSame(oldItem: RankedPeer, newItem: RankedPeer) =
                oldItem.peer.address == newItem.peer.address

            override fun areContentsTheSame(oldItem: RankedPeer, newItem: RankedPeer) =
                oldItem == newItem
        }
    }
}
