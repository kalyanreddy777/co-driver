package com.example.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

/** Green = good, red = skipped, amber = unverified / couldn't read. */
class AccessibilityPill(private val service: AccessibilityService) {
    private val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var view: TextView? = null
    private val hideRunnable = Runnable { remove() }

    fun show(text: String, positive: Boolean?) {
        handler.post {
            try {
                val density = service.resources.displayMetrics.density
                fun dp(v: Int) = (v * density).toInt()
                val tv = view ?: TextView(service).also { t ->
                    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    t.typeface = Typeface.DEFAULT_BOLD
                    t.setPadding(dp(18), dp(10), dp(18), dp(10))
                    view = t
                }
                val (bg, stroke, fg) = when (positive) {
                    true -> Triple("#0F291E", "#34D399", "#ECFDF5")
                    false -> Triple("#2A1215", "#F87171", "#FEF2F2")
                    null -> Triple("#2B2210", "#FBBF24", "#FFFBEB")
                }
                tv.background = GradientDrawable().apply {
                    cornerRadius = dp(28).toFloat()
                    setColor(Color.parseColor(bg))
                    setStroke(dp(2), Color.parseColor(stroke))
                }
                tv.setTextColor(Color.parseColor(fg))
                tv.text = text
                if (tv.parent == null) {
                    val lp = WindowManager.LayoutParams(
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                        PixelFormat.TRANSLUCENT
                    ).apply {
                        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                        y = dp(48)
                    }
                    wm.addView(tv, lp)
                }
                handler.removeCallbacks(hideRunnable)
                handler.postDelayed(hideRunnable, 6000L)
            } catch (e: Exception) {
                Log.w("AccessibilityPill", "pill failed: ${e.message}")
            }
        }
    }

    fun remove() {
        handler.removeCallbacks(hideRunnable)
        val v = view ?: return
        try { if (v.parent != null) wm.removeView(v) } catch (_: Exception) {}
    }
}
