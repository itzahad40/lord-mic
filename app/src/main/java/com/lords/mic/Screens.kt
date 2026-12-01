package com.lords.mic

import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

/** The five tabs: Apps, Mic, Sound, Effects, Music. Each build function returns a fresh view. */
class Screens(private val a: MainActivity) {

    private val tickers = ArrayList<() -> Unit>()

    /** Called every 60 ms by the activity while the current tab is visible. */
    fun tick() {
        for (t in tickers) t()
    }

    private fun root(): LinearLayout {
        tickers.clear()
        val l = LinearLayout(a)
        l.orientation = LinearLayout.VERTICAL
        l.setPadding(Ui.dp(a, 14), Ui.dp(a, 6), Ui.dp(a, 14), Ui.dp(a, 20))
        return l
    }

    private val wrap = LinearLayout.LayoutParams.WRAP_CONTENT
    private val match = LinearLayout.LayoutParams.MATCH_PARENT

    // ---------------------------------------------------------------- Apps

    fun apps(): View {
        val r = root()
        r.addView(Ui.sectionTitle(a, "Send my voice to"))

        for (l in AppLinks.all) {
            val card = Ui.card(a)
            val row = LinearLayout(a)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL

            val badge = Ui.text(a, l.badge, 18f, Color.WHITE, true)
            badge.gravity = Gravity.CENTER
            badge.background = Ui.shape(a, T.DRED, 22f, T.RED, 1f)
            badge.layoutParams = Ui.lp(Ui.dp(a, 44), Ui.dp(a, 44))

            val col = LinearLayout(a)
            col.orientation = LinearLayout.VERTICAL
            val cp = Ui.lp(0, wrap, 1f)
            cp.leftMargin = Ui.dp(a, 12)
            col.layoutParams = cp
            col.addView(Ui.text(a, l.title, 16f, Color.WHITE, true))
            val status = Ui.text(a, "", 12f, T.SUB)
            col.addView(status)

            val sw = Ui.switch(a, l.enabled) { on -> l.setEnabled(on) }

            row.addView(badge)
            row.addView(col)
            row.addView(sw)
            card.addView(row)
            r.addView(card)

            tickers.add {
                val s = when {
                    !l.enabled -> "Off"
                    !Core.engine.running -> "On. Press START"
                    l.connected -> "Connected. Voice is going in"
                    else -> "Waiting for ${l.title} (open it / join a call)"
                }
                if (status.text.toString() != s) status.text = s
                status.setTextColor(if (l.enabled && l.connected) T.SIL else T.SUB)
            }
        }

        val info = Ui.card(a)
        info.addView(Ui.text(a, "How it works", 14f, Color.WHITE, true))
        info.addView(
            Ui.text(
                a,
                "Your voice (with gain, equalizer, effects and music) goes only into the apps switched on above. " +
                    "You will not hear yourself on this phone. Inside Lords Gram it is mixed together with Fight mode.",
                12f, T.SUB
            )
        )
        r.addView(info)
        return r
    }

    // ---------------------------------------------------------------- Mic

    fun mic(): View {
        val r = root()
        r.addView(Ui.sectionTitle(a, "Input device"))
        val devCard = Ui.card(a)
        val devs = Devices.inputs(a)
        val cur = Devices.resolveDev(a, Settings.inputKey)

        val spinner = Spinner(a)
        val adapter = object : ArrayAdapter<String>(
            a, android.R.layout.simple_spinner_item, devs.map { it.label }
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(Color.WHITE)
                v.textSize = 15f
                return v
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getDropDownView(position, convertView, parent) as TextView
                v.setTextColor(if (devs[position].key == cur?.key) T.RED else Color.WHITE)
                v.textSize = 15f
                v.setBackgroundColor(T.CARD)
                v.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12))
                return v
            }
        }
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter
        spinner.backgroundTintList = ColorStateList.valueOf(T.RED)
        spinner.setPopupBackgroundDrawable(Ui.shape(a, T.CARD, 10f, T.LINE, 1f))
        val curIndex = devs.indexOfFirst { it.key == cur?.key }.coerceAtLeast(0)
        spinner.setSelection(curIndex, false)
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (pos !in devs.indices || pos == curIndex) return
                Settings.inputKey = devs[pos].key
                Core.engine.setInputDevice(devs[pos].info)
                a.show(1)
            }

            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        devCard.addView(spinner, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, wrap))
        devCard.addView(
            Ui.text(
                a,
                "Phone mic is used by default. A wired headset, neckband, USB or Bluetooth mic shows up here " +
                    "with its name as soon as it is connected and is selected automatically.",
                12f, T.SUB
            )
        )
        r.addView(devCard)

        r.addView(Ui.sectionTitle(a, "Extra mic"))
        val ex = Ui.card(a)
        val head = LinearLayout(a)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val t = Ui.text(a, "Use a second mic", 15f, Color.WHITE)
        t.layoutParams = Ui.lp(0, wrap, 1f)
        head.addView(t)
        head.addView(Ui.switch(a, Settings.extraOn) { Settings.extraOn = it })
        ex.addView(head)

        val pick = Ui.chip(a, "Device: " + Devices.labelFor(a, Settings.extraKey), false)
        pick.setOnClickListener { chooseExtra() }
        (pick.layoutParams as LinearLayout.LayoutParams).topMargin = Ui.dp(a, 8)
        ex.addView(pick)

        ex.addView(Ui.gap(a, 6))
        ex.addView(
            Ui.sliderRow(a, "Extra mic gain", 0, 100, 1, Settings.extraGainDb, { "+$it dB" }) { Settings.extraGainDb = it }
        )
        ex.addView(
            Ui.text(
                a,
                "Takes effect at the next START. Many phones allow only one mic at a time; " +
                    "then the extra mic is skipped.",
                12f, T.SUB
            )
        )
        val err = Ui.text(a, "", 12f, T.PINK)
        ex.addView(err)
        tickers.add {
            val e = Core.engine.extraError
            val s = if (Settings.extraOn && e != null) e else ""
            if (err.text.toString() != s) err.text = s
        }
        r.addView(ex)
        return r
    }

    private fun chooseExtra() {
        val devs = Devices.inputs(a)
        if (devs.isEmpty()) {
            Toast.makeText(a, "No input devices found", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = devs.map { it.label }.toTypedArray()
        AlertDialog.Builder(a)
            .setTitle("Extra mic device")
            .setItems(labels) { _, i ->
                Settings.extraKey = devs[i].key
                a.show(1)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------------------------------------------------------------- Sound

    fun sound(): View {
        val r = root()

        r.addView(Ui.sectionTitle(a, "Amplifier"))
        val amp = Ui.card(a)
        amp.addView(Ui.sliderRow(a, "Gain", 0, 100, 1, Settings.gainDb, { "+$it dB" }) { Settings.gainDb = it })
        amp.addView(Ui.sliderRow(a, "Volume", 0, 100, 1, Settings.volumePct, { "$it%" }) { Settings.volumePct = it })
        amp.addView(
            Ui.sliderRow(a, "Delay", 0, 1000, 10, Settings.delayMs, { "$it ms" }) { Settings.delayMs = it }
        )
        r.addView(amp)

        r.addView(Ui.sectionTitle(a, "Equalizer"))
        val eqCard = Ui.card(a)
        val bandsRow = LinearLayout(a)
        bandsRow.orientation = LinearLayout.HORIZONTAL
        val names = listOf("60", "400", "1k", "2.5k", "6.3k", "16k")
        for (b in 0 until 6) {
            val col = LinearLayout(a)
            col.orientation = LinearLayout.VERTICAL
            col.gravity = Gravity.CENTER_HORIZONTAL
            col.layoutParams = Ui.lp(0, wrap, 1f)

            val v = Ui.text(a, fmtDb(Settings.eq[b]), 11f, T.RED, true)
            v.gravity = Gravity.CENTER
            val band = EqBandView(a) { db ->
                Settings.setEq(b, db)
                v.text = fmtDb(db)
            }
            band.db = Settings.eq[b]
            band.layoutParams = Ui.lp(Ui.dp(a, 44), Ui.dp(a, 170))
            val n = Ui.text(a, names[b], 11f, T.SUB)
            n.gravity = Gravity.CENTER

            col.addView(v)
            col.addView(band)
            col.addView(n)
            bandsRow.addView(col)
        }
        eqCard.addView(bandsRow)
        val reset = Ui.chip(a, "Reset equalizer", false)
        (reset.layoutParams as LinearLayout.LayoutParams).topMargin = Ui.dp(a, 8)
        reset.setOnClickListener {
            for (i in 0 until 6) Settings.eq[i] = 0
            Settings.eqVersion++
            a.show(2)
        }
        eqCard.addView(reset)
        r.addView(eqCard)

        r.addView(Ui.sectionTitle(a, "Presets"))
        val pc = Ui.card(a)
        val hs = HorizontalScrollView(a)
        hs.isHorizontalScrollBarEnabled = false
        val chips = LinearLayout(a)
        chips.orientation = LinearLayout.HORIZONTAL
        for (p in Presets.all(a)) {
            val c = Ui.chip(a, p.name, Settings.presetName == p.name)
            c.setOnClickListener {
                Presets.apply(p)
                a.show(2)
            }
            if (!p.builtin) {
                c.setOnLongClickListener {
                    AlertDialog.Builder(a)
                        .setTitle("Delete preset \"${p.name}\"?")
                        .setPositiveButton("Delete") { _, _ ->
                            Presets.delete(a, p.name)
                            a.show(2)
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                    true
                }
            }
            chips.addView(c)
        }
        val save = Ui.chip(a, "+ Save current", false, true)
        save.setOnClickListener { askPresetName() }
        chips.addView(save)
        hs.addView(chips)
        pc.addView(hs)
        pc.addView(Ui.text(a, "Tap to load. Long-press your own preset to delete it.", 12f, T.SUB))
        r.addView(pc)
        return r
    }

    private fun fmtDb(v: Int): String = if (v > 0) "+$v" else "$v"

    private fun askPresetName() {
        val input = android.widget.EditText(a)
        input.hint = "Preset name"
        input.setSingleLine(true)
        input.setTextColor(Color.WHITE)
        input.setHintTextColor(T.SUB)
        AlertDialog.Builder(a)
            .setTitle("Save preset")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString()
                if (Presets.saveCurrent(a, name)) {
                    a.show(2)
                } else {
                    Toast.makeText(a, "Enter a name that is not Flat, Stage or Podcast", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------------------------------------------------------------- Effects

    fun effects(): View {
        val r = root()
        r.addView(Ui.sectionTitle(a, "Voice effect"))
        val c = Ui.card(a)
        for (i in VoiceFx.NAMES.indices) {
            c.addView(Ui.radioRow(a, VoiceFx.NAMES[i], VoiceFx.SUBS[i], Settings.fxIndex == i) {
                Settings.fxIndex = i
                a.show(3)
            })
        }
        r.addView(c)
        val amt = Ui.card(a)
        amt.addView(Ui.sliderRow(a, "Effect amount", 0, 100, 1, Settings.fxAmountPct, { "$it%" }) {
            Settings.fxAmountPct = it
        })
        r.addView(amt)
        return r
    }

    // ---------------------------------------------------------------- Music

    fun music(): View {
        val r = root()
        r.addView(Ui.sectionTitle(a, "Backing track"))
        val m = Core.music

        val card = Ui.card(a)
        val title = Ui.text(a, "", 15f, Color.WHITE, true)
        title.setSingleLine(true)
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        card.addView(title)

        val pick = Ui.chip(a, "Choose audio file", false, true)
        (pick.layoutParams as LinearLayout.LayoutParams).topMargin = Ui.dp(a, 8)
        pick.setOnClickListener { a.pickMusic() }
        card.addView(pick)

        var touching = false
        val seek = Ui.seekBar(a)
        seek.max = 1000
        val time = Ui.text(a, "0:00 / 0:00", 12f, T.SUB)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) m.seekFraction(p / 1000f)
            }

            override fun onStartTrackingTouch(s: SeekBar?) {
                touching = true
            }

            override fun onStopTrackingTouch(s: SeekBar?) {
                touching = false
            }
        })
        card.addView(Ui.gap(a, 6))
        card.addView(seek)
        card.addView(time)

        val controls = LinearLayout(a)
        controls.orientation = LinearLayout.HORIZONTAL
        controls.gravity = Gravity.CENTER
        val prev = Ui.icon(a, R.drawable.ic_prev, 30, T.SIL)
        val play = Ui.icon(a, R.drawable.ic_play, 46, T.RED)
        val next = Ui.icon(a, R.drawable.ic_next, 30, T.SIL)
        for (v in listOf(prev, play, next)) {
            v.scaleType = ImageView.ScaleType.FIT_CENTER
            (v.layoutParams as LinearLayout.LayoutParams).apply {
                leftMargin = Ui.dp(a, 18)
                rightMargin = Ui.dp(a, 18)
            }
        }
        prev.setOnClickListener { m.seekFraction(0f) }
        next.setOnClickListener { m.skipSeconds(10) }
        play.setOnClickListener {
            if (!Core.engine.running) {
                Toast.makeText(a, "Press START first: the track plays together with the mic", Toast.LENGTH_SHORT).show()
            }
            m.toggle()
        }
        controls.addView(prev)
        controls.addView(play)
        controls.addView(next)
        card.addView(controls)
        r.addView(card)

        val set = Ui.card(a)
        set.addView(Ui.sliderRow(a, "Music volume", 0, 100, 1, Settings.musicVolPct, { "$it%" }) {
            Settings.musicVolPct = it
        })
        val sw = LinearLayout(a)
        sw.orientation = LinearLayout.HORIZONTAL
        sw.gravity = Gravity.CENTER_VERTICAL
        val col = LinearLayout(a)
        col.orientation = LinearLayout.VERTICAL
        col.layoutParams = Ui.lp(0, wrap, 1f)
        col.addView(Ui.text(a, "Send music to apps", 15f, Color.WHITE))
        col.addView(Ui.text(a, "On: apps hear voice + music. Off: music plays on this phone only.", 12f, T.SUB))
        sw.addView(col)
        sw.addView(Ui.switch(a, Settings.musicToApps) { Settings.musicToApps = it })
        set.addView(Ui.gap(a, 6))
        set.addView(sw)
        r.addView(set)

        var lastPlaying: Boolean? = null
        tickers.add {
            val t = if (m.loading) "Loading..." else m.title
            if (title.text.toString() != t) title.text = t
            if (!touching) seek.progress = (m.fraction() * 1000f).toInt()
            time.text = fmtTime(m.pos) + " / " + fmtTime(m.length)
            val p = m.playing
            if (lastPlaying != p) {
                lastPlaying = p
                play.setImageResource(if (p) R.drawable.ic_pause else R.drawable.ic_play)
            }
        }
        return r
    }

    private fun fmtTime(samples: Int): String {
        val s = samples / 48000
        return (s / 60).toString() + ":" + (s % 60).toString().padStart(2, '0')
    }
}
