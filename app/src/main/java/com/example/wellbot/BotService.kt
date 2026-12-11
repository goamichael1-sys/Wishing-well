package com.example.wellbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button

/** Performs the swipes and shows a small floating ON/OFF button over the game. */
class BotService : AccessibilityService() {
    companion object {
        @Volatile var instance: BotService? = null
        @Volatile var enabled = false

        fun turn(on: Boolean) {
            enabled = on
            instance?.refreshButton()
        }
    }

    @Volatile private var busy = false
    @Volatile private var busySince = 0L
    private var button: Button? = null

    override fun onServiceConnected() {
        instance = this
        addButton()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        enabled = false
        instance = null
        button?.let { runCatching { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) } }
        button = null
        super.onDestroy()
    }

    fun swipe(x0: Float, y0: Float, x1: Float, y1: Float) {
        val now = SystemClock.uptimeMillis()
        if (busy && now - busySince < 250) return
        val path = Path().apply { moveTo(x0, y0); lineTo(x1, y1) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 70))
            .build()
        busy = true
        busySince = now
        val ok = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(g: GestureDescription?) { busy = false }
            override fun onCancelled(g: GestureDescription?) { busy = false }
        }, null)
        if (!ok) busy = false
    }

    private fun addButton() {
        val density = resources.displayMetrics.density
        val b = Button(this).apply {
            textSize = 12f
            setTextColor(Color.WHITE)
            alpha = 0.85f
            setOnClickListener { turn(!enabled) }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = (8 * density).toInt()
            y = (150 * density).toInt()
        }
        (getSystemService(WINDOW_SERVICE) as WindowManager).addView(b, lp)
        button = b
        refreshButton()
    }

    fun refreshButton() {
        button?.post {
            button?.text = if (enabled) "BOT ON" else "BOT OFF"
            button?.setBackgroundColor(if (enabled) Color.rgb(46, 160, 67) else Color.rgb(200, 50, 50))
        }
    }
}
