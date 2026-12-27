package com.nitin.vision

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class VisionNotificationService : NotificationListenerService() {

    companion object {
        var instance: VisionNotificationService? = null
        val recentNotifications = mutableListOf<String>()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        sbn ?: return
        val pkg = sbn.packageName
        if (pkg == packageName || pkg == "android") return

        val extras = sbn.notification.extras
        val title = extras.getString(Notification.EXTRA_TITLE) ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""

        if (title.isNotEmpty() || text.isNotEmpty()) {
            val appName = try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
            } catch (_: Exception) {
                pkg
            }
            val entry = "$appName: $title - $text"
            synchronized(recentNotifications) {
                recentNotifications.add(0, entry)
                if (recentNotifications.size > 15) {
                    recentNotifications.removeAt(recentNotifications.lastIndex)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    fun getSummaryText(): String {
        synchronized(recentNotifications) {
            if (recentNotifications.isEmpty()) {
                return "Abhi koi nayi notification nahi hai."
            }
            return recentNotifications.take(5).joinToString("\n")
        }
    }
}
