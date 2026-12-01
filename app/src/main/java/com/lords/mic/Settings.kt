package com.lords.mic

import android.content.Context

/**
 * All user-adjustable values in one place. The audio thread reads them directly (they are @Volatile),
 * the UI writes them, and they are saved to SharedPreferences when the app goes to the background.
 */
object Settings {
    @Volatile var gainDb = 0             // 0 dB unity; 0 .. 100
    @Volatile var volumePct = 100        // 0 .. 100
    @Volatile var delayMs = 0            // 0 .. 1000 (steps of 10)
    @Volatile var extraOn = false
    @Volatile var extraGainDb = 0        // 0 dB unity; 0 .. 100
    @Volatile var fxIndex = 0            // see VoiceFx.NAMES
    @Volatile var fxAmountPct = 60       // 0 .. 100
    @Volatile var musicVolPct = 70       // 0 .. 100
    @Volatile var musicToApps = true     // true: music goes into the apps, false: plays on this phone
    @Volatile var inputKey = ""          // "" = Auto
    @Volatile var extraKey = ""
    @Volatile var presetName = ""

    /** Equalizer gains in dB (-12 .. 12) for 60 / 400 / 1k / 2.5k / 6.3k / 16k Hz. */
    val eq = IntArray(6)

    /** Incremented whenever an EQ value changes, so the audio thread knows to recompute its filters. */
    @Volatile var eqVersion = 0

    fun setEq(band: Int, db: Int) {
        eq[band] = db.coerceIn(-12, 12)
        eqVersion++
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("lordsmic", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        val p = prefs(ctx)
        gainDb = p.getInt("gainDb", gainDb)
        volumePct = p.getInt("volumePct", volumePct)
        delayMs = p.getInt("delayMs", delayMs)
        extraOn = p.getBoolean("extraOn", extraOn)
        extraGainDb = p.getInt("extraGainDb", extraGainDb)
        fxIndex = p.getInt("fxIndex", fxIndex).coerceIn(0, VoiceFx.NAMES.size - 1)
        fxAmountPct = p.getInt("fxAmountPct", fxAmountPct)
        musicVolPct = p.getInt("musicVolPct", musicVolPct)
        musicToApps = p.getBoolean("musicToApps", musicToApps)
        inputKey = p.getString("inputKey", "") ?: ""
        extraKey = p.getString("extraKey", "") ?: ""
        presetName = p.getString("presetName", "") ?: ""
        for (i in 0 until 6) eq[i] = p.getInt("eq$i", 0).coerceIn(-12, 12)
        eqVersion++
        for (l in AppLinks.all) l.setEnabled(p.getBoolean("app_" + l.id, l.defaultOn))
    }

    fun save(ctx: Context) {
        val e = prefs(ctx).edit()
        e.putInt("gainDb", gainDb)
        e.putInt("volumePct", volumePct)
        e.putInt("delayMs", delayMs)
        e.putBoolean("extraOn", extraOn)
        e.putInt("extraGainDb", extraGainDb)
        e.putInt("fxIndex", fxIndex)
        e.putInt("fxAmountPct", fxAmountPct)
        e.putInt("musicVolPct", musicVolPct)
        e.putBoolean("musicToApps", musicToApps)
        e.putString("inputKey", inputKey)
        e.putString("extraKey", extraKey)
        e.putString("presetName", presetName)
        for (i in 0 until 6) e.putInt("eq$i", eq[i])
        for (l in AppLinks.all) e.putBoolean("app_" + l.id, l.enabled)
        e.apply()
    }
}
