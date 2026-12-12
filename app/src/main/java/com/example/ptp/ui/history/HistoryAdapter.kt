package com.example.ptp.ui.history

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.ptp.R
import com.example.ptp.data.Direction
import com.example.ptp.data.Status
import com.example.ptp.data.TransferRecord
import com.example.ptp.domain.TransferPlanner

/** 历史列表适配器：点击进入详情 */
class HistoryAdapter(
    private val onClick: (TransferRecord) -> Unit
) : ListAdapter<TransferRecord, HistoryAdapter.ViewHolder>(DIFF) {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.recordTitle)
        val status: TextView = view.findViewById(R.id.recordStatus)
        val subtitle: TextView = view.findViewById(R.id.recordSubtitle)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_history, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val record = getItem(position)
        holder.title.text = record.fileName
        val (label, bgRes, fgRes) = when (record.status) {
            Status.SUCCESS -> Triple("成功", R.drawable.bg_badge_success, R.color.success)
            Status.FAILED -> Triple("失败", R.drawable.bg_badge_error, R.color.error)
            Status.RUNNING -> Triple("进行中", R.drawable.bg_badge_running, R.color.info)
        }
        holder.status.text = label
        holder.status.setBackgroundResource(bgRes)
        holder.status.setTextColor(ContextCompat.getColor(holder.itemView.context, fgRes))
        val direction = if (record.direction == Direction.SEND) "发送" else "接收"
        holder.subtitle.text = buildString {
            append(direction)
            append(" · ")
            append(record.peerName.ifBlank { record.peerAddress })
            append(" · ")
            append(TransferPlanner.humanSize(record.sizeBytes))
            if (record.status == Status.RUNNING) {
                append(" · ")
                append(record.progress)
                append("%")
            }
        }
        holder.itemView.setOnClickListener { onClick(record) }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<TransferRecord>() {
            override fun areItemsTheSame(oldItem: TransferRecord, newItem: TransferRecord) =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: TransferRecord, newItem: TransferRecord) =
                oldItem == newItem
        }
    }
}
