package com.example.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

/**
 * Floating Pill HUD Overlay Service registered in AndroidManifest.xml.
 * Renders a high-contrast green/red floating pill over the incoming ride card
 * showing True ₹/km so drivers in Safe Co-Pilot Mode (100% Ban-Free) can tap manually,
 * or see live profit feedback in Smart Turbo Mode.
 */
class FloatingOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var pillTextView: TextView? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val autoHideRunnable = Runnable { hideFloatingPill() }

    override fun onCreate() {
        super.onCreate()
        isOverlayRunning = true
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        Log.i(TAG, "FloatingOverlayService started.")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.getStringExtra(EXTRA_OVERLAY_ACTION) ?: ACTION_START_HUD

        intent?.getStringArrayListExtra(EXTRA_ACTIVE_PACKAGES)?.let { packages ->
            activeBoundPackages = packages.toSet()
        }

        when (action) {
            ACTION_START_HUD -> {
                Log.d(TAG, "FloatingOverlayService bound to ${activeBoundPackages.size} packages: $activeBoundPackages")
            }
            ACTION_SHOW_PROFIT_BANNER -> {
                val ratePerKm = intent?.getFloatExtra(EXTRA_RATE_PER_KM, 0f) ?: 0f
                val fareRupees = intent?.getIntExtra(EXTRA_FARE_RUPEES, 0) ?: 0
                val isProfitable = intent?.getBooleanExtra(EXTRA_IS_PROFITABLE, false) ?: false
                val statusLabel = intent?.getStringExtra(EXTRA_STATUS_LABEL) ?: ""
                showOrUpdateFloatingPill(
                    ratePerKm = ratePerKm,
                    fareRupees = fareRupees,
                    isProfitable = isProfitable,
                    statusLabel = statusLabel
                )
            }
            ACTION_HIDE_HUD -> {
                hideFloatingPill()
            }
        }
        return START_STICKY
    }

    private fun showOrUpdateFloatingPill(
        ratePerKm: Float,
        fareRupees: Int,
        isProfitable: Boolean,
        statusLabel: String
    ) {
        val rateInt = ratePerKm.toInt()
        val pillText = when {
            statusLabel.isNotBlank() -> statusLabel
            isProfitable -> "ACCEPTED ₹$fareRupees (₹$rateInt/km)"
            else -> "SKIPPED - LOW ₹/KM"
        }

        lastPillText = pillText
        lastPillProfitable = isProfitable

        if (!Settings.canDrawOverlays(this)) {
            Log.d(TAG, "Overlay permission not granted; updated pill state in-memory: $pillText")
            return
        }

        mainHandler.post {
            try {
                val wm = windowManager ?: return@post
                val view = pillTextView ?: TextView(this).also { tv ->
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    tv.typeface = Typeface.DEFAULT_BOLD
                    tv.setPadding(dpToPx(18), dpToPx(10), dpToPx(18), dpToPx(10))
                    pillTextView = tv
                }

                val bgDrawable = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpToPx(28).toFloat()
                    setColor(if (isProfitable) Color.parseColor("#0F291E") else Color.parseColor("#2A1215"))
                    setStroke(
                        dpToPx(2),
                        if (isProfitable) Color.parseColor("#34D399") else Color.parseColor("#F87171")
                    )
                }

                view.background = bgDrawable
                view.setTextColor(
                    if (isProfitable) Color.parseColor("#ECFDF5") else Color.parseColor("#FEF2F2")
                )
                view.text = pillText

                val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }

                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    layoutType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    y = dpToPx(88)
                }

                if (view.parent == null) {
                    wm.addView(view, params)
                } else {
                    wm.updateViewLayout(view, params)
                }

                mainHandler.removeCallbacks(autoHideRunnable)
                mainHandler.postDelayed(autoHideRunnable, 7500L)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to attach floating pill overlay: ${e.message}")
            }
        }
    }

    private fun hideFloatingPill() {
        mainHandler.post {
            try {
                val view = pillTextView
                if (view != null && view.parent != null) {
                    windowManager?.removeView(view)
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(autoHideRunnable)
        hideFloatingPill()
        isOverlayRunning = false
        Log.i(TAG, "FloatingOverlayService stopped.")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "FloatingOverlaySvc"
        const val EXTRA_OVERLAY_ACTION = "extra_overlay_action"
        const val EXTRA_ACTIVE_PACKAGES = "extra_active_packages"
        const val EXTRA_RATE_PER_KM = "extra_rate_per_km"
        const val EXTRA_FARE_RUPEES = "extra_fare_rupees"
        const val EXTRA_IS_PROFITABLE = "extra_is_profitable"
        const val EXTRA_STATUS_LABEL = "extra_status_label"

        const val ACTION_START_HUD = "action_start_hud"
        const val ACTION_SHOW_PROFIT_BANNER = "action_show_profit_banner"
        const val ACTION_HIDE_HUD = "action_hide_hud"

        @Volatile
        var isOverlayRunning: Boolean = false
            private set

        @Volatile
        var activeBoundPackages: Set<String> = emptySet()
            private set

        @Volatile
        var lastPillText: String = ""
            private set

        @Volatile
        var lastPillProfitable: Boolean = true
            private set
    }
}
