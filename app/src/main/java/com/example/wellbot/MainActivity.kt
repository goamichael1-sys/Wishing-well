package com.example.wellbot

import android.app.Activity
import android.content.Intent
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
        fun label(t: String, size: Float = 15f) =
            TextView(this).apply { text = t; textSize = size; setPadding(0, pad / 2, 0, pad / 2) }

        root.addView(label("Well Helper", 26f))
        root.addView(label("Steers the bucket in Wishing Well: dodges rocks, grabs gems. Just for fun."))
        root.addView(Button(this).apply {
            text = "1. Enable accessibility service"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })

        power = Switch(this).apply {
            text = "2. Bot armed   "
            textSize = 18f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, pad, 0, pad)
            setOnCheckedChangeListener { _, on ->
                if (updating) return@setOnCheckedChangeListener
                if (on && BotService.instance == null) {
                    Toast.makeText(this@MainActivity, "Enable the accessibility service first", Toast.LENGTH_SHORT).show()
                    updating = true; isChecked = false; updating = false
                } else {
                    BotService.arm(on)
                }
            }
        }
        root.addView(power)
        status = label("")
        root.addView(status)
        root.addView(label("Then open Wishing Well. A small BOT button appears only inside the game (tap it to pause). Switch off here and it disappears everywhere. Tap 'Tap to drop' yourself to start each run."))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        updating = true
        power.isChecked = BotService.armed
        updating = false
        val a = if (BotService.instance != null) "ON" else "OFF"
        val warn = if (Build.VERSION.SDK_INT < 30) "\nNeeds Android 11+ (yours: ${Build.VERSION.SDK_INT - 19})" else ""
        val err = BotService.instance?.lastError?.takeIf { it.isNotEmpty() }?.let { "\nLast issue: $it" } ?: ""
        status.text = "Accessibility service: $a$warn$err"
    }
}
