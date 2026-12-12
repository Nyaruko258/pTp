package com.example.ptp.ui.common

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.ptp.R

/**
 * 统一的 加载中 / 空 / 错误 状态覆盖层，避免每个界面各写一套。
 */
class StateOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val progress = ProgressBar(context).apply {
        isIndeterminate = true
    }

    private val message = TextView(context).apply {
        setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        textSize = 15f
        gravity = Gravity.CENTER
        setPadding(48, 32, 48, 32)
    }

    private val action = Button(context).apply {
        setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.primary))
        setTextColor(ContextCompat.getColor(context, R.color.on_primary))
        minimumHeight = 96
    }

    init {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        column.addView(progress)
        column.addView(message)
        column.addView(action)
        addView(column, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        visibility = View.GONE
    }

    fun showLoading(text: String = "加载中…") {
        visibility = View.VISIBLE
        progress.visibility = View.VISIBLE
        message.text = text
        action.visibility = View.GONE
    }

    fun showEmpty(
        text: String,
        actionText: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        visibility = View.VISIBLE
        progress.visibility = View.GONE
        message.text = text
        bindAction(actionText, onAction)
    }

    fun showError(
        text: String,
        actionText: String? = "重试",
        onAction: (() -> Unit)? = null
    ) {
        visibility = View.VISIBLE
        progress.visibility = View.GONE
        message.text = text
        bindAction(actionText, onAction)
    }

    fun hide() {
        visibility = View.GONE
    }

    private fun bindAction(actionText: String?, onAction: (() -> Unit)?) {
        if (actionText != null && onAction != null) {
            action.visibility = View.VISIBLE
            action.text = actionText
            action.setOnClickListener { onAction() }
        } else {
            action.visibility = View.GONE
        }
    }
}
