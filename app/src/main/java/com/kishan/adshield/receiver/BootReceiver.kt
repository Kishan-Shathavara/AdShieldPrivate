package com.kishan.adshield.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.kishan.adshield.util.AdShieldPreferences
import com.kishan.adshield.vpn.AdBlockVpnService
import com.kishan.adshield.worker.BlocklistSyncWorker

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == "android.intent.action.QUICKBOOT_POWERON"
        ) {
            // Re-schedule 12-hour background host sync
            BlocklistSyncWorker.schedule12HourSync(context)

            // Auto-start VPN only when: (a) VPN was running before reboot AND
            // (b) the user explicitly enabled "Auto-start on boot" in Settings.
            val shouldAutoStart = AdShieldPreferences.isAutoStartEnabled(context) &&
                                  AdShieldPreferences.isVpnEnabled(context)
            if (shouldAutoStart) {
                val vpnIntent = Intent(context, AdBlockVpnService::class.java).apply {
                    this.action = AdBlockVpnService.ACTION_START
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(vpnIntent)
                } else {
                    context.startService(vpnIntent)
                }
            }
        }
    }
}
