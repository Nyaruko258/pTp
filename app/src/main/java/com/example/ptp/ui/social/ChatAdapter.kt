package com.example.ptp.ui.social

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.ptp.R
import com.example.ptp.social.audio.VoiceFiles
import com.example.ptp.social.data.ChatMessage
import com.example.ptp.social.data.MessageType
import java.io.File

/** 聊天消息适配器：区分自己/对方，文本与语音消息 */
class ChatAdapter(
    private val onVoiceClick: (String) -> Unit
) : ListAdapter<ChatMessage, ChatAdapter.VH>(DIFF) {

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val sender: TextView = view.findViewById(R.id.msgSender)
        val content: TextView = view.findViewById(R.id.msgContent)
        val time: TextView = view.findViewById(R.id.msgTime)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val layout = if (viewType == 1) R.layout.item_chat_out else R.layout.item_chat_in
        val view = LayoutInflater.from(parent.context).inflate(layout, parent, false)
        return VH(view)
    }

    override fun getItemViewType(position: Int): Int =
        if (getItem(position).outgoing) 1 else 0

    override fun onBindViewHolder(holder: VH, position: Int) {
        val msg = getItem(position)
        holder.sender.text = if (msg.outgoing) "我" else msg.senderName.ifBlank { msg.senderId }
        holder.time.text = android.text.format.DateFormat.format("HH:mm", msg.timestamp).toString()
        when (msg.type) {
            MessageType.TEXT -> {
                holder.content.text = msg.text
                holder.content.setOnClickListener(null)
            }
            MessageType.VOICE -> {
                val path = msg.voicePath
                val exists = path != null && File(path).exists()
                holder.content.text = if (exists) {
                    "▶ 语音 ${VoiceFiles.formatDuration(msg.durationMs)}"
                } else {
                    "▶ 语音 ${VoiceFiles.formatDuration(msg.durationMs)}（文件已丢失）"
                }
                holder.content.setOnClickListener { if (path != null && exists) onVoiceClick(path) }
            }
            MessageType.SYSTEM -> {
                holder.content.text = msg.text
                holder.content.setOnClickListener(null)
            }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<ChatMessage>() {
            override fun areItemsTheSame(a: ChatMessage, b: ChatMessage) = a.id == b.id
            override fun areContentsTheSame(a: ChatMessage, b: ChatMessage) = a == b
        }
    }
}
