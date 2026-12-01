package com.lords.mic

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Outline
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private companion object {
        const val REQ_PERM = 11
        const val REQ_MUSIC = 12
    }

    private lateinit var screens: Screens
    private lateinit var indicator: MicIndicatorView
    private lateinit var live: TextView
    private lateinit var micStatus: TextView
    private lateinit var startBtn: TextView
    private lateinit var recBtn: TextView
    private lateinit var scroll: ScrollView
    private val navItems = ArrayList<Pair<ImageView, TextView>>()
    private var tab = 0
    private var serviceOn = false
    private var pendingStart = false
    private val handler = Handler(Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            handler.postDelayed(this, 60)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Settings.load(this)
        Settings.inputKey = "" // every launch starts on Auto: a connected headset / neckband, else the phone mic
        Devices.watch(this)
        screens = Screens(this)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(T.BG)

        root.addView(buildHeader())

        scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.layoutParams = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        root.addView(scroll)

        root.addView(buildNav())
        setContentView(root)
        show(tab)
    }

    // ---------------------------------------------------------------- layout

    private fun buildHeader(): View {
        val h = LinearLayout(this)
        h.orientation = LinearLayout.VERTICAL
        h.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 4))

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL

        val logo = ImageView(this)
        logo.setImageResource(R.drawable.logo)
        logo.scaleType = ImageView.ScaleType.CENTER_CROP
        logo.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) {
                o.setOval(0, 0, v.width, v.height)
            }
        }
        logo.clipToOutline = true
        logo.layoutParams = Ui.lp(Ui.dp(this, 42), Ui.dp(this, 42))
        top.addView(logo)

        val name = Ui.text(this, "LORDS MIC", 20f, Color.WHITE, true)
        name.letterSpacing = 0.12f
        val np = Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        np.leftMargin = Ui.dp(this, 12)
        name.layoutParams = np
        top.addView(name)

        live = Ui.text(this, "OFF", 12f, T.SUB, true)
        live.gravity = Gravity.CENTER
        live.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4))
        live.background = Ui.shape(this, T.CARD, 12f, T.LINE, 1f)
        top.addView(live)
        h.addView(top)

        indicator = MicIndicatorView(this)
        indicator.layoutParams = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 112))
        h.addView(indicator)

        micStatus = Ui.text(this, "Press START", 12f, T.SUB)
        micStatus.gravity = Gravity.CENTER
        micStatus.layoutParams = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        h.addView(micStatus)

        val btns = LinearLayout(this)
        btns.orientation = LinearLayout.HORIZONTAL
        startBtn = Ui.text(this, "START", 15f, Color.WHITE, true)
        startBtn.gravity = Gravity.CENTER
        startBtn.background = Ui.shape(this, T.RED, 22f)
        val sp = Ui.lp(0, Ui.dp(this, 46), 2f)
        sp.rightMargin = Ui.dp(this, 10)
        startBtn.layoutParams = sp
        startBtn.setOnClickListener { toggleEngine() }

        recBtn = Ui.text(this, "REC", 15f, Color.WHITE, true)
        recBtn.gravity = Gravity.CENTER
        recBtn.background = Ui.shape(this, T.CARD, 22f, T.RED, 1f)
        recBtn.layoutParams = Ui.lp(0, Ui.dp(this, 46), 1f)
        recBtn.setOnClickListener { toggleRec() }

        btns.addView(startBtn)
        btns.addView(recBtn)
        h.addView(btns)
        return h
    }

    private fun buildNav(): View {
        val nav = LinearLayout(this)
        nav.orientation = LinearLayout.HORIZONTAL
        nav.setBackgroundColor(Color.parseColor("#0B0808"))
        val icons = intArrayOf(R.drawable.ic_apps, R.drawable.ic_mic, R.drawable.ic_sound, R.drawable.ic_fx, R.drawable.ic_music)
        val names = arrayOf("Apps", "Mic", "Sound", "Effects", "Music")
        for (i in 0 until 5) {
            val item = LinearLayout(this)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = Gravity.CENTER
            item.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8))
            item.layoutParams = Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            val ic = Ui.icon(this, icons[i], 24, T.SUB)
            val tx = Ui.text(this, names[i], 11f, T.SUB)
            tx.gravity = Gravity.CENTER
            item.addView(ic)
            item.addView(tx)
            item.setOnClickListener { show(i) }
            nav.addView(item)
            navItems.add(Pair(ic, tx))
        }
        return nav
    }

    /** Shows tab [i] (also used to rebuild the current tab after a value changed). */
    fun show(i: Int) {
        tab = i
        for (k in navItems.indices) {
            val col = if (k == i) T.RED else T.SUB
            navItems[k].first.setColorFilter(col)
            navItems[k].second.setTextColor(col)
        }
        val v = when (i) {
            0 -> screens.apps()
            1 -> screens.mic()
            2 -> screens.sound()
            3 -> screens.effects()
            else -> screens.music()
        }
        val old = scroll.scrollY
        scroll.removeAllViews()
        scroll.addView(
            v,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
        )
        scroll.post { scroll.scrollTo(0, old) }
    }

    // ---------------------------------------------------------------- start / stop / record

    private fun toggleEngine() {
        if (Core.engine.running) {
            stopEngine()
        } else {
            startEngine()
        }
    }

    private fun needed(): Array<String> {
        val l = ArrayList<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            l.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            l.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        return l.toTypedArray()
    }

    private fun startEngine() {
        val need = needed()
        if (need.isNotEmpty()) {
            pendingStart = true
            requestPermissions(need, REQ_PERM)
            return
        }
        // the foreground service goes first so Android lets the mic keep running in the background
        val svc = Intent(this, MicService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc) else startService(svc)
            serviceOn = true
        } catch (e: Exception) {
            Toast.makeText(this, "Could not start service: " + e.message, Toast.LENGTH_LONG).show()
            return
        }
        val err = Core.engine.start(this)
        if (err != null) {
            Toast.makeText(this, err, Toast.LENGTH_LONG).show()
            stopService(svc)
            serviceOn = false
        }
    }

    private fun stopEngine() {
        Core.engine.stop()
        Core.music.pause()
        if (serviceOn) {
            stopService(Intent(this, MicService::class.java))
            serviceOn = false
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (code != REQ_PERM || !pendingStart) return
        pendingStart = false
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startEngine()
        } else {
            Toast.makeText(this, "Mic permission is needed", Toast.LENGTH_LONG).show()
        }
    }

    private fun toggleRec() {
        if (Core.engine.isRecording) {
            Core.engine.stopRecording()
            Toast.makeText(this, "Recording saved", Toast.LENGTH_SHORT).show()
            return
        }
        if (!Core.engine.running) {
            Toast.makeText(this, "Press START first", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val dir = getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: filesDir
            dir.mkdirs()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val f = File(dir, "LordsMic_$stamp.wav")
            Core.engine.startRecording(f)
            Toast.makeText(this, "Recording to " + f.absolutePath, Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Could not record: " + e.message, Toast.LENGTH_LONG).show()
        }
    }

    // ---------------------------------------------------------------- music file

    fun pickMusic() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "audio/*"
        try {
            startActivityForResult(i, REQ_MUSIC)
        } catch (e: Exception) {
            Toast.makeText(this, "No file picker found", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_MUSIC && resultCode == RESULT_OK) {
            val uri: Uri? = data?.data
            if (uri != null) Core.music.load(this, uri)
        }
    }

    // ---------------------------------------------------------------- lifecycle / ticker

    private fun tick() {
        val e = Core.engine
        // the engine can stop by itself (mic taken by another app): then also drop the service
        if (!e.running && serviceOn) {
            stopService(Intent(this, MicService::class.java))
            serviceOn = false
        }
        indicator.setLevels(e.micLevel, AppLinks.sentLevel())
        updateMicStatus(e)

        val on = e.running
        live.text = if (on) "LIVE" else "OFF"
        live.setTextColor(if (on) Color.WHITE else T.SUB)
        live.background = if (on) Ui.shape(this, T.DRED, 12f, T.RED, 1f) else Ui.shape(this, T.CARD, 12f, T.LINE, 1f)
        startBtn.text = if (on) "STOP" else "START"
        recBtn.text = if (e.isRecording) "STOP REC" else "REC"
        recBtn.setTextColor(if (e.isRecording) T.RED else Color.WHITE)

        val err = Core.music.error
        if (err != null) {
            Core.music.error = null
            Toast.makeText(this, err, Toast.LENGTH_LONG).show()
        }
        screens.tick()
    }

    /** One line under the mic icon: is the mic really giving sound, and are the apps receiving it. */
    private fun updateMicStatus(e: AudioEngine) {
        val text: String
        val color: Int
        if (!e.running) {
            text = "Press START"
            color = T.SUB
        } else if (e.noSignal) {
            text = "NO MIC SIGNAL - mic is silent. Close other apps using the mic, or pick another device in the Mic tab"
            color = T.PINK
        } else {
            val db = if (e.micLevel <= 0.00001f) -99 else (20.0 * Math.log10(e.micLevel.toDouble())).toInt()
            val enabled = AppLinks.all.filter { it.enabled }
            val apps = when {
                enabled.isEmpty() -> "no app switched on"
                enabled.any { it.connected } -> "apps connected"
                else -> "waiting for app"
            }
            text = "Mic OK  " + (if (db <= -99) "silence" else "$db dB") + "  |  " + apps
            color = if (db > -60) T.SIL else T.SUB
        }
        if (micStatus.text.toString() != text) micStatus.text = text
        micStatus.setTextColor(color)
    }

    override fun onResume() {
        super.onResume()
        // the service may still be running from before: remember that
        if (Core.engine.running) serviceOn = true
        Devices.onChanged = { if (tab == 1) show(1) }
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        Devices.onChanged = null
        Settings.save(this)
        super.onPause()
    }
}
