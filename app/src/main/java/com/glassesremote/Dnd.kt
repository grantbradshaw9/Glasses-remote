package com.glassesremote

import android.app.NotificationManager
import android.content.Context

/**
 * Turns Do Not Disturb on for the watch session, but only if it was off and the user
 * granted access. Afterwards it switches it back off, and only if this app turned it on.
 */
object Dnd {
    private const val KEY_SET_BY_US = "dnd_set_by_us"

    fun enable(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) return
        if (nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return
        try {
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            prefs(ctx).edit().putBoolean(KEY_SET_BY_US, true).apply()
        } catch (e: SecurityException) {
            // Access was revoked; watching still works without it.
        }
    }

    fun restore(ctx: Context) {
        val prefs = prefs(ctx)
        if (!prefs.getBoolean(KEY_SET_BY_US, false)) return
        prefs.edit().remove(KEY_SET_BY_US).apply()
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) return
        try {
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        } catch (e: SecurityException) {
        }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(Const.PREFS, Context.MODE_PRIVATE)
}
