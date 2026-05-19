package com.example.egoridze.agent.media

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService

class ActiveMediaSessionNotificationListener : NotificationListenerService() {
    companion object {
        fun componentName(context: Context): ComponentName {
            return ComponentName(context, ActiveMediaSessionNotificationListener::class.java)
        }

        fun isEnabled(context: Context): Boolean {
            val enabledListeners = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners",
            ).orEmpty()
            return enabledListeners.contains(componentName(context).flattenToString())
        }
    }
}
