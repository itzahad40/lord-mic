package com.lords.mic

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt

/** One vertical equalizer slider, -12 .. +12 dB. */
class EqBandView(c: Context, private val onChange: (Int) -> Unit) : View(c) {

    var db = 0
        set(value) {
            field = value.coerceIn(-12, 12)
            invalidate()
        }

    private val padV = Ui.dp(c, 12).toFloat()
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = T.TRACK; strokeWidth = Ui.dp(c, 5).toFloat(); strokeCap = Paint.Cap.ROUND
    }
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = T.RED; strokeWidth = Ui.dp(c, 5).toFloat(); strokeCap = Paint.Cap.ROUND
    }
    private val mid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = T.SUB; strokeWidth = Ui.dp(c, 1).toFloat() }
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = T.SIL }
    private val knobRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = T.RED; style = Paint.Style.STROKE; strokeWidth = Ui.dp(c, 2).toFloat()
    }

    private fun yFor(v: Int): Float {
        val span = height - 2 * padV
        return padV + (12 - v) / 24f * span
    }

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        canvas.drawLine(x, padV, x, height - padV, track)
        val y0 = yFor(0)
        val y = yFor(db)
        canvas.drawLine(x, y0, x, y, fillP)
        canvas.drawLine(x - Ui.dp(context, 8), y0, x + Ui.dp(context, 8), y0, mid)
        val r = Ui.dp(context, 10).toFloat()
        canvas.drawCircle(x, y, r, knob)
        canvas.drawCircle(x, y, r, knobRing)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val span = height - 2 * padV
                if (span <= 0f) return true
                val frac = ((e.y - padV) / span).coerceIn(0f, 1f)
                val v = (12f - frac * 24f).roundToInt().coerceIn(-12, 12)
                if (v != db) {
                    db = v
                    onChange(v)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(e)
    }
}
