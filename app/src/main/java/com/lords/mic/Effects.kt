package com.lords.mic

import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Voice effects for the mic signal (mono, float -1..1). Pure Kotlin, no Android classes.
 * Index order matches NAMES: 0 None, 1 Echo, 2 Reverb, 3 Megaphone, 4 Robot, 5 Chorus, 6 Deep, 7 Chipmunk.
 * `amount` (0..1) is the strength of the selected effect.
 */
class VoiceFx(private val sr: Int = 48000) {

    companion object {
        val NAMES = listOf("None", "Echo", "Reverb", "Megaphone", "Robot", "Chorus", "Deep", "Chipmunk")
        val SUBS = listOf(
            "Clean voice", "Stage hall", "Big room", "Loud speaker",
            "Metal voice", "Thick voice", "Lower pitch", "Higher pitch"
        )
        private const val TWO_PI = (2.0 * PI).toFloat()
    }

    @Volatile
    var amount = 0.6f

    private var idx = 0

    // ---- echo
    private val echoBuf = FloatArray((sr * 0.6f).toInt())
    private var echoW = 0

    // ---- reverb (4 combs + 2 all-pass, Freeverb style)
    private class Comb(n: Int) {
        val buf = FloatArray(n)
        var i = 0
        var store = 0f
        fun p(x: Float, fb: Float, damp: Float): Float {
            val o = buf[i]
            store = o * (1f - damp) + store * damp
            buf[i] = x + store * fb
            i++
            if (i >= buf.size) i = 0
            return o
        }
    }

    private class AllPass(n: Int) {
        val buf = FloatArray(n)
        var i = 0
        fun p(x: Float): Float {
            val b = buf[i]
            val o = -x + b
            buf[i] = x + b * 0.5f
            i++
            if (i >= buf.size) i = 0
            return o
        }
    }

    private val combs = listOf(1116, 1188, 1277, 1356).map { Comb((it * sr / 44100f).toInt()) }
    private val allPasses = listOf(556, 441).map { AllPass((it * sr / 44100f).toInt()) }

    // ---- megaphone
    private val megaHp = Biquad().also { it.highpass(500f, 0.7f, sr) }
    private val megaLp = Biquad().also { it.lowpass(3400f, 0.7f, sr) }

    // ---- robot
    private var robotPhase = 0f

    // ---- chorus
    private val chorusBuf = FloatArray((sr * 0.1f).toInt())
    private var chorusW = 0
    private var lfo1 = 0f
    private var lfo2 = 0f

    // ---- pitch shifter (two crossfading delay taps)
    private val pitchWindow = (0.04f * sr)
    private val pitchBuf = FloatArray(8192)
    private val pitchMask = 8191
    private var pitchW = 0
    private var pitchPhase = 0f

    fun setEffect(i: Int) {
        idx = i.coerceIn(0, NAMES.size - 1)
        reset()
    }

    fun reset() {
        echoBuf.fill(0f); echoW = 0
        for (c in combs) { c.buf.fill(0f); c.i = 0; c.store = 0f }
        for (a in allPasses) { a.buf.fill(0f); a.i = 0 }
        megaHp.reset(); megaLp.reset()
        robotPhase = 0f
        chorusBuf.fill(0f); chorusW = 0; lfo1 = 0f; lfo2 = 0f
        pitchBuf.fill(0f); pitchW = 0; pitchPhase = 0f
    }

    fun process(x: Float): Float = when (idx) {
        0 -> x
        1 -> echo(x)
        2 -> reverb(x)
        3 -> megaphone(x)
        4 -> robot(x)
        5 -> chorus(x)
        6 -> pitch(x, 2f.pow(-(1f + 7f * amount) / 12f))
        else -> pitch(x, 2f.pow((1f + 7f * amount) / 12f))
    }

    private fun echo(x: Float): Float {
        val n = echoBuf.size
        var r = echoW - (0.30f * sr).toInt()
        if (r < 0) r += n
        val delayed = echoBuf[r]
        echoBuf[echoW] = x + delayed * 0.45f
        echoW++
        if (echoW >= n) echoW = 0
        return x + delayed * (0.9f * amount)
    }

    private fun reverb(x: Float): Float {
        val inp = x * 0.15f
        var s = 0f
        for (c in combs) s += c.p(inp, 0.84f, 0.2f)
        for (a in allPasses) s = a.p(s)
        return x * (1f - 0.35f * amount) + s * (1.6f * amount)
    }

    private fun megaphone(x: Float): Float {
        var y = megaLp.process(megaHp.process(x))
        y = tanh(y * 3f) * 0.7f
        return x * (1f - amount) + y * amount * 1.2f
    }

    private fun robot(x: Float): Float {
        robotPhase += TWO_PI * 60f / sr
        if (robotPhase > TWO_PI) robotPhase -= TWO_PI
        val ring = x * sin(robotPhase)
        return x * (1f - amount) + ring * amount * 1.4f
    }

    private fun chorus(x: Float): Float {
        val n = chorusBuf.size
        chorusBuf[chorusW] = x
        lfo1 += TWO_PI * 0.8f / sr
        if (lfo1 > TWO_PI) lfo1 -= TWO_PI
        lfo2 += TWO_PI * 1.3f / sr
        if (lfo2 > TWO_PI) lfo2 -= TWO_PI
        val t1 = readFrac(chorusBuf, chorusW - (0.018f + 0.006f * sin(lfo1)) * sr, n)
        val t2 = readFrac(chorusBuf, chorusW - (0.024f + 0.007f * sin(lfo2)) * sr, n)
        chorusW++
        if (chorusW >= n) chorusW = 0
        return x * (1f - 0.4f * amount) + (t1 + t2) * 0.5f * amount
    }

    private fun pitch(x: Float, ratio: Float): Float {
        pitchBuf[pitchW] = x
        pitchPhase += (1f - ratio) / pitchWindow
        pitchPhase -= floor(pitchPhase)
        var p2 = pitchPhase + 0.5f
        if (p2 >= 1f) p2 -= 1f
        val s1 = sin(PI.toFloat() * pitchPhase)
        val s2 = sin(PI.toFloat() * p2)
        val y = readFrac(pitchBuf, pitchW - pitchPhase * pitchWindow, pitchBuf.size) * (s1 * s1) +
            readFrac(pitchBuf, pitchW - p2 * pitchWindow, pitchBuf.size) * (s2 * s2)
        pitchW = (pitchW + 1) and pitchMask
        return y
    }

    /** Linear-interpolated read at a (possibly fractional) position of a circular buffer. */
    private fun readFrac(buf: FloatArray, pos: Float, n: Int): Float {
        var p = pos
        while (p < 0f) p += n
        val i0 = p.toInt()
        val frac = p - i0
        val a = buf[i0 % n]
        val b = buf[(i0 + 1) % n]
        return a + (b - a) * frac
    }
}
