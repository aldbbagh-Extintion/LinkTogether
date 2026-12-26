package com.nj.linktogether.svc

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

/**
 * Executes the controller's gestures. Each stroke arrives as [x, y, t, x, y, t, ...] with x/y
 * normalised to 0..1 of the screen and t in ms from the first finger down, so tap, double tap,
 * long press, swipe, fling, drag, scroll and multi-finger pinch/rotate all replay with their real timing.
 */
class ControlA11yService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private fun screen(): Pair<Float, Float> {
        val wm = getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            b.width().toFloat() to b.height().toFloat()
        } else {
            val m = DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
            m.widthPixels.toFloat() to m.heightPixels.toFloat()
        }
    }

    fun perform(strokes: List<FloatArray>) {
        val (w, h) = screen()
        val maxDur = GestureDescription.getMaxGestureDuration()
        val b = GestureDescription.Builder()
        var count = 0
        for (s in strokes) {
            if (s.size < 3 || count >= GestureDescription.getMaxStrokeCount()) continue
            val path = Path()
            path.moveTo((s[0] * w).coerceIn(0f, w - 1), (s[1] * h).coerceIn(0f, h - 1))
            var i = 3
            while (i + 2 < s.size) {
                path.lineTo((s[i] * w).coerceIn(0f, w - 1), (s[i + 1] * h).coerceIn(0f, h - 1))
                i += 3
            }
            val start = s[2].toLong().coerceIn(0L, maxDur - 1)
            val dur = (s[s.size - 1].toLong() - start).coerceIn(1L, maxDur - start)
            b.addStroke(GestureDescription.StrokeDescription(path, start, dur))
            count++
        }
        if (count > 0) dispatchGesture(b.build(), null, null)
    }

    fun global(action: String): Boolean {
        val a = when (action) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notif" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick" -> GLOBAL_ACTION_QUICK_SETTINGS
            "power" -> GLOBAL_ACTION_POWER_DIALOG
            "lock" -> if (Build.VERSION.SDK_INT >= 28) GLOBAL_ACTION_LOCK_SCREEN else return false
            else -> return false
        }
        return performGlobalAction(a)
    }

    companion object {
        @Volatile var instance: ControlA11yService? = null

        fun isEnabled(ctx: Context): Boolean {
            val s = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?: return false
            return s.split(':').any { it.startsWith(ctx.packageName + "/") }
        }
    }
}
