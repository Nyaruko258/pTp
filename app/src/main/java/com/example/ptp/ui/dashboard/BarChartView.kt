package com.example.ptp.ui.dashboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.example.ptp.R
import kotlin.math.max

/**
 * 自绘统计图表：柱状图（每日传输次数）+ 环形图（成功/失败/进行中占比）。
 * 不依赖第三方图表库，减小包体且完全可控。
 */
class BarChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var series: List<DayPoint> = emptyList()
    private var split: List<StatusSlice> = emptyList()

    data class DayPoint(val label: String, val value: Int)
    data class StatusSlice(val label: String, val value: Int, val color: Int)

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_secondary)
        textSize = 26f
        textAlign = Paint.Align.CENTER
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_primary)
        textSize = 24f
        textAlign = Paint.Align.CENTER
    }
    private val ringBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.surface_variant)
        style = Paint.Style.STROKE
        strokeWidth = 22f
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 22f
        strokeCap = Paint.Cap.BUTT
    }

    fun setData(points: List<DayPoint>, slices: List<StatusSlice>) {
        series = points
        split = slices
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        // 上半部分：柱状图
        val chartH = h * 0.62f
        val count = max(series.size, 1)
        val slot = w / count
        val barW = slot * 0.55f
        val maxValue = max(series.maxOfOrNull { it.value } ?: 0, 1)
        val primary = ContextCompat.getColor(context, R.color.primary)
        series.forEachIndexed { index, point ->
            val cx = slot * index + slot / 2f
            val ratio = point.value.toFloat() / maxValue
            val barH = (chartH - 40f) * ratio
            barPaint.color = if (point.value > 0) primary else
                ContextCompat.getColor(context, R.color.surface_variant)
            val top = chartH - 30f - barH
            canvas.drawRoundRect(RectF(cx - barW / 2f, top, cx + barW / 2f, chartH - 30f), 8f, 8f, barPaint)
            if (point.value > 0) {
                canvas.drawText(point.value.toString(), cx, top - 8f, valuePaint)
            }
            canvas.drawText(point.label, cx, chartH - 6f, labelPaint)
        }

        // 下半部分：环形图 + 图例
        val centerY = chartH + (h - chartH) / 2f + 6f
        val radius = (h - chartH) / 2f - 18f
        if (radius > 4f) {
            val cx = radius + 16f
            val oval = RectF(cx - radius, centerY - radius, cx + radius, centerY + radius)
            canvas.drawArc(oval, 0f, 360f, false, ringBgPaint)
            val total = max(split.sumOf { it.value }, 0)
            if (total > 0) {
                var start = -90f
                split.filter { it.value > 0 }.forEach { slice ->
                    val sweep = 360f * slice.value / total
                    ringPaint.color = slice.color
                    canvas.drawArc(oval, start, sweep - 1.5f, false, ringPaint)
                    start += sweep
                }
            }
            val legendX = cx + radius * 2 + 28f
            val legendPaint = Paint(valuePaint).apply { textAlign = Paint.Align.LEFT }
            split.forEachIndexed { index, slice ->
                val y = centerY - 16f + index * 34f
                barPaint.color = slice.color
                canvas.drawCircle(legendX, y - 5f, 8f, barPaint)
                legendPaint.color = ContextCompat.getColor(context, R.color.text_primary)
                canvas.drawText("${slice.label} ${slice.value}", legendX + 18f, y, legendPaint)
            }
        }
    }
}
