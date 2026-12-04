package com.glassesremote

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/** The black touch surface on the phone. Turns finger gestures into remote commands. */
@SuppressLint("ViewConstructor")
class RemoteSurface(ctx: Context, private val listener: Listener) : View(ctx) {

    interface Listener {
        fun onTap()
        fun onSwipe(direction: Int)
        fun onLongPress()
        fun onMove(dx: Float, dy: Float)
        fun onTwoFingerTap()
        fun onTwoFingerScroll(dy: Float)
        fun onTwoFingerSwipe(direction: Int)
        fun onTwoFingerHold()
    }

    companion object {
        const val LEFT = 0
        const val RIGHT = 1
        const val UP = 2
        const val DOWN = 3
        private const val LONG_PRESS_MS = 600L
        private const val TWO_FINGER_HOLD_MS = 1100L
        private const val TAP_MS = 350L
    }

    /** In cursor mode one finger moves the cursor; otherwise one finger swipes. */
    var cursorMode = false

    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
    private val swipeMin = 60f * resources.displayMetrics.density
    private val mainHandler = Handler(Looper.getMainLooper())

    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var lastX = 0f
    private var lastY = 0f
    private var maxPointers = 0
    private var moved = false
    private var longFired = false
    private var handled = false
    private var twoStartX = 0f
    private var twoStartY = 0f
    private var lastTwoX = 0f
    private var lastTwoY = 0f
    private var twoMoved = false
    private var twoDownTime = 0L

    private val longPress = Runnable {
        if (maxPointers == 1 && !moved && !handled) {
            longFired = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            listener.onLongPress()
        }
    }

    private val twoHold = Runnable {
        if (maxPointers == 2 && !twoMoved && !handled) {
            handled = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            listener.onTwoFingerHold()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                lastX = e.x
                lastY = e.y
                downTime = e.eventTime
                maxPointers = 1
                moved = false
                longFired = false
                handled = false
                twoMoved = false
                mainHandler.postDelayed(longPress, LONG_PRESS_MS)
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                maxPointers = max(maxPointers, e.pointerCount)
                mainHandler.removeCallbacks(longPress)
                mainHandler.removeCallbacks(twoHold)
                if (e.pointerCount == 2) {
                    twoStartX = averageX(e)
                    twoStartY = averageY(e)
                    lastTwoX = twoStartX
                    lastTwoY = twoStartY
                    twoDownTime = e.eventTime
                    mainHandler.postDelayed(twoHold, TWO_FINGER_HOLD_MS)
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (maxPointers == 1 && e.pointerCount == 1) {
                    val dx = e.x - lastX
                    val dy = e.y - lastY
                    if (!moved && hypot(e.x - downX, e.y - downY) > slop) {
                        moved = true
                        mainHandler.removeCallbacks(longPress)
                    }
                    if (moved && cursorMode && !longFired) listener.onMove(dx / width, dy / width)
                    lastX = e.x
                    lastY = e.y
                } else if (maxPointers == 2 && e.pointerCount == 2 && !handled) {
                    val x = averageX(e)
                    val y = averageY(e)
                    if (!twoMoved && hypot(x - twoStartX, y - twoStartY) > slop) {
                        twoMoved = true
                        mainHandler.removeCallbacks(twoHold)
                    }
                    if (twoMoved && cursorMode) listener.onTwoFingerScroll((y - lastTwoY) / width)
                    lastTwoX = x
                    lastTwoY = y
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                mainHandler.removeCallbacks(twoHold)
                if (maxPointers == 2 && !handled) {
                    val dx = lastTwoX - twoStartX
                    val dy = lastTwoY - twoStartY
                    if (!twoMoved && e.eventTime - twoDownTime < TAP_MS) {
                        listener.onTwoFingerTap()
                    } else if (twoMoved && !cursorMode && abs(dx) > abs(dy) && abs(dx) > swipeMin) {
                        listener.onTwoFingerSwipe(if (dx > 0) RIGHT else LEFT)
                    }
                }
                // Whatever finger is left shouldn't count as a one-finger gesture.
                handled = true
            }

            MotionEvent.ACTION_UP -> {
                mainHandler.removeCallbacks(longPress)
                mainHandler.removeCallbacks(twoHold)
                if (!handled && maxPointers == 1 && !longFired) {
                    val dx = e.x - downX
                    val dy = e.y - downY
                    if (!moved && e.eventTime - downTime < TAP_MS) {
                        listener.onTap()
                    } else if (!cursorMode && moved) {
                        if (abs(dx) > abs(dy) && abs(dx) > swipeMin) {
                            listener.onSwipe(if (dx > 0) RIGHT else LEFT)
                        } else if (abs(dy) > abs(dx) && abs(dy) > swipeMin) {
                            listener.onSwipe(if (dy < 0) UP else DOWN)
                        }
                    }
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                mainHandler.removeCallbacks(longPress)
                mainHandler.removeCallbacks(twoHold)
                handled = true
            }
        }
        return true
    }

    private fun averageX(e: MotionEvent): Float {
        var sum = 0f
        for (i in 0 until e.pointerCount) sum += e.getX(i)
        return sum / e.pointerCount
    }

    private fun averageY(e: MotionEvent): Float {
        var sum = 0f
        for (i in 0 until e.pointerCount) sum += e.getY(i)
        return sum / e.pointerCount
    }
}
