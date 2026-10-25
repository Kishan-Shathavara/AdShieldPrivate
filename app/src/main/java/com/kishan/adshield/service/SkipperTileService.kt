package com.kishan.adshield.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.kishan.adshield.accessibility.AccessibilityToggler

/**
 * Quick Settings tile that switches the ad-skipper accessibility service on/off with one tap, so it
 * can be off while you use banking apps and on for YouTube. Needs the one-time adb grant of
 * WRITE_SECURE_SETTINGS; without it the tile opens Accessibility settings instead.
 */
class SkipperTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        render(AccessibilityToggler.isEnabled(this))
    }

    override fun onClick() {
        super.onClick()
        if (!AccessibilityToggler.canWriteSecureSettings(this)) {
            openAccessibilitySettings()
            return
        }
        val target = !AccessibilityToggler.isEnabled(this)
        if (AccessibilityToggler.setEnabled(this, target)) render(target) else render(AccessibilityToggler.isEnabled(this))
    }

    private fun render(enabled: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Ad Skipper"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                !AccessibilityToggler.canWriteSecureSettings(this) -> "Tap to open settings"
                enabled -> "On"
                else -> "Off"
            }
        }
        tile.updateTile()
    }

    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
        } else {
            startActivityAndCollapse(intent)
        }
    }
}
