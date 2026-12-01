package com.lords.mic

import kotlin.math.floor

/** Small helpers for decoded audio. Pure Kotlin, no Android classes. */
object Pcm {

    /** Growable list of 16-bit samples. */
    class ShortList(initial: Int = 1 shl 16) {
        var data = ShortArray(initial)
        var size = 0

        fun add(v: Short) {
            if (size == data.size) data = data.copyOf(data.size * 2)
            data[size++] = v
        }
    }

    /**
     * Interleaved PCM16 (e.g. L,R,L,R...) -> mono samples appended to [out].
     * [count] is the number of shorts in [src] to read, starting at index 0.
     */
    fun downmixInto(src: ShortArray, count: Int, channels: Int, out: ShortList, maxSamples: Int) {
        val ch = if (channels < 1) 1 else channels
        var i = 0
        while (i + ch <= count && out.size < maxSamples) {
            var sum = 0
            for (c in 0 until ch) sum += src[i + c].toInt()
            out.add((sum / ch).toShort())
            i += ch
        }
    }

    /** Mono samples at [srcRate] -> mono samples at 48 kHz (linear interpolation). */
    fun to48k(src: ShortArray, len: Int, srcRate: Int): ShortArray {
        if (len <= 0) return ShortArray(0)
        if (srcRate == 48000) return src.copyOf(len)
        val outLen = (len.toLong() * 48000L / srcRate).toInt()
        val out = ShortArray(outLen)
        val step = srcRate / 48000.0
        for (i in 0 until outLen) {
            val p = i * step
            val i0 = floor(p).toInt()
            val frac = (p - i0).toFloat()
            val a = src[if (i0 < len) i0 else len - 1].toInt()
            val b = src[if (i0 + 1 < len) i0 + 1 else len - 1].toInt()
            out[i] = (a + (b - a) * frac).toInt().toShort()
        }
        return out
    }
}
