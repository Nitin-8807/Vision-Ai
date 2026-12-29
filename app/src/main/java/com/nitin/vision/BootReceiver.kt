package com.nitin.vision

import android.app.*
import android.content.*

// Android 14 blocks starting a microphone service at boot, so ask the user to tap.
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("boot", "VISION start", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(c, 0, Intent(c, HudActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(2, Notification.Builder(c, "boot").setContentTitle("VISION ready")
            .setContentText("Tap to start").setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(open).setAutoCancel(true).build())
    }
}
