package com.saturn.player

import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Phone-only debugging: on an uncaught crash, show the stack trace in a separate-process screen. */
class CrashApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (isCrashProcess()) return
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val text = "Thread: ${t.name}\n" + android.util.Log.getStackTraceString(e)
                startActivity(
                    Intent(this, CrashActivity::class.java)
                        .putExtra("trace", text.take(20000))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
                Thread.sleep(600)
            }
            old?.uncaughtException(t, e)
        }
    }

    private fun isCrashProcess(): Boolean =
        Application.getProcessName()?.endsWith(":crash") == true
}

class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val trace = intent.getStringExtra("trace") ?: "no trace"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#060D1E"))
            setPadding(32, 96, 32, 32)
        }
        root.addView(TextView(this).apply {
            text = "Saturn crashed. Tap Copy and send this to Claude."
            setTextColor(Color.WHITE); textSize = 15f
        })
        root.addView(Button(this).apply {
            text = "Copy"
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("crash", trace))
            }
        })
        root.addView(ScrollView(this).apply {
            addView(TextView(this@CrashActivity).apply {
                text = trace; setTextColor(Color.parseColor("#FFB4A8")); textSize = 10f
                setTextIsSelectable(true)
            })
        })
        setContentView(root)
    }
}
