package com.lords.mic

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

/** Colours taken from the Lords Mic logo: black, glowing red, chrome silver. */
object T {
    val BG = Color.parseColor("#070707")
    val CARD = Color.parseColor("#121010")
    val LINE = Color.parseColor("#2B1414")
    val SUB = Color.parseColor("#9B9AA3")
    val RED = Color.parseColor("#FF2D2D")
    val DRED = Color.parseColor("#5A0B0B")
    val SIL = Color.parseColor("#D9DCE1")
    val TRACK = Color.parseColor("#2E2222")
    val PINK = Color.parseColor("#FF6B6B")
}

object Ui {

    fun dp(c: Context, v: Float): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()
    fun dp(c: Context, v: Int): Int = dp(c, v.toFloat())

    fun shape(
        c: Context, fill: Int, radiusDp: Float,
        stroke: Int = 0, strokeDp: Float = 0f, dashed: Boolean = false
    ): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(fill)
        g.cornerRadius = dp(c, radiusDp).toFloat()
        if (strokeDp > 0f) {
            if (dashed) g.setStroke(dp(c, strokeDp), stroke, dp(c, 4f).toFloat(), dp(c, 3f).toFloat())
            else g.setStroke(dp(c, strokeDp), stroke)
        }
        return g
    }

    fun text(c: Context, s: String, sp: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(c)
        t.text = s
        t.textSize = sp
        t.setTextColor(color)
        if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
        return t
    }

    fun lp(w: Int, h: Int, weight: Float = 0f): LinearLayout.LayoutParams =
        if (weight > 0f) LinearLayout.LayoutParams(w, h, weight) else LinearLayout.LayoutParams(w, h)

    fun gap(c: Context, h: Int): View {
        val v = View(c)
        v.layoutParams = lp(1, dp(c, h))
        return v
    }

    fun sectionTitle(c: Context, s: String): TextView {
        val t = text(c, s.uppercase(), 12f, T.SUB, true)
        t.letterSpacing = 0.12f
        t.setPadding(dp(c, 4), dp(c, 14), 0, dp(c, 8))
        return t
    }

    fun card(c: Context): LinearLayout {
        val l = LinearLayout(c)
        l.orientation = LinearLayout.VERTICAL
        l.background = shape(c, T.CARD, 14f, T.LINE, 1f)
        l.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12))
        val p = lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        p.bottomMargin = dp(c, 10)
        l.layoutParams = p
        return l
    }

    fun icon(c: Context, res: Int, sizeDp: Int, tint: Int): ImageView {
        val i = ImageView(c)
        i.setImageResource(res)
        i.setColorFilter(tint)
        i.layoutParams = lp(dp(c, sizeDp), dp(c, sizeDp))
        return i
    }

    fun seekBar(c: Context): SeekBar {
        val track = shape(c, T.TRACK, 3f)
        track.setSize(-1, dp(c, 5))
        val fill = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(T.DRED, T.RED))
        fill.cornerRadius = dp(c, 3f).toFloat()
        fill.setSize(-1, dp(c, 5))
        val clip = ClipDrawable(fill, Gravity.START, ClipDrawable.HORIZONTAL)
        val layers = LayerDrawable(arrayOf(track, clip))
        layers.setId(0, android.R.id.background)
        layers.setId(1, android.R.id.progress)

        val thumb = GradientDrawable()
        thumb.shape = GradientDrawable.OVAL
        thumb.setColor(T.SIL)
        thumb.setStroke(dp(c, 2f), T.RED)
        thumb.setSize(dp(c, 20), dp(c, 20))

        val sb = SeekBar(c)
        sb.progressDrawable = layers
        sb.thumb = thumb
        sb.thumbOffset = 0
        sb.splitTrack = false
        sb.setPadding(dp(c, 10), dp(c, 8), dp(c, 10), dp(c, 8))
        sb.layoutParams = lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 34))
        return sb
    }

    fun switch(c: Context, on: Boolean, onChange: (Boolean) -> Unit): Switch {
        val s = Switch(c)
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        s.thumbTintList = ColorStateList(states, intArrayOf(T.SIL, T.SUB))
        s.trackTintList = ColorStateList(states, intArrayOf(T.RED, T.TRACK))
        s.isChecked = on
        s.setOnCheckedChangeListener { _, v -> onChange(v) }
        return s
    }

    /** Label on the left, value on the right, slider below. Values go from [min] to [max] in [step]s. */
    fun sliderRow(
        c: Context, label: String, min: Int, max: Int, step: Int, value: Int,
        fmt: (Int) -> String, onChange: (Int) -> Unit
    ): View {
        val col = LinearLayout(c)
        col.orientation = LinearLayout.VERTICAL
        col.layoutParams = lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)

        val head = LinearLayout(c)
        head.orientation = LinearLayout.HORIZONTAL
        head.layoutParams = lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        val l = text(c, label, 14f, Color.WHITE)
        l.layoutParams = lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        val v = text(c, fmt(value), 14f, T.RED, true)
        head.addView(l)
        head.addView(v)

        val sb = seekBar(c)
        sb.max = (max - min) / step
        sb.progress = ((value - min) / step).coerceIn(0, sb.max)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val x = min + p * step
                v.text = fmt(x)
                if (fromUser) onChange(x)
            }

            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        col.addView(head)
        col.addView(sb)
        return col
    }

    /** A row with a round radio dot, a title and an optional second line. */
    fun radioRow(c: Context, title: String, sub: String?, checked: Boolean, onClick: () -> Unit): View {
        val row = LinearLayout(c)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(c, 8), 0, dp(c, 8))
        row.layoutParams = lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)

        val dot = FrameLayout(c)
        val ring = GradientDrawable()
        ring.shape = GradientDrawable.OVAL
        ring.setColor(Color.TRANSPARENT)
        ring.setStroke(dp(c, 2f), if (checked) T.RED else T.SUB)
        dot.background = ring
        dot.layoutParams = lp(dp(c, 22), dp(c, 22))
        if (checked) {
            val inner = View(c)
            val g = GradientDrawable()
            g.shape = GradientDrawable.OVAL
            g.setColor(T.RED)
            inner.background = g
            val ip = FrameLayout.LayoutParams(dp(c, 10), dp(c, 10))
            ip.gravity = Gravity.CENTER
            dot.addView(inner, ip)
        }

        val col = LinearLayout(c)
        col.orientation = LinearLayout.VERTICAL
        val lp0 = lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        lp0.leftMargin = dp(c, 12)
        col.layoutParams = lp0
        col.addView(text(c, title, 15f, if (checked) Color.WHITE else T.SIL))
        if (sub != null) col.addView(text(c, sub, 12f, T.SUB))

        row.addView(dot)
        row.addView(col)
        row.setOnClickListener { onClick() }
        return row
    }

    fun chip(c: Context, label: String, selected: Boolean, dashed: Boolean = false): TextView {
        val t = text(c, label, 13f, if (selected) Color.WHITE else T.SIL, selected)
        t.gravity = Gravity.CENTER
        t.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8))
        t.background = when {
            dashed -> shape(c, Color.TRANSPARENT, 18f, T.RED, 1f, true)
            selected -> shape(c, T.DRED, 18f, T.RED, 1f)
            else -> shape(c, T.CARD, 18f, T.LINE, 1f)
        }
        val p = lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        p.rightMargin = dp(c, 8)
        t.layoutParams = p
        return t
    }
}
