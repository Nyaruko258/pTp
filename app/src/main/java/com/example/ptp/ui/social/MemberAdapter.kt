package com.example.ptp.ui.social

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.ptp.R
import com.example.ptp.social.data.Member

/** 成员选择列表 */
class MemberAdapter(
    private val onClick: (Member) -> Unit
) : ListAdapter<Member, MemberAdapter.VH>(DIFF) {

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.pickName)
        val address: TextView = view.findViewById(R.id.pickAddress)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_member_pick, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val member = getItem(position)
        holder.name.text = member.name.ifBlank { member.id }
        holder.address.text = if (member.address.isBlank()) "在线" else member.address
        holder.itemView.setOnClickListener { onClick(member) }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<Member>() {
            override fun areItemsTheSame(a: Member, b: Member) = a.id == b.id
            override fun areContentsTheSame(a: Member, b: Member) = a == b
        }
    }
}
