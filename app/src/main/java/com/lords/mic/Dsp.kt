package com.lords.mic

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** RBJ biquad filter (peaking EQ, high-pass, low-pass). Pure Kotlin, no Android classes. */
class Biquad {
    private var b0 = 1f
    private var b1 = 0f
    private var b2 = 0f
    private var a1 = 0f
    private var a2 = 0f
    private var z1 = 0f
    private var z2 = 0f

    /** false = the filter is flat and can be skipped. */
    var active = false

    fun process(x: Float): Float {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    fun reset() {
        z1 = 0f
        z2 = 0f
    }

    fun peaking(freq: Float, db: Float, q: Float, sampleRate: Int) {
        val a = 10f.pow(db / 40f)
        val w0 = 2f * PI.toFloat() * freq / sampleRate
        val alpha = sin(w0) / (2f * q)
        val cs = cos(w0)
        val a0 = 1f + alpha / a
        b0 = (1f + alpha * a) / a0
        b1 = (-2f * cs) / a0
        b2 = (1f - alpha * a) / a0
        a1 = (-2f * cs) / a0
        a2 = (1f - alpha / a) / a0
    }

    fun highpass(freq: Float, q: Float, sampleRate: Int) {
        val w0 = 2f * PI.toFloat() * freq / sampleRate
        val alpha = sin(w0) / (2f * q)
        val cs = cos(w0)
        val a0 = 1f + alpha
        b0 = (1f + cs) / 2f / a0
        b1 = -(1f + cs) / a0
        b2 = b0
        a1 = (-2f * cs) / a0
        a2 = (1f - alpha) / a0
    }

    fun lowpass(freq: Float, q: Float, sampleRate: Int) {
        val w0 = 2f * PI.toFloat() * freq / sampleRate
        val alpha = sin(w0) / (2f * q)
        val cs = cos(w0)
        val a0 = 1f + alpha
        b0 = (1f - cs) / 2f / a0
        b1 = (1f - cs) / a0
        b2 = b0
        a1 = (-2f * cs) / a0
        a2 = (1f - alpha) / a0
    }
}
