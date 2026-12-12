package com.example.ptp.ui.social

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.ptp.R
import com.example.ptp.social.data.Conversation

/** 会话列表适配器 */
class ConversationAdapter(
    private val onClick: (Conversation) -> Unit
) : ListAdapter<Conversation, ConversationAdapter.VH>(DIFF) {

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.convName)
        val preview: TextView = view.findViewById(R.id.convPreview)
        val badge: TextView = view.findViewById(R.id.convBadge)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_conversation, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val conv = getItem(position)
        holder.name.text = if (conv.isGroup) "群聊 · 全体成员" else conv.name
        holder.preview.text = conv.lastMessage.ifBlank { "暂无消息" }
        holder.badge.visibility = if (conv.unread > 0) View.VISIBLE else View.GONE
        holder.badge.text = conv.unread.toString()
        holder.itemView.setOnClickListener { onClick(conv) }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<Conversation>() {
            override fun areItemsTheSame(a: Conversation, b: Conversation) = a.id == b.id
            override fun areContentsTheSame(a: Conversation, b: Conversation) = a == b
        }
    }
}
