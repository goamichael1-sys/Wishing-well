package com.example.wellhelper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class WellAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Gesture-only service; no UI event parsing required.
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance == this) {
            instance = null
        }
    }

    fun performHorizontalSwipe(startX: Float, endX: Float, y: Float, durationMs: Long = 55L) {
        val clampedStartX = startX.coerceIn(20f, resources.displayMetrics.widthPixels - 20f)
        val clampedEndX = endX.coerceIn(20f, resources.displayMetrics.widthPixels - 20f)
        val clampedY = y.coerceIn(50f, resources.displayMetrics.heightPixels - 50f)

        val path = Path().apply {
            moveTo(clampedStartX, clampedY)
            lineTo(clampedEndX, clampedY)
        }

        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(20L))
        val gesture = GestureDescription.Builder()
            .addStroke(stroke)
            .build()

        dispatchGesture(gesture, null, null)
    }

    companion object {
        @Volatile
        var instance: WellAccessibilityService? = null

        fun isReady(): Boolean = instance != null
    }
}
