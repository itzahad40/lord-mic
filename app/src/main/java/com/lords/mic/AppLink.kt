package com.lords.mic

import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * One target app. Lords Mic streams the processed voice (mono, 16-bit, 48 kHz) to a receiver inside that app
 * over a loopback TCP socket, so only this phone can connect.
 *
 * Protocol: "LGPL" + 1 byte token length + token, then frames of [int32 LE byte count][PCM16 LE samples].
 * The token must be the same string as in the receiver inside the target app (Lords Gram: PlaybackLink.java).
 */
class AppLink(
    val id: String,
    val title: String,
    val badge: String,
    val port: Int,
    private val token: String,
    val defaultOn: Boolean
) {
    @Volatile var enabled = false
        private set

    /** true while a receiver inside the target app is connected. */
    @Volatile var connected = false
        private set

    /** Level (0..1) of the audio really written to the app, for the "apps" side of the mic icon. */
    @Volatile var sentLevel = 0f
        private set

    private val queue = ArrayBlockingQueue<ByteArray>(64) // about 640 ms: the oldest frame is dropped when full
    private var thread: Thread? = null
    @Volatile private var generation = 0

    @Synchronized
    fun setEnabled(on: Boolean) {
        if (on == enabled) return
        enabled = on
        generation++
        thread?.interrupt()
        thread = null
        if (on) {
            queue.clear()
            val g = generation
            thread = Thread({ run(g) }, "lm-link-$id").also {
                it.isDaemon = true
                it.start()
            }
        } else {
            connected = false
            sentLevel = 0f
        }
    }

    /** Called from the audio thread: never blocks. */
    fun offer(samples: ShortArray, n: Int) {
        if (!enabled || n <= 0) return
        val b = ByteArray(n * 2)
        for (i in 0 until n) {
            val v = samples[i].toInt()
            b[2 * i] = (v and 0xFF).toByte()
            b[2 * i + 1] = (v shr 8).toByte()
        }
        if (!queue.offer(b)) {
            queue.poll()
            queue.offer(b)
        }
    }

    private fun run(gen: Int) {
        while (enabled && gen == generation) {
            var s: Socket? = null
            try {
                s = Socket()
                s.tcpNoDelay = true
                s.connect(InetSocketAddress("127.0.0.1", port), 500)
                val out = s.getOutputStream()

                val tok = token.toByteArray(Charsets.UTF_8)
                out.write("LGPL".toByteArray(Charsets.US_ASCII))
                out.write(tok.size)
                out.write(tok)
                out.flush()

                connected = true
                queue.clear()
                while (enabled && gen == generation) {
                    val b = queue.poll(200, TimeUnit.MILLISECONDS) ?: continue
                    val frame = ByteArray(4 + b.size)
                    frame[0] = (b.size and 0xFF).toByte()
                    frame[1] = ((b.size shr 8) and 0xFF).toByte()
                    frame[2] = ((b.size shr 16) and 0xFF).toByte()
                    frame[3] = ((b.size shr 24) and 0xFF).toByte()
                    System.arraycopy(b, 0, frame, 4, b.size)
                    out.write(frame)

                    var peak = 0
                    var i = 0
                    while (i < b.size) {
                        val v = (b[i].toInt() and 0xFF) or (b[i + 1].toInt() shl 8)
                        val a = if (v < 0) -v else v
                        if (a > peak) peak = a
                        i += 2
                    }
                    sentLevel = maxOf(peak / 32768f, sentLevel * 0.85f)
                }
            } catch (_: InterruptedException) {
                break
            } catch (_: Throwable) {
                // the app is not running or not in a call yet: try again below
            } finally {
                if (gen == generation) {
                    connected = false
                    sentLevel = 0f
                }
                try {
                    s?.close()
                } catch (_: Throwable) {
                }
            }
            if (enabled && gen == generation) {
                try {
                    Thread.sleep(1000)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
    }
}

object AppLinks {
    val all = listOf(
        AppLink("lordsgram", "Lords Gram", "L", 47831, "LG-LORDSMIC-LINK-KEY-1", true),
        AppLink("starmaker", "StarMaker", "S", 47832, "SM-LORDSMIC-LINK-KEY-1", false)
    )

    fun offerAll(samples: ShortArray, n: Int) {
        for (l in all) l.offer(samples, n)
    }

    /** Highest send level among connected apps (right side of the mic icon). */
    fun sentLevel(): Float {
        var m = 0f
        for (l in all) if (l.enabled && l.connected && l.sentLevel > m) m = l.sentLevel
        return m
    }

    fun stopAll() {
        for (l in all) l.setEnabled(false)
    }
}
