package com.glassesremote

import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Setup checklist plus the big Watch button. Also handles the Quick Settings tile. */
class MainActivity : Activity() {

    private val bg = 0xFF0B0F14.toInt()
    private val card = 0xFF151B23.toInt()
    private val textMain = 0xFFE5E7EB.toInt()
    private val textDim = 0xFF9CA3AF.toInt()
    private val accent = 0xFF38BDF8.toInt()
    private val good = 0xFF34D399.toInt()
    private val todo = 0xFFFBBF24.toInt()

    private lateinit var message: TextView
    private val rows = mutableListOf<Row>()

    private class Row(val dot: TextView, val button: Button?, val check: () -> Boolean, val optional: Boolean)

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = refresh()
        override fun onDisplayRemoved(displayId: Int) = refresh()
        override fun onDisplayChanged(displayId: Int) = refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action == Const.ACTION_WATCH && startWatching(fromTile = true)) {
            finish()
            return
        }
        buildUi()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Const.ACTION_WATCH) startWatching(fromTile = true)
    }

    override fun onResume() {
        super.onResume()
        if (::message.isInitialized) {
            refresh()
            getSystemService(DisplayManager::class.java)
                .registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        }
    }

    override fun onPause() {
        super.onPause()
        if (::message.isInitialized) {
            getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener)
        }
    }

    private fun startWatching(fromTile: Boolean): Boolean {
        val error = Watch.start(this) ?: return true
        if (::message.isInitialized) {
            message.text = error
            message.visibility = View.VISIBLE
        } else if (fromTile) {
            Toast.makeText(this, error, Toast.LENGTH_LONG).show()
        }
        return false
    }

    // ---------- checks ----------

    private fun glassesConnected() = Watch.glassesDisplay(this) != null

    private fun accessibilityOn(): Boolean {
        if (GlassesService.instance != null) return true
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        val me = ComponentName(this, GlassesService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    private fun mediaAccessOn() = Media.hasAccess(this)

    private fun dndAccessOn() =
        getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    private fun youTubeInstalled() =
        packageManager.getLaunchIntentForPackage(Const.YOUTUBE) != null

    // ---------- settings screens ----------

    private fun openAccessibility() {
        open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun openAppInfo() {
        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    private fun openMediaAccess() {
        val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
            ComponentName(this, MediaListener::class.java).flattenToString()
        )
        if (!open(detail)) open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    private fun openDndAccess() {
        open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
    }

    private fun open(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (e: Exception) {
        false
    }

    // ---------- UI ----------

    private fun buildUi() {
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(32))
        }

        column.addView(text("Glasses Remote", 28f, textMain, bold = true))
        column.addView(text("YouTube on your glasses. A black remote on your phone.", 15f, textDim).also {
            it.setPadding(0, dp(4), 0, dp(20))
        })

        val watch = Button(this).apply {
            text = "Watch"
            textSize = 22f
            setTextColor(Color.BLACK)
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(accent)
            }
            setOnClickListener {
                message.visibility = View.GONE
                startWatching(fromTile = false)
            }
        }
        column.addView(watch, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(76)))

        message = text("", 15f, todo).apply {
            visibility = View.GONE
            setPadding(0, dp(12), 0, 0)
        }
        column.addView(message)

        column.addView(section("One-time setup"))
        column.addView(row(
            "Glasses plugged in",
            "Plug in the glasses and choose \"Desktop\" when your Pixel asks.",
            null, null, ::glassesConnected, optional = false
        ))
        column.addView(row(
            "Accessibility",
            "Cursor, Back and full screen on the glasses. If the switch is greyed out, tap App info → ⋮ (top right) → Allow restricted settings, then try again.",
            "Open", ::openAccessibility, ::accessibilityOn, optional = false,
            extraLabel = "App info", extraAction = ::openAppInfo
        ))
        column.addView(row(
            "Media controls",
            "Exact 10-second skips and play / pause. Shows up as \"notification access\"; nothing is read or saved.",
            "Open", ::openMediaAccess, ::mediaAccessOn, optional = false
        ))
        column.addView(row(
            "Do Not Disturb (optional)",
            "Silences notifications while you watch and turns itself back off when you exit.",
            "Open", ::openDndAccess, ::dndAccessOn, optional = true
        ))
        column.addView(row(
            "YouTube app",
            "Videos you download in YouTube play offline on the glasses.",
            null, null, ::youTubeInstalled, optional = false
        ))

        val prefs = getSharedPreferences(Const.PREFS, Context.MODE_PRIVATE)
        column.addView(CheckBox(this).apply {
            text = "Open YouTube straight to Downloads"
            setTextColor(textMain)
            textSize = 15f
            isChecked = prefs.getBoolean(Const.PREF_DOWNLOADS, true)
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(Const.PREF_DOWNLOADS, checked).apply() }
            setPadding(dp(4), dp(16), 0, dp(4))
        })

        column.addView(section("On the remote"))
        column.addView(text(
            "Tap — play / pause\n" +
                "Swipe left / right — back / forward 10 seconds\n" +
                "Two-finger swipe left / right — previous / next video\n" +
                "Swipe up — full screen\n" +
                "Hold one finger — cursor on / off\n" +
                "   Cursor on: drag to move, tap to click, two fingers to scroll\n" +
                "Two-finger tap — back\n" +
                "Two-finger hold — exit\n" +
                "Volume buttons — volume",
            15f, textMain
        ).also { it.setLineSpacing(0f, 1.3f) })

        column.addView(section("Tips"))
        column.addView(text(
            "• Add the \"Watch on glasses\" tile to Quick Settings for one-tap start.\n" +
                "• Already playing something on the glasses? Watch leaves it as is and just opens the remote.\n" +
                "• Before a flight, download videos in YouTube and do one test run in airplane mode.\n" +
                "• On the glasses, use Follow mode (X button) on planes so the screen doesn't drift.",
            14f, textDim
        ).also { it.setLineSpacing(0f, 1.3f) })

        setContentView(ScrollView(this).apply {
            setBackgroundColor(bg)
            fitsSystemWindows = true
            addView(column)
        })
        refresh()
    }

    private fun refresh() {
        for (r in rows) {
            val ok = r.check()
            r.dot.text = if (ok) "✓" else if (r.optional) "○" else "!"
            r.dot.setTextColor(if (ok) good else if (r.optional) textDim else todo)
            r.button?.visibility = if (ok) View.GONE else View.VISIBLE
        }
    }

    private fun row(
        title: String,
        detail: String,
        buttonLabel: String?,
        action: (() -> Unit)?,
        check: () -> Boolean,
        optional: Boolean,
        extraLabel: String? = null,
        extraAction: (() -> Unit)? = null
    ): View {
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(card)
            }
        }
        val dot = text("", 20f, todo, bold = true).apply {
            gravity = Gravity.CENTER
        }
        box.addView(dot, LinearLayout.LayoutParams(dp(28), LinearLayout.LayoutParams.WRAP_CONTENT))

        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        words.addView(text(title, 16f, textMain, bold = true))
        words.addView(text(detail, 13f, textDim))
        box.addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(8)
            marginEnd = dp(8)
        })

        var button: Button? = null
        if (buttonLabel != null && action != null) {
            val buttons = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            button = smallButton(buttonLabel) { action() }
            buttons.addView(button)
            if (extraLabel != null && extraAction != null) {
                buttons.addView(smallButton(extraLabel) { extraAction() })
            }
            box.addView(buttons)
        }

        rows.add(Row(dot, button, check, optional))
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(10))
            addView(box)
        }
    }

    private fun smallButton(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 13f
        setTextColor(accent)
        setBackgroundColor(Color.TRANSPARENT)
        minHeight = 0
        minimumHeight = 0
        setOnClickListener { onClick() }
    }

    private fun section(title: String) = text(title, 13f, textDim, bold = true).apply {
        val d = resources.displayMetrics.density
        isAllCaps = true
        letterSpacing = 0.08f
        setPadding(0, (24 * d).toInt(), 0, (10 * d).toInt())
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }
}
