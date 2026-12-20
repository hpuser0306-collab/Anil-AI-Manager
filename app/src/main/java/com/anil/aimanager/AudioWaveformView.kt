package com.anil.aimanager

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import kotlin.math.max

/** Simple, honest waveform renderer: empty samples are shown as unavailable/analyzing. */
class AudioWaveformView(context: Context) : View(context) {
    var amplitudes: FloatArray = FloatArray(0)
        set(value) {
            field = value
            invalidate()
        }
    var analyzing: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF66C9B8.toInt()
        strokeWidth = 2.5f
        strokeCap = Paint.Cap.ROUND
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF53657F.toInt()
        strokeWidth = 1f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFB6C8DB.toInt()
        textSize = 11f * resources.displayMetrics.scaledDensity
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val mid = height / 2f
        canvas.drawLine(0f, mid, width.toFloat(), mid, guidePaint)
        if (amplitudes.isEmpty()) {
            canvas.drawText(
                if (analyzing) "Analyzing audio waveform…" else "Waveform unavailable for this audio format",
                8f, mid + textPaint.textSize / 3f, textPaint
            )
            return
        }
        val step = width.toFloat() / amplitudes.size.coerceAtLeast(1)
        amplitudes.forEachIndexed { index, amplitude ->
            val halfHeight = max(2f, amplitude.coerceIn(0f, 1f) * (height * 0.42f))
            val x = (index + 0.5f) * step
            canvas.drawLine(x, mid - halfHeight, x, mid + halfHeight, barPaint)
        }
    }
}
