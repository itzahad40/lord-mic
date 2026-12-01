package com.lords.mic

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import java.nio.ByteOrder

/**
 * Backing-track player. The whole file is decoded once into mono 48 kHz samples in memory; the audio engine then
 * pulls 10 ms at a time with [mix], so the track stays in time with the mic. It only advances while the engine
 * (START) is running.
 */
class MusicPlayer {

    companion object {
        private const val MAX_MINUTES = 12
        private const val TIMEOUT_US = 10_000L
    }

    @Volatile var pcm = ShortArray(0)
        private set
    @Volatile var length = 0
        private set
    @Volatile var pos = 0
        private set
    @Volatile var playing = false
        private set
    @Volatile var loading = false
        private set
    @Volatile var title = "No track selected"
        private set

    /** Last load error, shown once by the UI. */
    @Volatile var error: String? = null

    val hasTrack: Boolean get() = length > 0

    fun load(ctx: Context, uri: Uri) {
        if (loading) return
        loading = true
        playing = false
        error = null
        val app = ctx.applicationContext
        Thread({
            try {
                val name = displayName(app, uri)
                val samples = decode(app, uri)
                if (samples.isEmpty()) {
                    error = "Could not read audio from this file"
                } else {
                    pcm = samples
                    length = samples.size
                    pos = 0
                    title = name
                }
            } catch (e: Throwable) {
                error = "Could not open file: " + (e.message ?: e.javaClass.simpleName)
            } finally {
                loading = false
            }
        }, "lm-decode").start()
    }

    fun toggle() {
        if (length == 0) return
        if (!playing && pos >= length) pos = 0
        playing = !playing
    }

    fun pause() {
        playing = false
    }

    fun seekFraction(f: Float) {
        if (length == 0) return
        pos = (f.coerceIn(0f, 1f) * (length - 1)).toInt()
    }

    fun skipSeconds(sec: Int) {
        if (length == 0) return
        pos = (pos + sec * 48000).coerceIn(0, length - 1)
    }

    fun fraction(): Float = if (length > 1) pos.toFloat() / (length - 1) else 0f

    /** Adds up to [n] samples (float -1..1) into [out] from index 0. Returns true if music was written. */
    fun mix(out: FloatArray, n: Int): Boolean {
        if (!playing || length == 0) return false
        val d = pcm
        val l = length
        var p = pos
        var i = 0
        while (i < n && p < l) {
            out[i] = d[p] / 32768f
            p++
            i++
        }
        if (p >= l) {
            playing = false
            p = 0
        }
        pos = p
        return i > 0
    }

    private fun displayName(ctx: Context, uri: Uri): String {
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (i >= 0) {
                        val s = c.getString(i)
                        if (!s.isNullOrBlank()) return s
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return uri.lastPathSegment ?: "Backing track"
    }

    /** Decodes any audio file Android supports into mono 48 kHz samples. */
    private fun decode(ctx: Context, uri: Uri): ShortArray {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(ctx, uri, null)
            var track = -1
            var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    track = i
                    fmt = f
                    break
                }
            }
            if (track < 0 || fmt == null) return ShortArray(0)
            ex.selectTrack(track)

            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val mime = fmt.getString(MediaFormat.KEY_MIME)!!
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(fmt, null, null, 0)
            codec.start()

            val maxSamples = rate * 60 * MAX_MINUTES
            val mono = Pcm.ShortList()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var tmp = ShortArray(8192)

            while (!outputDone && mono.size < maxSamples) {
                if (!inputDone) {
                    val ii = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (ii >= 0) {
                        val buf = codec.getInputBuffer(ii)!!
                        val size = ex.readSampleData(buf, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(ii, 0, size, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val oi = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                if (oi >= 0) {
                    if (info.size > 0) {
                        val ob = codec.getOutputBuffer(oi)!!
                        ob.position(info.offset)
                        ob.limit(info.offset + info.size)
                        val sb = ob.order(ByteOrder.nativeOrder()).asShortBuffer()
                        val count = sb.remaining()
                        if (tmp.size < count) tmp = ShortArray(count)
                        sb.get(tmp, 0, count)
                        Pcm.downmixInto(tmp, count, channels, mono, maxSamples)
                    }
                    codec.releaseOutputBuffer(oi, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val nf = codec.outputFormat
                    rate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                }
            }
            return Pcm.to48k(mono.data, mono.size, rate)
        } finally {
            try {
                codec?.stop()
            } catch (_: Throwable) {
            }
            try {
                codec?.release()
            } catch (_: Throwable) {
            }
            ex.release()
        }
    }
}
