package com.lords.mic

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/** Lists the audio input devices this phone has right now (phone mic, wired earphone, USB mic, Bluetooth). */
object Devices {

    private const val BUILTIN_MIC = 15

    class Dev(val key: String, val label: String, val info: AudioDeviceInfo)

    /** Type numbers are written out so the code compiles on every API level. */
    private fun typeName(type: Int): String? = when (type) {
        BUILTIN_MIC -> "Phone mic"
        3 -> "Wired earphone"    // TYPE_WIRED_HEADSET
        11, 22 -> "USB mic"      // TYPE_USB_DEVICE, TYPE_USB_HEADSET
        7 -> "Bluetooth"         // TYPE_BLUETOOTH_SCO
        26 -> "Bluetooth LE"     // TYPE_BLE_HEADSET (Android 12+)
        else -> null
    }

    fun inputs(ctx: Context): List<Dev> {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val out = ArrayList<Dev>()
        for (d in am.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
            val type = typeName(d.type) ?: continue
            val name = d.productName?.toString()?.trim().orEmpty()
            val builtin = d.type == BUILTIN_MIC
            val label = if (builtin || name.isEmpty()) type else "$type ($name)"
            out.add(Dev("${d.type}|${if (builtin) "" else name}", label, d))
        }
        return out
    }

    /** The device for a saved key, or null for Auto / a device that is not plugged in. */
    fun find(ctx: Context, key: String): AudioDeviceInfo? {
        if (key.isEmpty()) return null
        return inputs(ctx).firstOrNull { it.key == key }?.info
    }

    /** Prefer a connected external mic, falling back to the phone's built-in mic. */
    fun defaultInput(ctx: Context): AudioDeviceInfo? {
        val available = inputs(ctx)
        return available.firstOrNull { it.info.type != BUILTIN_MIC }?.info
            ?: available.firstOrNull()?.info
    }

    fun labelFor(ctx: Context, key: String): String {
        if (key.isEmpty()) return "Auto"
        return inputs(ctx).firstOrNull { it.key == key }?.label ?: "Not connected"
    }
}
