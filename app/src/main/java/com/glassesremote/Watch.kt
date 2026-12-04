package com.glassesremote

import android.app.Activity
import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.view.Display

/** Finds the glasses and starts a watch session: YouTube on the glasses, black remote on the phone. */
object Watch {

    /** The glasses show up as a second display while the Pixel is in Desktop mode. */
    fun glassesDisplay(ctx: Context): Display? {
        val dm = ctx.getSystemService(DisplayManager::class.java)
        val candidates = dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).toList() +
            dm.displays.toList()
        return candidates.firstOrNull {
            it.displayId != Display.DEFAULT_DISPLAY &&
                it.isValid &&
                (it.flags and Display.FLAG_PRIVATE) == 0
        }
    }

    /** Returns null when the session started, otherwise a message explaining what to do. */
    fun start(activity: Activity): String? {
        val display = glassesDisplay(activity)
            ?: return "Glasses not found. Plug them in and choose \"Desktop\" when your Pixel asks, then try again."

        val launch = activity.packageManager.getLaunchIntentForPackage(Const.YOUTUBE)
            ?: return "The YouTube app isn't installed."

        // If YouTube is already on the glasses (for example a video is already playing),
        // leave it exactly as it is and just bring up the remote.
        val svc = GlassesService.instance
        val alreadyOnGlasses = svc != null &&
            svc.attach(display.displayId).let { svc.packageOnGlasses(Const.YOUTUBE) == true }

        if (!alreadyOnGlasses) {
            val prefs = activity.getSharedPreferences(Const.PREFS, Context.MODE_PRIVATE)
            val wantDownloads = prefs.getBoolean(Const.PREF_DOWNLOADS, true)
            val onGlasses = ActivityOptions.makeBasic().setLaunchDisplayId(display.displayId).toBundle()

            var opened = false
            if (wantDownloads) {
                val downloads = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/feed/downloads"))
                    .setPackage(Const.YOUTUBE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                opened = tryStart(activity, downloads, onGlasses)
            }
            if (!opened) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                opened = tryStart(activity, launch, onGlasses)
            }
            if (!opened) return "Couldn't open YouTube on the glasses."
        }

        Dnd.enable(activity)

        // Start the remote last so it sits on top on the phone screen.
        val remote = Intent(activity, RemoteActivity::class.java)
            .putExtra(Const.EXTRA_DISPLAY, display.displayId)
            .putExtra(Const.EXTRA_LAUNCHED_YOUTUBE, !alreadyOnGlasses)
        val onPhone = ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle()
        activity.startActivity(remote, onPhone)
        return null
    }

    private fun tryStart(activity: Activity, intent: Intent, options: Bundle): Boolean =
        try {
            activity.startActivity(intent, options)
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
}
