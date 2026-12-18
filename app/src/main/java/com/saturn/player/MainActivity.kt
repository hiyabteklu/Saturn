package com.saturn.player

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/** Phase 1 test screen: sine tone through Oboe, with live sample rate and xrun count. */
class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var button: Button
    private var playing = false
    private var freqHz = 440f

    private val ticker = object : Runnable {
        override fun run() {
            status.text = "Sample rate: ${NativeEngine.sampleRate()} Hz\nXruns: ${NativeEngine.xruns()}\nTone: ${freqHz.toInt()} Hz"
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NativeEngine.create()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 120, 48, 48)
        }
        status = TextView(this).apply { textSize = 18f }
        button = Button(this).apply {
            text = "Play test tone"
            setOnClickListener { toggle() }
        }
        val freqBar = SeekBar(this).apply {
            max = 1980  // 20..2000 Hz
            progress = 420
            setOnSeekBarChangeListener(simpleListener { p ->
                freqHz = 20f + p
                NativeEngine.setSineHz(freqHz)
            })
        }
        val gainBar = SeekBar(this).apply {
            max = 100  // 0..0.5 linear gain (kept low on purpose)
            progress = 40
            setOnSeekBarChangeListener(simpleListener { p -> NativeEngine.setGain(p / 200f) })
        }
        root.addView(status)
        root.addView(button)
        root.addView(TextView(this).apply { text = "Frequency" })
        root.addView(freqBar)
        root.addView(TextView(this).apply { text = "Volume" })
        root.addView(gainBar)
        setContentView(root)
    }

    private fun toggle() {
        if (playing) {
            NativeEngine.stop()
            playing = false
            button.text = "Play test tone"
        } else {
            playing = NativeEngine.start()
            button.text = if (playing) "Stop" else "Start failed"
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    override fun onStop() {
        NativeEngine.stop()
        playing = false
        button.text = "Play test tone"
        super.onStop()
    }

    override fun onDestroy() {
        NativeEngine.destroy()
        super.onDestroy()
    }

    private fun simpleListener(onChange: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) { if (fromUser) onChange(p) }
        override fun onStartTrackingTouch(s: SeekBar) {}
        override fun onStopTrackingTouch(s: SeekBar) {}
    }
}
