package com.example

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.TypedValue
import android.view.View

/**
 * Native Canvas real-time dual-series speed chart (Download & Upload).
 * Renders actual polled SpeedSample points dynamically without mock data.
 */
class SpeedHistoryChartView(context: Context) : View(context) {

    private var samples: List<SpeedSample> = emptyList()

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E2E8F0")
        strokeWidth = dpF(1f)
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(dpF(4f), dpF(4f)), 0f)
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#64748B")
        textSize = spF(10.5f)
        textAlign = Paint.Align.LEFT
    }

    private val dlLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0052CC")
        strokeWidth = dpF(2.5f)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val ulLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#047857")
        strokeWidth = dpF(2f)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val dlFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val emptyTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#64748B")
        textSize = spF(13f)
        textAlign = Paint.Align.CENTER
    }

    fun submitSamples(newSamples: List<SpeedSample>) {
        samples = newSamples
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padLeft = dpF(12f)
        val padRight = dpF(12f)
        val padTop = dpF(16f)
        val padBottom = dpF(16f)
        val chartW = (w - padLeft - padRight).coerceAtLeast(1f)
        val chartH = (h - padTop - padBottom).coerceAtLeast(1f)

        // Draw horizontal gridlines
        val steps = 3
        for (i in 0..steps) {
            val y = padTop + chartH * (i / steps.toFloat())
            canvas.drawLine(padLeft, y, w - padRight, y, gridPaint)
        }

        if (samples.size < 2) {
            canvas.drawText(
                "جاري جمع قراءات السرعة الحية...",
                w / 2f,
                h / 2f + dpF(4f),
                emptyTextPaint
            )
            return
        }

        val maxRaw = samples.maxOf { maxOf(it.downloadBytesPerSec, it.uploadBytesPerSec) }
        val maxVal = maxOf(maxRaw, 1024L).toFloat() * 1.15f

        canvas.drawText(
            TelemetryFormatter.formatSpeedBytesPerSec(maxVal.toLong()),
            padLeft,
            padTop - dpF(4f),
            labelPaint
        )

        val dlPath = Path()
        val dlAreaPath = Path()
        val ulPath = Path()

        val count = samples.size
        samples.forEachIndexed { idx, sample ->
            val x = padLeft + chartW * (idx / (count - 1).toFloat())
            val dlY = padTop + chartH * (1f - (sample.downloadBytesPerSec / maxVal).coerceIn(0f, 1f))
            val ulY = padTop + chartH * (1f - (sample.uploadBytesPerSec / maxVal).coerceIn(0f, 1f))

            if (idx == 0) {
                dlPath.moveTo(x, dlY)
                dlAreaPath.moveTo(x, padTop + chartH)
                dlAreaPath.lineTo(x, dlY)
                ulPath.moveTo(x, ulY)
            } else {
                dlPath.lineTo(x, dlY)
                dlAreaPath.lineTo(x, dlY)
                ulPath.lineTo(x, ulY)
            }
            if (idx == count - 1) {
                dlAreaPath.lineTo(x, padTop + chartH)
                dlAreaPath.close()
            }
        }

        dlFillPaint.shader = LinearGradient(
            0f, padTop, 0f, padTop + chartH,
            Color.parseColor("#330052CC"),
            Color.parseColor("#000052CC"),
            Shader.TileMode.CLAMP
        )

        canvas.drawPath(dlAreaPath, dlFillPaint)
        canvas.drawPath(ulPath, ulLinePaint)
        canvas.drawPath(dlPath, dlLinePaint)
    }

    private fun dpF(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    private fun spF(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
}
