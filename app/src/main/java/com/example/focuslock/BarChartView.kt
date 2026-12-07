package com.example.focuslock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

class BarChartView(context: Context) : View(context) {

    private var values: List<Float> = emptyList()
    private var labels: List<String> = emptyList()
    private var texts: List<String> = emptyList()

    private val d = resources.displayMetrics.density
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    fun setData(v: List<Float>, l: List<String>, t: List<String>) {
        values = v
        labels = l
        texts = t
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (values.isEmpty()) return
        val w = width.toFloat()
        val h = height.toFloat()
        val topPad = 22f * d
        val bottomPad = 24f * d
        val chartH = h - topPad - bottomPad
        val baseY = topPad + chartH
        val slot = w / values.size
        val barW = slot * 0.46f
        val maxV = maxOf(values.maxOrNull() ?: 0f, 0.0001f)

        for (i in values.indices) {
            val cx = slot * i + slot / 2f
            val v = values[i]
            val isLast = i == values.size - 1

            val barH = if (v < 0f) 3f * d else maxOf(v / maxV * chartH, 3f * d)
            barPaint.color = when {
                v < 0f -> Color.parseColor("#23262C")
                isLast -> Color.parseColor("#8EB8FF")
                else -> Color.parseColor("#2C3037")
            }
            canvas.drawRoundRect(
                RectF(cx - barW / 2f, baseY - barH, cx + barW / 2f, baseY),
                4f * d, 4f * d, barPaint
            )

            textPaint.textSize = 11f * d
            textPaint.color = if (isLast) Color.parseColor("#ECEDEF") else Color.parseColor("#868B94")
            canvas.drawText(texts[i], cx, baseY - barH - 6f * d, textPaint)
            canvas.drawText(labels[i], cx, h - 6f * d, textPaint)
        }
    }
}