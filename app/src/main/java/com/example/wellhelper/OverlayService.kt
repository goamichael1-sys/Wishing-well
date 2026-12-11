package com.example.wellhelper

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class OverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private lateinit var statusText: TextView
    private lateinit var toggleButton: Button

    private val handler = Handler(Looper.getMainLooper())
    private var isRunning = false

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private var screenWidth = 1080
    private var screenHeight = 2400
    private var screenDensity = 420

    private val loopRunnable = object : Runnable {
        override fun run() {
            if (isRunning) {
                stepBot()
                handler.postDelayed(this, 95L)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getMetrics(metrics)
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels
        screenDensity = metrics.densityDpi

        startForegroundNotification()
        createFloatingOverlay()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_DATA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_DATA_INTENT)
        }

        if (resultCode == Activity.RESULT_OK && data != null) {
            setupMediaProjection(resultCode, data)
        }
        return START_STICKY
    }

    private fun startForegroundNotification() {
        val channelId = "well_helper_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Well Helper Overlay",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val notification = builder
            .setContentTitle("Well Helper Active")
            .setContentText("Floating helper controls ready")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()

        startForeground(1001, notification)
    }

    private fun setupMediaProjection(resultCode: Int, data: Intent) {
        tearDownProjection()
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = mpm.getMediaProjection(resultCode, data)

        val captureWidth = 270
        val captureHeight = 600
        imageReader = ImageReader.newInstance(
            captureWidth,
            captureHeight,
            PixelFormat.RGBA_8888,
            2
        )

        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "WellHelperCapture",
            captureWidth,
            captureHeight,
            screenDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            handler
        )
    }

    private fun tearDownProjection() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        mediaProjection?.stop()
        mediaProjection = null
    }

    private fun createFloatingOverlay() {
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 260
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(18, 12, 18, 12)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#D9141820"))
                cornerRadius = 36f
                setStroke(2, Color.parseColor("#44FFFFFF"))
            }
        }

        statusText = TextView(this).apply {
            text = "PAUSED"
            setTextColor(Color.parseColor("#FBBF24"))
            textSize = 11f
            setPadding(0, 0, 14, 0)
        }

        toggleButton = Button(this).apply {
            text = "START"
            textSize = 11f
            setOnClickListener {
                if (isRunning) stopHelper() else startHelper()
            }
        }

        val closeButton = Button(this).apply {
            text = "X"
            textSize = 11f
            setOnClickListener {
                stopHelper()
                stopSelf()
            }
        }

        container.addView(statusText)
        container.addView(toggleButton)
        container.addView(closeButton)

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(container, params)
                    true
                }
                else -> false
            }
        }

        overlayView = container
        windowManager.addView(container, params)
    }

    private fun startHelper() {
        if (!WellAccessibilityService.isReady()) {
            statusText.text = "NO ACCESSIBILITY"
            return
        }
        isRunning = true
        toggleButton.text = "STOP"
        statusText.text = "SCANNING"
        handler.removeCallbacks(loopRunnable)
        handler.post(loopRunnable)
    }

    private fun stopHelper() {
        isRunning = false
        toggleButton.text = "START"
        statusText.text = "PAUSED"
        handler.removeCallbacks(loopRunnable)
    }

    private fun stepBot() {
        val accService = WellAccessibilityService.instance ?: run {
            stopHelper()
            statusText.text = "NO ACCESSIBILITY"
            return
        }

        val reader = imageReader ?: run {
            statusText.text = "NO CAPTURE"
            return
        }

        val image = reader.acquireLatestImage() ?: return
        try {
            val plane = image.planes[0]
            val width = image.width
            val height = image.height
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride

            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val buffer = plane.buffer
            val rowData = ByteArray(rowStride)
            val argbRow = IntArray(width)

            buffer.rewind()
            for (y in 0 until height) {
                buffer.get(rowData, 0, rowStride)
                for (x in 0 until width) {
                    val idx = x * pixelStride
                    val r = rowData[idx].toInt() and 0xFF
                    val g = rowData[idx + 1].toInt() and 0xFF
                    val b = rowData[idx + 2].toInt() and 0xFF
                    val a = rowData[idx + 3].toInt() and 0xFF
                    argbRow[x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
                bitmap.setPixels(argbRow, 0, width, 0, y, width, 1)
            }

            val decision = VisionEngine.analyzeFrame(bitmap)
            bitmap.recycle()

            statusText.text = "${decision.mode} R:${decision.rockCount} T:${decision.treasureCount}"

            val deltaNorm = decision.targetNormX - decision.bucketNormX
            if (abs(deltaNorm) > 0.035f) {
                val startX = decision.bucketNormX * screenWidth
                val endX = decision.targetNormX * screenWidth
                // Keep horizontal swipe well above bottom banner ads (~74% down screen)
                val swipeY = screenHeight * 0.74f
                accService.performHorizontalSwipe(startX, endX, swipeY, durationMs = 55L)
            }
        } finally {
            image.close()
        }
    }

    override fun onDestroy() {
        stopHelper()
        tearDownProjection()
        overlayView?.let {
            windowManager.removeView(it)
            overlayView = null
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_DATA_INTENT = "extra_data_intent"
    }
}
