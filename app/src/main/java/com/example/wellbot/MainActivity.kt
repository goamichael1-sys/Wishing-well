package com.example.wellbot

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var power: Switch
    private var updating = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
        }
        fun label(t: String, size: Float = 15f) = TextView(this).apply { text = t; textSize = size; setPadding(0, pad / 2, 0, pad / 2) }
        fun button(t: String, onClick: () -> Unit) = Button(this).apply { text = t; setOnClickListener { onClick() } }

        root.addView(label("Well Helper", 26f))
        root.addView(label("Steers the bucket in Wishing Well: dodges rocks, grabs gems. Just for fun."))
        root.addView(button("1. Enable accessibility service") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(button("2. Start screen capture") { requestCapture() })
        root.addView(button("Stop everything") {
            stopService(Intent(this, CaptureService::class.java))
            refresh()
        })

        power = Switch(this).apply {
            text = "Auto-steer ON / OFF   "
            textSize = 18f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, pad, 0, pad)
            setOnCheckedChangeListener { _, on ->
                if (updating) return@setOnCheckedChangeListener
                if (on && (BotService.instance == null || !CaptureService.running)) {
                    Toast.makeText(this@MainActivity, "Finish steps 1 and 2 first", Toast.LENGTH_SHORT).show()
                    updating = true; isChecked = false; updating = false
                } else {
                    BotService.turn(on)
                }
            }
        }
        root.addView(power)
        status = label("")
        root.addView(status)
        root.addView(label("Then open Wishing Well. You can also toggle with the floating BOT button over the game. Tap 'Tap to drop' yourself to start each run."))
        setContentView(root)

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        updating = true
        power.isChecked = BotService.enabled
        updating = false
        val a = if (BotService.instance != null) "ON" else "OFF"
        val c = if (CaptureService.running) "ON" else "OFF"
        status.text = "Accessibility: $a    Screen capture: $c"
    }

    private fun requestCapture() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        startActivityForResult(mpm.createScreenCaptureIntent(), 100)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 100 && resultCode == RESULT_OK && data != null) {
            val i = Intent(this, CaptureService::class.java).putExtra("code", resultCode).putExtra("data", data)
            startForegroundService(i)
            status.postDelayed({ refresh() }, 600)
        }
    }
}
