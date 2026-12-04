package com.glassesremote

import android.service.notification.NotificationListenerService

/**
 * Empty on purpose. Android only lets apps reach another app's media controls when they
 * have notification access, and this service is what that access is granted to.
 * It doesn't read or store any notifications.
 */
class MediaListener : NotificationListenerService()
