package com.clean.oneui9launcher

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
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

        sendBroadcast(Intent("com.clean.oneui9launcher.NEW_NOTIF").apply {
            setPackage(packageName)
            putExtra("pkg", pkg)
            putExtra("title", title)
            putExtra("text", text)
        })

        val prefs = getSharedPreferences("hyper_island", Context.MODE_PRIVATE)
        val primaryMode = prefs.getBoolean("primary_notif_mode", true)
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager

        if (primaryMode && !km.isKeyguardLocked) {
            try {
                cancelNotification(sbn.key)
                postSilentArchive(pkg, title, text, notif.contentIntent)
            } catch (_: Exception) {
            }
        }
    }
    private fun postSilentArchive(pkg: String, title: String, text: String, contentIntent: PendingIntent?) {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channelId = "hyper_island_inbox"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    channelId,
                    "Arsip Notifikasi HyperIsland",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    setShowBadge(true)
                    enableVibration(false)
                    setSound(null, null)
                }
                nm.createNotificationChannel(ch)
            }
            val appName = try {
                val ai = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(ai).toString()
            } catch (_: Exception) {
                pkg
            }
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(this, channelId)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(this)
            }
            builder.setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle("$appName • $title")
                .setContentText(text)
                .setAutoCancel(true)
            if (contentIntent != null) {
                builder.setContentIntent(contentIntent)
            }
            nm.notify(pkg.hashCode(), builder.build())
        } catch (_: Exception) {
        }
    }
}
