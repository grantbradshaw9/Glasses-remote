package com.glassesremote

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.abs

/**
 * Works on the glasses screen: draws the cursor and short messages there, taps and scrolls
 * where the cursor is, and finds buttons like Back and Full screen.
 * It only ever looks at windows on the glasses display.
 */
class GlassesService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: GlassesService? = null
            private set

        /** How far the cursor moves: a drag across the phone's width moves it this many glasses-widths. */
        private const val CURSOR_SPEED = 1.6f
        private const val SCROLL_SPEED = 1.3f

        private val BACK_LABELS = listOf("navigate up", "back", "exit full screen", "minimize", "collapse")
    }

    private var overlay: OverlayView? = null
    private var overlayWm: WindowManager? = null
    private var displayId = -1
    private var width = 0
    private var height = 0
    private var cursorX = 0f
    private var cursorY = 0f
    private var cursorVisible = false
    private var scrollInFlight = false
    private var pendingScroll = 0f

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        detach()
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        detach()
        instance = null
        super.onDestroy()
    }

    // ---------- glasses display + overlay ----------

    /** Connects to the glasses display. Returns false if the cursor overlay couldn't be shown. */
    fun attach(id: Int): Boolean {
        if (id == displayId && overlay != null) return true
        detach()
        val display = getSystemService(DisplayManager::class.java).getDisplay(id) ?: return false
        displayId = id
        return try {
            val ctx = createDisplayContext(display)
                .createWindowContext(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, null)
            val wm = ctx.getSystemService(WindowManager::class.java)
            val bounds = wm.maximumWindowMetrics.bounds
            width = bounds.width()
            height = bounds.height()
            cursorX = width / 2f
            cursorY = height / 2f

            val view = OverlayView(ctx)
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            wm.addView(view, lp)
            overlay = view
            overlayWm = wm
            view.setCursor(cursorVisible, cursorX, cursorY)
            true
        } catch (e: Exception) {
            // No visible cursor, but taps and scrolling can still work.
            if (width == 0) {
                val metrics = createDisplayContext(display).getSystemService(WindowManager::class.java)
                    .maximumWindowMetrics.bounds
                width = metrics.width()
                height = metrics.height()
                cursorX = width / 2f
                cursorY = height / 2f
            }
            false
        }
    }

    fun detach() {
        overlay?.let { v ->
            try {
                overlayWm?.removeView(v)
            } catch (e: Exception) {
            }
        }
        overlay = null
        overlayWm = null
        displayId = -1
        width = 0
        height = 0
        cursorVisible = false
        pendingScroll = 0f
        scrollInFlight = false
    }

    fun toast(text: String, ms: Long = 1100) {
        overlay?.showLabel(text, ms)
    }

    // ---------- cursor ----------

    fun showCursor(show: Boolean) {
        cursorVisible = show
        if (show) {
            cursorX = width / 2f
            cursorY = height / 2f
        }
        overlay?.setCursor(show, cursorX, cursorY)
    }

    /** dx/dy are finger movement divided by the phone screen's width. */
    fun moveCursor(dx: Float, dy: Float) {
        if (width == 0) return
        cursorX = (cursorX + dx * width * CURSOR_SPEED).coerceIn(0f, width - 1f)
        cursorY = (cursorY + dy * width * CURSOR_SPEED).coerceIn(0f, height - 1f)
        overlay?.setCursor(cursorVisible, cursorX, cursorY)
    }

    fun click() {
        if (displayId < 0 || width == 0) return
        tapAt(cursorX, cursorY)
        overlay?.pulse()
    }

    private fun tapAt(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .setDisplayId(displayId)
            .build()
        dispatchGesture(gesture, null, null)
    }

    /** dy is finger movement divided by the phone screen's width. Same direction as a finger on a touchscreen. */
    fun scroll(dy: Float) {
        if (displayId < 0 || width == 0) return
        pendingScroll += dy * width * SCROLL_SPEED
        flushScroll()
    }

    private fun flushScroll() {
        if (scrollInFlight || displayId < 0 || height == 0 || abs(pendingScroll) < 12f) return
        val x = cursorX.coerceIn(4f, width - 4f)
        val startY = cursorY.coerceIn(height * 0.2f, height * 0.8f)
        val distance = pendingScroll.coerceIn(-height * 0.6f, height * 0.6f)
        pendingScroll -= distance
        val endY = (startY + distance).coerceIn(4f, height - 4f)
        val path = Path().apply {
            moveTo(x, startY)
            lineTo(x, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 220))
            .setDisplayId(displayId)
            .build()
        scrollInFlight = true
        val sent = dispatchGesture(gesture, object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                scrollInFlight = false
                flushScroll()
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                scrollInFlight = false
                pendingScroll = 0f
            }
        }, null)
        if (!sent) {
            scrollInFlight = false
            pendingScroll = 0f
        }
    }

    // ---------- buttons on the glasses screen ----------

    /** Presses YouTube's own back/up/minimize button. Returns false if none is on screen. */
    fun back(): Boolean {
        for (label in BACK_LABELS) {
            val node = findNode { desc -> desc == label || desc.startsWith("$label ") || desc.startsWith("$label(") }
            if (node != null && clickNode(node)) return true
        }
        return false
    }

    /** Presses YouTube's full-screen (or exit full-screen) button. */
    fun toggleFullscreen(): Boolean {
        val node = findNode { it.contains("full screen") || it.contains("fullscreen") } ?: return false
        return clickNode(node)
    }

    /** Presses the window's Maximize button, if the desktop shows one. */
    fun maximizeWindow(): Boolean {
        val node = findNode { it == "maximize" || it.startsWith("maximize") } ?: return false
        return clickNode(node)
    }

    /** True/false if we can tell whether [pkg] has a window on the glasses; null if we can't tell. */
    fun packageOnGlasses(pkg: String): Boolean? {
        if (displayId < 0) return null
        val all = try {
            windowsOnAllDisplays
        } catch (e: Exception) {
            return null
        }
        val windows = all.get(displayId) ?: return false
        return windows.any { it.root?.packageName?.toString() == pkg }
    }

    private fun findNode(matches: (String) -> Boolean): AccessibilityNodeInfo? {
        if (displayId < 0) return null
        val windows = (try {
            windowsOnAllDisplays.get(displayId)
        } catch (e: Exception) {
            null
        }) ?: return null
        for (window in windows) {
            val root = window.root ?: continue
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var visited = 0
            while (queue.isNotEmpty() && visited < 2000) {
                val node = queue.removeFirst()
                visited++
                // Buttons only: short content descriptions, never video titles or other text.
                val desc = node.contentDescription?.toString()?.trim()?.lowercase()
                if (desc != null && desc.isNotEmpty() && desc.length <= 40 &&
                    node.isVisibleToUser && matches(desc)
                ) return node
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { queue.add(it) }
                }
            }
        }
        return null
    }

    private fun clickNode(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            current = current.parent
            depth++
        }
        // Nothing clickable reported: tap the middle of the button instead.
        val r = Rect()
        node.getBoundsInScreen(r)
        if (r.isEmpty || displayId < 0) return false
        tapAt(r.exactCenterX(), r.exactCenterY())
        return true
    }
}
