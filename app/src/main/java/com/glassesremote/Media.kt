package com.glassesremote

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.view.KeyEvent

/**
 * Play/pause and skip through YouTube's own media controls (the same ones on the lock screen).
 * Uses exact seeking when notification access is granted, otherwise falls back to media keys.
 */
object Media {

    fun hasAccess(ctx: Context): Boolean {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        return nm.isNotificationListenerAccessGranted(ComponentName(ctx, MediaListener::class.java))
    }

    private fun controller(ctx: Context): MediaController? {
        if (!hasAccess(ctx)) return null
        val msm = ctx.getSystemService(MediaSessionManager::class.java)
        val sessions = try {
            msm.getActiveSessions(ComponentName(ctx, MediaListener::class.java))
        } catch (e: SecurityException) {
            return null
        }
        return sessions.firstOrNull { it.packageName == Const.YOUTUBE } ?: sessions.firstOrNull()
    }

    /** Returns a short label to show on the glasses. */
    fun playPause(ctx: Context): String {
        val c = controller(ctx)
        if (c == null) {
            key(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            return "Play / pause"
        }
        return if (c.playbackState?.state == PlaybackState.STATE_PLAYING) {
            c.transportControls.pause()
            "Paused"
        } else {
            c.transportControls.play()
            "Playing"
        }
    }

    /** Returns a short label to show on the glasses. */
    fun seekBy(ctx: Context, deltaMs: Long): String {
        val seconds = kotlin.math.abs(deltaMs) / 1000
        val label = if (deltaMs > 0) "$seconds s  »" else "«  $seconds s"
        val c = controller(ctx)
        val st = c?.playbackState
        if (c == null || st == null || st.position < 0 || (st.actions and PlaybackState.ACTION_SEEK_TO) == 0L) {
            key(ctx, if (deltaMs > 0) KeyEvent.KEYCODE_MEDIA_FAST_FORWARD else KeyEvent.KEYCODE_MEDIA_REWIND)
            return label
        }
        var position = st.position
        if (st.state == PlaybackState.STATE_PLAYING && st.lastPositionUpdateTime > 0) {
            val elapsed = SystemClock.elapsedRealtime() - st.lastPositionUpdateTime
            position += (elapsed * st.playbackSpeed).toLong()
        }
        var target = (position + deltaMs).coerceAtLeast(0L)
        val duration = c.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        if (duration > 0) target = target.coerceAtMost((duration - 1000).coerceAtLeast(0L))
        c.transportControls.seekTo(target)
        return label
    }

    /** Next or previous video in YouTube's queue (same as the notification's skip buttons). */
    fun skip(ctx: Context, next: Boolean): String {
        val c = controller(ctx)
        if (c == null) {
            key(ctx, if (next) KeyEvent.KEYCODE_MEDIA_NEXT else KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        } else if (next) {
            c.transportControls.skipToNext()
        } else {
            c.transportControls.skipToPrevious()
        }
        return if (next) "Next video  »»" else "««  Previous video"
    }

    private fun key(ctx: Context, code: Int) {
        val am = ctx.getSystemService(AudioManager::class.java)
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
}
