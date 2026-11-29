package com.clean.oneui9launcher

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class IslandNotificationListener : NotificationListenerService() {

    companion object {
        var lastContentIntent: PendingIntent? = null
        var lastPackageName: String? = null
        private var lastKey = ""
        private var lastTime = 0L
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName || pkg == "android" || pkg == "com.android.systemui") return
        if (sbn.isOngoing) return

        val notif = sbn.notification ?: return
        if ((notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notif.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim() ?: ""
        if (title.isEmpty() && text.isEmpty()) return

        val key = "$pkg|$title|$text"
        val now = System.currentTimeMillis()
        if (key == lastKey && (now - lastTime) < 2500L) return
        lastKey = key
        lastTime = now

        lastContentIntent = notif.contentIntent
        lastPackageName = pkg

        val intent = Intent("com.clean.oneui9launcher.NEW_NOTIF").apply {
            setPackage(packageName)
            putExtra("pkg", pkg)
            putExtra("title", title)
            putExtra("text", text)
        }
        sendBroadcast(intent)
    }
}
