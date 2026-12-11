package com.example.wellbot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import kotlin.math.max
import kotlin.math.min

/** Watches the screen at low resolution, runs Vision + Controller, and asks BotService to swipe. */
class CaptureService : Service() {
    companion object {
        @Volatile var running = false
        const val SWIPE_GAIN = 1.0f // 1.0 = swipe exactly as far as the bucket must move
    }

    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var thread: HandlerThread? = null
    private lateinit var controller: Controller
    private var screenW = 0
    private var screenH = 0
    private val fw = 180
    private var fh = 0
    private var buf = IntArray(0)

    override fun onBind(intent: Intent?): IBinder? = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val data = intent?.getParcelableExtra<Intent>("data")
        if (intent == null || data == null) { stopSelf(); return START_NOT_STICKY }
        startForegroundCompat()

        val mpm = getSystemService(MediaProjectionManager::class.java)
        val proj = mpm.getMediaProjection(intent.getIntExtra("code", 0), data)
        projection = proj
        val t = HandlerThread("wellbot-capture").also { it.start() }
        thread = t
        val handler = Handler(t.looper)
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, handler)

        val dm = DisplayMetrics()
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        screenW = dm.widthPixels
        screenH = dm.heightPixels
        fh = (fw * screenH.toFloat() / screenW).toInt()
        buf = IntArray(fw * fh)
        controller = Controller(fw, fh)

        val r = ImageReader.newInstance(fw, fh, PixelFormat.RGBA_8888, 2)
        reader = r
        display = proj.createVirtualDisplay(
            "wellbot", fw, fh, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, handler
        )
        r.setOnImageAvailableListener({ process(it) }, handler)
        running = true
        return START_NOT_STICKY
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("wellbot", "Well Helper", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "wellbot")
            .setContentTitle("Well Helper is watching the screen")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, n)
        }
    }

    private fun process(r: ImageReader) {
        val img = r.acquireLatestImage() ?: return
        try {
            val p = img.planes[0]
            val bb = p.buffer
            val rs = p.rowStride
            val ps = p.pixelStride
            for (y in 0 until fh) {
                for (x in 0 until fw) {
                    val o = y * rs + x * ps
                    val rr = bb.get(o).toInt() and 255
                    val gg = bb.get(o + 1).toInt() and 255
                    val bl = bb.get(o + 2).toInt() and 255
                    buf[y * fw + x] = (rr shl 16) or (gg shl 8) or bl
                }
            }
        } finally {
            img.close()
        }
        val scene = Vision.analyze(buf, fw, fh)
        if (!scene.playing) { controller.reset(); return }
        val m = controller.decide(scene) ?: return
        if (!BotService.enabled) return
        val bot = BotService.instance ?: return

        val scale = screenW.toFloat() / fw
        val startX = m.bucketX * scale
        val endX = (m.bucketX + (m.targetX - m.bucketX) * SWIPE_GAIN) * scale
        val y = min(0.82f * fh, max(0.45f * fh, m.bucketY + 0.15f * fh)) * scale
        bot.swipe(startX.coerceIn(5f, screenW - 5f), y, endX.coerceIn(5f, screenW - 5f), y)
    }

    override fun onDestroy() {
        running = false
        BotService.turn(false)
        runCatching { display?.release() }
        runCatching { reader?.close() }
        runCatching { projection?.stop() }
        thread?.quitSafely()
        super.onDestroy()
    }
}
