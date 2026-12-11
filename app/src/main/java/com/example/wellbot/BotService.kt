package com.example.wellbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * One service does everything, with no screen-sharing prompt:
 *  - reads the screen with accessibility screenshots,
 *  - holds a finger down and drags it to steer the bucket,
 *  - shows a small BOT button only while armed AND the game is in the foreground.
 */
class BotService : AccessibilityService() {
    companion object {
        @Volatile var instance: BotService? = null
        @Volatile var armed = false      // master switch (set from the app)
        @Volatile var paused = false     // toggled by the in-game button
        @Volatile var inGame = false

        fun arm(on: Boolean) {
            armed = on
            if (!on) paused = false
            instance?.refresh()
        }

        fun active(): Boolean = armed && inGame && !paused

        const val SEG_MS = 40L   // length of each drag segment
        const val FW = 180       // analysis frame width
    }

    private val handler = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor()
    private var button: Button? = null
    private var gamePkgs: Set<String> = emptySet()
    private var launcherPkgs: Set<String> = emptySet()
    private var imePkgs: Set<String> = emptySet()

    // ---- capture loop ----
    private var capturing = false
    private var controller: Controller? = null
    private var buf = IntArray(0)
    @Volatile var lastError = ""

    // ---- finger state ----
    @Volatile private var want = false
    @Volatile private var inFlight = false
    @Volatile private var queued = false
    @Volatile private var goalX = 0f
    @Volatile private var startX = 0f
    @Volatile private var wantY = 0f
    @Volatile private var lastDrive = 0L
    @Volatile private var current: GestureDescription.StrokeDescription? = null
    @Volatile private var fingerX = 0f
    private var fingerY = 0f
    private val hist = ArrayDeque<Pair<Long, Float>>()

    override fun onServiceConnected() {
        instance = this
        resolvePackages()
        addButton()
        refresh()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg in imePkgs || pkg.startsWith("com.android.systemui")) return
        inGame = if (gamePkgs.isNotEmpty()) pkg in gamePkgs
        else pkg != packageName && pkg !in launcherPkgs
        refresh()
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        armed = false
        inGame = false
        instance = null
        button?.let { runCatching { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) } }
        button = null
        exec.shutdown()
        super.onDestroy()
    }

    private fun resolvePackages() {
        val pm = packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        gamePkgs = runCatching {
            pm.queryIntentActivities(main, 0)
                .filter { it.loadLabel(pm).toString().contains("wishing well", ignoreCase = true) }
                .map { it.activityInfo.packageName }
                .filter { it != packageName }
                .toSet()
        }.getOrDefault(emptySet())
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        launcherPkgs = runCatching {
            pm.queryIntentActivities(home, 0).map { it.activityInfo.packageName }.toSet()
        }.getOrDefault(emptySet())
        imePkgs = runCatching {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .enabledInputMethodList.map { it.packageName }.toSet()
        }.getOrDefault(emptySet())
    }

    // ---------- floating button ----------

    private fun addButton() {
        val dm = resources.displayMetrics
        val b = Button(this).apply {
            textSize = 11f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(30, 30, 30))   // dark, so it never looks like a gem or rock
            alpha = 0.8f
            visibility = View.GONE
            setOnClickListener { paused = !paused; refresh() }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (8 * dm.density).toInt()
            y = (0.17f * dm.heightPixels).toInt()
        }
        (getSystemService(WINDOW_SERVICE) as WindowManager).addView(b, lp)
        button = b
    }

    fun refresh() {
        handler.post {
            val show = armed && inGame
            button?.visibility = if (show) View.VISIBLE else View.GONE
            button?.text = if (paused) "BOT PAUSED" else "BOT ON"
            if (active()) startCapture() else release()
        }
    }

    // ---------- seeing: accessibility screenshots ----------

    private fun startCapture() {
        if (capturing) return
        if (Build.VERSION.SDK_INT < 30) { lastError = "Needs Android 11 or newer"; return }
        capturing = true
        requestShot()
    }

    private fun requestShot() {   // main thread
        if (!active()) { capturing = false; release(); return }
        val t0 = SystemClock.uptimeMillis()
        takeScreenshot(Display.DEFAULT_DISPLAY, exec, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                runCatching { handleShot(result, t0) }.onFailure { lastError = it.toString() }
                handler.post { requestShot() }
            }

            override fun onFailure(errorCode: Int) {
                lastError = "screenshot error $errorCode"
                handler.postDelayed({ requestShot() }, 120)
            }
        })
    }

    private fun handleShot(result: ScreenshotResult, t0: Long) {   // background thread
        val hb = result.hardwareBuffer
        val hw = Bitmap.wrapHardwareBuffer(hb, result.colorSpace)
        if (hw == null) { hb.close(); return }
        val soft = hw.copy(Bitmap.Config.ARGB_8888, false)
        hw.recycle()
        hb.close()
        if (soft == null) return
        val sw = soft.width
        val sh = soft.height
        val fh = FW * sh / sw
        val small = Bitmap.createScaledBitmap(soft, FW, fh, true)
        soft.recycle()
        if (buf.size != FW * fh) buf = IntArray(FW * fh)
        small.getPixels(buf, 0, FW, 0, 0, FW, fh)
        small.recycle()

        var c = controller
        if (c == null || c.h != fh) { c = Controller(FW, fh); controller = c }
        val scene = Vision.analyze(buf, FW, fh)
        if (!scene.playing) { c.reset(); release(); return }
        val m = c.decide(scene, System.nanoTime())
        val scale = sw.toFloat() / FW
        val y = min(0.78f * fh, max(0.45f * fh, m.bucketY + 0.10f * fh)) * scale
        drive(m.bucketX * scale, m.targetX * scale, y, t0, sw.toFloat())
    }

    // ---------- steering: one continuous drag ----------

    @Synchronized private fun pushFinger(x: Float) {
        hist.addLast(SystemClock.uptimeMillis() to x)
        while (hist.size > 40) hist.removeFirst()
    }

    @Synchronized private fun fingerAt(t: Long, fallback: Float): Float {
        var v = fallback
        for (e in hist) { if (e.first <= t) v = e.second else break }
        return v
    }

    /** Positions are screen pixels. shotT = when the screenshot was requested. */
    private fun drive(bucketPx: Float, targetPx: Float, y: Float, shotT: Long, sw: Float) {
        val err = targetPx - bucketPx
        val base = if (current == null) bucketPx else fingerAt(shotT, fingerX)
        goalX = if (abs(err) < 0.02f * sw) fingerX.takeIf { current != null } ?: bucketPx
        else (base + err).coerceIn(2f, sw - 2f)
        startX = bucketPx
        wantY = y
        lastDrive = SystemClock.uptimeMillis()
        want = true
        kick()
    }

    fun release() {
        want = false
        kick()
    }

    private fun kick() {
        if (inFlight || queued) return
        queued = true
        handler.post { queued = false; pump() }
    }

    private fun pump() {   // main thread
        if (inFlight) return
        if (want && SystemClock.uptimeMillis() - lastDrive > 1500) want = false
        val sw = resources.displayMetrics.widthPixels.toFloat()
        if (!want) {
            val s = current ?: return
            val end = s.continueStroke(Path().apply { moveTo(fingerX, fingerY) }, 0, 20, false)
            send(end) { current = null }
            return
        }
        val first = current == null
        if (first) { fingerX = startX; fingerY = wantY; pushFinger(fingerX) }
        val maxStep = 0.07f * sw
        val dx = (goalX - fingerX).coerceIn(-maxStep, maxStep)
        val nx = (fingerX + dx).coerceIn(2f, sw - 2f)
        val path = Path().apply {
            moveTo(fingerX, fingerY)
            if (abs(nx - fingerX) >= 1f) lineTo(nx, fingerY)
        }
        val s = if (first) GestureDescription.StrokeDescription(path, 0, SEG_MS, true)
        else current!!.continueStroke(path, 0, SEG_MS, true)
        send(s) { current = s; fingerX = nx; pushFinger(nx) }
    }

    private fun send(s: GestureDescription.StrokeDescription, onDone: () -> Unit) {
        inFlight = true
        val ok = dispatchGesture(
            GestureDescription.Builder().addStroke(s).build(),
            object : GestureResultCallback() {
                override fun onCompleted(g: GestureDescription?) {
                    onDone(); inFlight = false; pump()
                }

                override fun onCancelled(g: GestureDescription?) {
                    current = null; inFlight = false; if (want) pump()
                }
            }, null
        )
        if (!ok) { inFlight = false; current = null }
    }
}
