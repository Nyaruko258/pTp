package com.example.ptp.composition


import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.ptp.R

data class Peer(
    val address: String,
    val name: String
)

class PeerAdapter(
    private val clickedPeer:(Peer)-> Unit
) : ListAdapter<Peer, PeerAdapter.ViewHolder>(DIFF) {
    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val peerName: TextView = view.findViewById(R.id.peerName)
        val peerAddress: TextView = view.findViewById(R.id.peerAddress)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.peer_item, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val peer = getItem(position)
        holder.peerName.text = peer.name.ifBlank { "(未知设备)" }
        holder.peerAddress.text = peer.address
        holder.itemView.setOnClickListener {
            val pos = holder.adapterPosition
            if(pos != RecyclerView.NO_POSITION){
                clickedPeer(getItem(pos))
            }
        }
    }

    companion object{
        private val DIFF =  object : DiffUtil.ItemCallback<Peer>(){
            override fun areItemsTheSame(oldItem: Peer, newItem: Peer) = oldItem.address == newItem.address
            override fun areContentsTheSame(oldItem: Peer, newItem: Peer) = oldItem == newItem
        }
    }
}