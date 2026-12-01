package com.lords.mic

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class Preset(
    val name: String,
    val gain: Int,
    val volume: Int,
    val delay: Int,
    val extraGain: Int,
    val eq: IntArray,
    val fx: Int,
    val amount: Int,
    val builtin: Boolean
)

/** Built-in presets plus the ones the user saves (stored as JSON in SharedPreferences). */
object Presets {

    private val builtins = listOf(
        Preset("Flat", 12, 100, 0, 12, intArrayOf(0, 0, 0, 0, 0, 0), 0, 60, true),
        Preset("Stage", 18, 100, 0, 12, intArrayOf(3, 2, -1, 2, 3, 2), 1, 40, true),
        Preset("Podcast", 14, 100, 0, 12, intArrayOf(4, 2, 0, 3, 1, -2), 0, 60, true)
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("lordsmic", Context.MODE_PRIVATE)

    fun isBuiltinName(name: String) = builtins.any { it.name.equals(name, ignoreCase = true) }

    fun all(ctx: Context): List<Preset> = builtins + user(ctx)

    private fun user(ctx: Context): List<Preset> {
        val out = ArrayList<Preset>()
        try {
            val arr = JSONArray(prefs(ctx).getString("presets_json", "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val e = o.getJSONArray("eq")
                out.add(
                    Preset(
                        o.getString("name"), o.getInt("gain"), o.getInt("volume"), o.getInt("delay"),
                        o.getInt("extraGain"), IntArray(6) { k -> e.optInt(k, 0) },
                        o.getInt("fx"), o.getInt("amount"), false
                    )
                )
            }
        } catch (_: Exception) {
            // corrupt JSON: ignore, user presets start empty
        }
        return out
    }

    private fun write(ctx: Context, list: List<Preset>) {
        val arr = JSONArray()
        for (p in list) {
            val o = JSONObject()
            o.put("name", p.name)
            o.put("gain", p.gain)
            o.put("volume", p.volume)
            o.put("delay", p.delay)
            o.put("extraGain", p.extraGain)
            o.put("eq", JSONArray(p.eq.toList()))
            o.put("fx", p.fx)
            o.put("amount", p.amount)
            arr.put(o)
        }
        prefs(ctx).edit().putString("presets_json", arr.toString()).apply()
    }

    /** Saves the current settings under [name]. Returns false if the name is empty or belongs to a built-in preset. */
    fun saveCurrent(ctx: Context, name: String): Boolean {
        val n = name.trim()
        if (n.isEmpty() || isBuiltinName(n)) return false
        val p = Preset(
            n, Settings.gainDb, Settings.volumePct, Settings.delayMs, Settings.extraGainDb,
            Settings.eq.copyOf(), Settings.fxIndex, Settings.fxAmountPct, false
        )
        val list = user(ctx).filter { !it.name.equals(n, ignoreCase = true) } + p
        write(ctx, list)
        Settings.presetName = n
        return true
    }

    fun delete(ctx: Context, name: String) {
        write(ctx, user(ctx).filter { it.name != name })
        if (Settings.presetName == name) Settings.presetName = ""
    }

    fun apply(p: Preset) {
        Settings.gainDb = p.gain
        Settings.volumePct = p.volume
        Settings.delayMs = p.delay
        Settings.extraGainDb = p.extraGain
        Settings.fxIndex = p.fx
        Settings.fxAmountPct = p.amount
        for (i in 0 until 6) Settings.eq[i] = p.eq[i]
        Settings.eqVersion++
        Settings.presetName = p.name
    }
}
