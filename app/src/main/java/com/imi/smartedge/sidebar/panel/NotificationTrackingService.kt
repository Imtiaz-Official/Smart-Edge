package com.imi.smartedge.sidebar.panel

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.ConcurrentHashMap

class NotificationTrackingService : NotificationListenerService() {

    companion object {
        private const val TAG = "NotificationTracker"

        private val notificationCounts = ConcurrentHashMap<String, Int>()

        fun getActiveNotificationPackages(): List<String> {
            return notificationCounts.keys().toList()
        }

        fun getNotificationCount(packageName: String): Int {
            return notificationCounts[packageName] ?: 0
        }

        // Callback for UI updates
        var onNotificationsChanged: (() -> Unit)? = null
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        updateActiveNotifications()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        updateActiveNotifications()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        updateActiveNotifications()
    }

    private fun updateActiveNotifications() {
        try {
            val current = HashMap<String, Int>()
            val sbns = try { getActiveNotifications() } catch (_: Exception) { null }

            if (sbns != null) {
                for (sbn in sbns) {
                    if (sbn.isOngoing) continue
                    sbn.packageName?.let { pkg ->
                        current[pkg] = (current[pkg] ?: 0) + 1
                    }
                }
            }

            if (notificationCounts != current) {
                notificationCounts.clear()
                notificationCounts.putAll(current)
                onNotificationsChanged?.invoke()
            }
        } catch (_: Exception) {
            // Ignore
        }
    }
}
