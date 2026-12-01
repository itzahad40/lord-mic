package com.lords.mic

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Arrays
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.tanh

/** Single shared instances used by the UI, the service and the audio thread. */
object Core {
    val engine = AudioEngine()
    val music = MusicPlayer()
}

/**
 * Mic (+ optional extra mic) -> EQ -> voice effect -> gain/volume -> delay -> (+ backing track) -> apps and/or WAV file.
 * The voice is NOT played back on this phone; it only goes to the apps that are switched on in the Apps tab.
 * Zero delay is not possible on Android: the mic buffer alone adds a few milliseconds.
 */
class AudioEngine {

    companion object {
        const val SAMPLE_RATE = 48000
        const val FRAME = 480 // 10 ms
        val EQ_FREQ = floatArrayOf(60f, 400f, 1000f, 2500f, 6300f, 16000f)
    }

    /** Level (0..1) of the mic, for the left side of the mic icon. */
    @Volatile var micLevel = 0f

    /** true when the mic gives only digital silence for 1.5 s (Android is blocking it, or the wrong device is picked). */
    @Volatile var noSignal = false
        private set

    @Volatile var running = false
        private set

    /** Set when the extra mic could not be opened (many phones allow only one mic at a time). */
    @Volatile var extraError: String? = null
        private set

    @Volatile private var thread: Thread? = null
    @Volatile private var rec: AudioRecord? = null
    @Volatile private var inputDevice: AudioDeviceInfo? = null
    @Volatile private var appCtx: Context? = null
    @Volatile private var btRoute = false

    private val wavLock = Any()
    private var wav: WavWriter? = null

    /** Switches the mic device while running (and remembers it for the next start). */
    fun setInputDevice(d: AudioDeviceInfo?) {
        inputDevice = d
        val c = appCtx
        if (running && c != null) Devices.prepareRoute(c, d)
        try {
            rec?.setPreferredDevice(d)
        } catch (_: Throwable) {
        }
        if (running && d != null && Devices.isBluetooth(d)) {
            // the Bluetooth channel needs a moment to open, then the mic is pointed at it again
            Handler(Looper.getMainLooper()).postDelayed({
                try {
                    rec?.setPreferredDevice(d)
                } catch (_: Throwable) {
                }
            }, 900)
        }
    }

    /** Returns null on success, otherwise a short error text. */
    @Synchronized
    fun start(ctx: Context): String? {
        if (running) return null
        appCtx = ctx.applicationContext

        val minIn = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val minOut = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minIn <= 0 || minOut <= 0) return "This phone does not support 48 kHz mono audio"

        var r: AudioRecord? = null
        var x: AudioRecord? = null
        var t: AudioTrack? = null
        try {
            r = AudioRecord(
                MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                max(minIn, FRAME * 2 * 4)
            )
            if (r.state != AudioRecord.STATE_INITIALIZED) {
                r.release()
                return "Mic could not start (permission missing, or another app is using the mic)"
            }
            // the chosen mic if it is connected, otherwise a connected headset / neckband, otherwise the phone mic
            val dev = Devices.resolve(ctx, Settings.inputKey)
            inputDevice = dev
            btRoute = dev != null && Devices.isBluetooth(dev)
            Devices.prepareRoute(ctx, dev)
            if (dev != null) r.setPreferredDevice(dev)

            // local playback of the backing track (only used when "Send music to apps" is off)
            t = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(max(minOut, FRAME * 2 * 4))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            r?.release()
            t?.release()
            return "Error: ${e.message}"
        }

        // optional extra mic (a second device): if the phone refuses, we just run without it
        extraError = null
        if (Settings.extraOn) {
            val xd = Devices.find(ctx, Settings.extraKey)
            if (xd == null) {
                extraError = "Extra mic: choose a device in the Mic tab"
            } else {
                try {
                    x = AudioRecord(
                        MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                        max(minIn, FRAME * 2 * 4)
                    )
                    if (x.state != AudioRecord.STATE_INITIALIZED) {
                        x.release()
                        x = null
                        extraError = "Extra mic could not open (this phone allows only one mic at a time)"
                    } else {
                        x.setPreferredDevice(xd)
                    }
                } catch (e: Exception) {
                    x?.release()
                    x = null
                    extraError = "Extra mic error: ${e.message}"
                }
            }
        }

        rec = r
        running = true
        val rr = r!!
        val tt = t!!
        val xx = x
        thread = Thread({ loop(rr, tt, xx) }, "lm-audio").also {
            it.priority = Thread.MAX_PRIORITY
            it.start()
        }
        return null
    }

    @Synchronized
    fun stop() {
        running = false
        try {
            thread?.join(1500)
        } catch (_: InterruptedException) {
        }
        thread = null
        stopRecording()
        micLevel = 0f
        appCtx?.let { Devices.releaseRoute(it) }
    }

    /** Starts writing the final output (voice + backing track) to a WAV file. */
    fun startRecording(file: File) {
        synchronized(wavLock) {
            wav?.close()
            wav = WavWriter(file)
        }
    }

    fun stopRecording() {
        synchronized(wavLock) {
            wav?.close()
            wav = null
        }
    }

    val isRecording: Boolean get() = synchronized(wavLock) { wav != null }

    private fun loop(
        r: AudioRecord,
        track: AudioTrack,
        extra: AudioRecord?
    ) {
        val maxDelay = SAMPLE_RATE // 1 s
        val delayBuf = FloatArray(maxDelay)
        var wp = 0
        val inBuf = ShortArray(FRAME)
        val extraBuf = ShortArray(FRAME)
        val outBuf = ShortArray(FRAME)
        val localBuf = ShortArray(FRAME)
        val musicBuf = FloatArray(FRAME)
        val bands = Array(6) { Biquad() }
        val fx = VoiceFx(SAMPLE_RATE)
        var gain = 1f
        var eqVersion = -1
        var fxIndex = -1
        var trackPlaying = false
        var silentFrames = 0
        noSignal = false

        try {
            if (btRoute) {
                try {
                    Thread.sleep(800) // let the Bluetooth channel open
                    r.setPreferredDevice(inputDevice)
                } catch (_: Throwable) {
                }
            }
            r.startRecording()
            extra?.startRecording()
            while (running) {
                val n = r.read(inBuf, 0, FRAME)
                if (n < 0) break
                if (n == 0) continue

                if (extra != null) {
                    val m = extra.read(extraBuf, 0, FRAME, AudioRecord.READ_NON_BLOCKING)
                    Arrays.fill(extraBuf, if (m > 0) m else 0, FRAME, 0.toShort())
                }

                if (Settings.eqVersion != eqVersion) {
                    eqVersion = Settings.eqVersion
                    for (b in 0 until 6) {
                        val db = Settings.eq[b].toFloat()
                        if (abs(db) < 0.05f) {
                            bands[b].active = false
                            bands[b].reset()
                        } else {
                            bands[b].peaking(EQ_FREQ[b], db, 1f, SAMPLE_RATE)
                            bands[b].active = true
                        }
                    }
                }
                if (Settings.fxIndex != fxIndex) {
                    fxIndex = Settings.fxIndex
                    fx.setEffect(fxIndex)
                }
                fx.amount = Settings.fxAmountPct / 100f

                val targetGain = 10f.pow(Settings.gainDb / 20f)
                val extraGain = 10f.pow(Settings.extraGainDb / 20f)
                val vol = Settings.volumePct / 100f
                val delaySamples = (Settings.delayMs * SAMPLE_RATE / 1000).coerceIn(0, maxDelay - 1)
                val musicVol = Settings.musicVolPct / 100f
                val toApps = Settings.musicToApps

                Arrays.fill(musicBuf, 0f)
                val musicOn = Core.music.mix(musicBuf, n)

                var micPeak = 0f
                var localUsed = false
                for (i in 0 until n) {
                    val raw = inBuf[i] / 32768f
                    val ra = abs(raw)
                    if (ra > micPeak) micPeak = ra

                    var x = raw
                    if (extra != null) x += extraBuf[i] / 32768f * extraGain
                    for (b in bands) {
                        if (b.active) x = b.process(x)
                    }
                    x = fx.process(x)
                    gain += (targetGain - gain) * 0.002f
                    x *= gain * vol

                    delayBuf[wp] = x
                    var rp = wp - delaySamples
                    if (rp < 0) rp += maxDelay
                    var y = delayBuf[rp]
                    wp++
                    if (wp >= maxDelay) wp = 0

                    if (musicOn) {
                        if (toApps) {
                            y += musicBuf[i] * musicVol
                        } else {
                            localBuf[i] = (softClip(musicBuf[i] * musicVol) * 32767f).toInt().toShort()
                            localUsed = true
                        }
                    }
                    outBuf[i] = (softClip(y) * 32767f).toInt().toShort()
                }
                micLevel = max(micPeak, micLevel * 0.85f)
                if (micPeak == 0f) silentFrames++ else silentFrames = 0
                noSignal = silentFrames > 150

                // backing track on this phone (only when it is not sent to the apps)
                if (localUsed) {
                    if (!trackPlaying) {
                        track.play()
                        trackPlaying = true
                    }
                    track.write(localBuf, 0, n)
                } else if (trackPlaying) {
                    track.pause()
                    track.flush()
                    trackPlaying = false
                }

                AppLinks.offerAll(outBuf, n)
                synchronized(wavLock) {
                    wav?.write(outBuf, n)
                }
            }
        } catch (_: Throwable) {
        } finally {
            running = false
            try { r.stop() } catch (_: Throwable) {}
            r.release()
            try { extra?.stop() } catch (_: Throwable) {}
            extra?.release()
            try { track.stop() } catch (_: Throwable) {}
            track.release()
            rec = null
            micLevel = 0f
            noSignal = false
            stopRecording()
            appCtx?.let { Devices.releaseRoute(it) }
        }
    }

    /** Smoothly soft-clips peaks above 0.8 without a hard limiter. */
    private fun softClip(x: Float): Float {
        val a = abs(x)
        if (a < 0.8f) return x
        val s = 0.8f + 0.2f * tanh((a - 0.8f) / 0.2f)
        return if (x < 0f) -s else s
    }
}

/** Minimal mono 16-bit 48 kHz WAV writer. */
class WavWriter(file: File) {
    private val raf = RandomAccessFile(file, "rw")
    private var bytes = 0

    init {
        raf.setLength(0)
        raf.write(ByteArray(44))
    }

    fun write(s: ShortArray, n: Int) {
        val b = ByteArray(n * 2)
        for (i in 0 until n) {
            val v = s[i].toInt()
            b[2 * i] = (v and 0xFF).toByte()
            b[2 * i + 1] = (v shr 8).toByte()
        }
        raf.write(b)
        bytes += b.size
    }

    fun close() {
        try {
            val sr = AudioEngine.SAMPLE_RATE
            val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            h.put("RIFF".toByteArray())
            h.putInt(36 + bytes)
            h.put("WAVE".toByteArray())
            h.put("fmt ".toByteArray())
            h.putInt(16)
            h.putShort(1)
            h.putShort(1)
            h.putInt(sr)
            h.putInt(sr * 2)
            h.putShort(2)
            h.putShort(16)
            h.put("data".toByteArray())
            h.putInt(bytes)
            raf.seek(0)
            raf.write(h.array())
        } finally {
            raf.close()
        }
    }
}
