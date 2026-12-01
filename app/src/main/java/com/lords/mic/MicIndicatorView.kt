package com.lords.mic

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/**
 * Silver mic in the middle. Left arcs glow red while your mic is picking up sound,
 * right arcs glow silver while that sound is really being sent into an app (Lords Gram / StarMaker).
 */
class MicIndicatorView(c: Context) : View(c) {

    private var mic = 0f
    private var sent = 0f
    private val thresholds = floatArrayOf(0.12f, 0.3f, 0.5f, 0.7f)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = T.SIL; style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = T.SIL; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val cap = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = T.SUB; textAlign = Paint.Align.CENTER }
    private val rect = RectF()

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null) // needed for the glow
    }

    /** Linear peak (0..1) -> meter position (0..1) on a -60 dB .. 0 dB scale, so quiet speech is visible too. */
    private fun meter(v: Float): Float {
        if (v <= 0f) return 0f
        return ((20f * log10(max(v, 0.00001f)) + 60f) / 60f).coerceIn(0f, 1f)
    }

    fun setLevels(micLevel: Float, sentLevel: Float) {
        if (micLevel == mic && sentLevel == sent) return
        mic = micLevel
        sent = sentLevel
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val s = min(w, h)
        val cx = w / 2f
        val top = h * 0.08f

        // mic body
        val bw = s * 0.2f
        val bh = s * 0.4f
        rect.set(cx - bw / 2, top, cx + bw / 2, top + bh)
        fill.setShadowLayer(s * 0.05f, 0f, 0f, T.RED)
        canvas.drawRoundRect(rect, bw / 2, bw / 2, fill)
        fill.clearShadowLayer()

        // holder, stem, base
        line.strokeWidth = s * 0.035f
        val hw = bw * 0.95f
        rect.set(cx - hw, top + bh * 0.45f, cx + hw, top + bh * 0.45f + bh * 0.8f)
        canvas.drawArc(rect, 20f, 140f, false, line)
        val stemTop = rect.bottom
        canvas.drawLine(cx, stemTop, cx, stemTop + s * 0.09f, line)
        canvas.drawLine(cx - bw * 0.7f, stemTop + s * 0.09f, cx + bw * 0.7f, stemTop + s * 0.09f, line)

        // arcs
        val cy = top + bh * 0.5f
        arc.strokeWidth = s * 0.04f
        val m = meter(mic)
        val o = meter(sent)
        for (i in 0 until 4) {
            val r = s * (0.31f + 0.1f * i)
            rect.set(cx - r, cy - r, cx + r, cy + r)

            val onL = m >= thresholds[i]
            arc.color = if (onL) T.RED else T.TRACK
            if (onL) arc.setShadowLayer(s * 0.06f, 0f, 0f, T.RED) else arc.clearShadowLayer()
            canvas.drawArc(rect, 145f, 70f, false, arc)

            val onR = o >= thresholds[i]
            arc.color = if (onR) T.SIL else T.TRACK
            if (onR) arc.setShadowLayer(s * 0.06f, 0f, 0f, T.SIL) else arc.clearShadowLayer()
            canvas.drawArc(rect, -35f, 70f, false, arc)
        }
        arc.clearShadowLayer()

        cap.textSize = s * 0.11f
        canvas.drawText("MIC", cx - s * 0.62f, h - s * 0.04f, cap)
        canvas.drawText("APPS", cx + s * 0.62f, h - s * 0.04f, cap)
    }
}
