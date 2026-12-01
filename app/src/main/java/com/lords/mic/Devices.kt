package com.lords.mic

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Lists the audio input devices this phone has right now (phone mic, wired headset / neckband, USB mic, Bluetooth).
 * The phone mic is always there. A connected headset / neckband / USB / Bluetooth mic is picked automatically
 * and shows up in the Mic tab drop-down with its name; when it is unplugged the phone mic is used again.
 */
object Devices {

    private const val BUILTIN_MIC = 15
    private const val BT_SCO = 7
    private const val BLE_HEADSET = 26

    class Dev(val key: String, val label: String, val info: AudioDeviceInfo)

    /** Set by the activity while it is on screen, so the Mic tab can redraw when a device comes or goes. */
    @Volatile var onChanged: (() -> Unit)? = null

    private var watching = false
    private var routed = false

    /** Type numbers are written out so the code compiles on every API level. */
    private fun typeName(type: Int): String? = when (type) {
        BUILTIN_MIC -> "Phone mic"
        3 -> "Wired headset"     // TYPE_WIRED_HEADSET (earphone / neckband with mic)
        11, 22 -> "USB mic"      // TYPE_USB_DEVICE, TYPE_USB_HEADSET
        BT_SCO -> "Bluetooth"    // TYPE_BLUETOOTH_SCO
        BLE_HEADSET -> "Bluetooth LE" // TYPE_BLE_HEADSET (Android 12+)
        else -> null
    }

    fun isBluetooth(d: AudioDeviceInfo) = d.type == BT_SCO || d.type == BLE_HEADSET

    /** Phone mic first, then every connected external mic with its name. */
    fun inputs(ctx: Context): List<Dev> {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        var phone: Dev? = null
        val ext = ArrayList<Dev>()
        for (d in am.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
            val type = typeName(d.type) ?: continue
            if (d.type == BUILTIN_MIC) {
                if (phone == null) phone = Dev("$BUILTIN_MIC|", type, d)
                continue
            }
            val name = d.productName?.toString()?.trim().orEmpty()
            val key = "${d.type}|$name"
            if (ext.any { it.key == key }) continue
            ext.add(Dev(key, if (name.isEmpty()) type else "$type ($name)", d))
        }
        val out = ArrayList<Dev>()
        phone?.let { out.add(it) }
        out.addAll(ext)
        return out
    }

    /** The device for a saved key, or null for Auto / a device that is not connected. */
    fun find(ctx: Context, key: String): AudioDeviceInfo? {
        if (key.isEmpty()) return null
        return inputs(ctx).firstOrNull { it.key == key }?.info
    }

    /** A connected external mic if there is one, otherwise the phone mic. */
    fun defaultDev(ctx: Context): Dev? {
        val all = inputs(ctx)
        return all.firstOrNull { it.info.type != BUILTIN_MIC } ?: all.firstOrNull()
    }

    fun defaultInput(ctx: Context): AudioDeviceInfo? = defaultDev(ctx)?.info

    /** The device that is really used: the chosen one if it is connected, else the default. */
    fun resolveDev(ctx: Context, key: String): Dev? {
        if (key.isNotEmpty()) {
            inputs(ctx).firstOrNull { it.key == key }?.let { return it }
        }
        return defaultDev(ctx)
    }

    fun resolve(ctx: Context, key: String): AudioDeviceInfo? = resolveDev(ctx, key)?.info

    fun labelFor(ctx: Context, key: String): String {
        if (key.isEmpty()) return "Auto"
        return inputs(ctx).firstOrNull { it.key == key }?.label ?: "Not connected"
    }

    /** Bluetooth mics only work after the phone opens the headset's call (SCO) channel. */
    @Suppress("DEPRECATION")
    fun prepareRoute(ctx: Context, d: AudioDeviceInfo?) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        try {
            if (d != null && isBluetooth(d)) {
                if (Build.VERSION.SDK_INT >= 31) {
                    val cd = am.availableCommunicationDevices.firstOrNull { it.id == d.id }
                    if (cd != null) {
                        am.mode = AudioManager.MODE_IN_COMMUNICATION
                        am.setCommunicationDevice(cd)
                        routed = true
                    }
                } else {
                    am.startBluetoothSco()
                    am.isBluetoothScoOn = true
                    routed = true
                }
            } else {
                releaseRoute(ctx)
            }
        } catch (_: Throwable) {
        }
    }

    @Suppress("DEPRECATION")
    fun releaseRoute(ctx: Context) {
        if (!routed) return
        routed = false
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                am.clearCommunicationDevice()
            } else {
                am.isBluetoothScoOn = false
                am.stopBluetoothSco()
            }
            am.mode = AudioManager.MODE_NORMAL
        } catch (_: Throwable) {
        }
    }

    /**
     * Starts watching for devices that connect / disconnect (once). A newly connected mic is selected
     * automatically; if the selected mic is unplugged the phone mic takes over. Works while recording too.
     */
    fun watch(ctx: Context) {
        if (watching) return
        watching = true
        val app = ctx.applicationContext
        val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
                if (added.any { it.isSource && typeName(it.type) != null && it.type != BUILTIN_MIC }) {
                    Settings.inputKey = "" // back to Auto, so the new mic is used
                }
                changed(app)
            }

            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
                changed(app)
            }
        }
        am.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
    }

    private fun changed(app: Context) {
        Core.engine.setInputDevice(resolve(app, Settings.inputKey))
        onChanged?.invoke()
    }
}
