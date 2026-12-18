package com.saturn.player

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import com.saturn.player.NativeEngine.ParamId
import java.util.Locale
import kotlin.math.log10

/**
 * Batch A+B debug workbench: plays test sine OR any audio file picked via SAF,
 * and exposes every DSP parameter, 10-band graphic EQ, Convolver IR loader,
 * live spectrum, L/R peak + limiter GR meter, and output performance readout.
 * No extra Gradle dependencies required (Compose arrives in Batch D).
 */
class MainActivity : Activity() {
    companion object {
        private const val REQ_PICK_AUDIO = 1001
        private const val REQ_PICK_IR = 1002
        private val ISO_LABELS = arrayOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var infoText: TextView
    private lateinit var trackText: TextView
    private lateinit var meterText: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var playToneBtn: Button
    private lateinit var playFileBtn: Button
    private lateinit var spectrumView: SpectrumMiniView

    private val spectrumBins = FloatArray(32)
    private var userSeeking = false
    private var playingTone = false
    private var durationSec = 0.0

    private val ticker = object : Runnable {
        override fun run() {
            val oi = NativeEngine.outputInfo()
            val lv = NativeEngine.levels()
            val tr = NativeEngine.transportState()
            NativeEngine.getAnalyzer(spectrumBins)
            spectrumView.invalidate()

            val modeLabel = if (oi.exclusive) "Excl" else "Shared"
            val cpuPct = oi.perfLoad * 100f
            val latMs = if (oi.sampleRate > 0) oi.latencyFrames * 1000f / oi.sampleRate else 0f
            infoText.text = String.format(
                Locale.US,
                "%d Hz · Burst %d · Buf %d · %s\nXruns: %d · Underruns: %d · Lat: %.1f ms · CPU: %.1f%%",
                oi.sampleRate, oi.framesPerBurst, oi.bufferSizeFrames, modeLabel,
                oi.xruns, oi.ringUnderruns, latMs, cpuPct
            )

            val pLDb = if (lv.peakL > 1e-5f) 20f * log10(lv.peakL) else -90f
            val pRDb = if (lv.peakR > 1e-5f) 20f * log10(lv.peakR) else -90f
            meterText.text = String.format(
                Locale.US,
                "Peak L: %.1f dB   R: %.1f dB   Lim GR: %.1f dB   IR: %s",
                pLDb, pRDb, lv.limiterGrDb, if (NativeEngine.hasConvolverIr()) "Loaded" else "None"
            )

            durationSec = tr.durationSec
            if (!userSeeking && durationSec > 0.01) {
                seekBar.progress = ((tr.positionSec / durationSec) * 1000.0).toInt().coerceIn(0, 1000)
                trackText.text = String.format(
                    Locale.US,
                    "%s / %s",
                    fmtTime(tr.positionSec), fmtTime(durationSec)
                )
            }
            if (tr.state == NativeEngine.STATE_PLAYING) {
                playFileBtn.text = "Pause"
            } else if (!playingTone) {
                playFileBtn.text = "Play file"
            }

            handler.postDelayed(this, 66) // ~15 fps debug UI readout
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NativeEngine.create()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#111318"))
            setPadding(32, 48, 32, 64)
        }

        root.addView(sectionHeader("Saturn DSP Engine Workbench"))
        infoText = label("Initializing...").apply { setTextColor(Color.parseColor("#B6C2CF")) }
        root.addView(infoText)

        spectrumView = SpectrumMiniView(this, spectrumBins).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 150
            ).apply { setMargins(0, 16, 0, 12) }
        }
        root.addView(spectrumView)

        meterText = label("Peak L: --   R: --   Lim GR: 0.0 dB").apply {
            textSize = 12f
            setTextColor(Color.parseColor("#7DD3FC"))
        }
        root.addView(meterText)

        // Source & Transport Row
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 16, 0, 8)
        }
        val pickBtn = Button(this).apply {
            text = "Open Audio"
            setOnClickListener { openDocument(REQ_PICK_AUDIO, "audio/*") }
        }
        playFileBtn = Button(this).apply {
            text = "Play file"
            setOnClickListener { toggleFilePlayback() }
        }
        playToneBtn = Button(this).apply {
            text = "Tone"
            setOnClickListener { toggleTone() }
        }
        btnRow.addView(pickBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        btnRow.addView(playFileBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        btnRow.addView(playToneBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(btnRow)

        trackText = label("0:00 / 0:00").apply { textSize = 12f }
        seekBar = SeekBar(this).apply {
            max = 1000
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    if (fromUser && durationSec > 0.01) {
                        trackText.text = String.format(Locale.US, "%s / %s",
                            fmtTime((p / 1000.0) * durationSec), fmtTime(durationSec))
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar) { userSeeking = true }
                override fun onStopTrackingTouch(s: SeekBar) {
                    userSeeking = false
                    if (durationSec > 0.01) {
                        NativeEngine.seek((s.progress / 1000.0) * durationSec)
                    }
                }
            })
        }
        root.addView(trackText)
        root.addView(seekBar)

        // Master Controls
        root.addView(sectionHeader("Master & Output"))
        root.addView(toggleRow("Enhancement Master", true) { on ->
            NativeEngine.setParam(ParamId.ENHANCEMENT_ENABLED, if (on) 1f else 0f)
        })
        root.addView(toggleRow("Bit-Perfect (when Enhancements off)", false) { on ->
            NativeEngine.setParam(ParamId.BIT_PERFECT_MODE, if (on) 1f else 0f)
        })
        root.addView(paramSlider("Output Gain", ParamId.OUTPUT_GAIN, 0f, 1f, 0.2f) {
            val db = if (it > 1e-4f) 20f * log10(it) else -80f
            String.format(Locale.US, "%.1f dB", db)
        })
        root.addView(paramSlider("ReplayGain Mode (0=Off,1=Trk,2=Alb)", ParamId.REPLAY_GAIN_MODE, 0f, 2f, 0f) {
            when (it.toInt()) { 1 -> "Track"; 2 -> "Album"; else -> "Off" }
        })
        root.addView(paramSlider("Crossfade (s)", ParamId.CROSSFADE_SECONDS, 0f, 12f, 0f) {
            String.format(Locale.US, "%.1f s", it)
        })

        // Clarity
        root.addView(sectionHeader("Clarity"))
        root.addView(toggleRow("Enable Clarity", false) { on ->
            NativeEngine.setParam(ParamId.CLARITY_ENABLED, if (on) 1f else 0f)
        })
        root.addView(paramSlider("Process", ParamId.CLARITY_PROCESS, 0f, 1f, 0.35f) { pct(it) })
        root.addView(paramSlider("Amount", ParamId.CLARITY_AMOUNT, 0f, 1f, 0.30f) { pct(it) })
        root.addView(paramSlider("Low Delay (ms)", ParamId.CLARITY_LOW_DELAY_MS, 0f, 2.5f, 1.5f) {
            String.format(Locale.US, "%.2f ms", it)
        })

        // Sub Bass
        root.addView(sectionHeader("Sub Bass"))
        root.addView(toggleRow("Enable Sub Bass", false) { on ->
            NativeEngine.setParam(ParamId.SUB_BASS_ENABLED, if (on) 1f else 0f)
        })
        root.addView(paramSlider("Mix", ParamId.SUB_BASS_MIX, 0f, 1f, 0.30f) { pct(it) })
        root.addView(paramSlider("Input LP (Hz)", ParamId.SUB_BASS_INPUT_HZ, 40f, 150f, 90f) {
            "${it.toInt()} Hz"
        })
        root.addView(paramSlider("Output LP (Hz)", ParamId.SUB_BASS_OUTPUT_HZ, 25f, 70f, 55f) {
            "${it.toInt()} Hz"
        })

        // Spatial
        root.addView(sectionHeader("Spatial"))
        root.addView(toggleRow("Enable Spatial", false) { on ->
            NativeEngine.setParam(ParamId.SPATIAL_ENABLED, if (on) 1f else 0f)
        })
        root.addView(paramSlider("Width", ParamId.SPATIAL_WIDTH, 0f, 2f, 1f) { pct(it) })
        root.addView(paramSlider("Crossfeed", ParamId.SPATIAL_CROSSFEED, 0f, 1f, 0f) { pct(it) })
        root.addView(paramSlider("Distance", ParamId.SPATIAL_DISTANCE, 0f, 1f, 0.3f) { pct(it) })

        // 10-Band Graphic EQ
        root.addView(sectionHeader("10-Band EQ (20-Band Engine)"))
        root.addView(toggleRow("Enable EQ", true) { on ->
            NativeEngine.setParam(ParamId.EQ_ENABLED, if (on) 1f else 0f)
        })
        root.addView(toggleRow("Auto Preamp", true) { on ->
            NativeEngine.setParam(ParamId.EQ_AUTO_PREAMP, if (on) 1f else 0f)
        })
        root.addView(paramSlider("Preamp (dB)", ParamId.EQ_PREAMP_DB, -24f, 12f, 0f) {
            String.format(Locale.US, "%+.1f dB", it)
        })
        val eqBars = mutableListOf<SeekBar>()
        val eqTexts = mutableListOf<TextView>()
        for (i in 0 until 10) {
            val tv = label("${ISO_LABELS[i]} Hz: 0.0 dB").apply { textSize = 12f }
            val sb = SeekBar(this).apply {
                max = 300 // -15..+15 dB
                progress = 150
                setOnSeekBarChangeListener(simpleListener { p ->
                    val db = (p - 150) / 10f
                    tv.text = String.format(Locale.US, "%s Hz: %+.1f dB", ISO_LABELS[i], db)
                    NativeEngine.setGraphicBand(i, db)
                })
            }
            eqBars.add(sb)
            eqTexts.add(tv)
            root.addView(tv)
            root.addView(sb)
        }
        root.addView(Button(this).apply {
            text = "Reset EQ Flat"
            setOnClickListener {
                NativeEngine.resetEqFlat()
                for (i in 0 until 10) {
                    eqBars[i].progress = 150
                    eqTexts[i].text = "${ISO_LABELS[i]} Hz: 0.0 dB"
                }
            }
        })

        // Dynamics
        root.addView(sectionHeader("Dynamics (3-Band Compander)"))
        root.addView(toggleRow("Enable Dynamics", false) { on ->
            NativeEngine.setParam(ParamId.DYNAMICS_ENABLED, if (on) 1f else 0f)
        })
        root.addView(paramSlider("Amount", ParamId.DYNAMICS_AMOUNT, 0f, 1f, 0.35f) { pct(it) })
        root.addView(paramSlider("Low (dB)", ParamId.DYNAMICS_LOW_DB, -6f, 6f, 0f) { String.format(Locale.US, "%+.1f dB", it) })
        root.addView(paramSlider("Mid (dB)", ParamId.DYNAMICS_MID_DB, -6f, 6f, 0f) { String.format(Locale.US, "%+.1f dB", it) })
        root.addView(paramSlider("High (dB)", ParamId.DYNAMICS_HIGH_DB, -6f, 6f, 0f) { String.format(Locale.US, "%+.1f dB", it) })
        root.addView(paramSlider("Speed", ParamId.DYNAMICS_SPEED, 0f, 1f, 0.5f) { pct(it) })
        root.addView(paramSlider("Solo (0=All,1=L,2=M,3=H)", ParamId.DYNAMICS_SOLO, 0f, 3f, 0f) {
            when (it.toInt()) { 1 -> "Low"; 2 -> "Mid"; 3 -> "High"; else -> "All" }
        })

        // Convolver
        root.addView(sectionHeader("Room / Convolver"))
        root.addView(toggleRow("Enable Convolver", false) { on ->
            NativeEngine.setParam(ParamId.CONVOLVER_ENABLED, if (on) 1f else 0f)
        })
        val irBtnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        irBtnRow.addView(Button(this).apply {
            text = "Load WAV IR"
            setOnClickListener { openDocument(REQ_PICK_IR, "audio/*") }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        irBtnRow.addView(Button(this).apply {
            text = "Clear IR"
            setOnClickListener { NativeEngine.clearConvolverIr() }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(irBtnRow)
        root.addView(paramSlider("Wet Mix", ParamId.CONVOLVER_WET, 0f, 1f, 0.25f) { pct(it) })
        root.addView(paramSlider("Pre-Delay (ms)", ParamId.CONVOLVER_PRE_DELAY_MS, 0f, 200f, 0f) {
            "${it.toInt()} ms"
        })

        // Limiter
        root.addView(sectionHeader("Lookahead Limiter"))
        root.addView(toggleRow("Enable Limiter", true) { on ->
            NativeEngine.setParam(ParamId.LIMITER_ENABLED, if (on) 1f else 0f)
        })
        root.addView(paramSlider("Ceiling (dBFS)", ParamId.LIMITER_CEILING_DB, -6f, 0f, -0.1f) {
            String.format(Locale.US, "%.1f dB", it)
        })
        root.addView(paramSlider("Release (ms)", ParamId.LIMITER_RELEASE_MS, 50f, 300f, 120f) {
            "${it.toInt()} ms"
        })

        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)
    }

    private fun openDocument(reqCode: Int, mime: String) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mime
        }
        startActivityForResult(intent, reqCode)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) return
        val uri: Uri = data.data ?: return
        val ext = guessExtension(uri)

        contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            when (requestCode) {
                REQ_PICK_AUDIO -> {
                    val ok = NativeEngine.loadTrackFd(pfd.fd, 0L, pfd.statSize, ext)
                    if (ok) {
                        playingTone = false
                        playToneBtn.text = "Tone"
                        NativeEngine.play()
                    } else {
                        trackText.text = "Failed to open audio file"
                    }
                }
                REQ_PICK_IR -> {
                    NativeEngine.loadConvolverIrFd(pfd.fd, 0L, pfd.statSize)
                    NativeEngine.setParam(ParamId.CONVOLVER_ENABLED, 1f)
                }
            }
        }
    }

    private fun guessExtension(uri: Uri): String {
        val s = uri.lastPathSegment?.lowercase(Locale.US) ?: ""
        return if (s.contains(".")) s.substringAfterLast(".") else ""
    }

    private fun toggleTone() {
        if (playingTone) {
            NativeEngine.stop()
            playingTone = false
            playToneBtn.text = "Tone"
        } else {
            NativeEngine.pause()
            NativeEngine.setSource(NativeEngine.SOURCE_SINE)
            NativeEngine.setSineHz(440f)
            playingTone = NativeEngine.start()
            playToneBtn.text = if (playingTone) "Stop Tone" else "Failed"
        }
    }

    private fun toggleFilePlayback() {
        val tr = NativeEngine.transportState()
        if (tr.state == NativeEngine.STATE_PLAYING) {
            NativeEngine.pause()
        } else {
            playingTone = false
            playToneBtn.text = "Tone"
            NativeEngine.play()
        }
    }

    private fun sectionHeader(title: String): TextView = TextView(this).apply {
        text = title
        textSize = 15f
        setTextColor(Color.parseColor("#E6EDF3"))
        setPadding(0, 28, 0, 8)
    }

    private fun label(txt: String): TextView = TextView(this).apply {
        text = txt
        textSize = 13f
        setTextColor(Color.parseColor("#C9D1D9"))
    }

    private fun toggleRow(title: String, initial: Boolean, onToggle: (Boolean) -> Unit): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 4, 0, 4)
            addView(label(title), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(Switch(this@MainActivity).apply {
                isChecked = initial
                setOnCheckedChangeListener { _, checked -> onToggle(checked) }
            })
        }
    }

    private fun paramSlider(
        title: String,
        param: ParamId,
        min: Float,
        max: Float,
        initial: Float,
        fmt: (Float) -> String
    ): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val tv = label("$title: ${fmt(initial)}").apply { textSize = 12f }
        val steps = 200
        val sb = SeekBar(this).apply {
            this.max = steps
            progress = (((initial - min) / (max - min)) * steps).toInt().coerceIn(0, steps)
            setOnSeekBarChangeListener(simpleListener { p ->
                val v = min + (p.toFloat() / steps) * (max - min)
                tv.text = "$title: ${fmt(v)}"
                NativeEngine.setParam(param, v)
            })
        }
        wrap.addView(tv)
        wrap.addView(sb)
        return wrap
    }

    private fun pct(v: Float): String = "${(v * 100f).toInt()}%"

    private fun fmtTime(sec: Double): String {
        val s = sec.toInt().coerceAtLeast(0)
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
    }

    private fun simpleListener(onChange: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) { if (fromUser) onChange(p) }
        override fun onStartTrackingTouch(s: SeekBar) {}
        override fun onStopTrackingTouch(s: SeekBar) {}
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    override fun onDestroy() {
        NativeEngine.stop()
        NativeEngine.destroy()
        super.onDestroy()
    }

    private class SpectrumMiniView(ctx: Context, private val bins: FloatArray) : View(ctx) {
        private val bgPaint = Paint().apply { color = Color.parseColor("#1B2028") }
        private val barPaint = Paint().apply { color = Color.parseColor("#38BDF8") }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            canvas.drawRect(0f, 0f, w, h, bgPaint)
            if (bins.isEmpty()) return
            val slot = w / bins.size
            val gap = (slot * 0.18f).coerceAtLeast(1f)
            for (i in bins.indices) {
                val norm = ((bins[i] + 90f) / 90f).coerceIn(0f, 1f)
                val barH = norm * (h - 8f)
                val left = i * slot + gap * 0.5f
                canvas.drawRect(left, h - barH - 4f, left + slot - gap, h - 4f, barPaint)
            }
        }
    }
}
