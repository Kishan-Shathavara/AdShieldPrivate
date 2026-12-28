package com.kishan.adshield.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.util.Log
import com.kishan.adshield.util.AdShieldPreferences
import com.kishan.adshield.vpn.AdBlockVpnService
import com.kishan.adshield.worker.BlocklistSyncWorker

class BootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "BootReceiver"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        Log.d(TAG, "AdShield BootReceiver received action: $action")

        // LOCKED_BOOT_COMPLETED is intentionally not handled: storage (WorkManager, Room) is still
        // encrypted then, and BOOT_COMPLETED follows right after the first unlock.
        val validActions = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON"
        )

        if (action in validActions) {
            // Re-schedule 12-hour background host sync
            try {
                BlocklistSyncWorker.schedule12HourSync(context)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to schedule sync worker on boot", e)
            }

            // Start Auto reset network monitor if enabled by user
            try {
                com.kishan.adshield.network.NetworkResetMonitor.syncWithPreferences(context)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start network reset monitor on boot", e)
            }

            // Auto-start VPN if enabled by user in Settings and VPN permission was previously granted
            // After an app update the running VPN is killed: bring it back if it was running.
            val wasRunning = action == Intent.ACTION_MY_PACKAGE_REPLACED && AdShieldPreferences.isVpnEnabled(context)
            val isAutoStartEnabled = AdShieldPreferences.isAutoStartEnabled(context) || wasRunning
            val isVpnPermissionGranted = VpnService.prepare(context) == null

            Log.d(TAG, "Auto-start check: enabled=$isAutoStartEnabled, vpnPermissionGranted=$isVpnPermissionGranted")

            if (isAutoStartEnabled && isVpnPermissionGranted) {
                val vpnIntent = Intent(context, AdBlockVpnService::class.java).apply {
                    this.action = AdBlockVpnService.ACTION_START
                }
                try {
                    context.startForegroundService(vpnIntent)
                    Log.i(TAG, "AdShield VPN service successfully launched on boot.")
                } catch (e: Exception) {
                    Log.e(TAG, "startForegroundService failed on boot, attempting startService fallback", e)
                    try {
                        context.startService(vpnIntent)
                    } catch (e2: Exception) {
                        Log.e(TAG, "All boot launch attempts failed", e2)
                    }
                }
            }
        }
    }
}

