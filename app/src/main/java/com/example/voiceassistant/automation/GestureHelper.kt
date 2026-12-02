package com.example.voiceassistant.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import com.example.voiceassistant.service.AutomationAccessibilityService
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class GestureHelper(private val service: AutomationAccessibilityService) {

    private val mainHandler = Handler(Looper.getMainLooper())

    fun tap(x: Float, y: Float, durationMs: Long = 60L): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(20L))
        return dispatch(GestureDescription.Builder().addStroke(stroke).build())
    }

    fun longPress(x: Float, y: Float, durationMs: Long = 700L): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(400L))
        return dispatch(GestureDescription.Builder().addStroke(stroke).build())
    }

    fun doubleTap(x: Float, y: Float): Boolean {
        if (!tap(x, y, 50L)) return false
        try {
            Thread.sleep(90L)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        return tap(x, y, 50L)
    }

    fun swipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 300L
    ): Boolean {
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(80L))
        return dispatch(GestureDescription.Builder().addStroke(stroke).build())
    }

    fun swipePct(
        fromXPct: Float,
        fromYPct: Float,
        toXPct: Float,
        toYPct: Float,
        durationMs: Long = 300L
    ): Boolean {
        val dm = service.displayMetrics()
        val w = dm.widthPixels.toFloat().coerceAtLeast(1f)
        val h = dm.heightPixels.toFloat().coerceAtLeast(1f)
        return swipe(w * fromXPct, h * fromYPct, w * toXPct, h * toYPct, durationMs)
    }

    fun scroll(direction: String): Boolean {
        val root = service.activeRoot()
        val scrollable = root?.let { findScrollable(it) }
        val dm = service.displayMetrics()
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        return when (direction.lowercase()) {
            "down", "next" -> {
                scrollable?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) == true ||
                    swipe(w * 0.5f, h * 0.72f, w * 0.5f, h * 0.28f, 260L)
            }
            "up", "previous" -> {
                scrollable?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) == true ||
                    swipe(w * 0.5f, h * 0.28f, w * 0.5f, h * 0.72f, 260L)
            }
            "left" -> swipe(w * 0.8f, h * 0.5f, w * 0.2f, h * 0.5f, 260L)
            "right" -> swipe(w * 0.2f, h * 0.5f, w * 0.8f, h * 0.5f, 260L)
            else -> false
        }
    }

    fun scrollToTop(): Boolean {
        var anyOk = false
        for (i in 0 until 4) {
            if (scroll("up")) anyOk = true else break
            try {
                Thread.sleep(150L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            }
        }
        return anyOk
    }

    private fun findScrollable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (root.isScrollable) return root
        for (i in 0 until root.childCount) {
            root.getChild(i)?.let { child ->
                findScrollable(child)?.let { return it }
            }
        }
        return null
    }

    private fun dispatch(gesture: GestureDescription): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return service.dispatchGesture(gesture, null, null)
        }
        val latch = CountDownLatch(1)
        var completed = false
        val callback = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                completed = true
                latch.countDown()
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                completed = false
                latch.countDown()
            }
        }
        mainHandler.post {
            val dispatched = service.dispatchGesture(gesture, callback, mainHandler)
            if (!dispatched) {
                completed = false
                latch.countDown()
            }
        }
        return try {
            latch.await(1500L, TimeUnit.MILLISECONDS) && completed
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }
}
