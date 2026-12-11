package com.example.wellhelper

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var overlayStatusView: TextView
    private lateinit var accessibilityStatusView: TextView

    private val screenCaptureLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                val serviceIntent = Intent(this, OverlayService::class.java).apply {
                    putExtra(OverlayService.EXTRA_RESULT_CODE, result.resultCode)
                    putExtra(OverlayService.EXTRA_DATA_INTENT, result.data)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(serviceIntent)
                } else {
                    startService(serviceIntent)
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 48)
        }

        val titleView = TextView(this).apply {
            text = "Wishing Well Helper"
            textSize = 24f
            setPadding(0, 0, 0, 16)
        }

        val subtitleView = TextView(this).apply {
            text = "1. Grant Overlay permission\n2. Enable Accessibility service\n3. Start screen capture & launch Wishing Well"
            textSize = 14f
            setPadding(0, 0, 0, 32)
        }

        overlayStatusView = TextView(this).apply {
            textSize = 14f
            setPadding(0, 0, 0, 12)
        }

        val overlayBtn = Button(this).apply {
            text = "Grant Overlay Permission"
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this@MainActivity)) {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                }
            }
        }

        accessibilityStatusView = TextView(this).apply {
            textSize = 14f
            setPadding(0, 24, 0, 12)
        }

        val accessibilityBtn = Button(this).apply {
            text = "Open Accessibility Settings"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        val launchCaptureBtn = Button(this).apply {
            text = "Start Floating Helper"
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this@MainActivity)) {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                    return@setOnClickListener
                }
                val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                screenCaptureLauncher.launch(mpm.createScreenCaptureIntent())
            }
        }

        root.addView(titleView)
        root.addView(subtitleView)
        root.addView(overlayStatusView)
        root.addView(overlayBtn)
        root.addView(accessibilityStatusView)
        root.addView(accessibilityBtn)
        root.addView(launchCaptureBtn)

        setContentView(root)
        refreshPermissionLabels()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionLabels()
    }

    private fun refreshPermissionLabels() {
        val hasOverlay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(this)
        } else {
            true
        }
        overlayStatusView.text = "Overlay Permission: ${if (hasOverlay) "GRANTED" else "REQUIRED"}"
        accessibilityStatusView.text =
            "Accessibility Service: ${if (WellAccessibilityService.isReady()) "ACTIVE" else "REQUIRED"}"
    }
}
