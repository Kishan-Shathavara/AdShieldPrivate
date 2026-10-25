package com.kishan.adshield.service

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.kishan.adshield.MainActivity
import com.kishan.adshield.vpn.AdBlockVpnService
import kotlinx.coroutines.*

@RequiresApi(Build.VERSION_CODES.N)
class AdShieldTileService : TileService() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var job: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        updateTileState(AdBlockVpnService.isRunningFlow.value)
        job?.cancel()
        job = serviceScope.launch {
            AdBlockVpnService.isRunningFlow.collect { running ->
                updateTileState(running)
            }
        }
    }

    override fun onStopListening() {
        job?.cancel()
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val isRunning = AdBlockVpnService.isRunningFlow.value
        if (isRunning) {
            val intent = Intent(this, AdBlockVpnService::class.java).apply {
                action = AdBlockVpnService.ACTION_STOP
            }
            startService(intent)
            updateTileState(false)
        } else {
            val prepareIntent = VpnService.prepare(this)
            if (prepareIntent == null) {
                val intent = Intent(this, AdBlockVpnService::class.java).apply {
                    action = AdBlockVpnService.ACTION_START
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(intent)
                } else {
                    startService(intent)
                }
                updateTileState(true)
            } else {
                // Requires VPN dialog permission: launch MainActivity
                launchMainActivityFromTile()
            }
        }
    }

    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated", "NewApi")
    @Suppress("DEPRECATION")
    private fun launchMainActivityFromTile() {
        val mainIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // API 34+
            val pendingIntent = android.app.PendingIntent.getActivity(
                this, 0, mainIntent,
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            startActivityAndCollapse(mainIntent)
        }
    }

    private fun updateTileState(isRunning: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (isRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "AdShield"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val count = AdBlockVpnService.blockedCounter.get()
            tile.subtitle = when {
                !isRunning -> "Off"
                AdBlockVpnService.isPausedFlow.value -> "Paused"
                else -> "$count Blocked"
            }
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
