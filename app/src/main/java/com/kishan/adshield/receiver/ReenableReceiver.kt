package com.kishan.adshield.receiver

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kishan.adshield.accessibility.AccessibilityToggler

/** Tapped from the "Skipper paused" notification: turns the accessibility service back on (needs the adb grant). */
class ReenableReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_REENABLE = "com.kishan.adshield.REENABLE_SKIPPER"
        private const val NOTIFICATION_ID = 2027
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_REENABLE) return
        AccessibilityToggler.setEnabled(context, true)
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.cancel(NOTIFICATION_ID)
    }
}
