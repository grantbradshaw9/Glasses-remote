package com.glassesremote

import android.app.Activity
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedDispatcher

/**
 * The phone side of a watch session: a pure-black screen that works as the remote.
 * The screen stays technically on (so Desktop mode keeps running) but shows nothing,
 * which on an OLED screen means the pixels are off.
 */
class RemoteActivity : Activity(), RemoteSurface.Listener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var glassesId = -1
    private lateinit var surface: RemoteSurface
    private lateinit var hint: TextView
    private var checksLeft = 2

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {
            if (displayId == glassesId) {
                Toast.makeText(this@RemoteActivity, "Glasses disconnected", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    private val dimAgain = Runnable { setBright(false) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        glassesId = intent.getIntExtra(Const.EXTRA_DISPLAY, -1)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setBright(false)
        volumeControlStream = AudioManager.STREAM_MUSIC

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        surface = RemoteSurface(this, this)
        root.addView(surface, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        hint = TextView(this).apply {
            text = "Remote ready.\nHold two fingers on the screen to exit."
            setTextColor(0xFF6B7280.toInt())
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(48, 0, 48, 0)
        }
        root.addView(
            hint,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )
        setContentView(root)
        hideSystemBars()

        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) {
                handleSystemBack()
            }
        }

        getSystemService(DisplayManager::class.java).registerDisplayListener(displayListener, mainHandler)
        fadeHint(4000)
        connectGlasses(showGuide = true)
        // Only check and maximize when we just opened YouTube; otherwise leave the window alone.
        if (intent.getBooleanExtra(Const.EXTRA_LAUNCHED_YOUTUBE, true)) {
            mainHandler.postDelayed({ checkYouTube() }, 3000)
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        connectGlasses(showGuide = false)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    @Deprecated("Handled by OnBackInvokedCallback on Android 13+")
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        handleSystemBack()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener)
        if (isFinishing) {
            Dnd.restore(this)
            GlassesService.instance?.detach()
        }
        super.onDestroy()
    }

    // ---------- gestures ----------

    override fun onTap() {
        if (surface.cursorMode) {
            GlassesService.instance?.click()
        } else {
            say(Media.playPause(this))
        }
    }

    override fun onSwipe(direction: Int) {
        when (direction) {
            RemoteSurface.LEFT -> say(Media.seekBy(this, -10_000))
            RemoteSurface.RIGHT -> say(Media.seekBy(this, 10_000))
            RemoteSurface.UP -> {
                val svc = service() ?: return
                if (!svc.toggleFullscreen()) {
                    say("Full-screen button not found.\nTap the video once, then swipe up again.", 2500)
                }
            }
            RemoteSurface.DOWN -> {}
        }
    }

    override fun onLongPress() {
        val svc = service() ?: return
        surface.cursorMode = !surface.cursorMode
        svc.showCursor(surface.cursorMode)
        say(
            if (surface.cursorMode) "Cursor on\nDrag to move · tap to click · two fingers to scroll"
            else "Cursor off",
            if (surface.cursorMode) 2200L else 900L
        )
    }

    override fun onMove(dx: Float, dy: Float) {
        GlassesService.instance?.moveCursor(dx, dy)
    }

    override fun onTwoFingerTap() {
        val svc = service() ?: return
        say(if (svc.back()) "Back" else "No back button here.\nUse the cursor instead.", 1400)
    }

    override fun onTwoFingerScroll(dy: Float) {
        GlassesService.instance?.scroll(dy)
    }

    override fun onTwoFingerSwipe(direction: Int) {
        say(Media.skip(this, next = direction == RemoteSurface.RIGHT), 1200)
    }

    override fun onTwoFingerHold() {
        say("Remote closed", 900)
        finish()
    }

    // ---------- helpers ----------

    private fun handleSystemBack() {
        // A stray edge swipe shouldn't end the session; two-finger hold does that.
        say("Hold two fingers on the phone to exit", 1500)
    }

    private fun service(): GlassesService? {
        val svc = GlassesService.instance
        if (svc == null) {
            warn("Turn on Accessibility for Glasses Remote to use the cursor, Back and full screen.")
            return null
        }
        if (glassesId >= 0) svc.attach(glassesId)
        return svc
    }

    private fun connectGlasses(showGuide: Boolean) {
        val svc = GlassesService.instance ?: return
        if (glassesId < 0) return
        svc.attach(glassesId)
        if (showGuide) {
            svc.toast(
                "Tap: play / pause    Swipe ← →: 10 s    Two fingers ← →: prev / next video\n" +
                    "Swipe ↑: full screen    Hold: cursor    Two-finger tap: back    Two-finger hold: exit",
                5000
            )
        }
    }

    /** Make sure YouTube really opened on the glasses, and maximize its window there. */
    private fun checkYouTube() {
        val svc = GlassesService.instance ?: return
        when (svc.packageOnGlasses(Const.YOUTUBE)) {
            true -> svc.maximizeWindow()
            false -> {
                checksLeft--
                if (checksLeft > 0) {
                    mainHandler.postDelayed({ checkYouTube() }, 3000)
                } else {
                    warn(
                        "YouTube didn't open on the glasses.\n" +
                            "Hold two fingers to exit, swipe YouTube away in Recent apps, then tap Watch again."
                    )
                }
            }
            null -> {}
        }
    }

    private fun say(text: String, ms: Long = 1000) {
        val svc = GlassesService.instance
        if (svc != null) svc.toast(text, ms) else Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    /** Shows a readable message on the phone for a few seconds, then goes black again. */
    private fun warn(text: String) {
        hint.animate().cancel()
        hint.text = text
        hint.setTextColor(Color.WHITE)
        hint.alpha = 1f
        setBright(true)
        GlassesService.instance?.toast(text, 6000)
        mainHandler.removeCallbacks(dimAgain)
        mainHandler.postDelayed(dimAgain, 8000)
        fadeHint(8000)
    }

    private fun fadeHint(afterMs: Long) {
        hint.animate().alpha(0f).setStartDelay(afterMs).setDuration(800).start()
    }

    private fun setBright(bright: Boolean) {
        val lp = window.attributes
        lp.screenBrightness = if (bright) {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        } else {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF
        }
        window.attributes = lp
    }

    private fun hideSystemBars() {
        window.setDecorFitsSystemWindows(false)
        window.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}
