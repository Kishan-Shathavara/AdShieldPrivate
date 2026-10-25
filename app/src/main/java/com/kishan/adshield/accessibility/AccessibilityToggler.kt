package com.kishan.adshield.accessibility

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Lets the app switch its own accessibility service on/off without a trip to Settings.
 * Requires a ONE-TIME grant over adb (the permission cannot be granted from the UI):
 *
 *   adb shell pm grant com.kishan.adshield android.permission.WRITE_SECURE_SETTINGS
 *
 * Without the grant every function here is a safe no-op / returns false.
 */
object AccessibilityToggler {
    const val ADB_COMMAND = "adb shell pm grant com.kishan.adshield android.permission.WRITE_SECURE_SETTINGS"

    private fun component(context: Context) =
        ComponentName(context.packageName, YouTubeAdSkipService::class.java.name)

    fun canWriteSecureSettings(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    private fun enabledEntries(context: Context): List<String> {
        val raw = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        return raw?.split(':')?.filter { it.isNotBlank() } ?: emptyList()
    }

    private fun isSame(entry: String, target: ComponentName) =
        ComponentName.unflattenFromString(entry) == target

    fun isEnabled(context: Context): Boolean {
        val target = component(context)
        return enabledEntries(context).any { isSame(it, target) }
    }

    /** @return true if the setting was changed (or already in the requested state). */
    fun setEnabled(context: Context, enable: Boolean): Boolean {
        if (!canWriteSecureSettings(context)) return false
        return try {
            val target = component(context)
            val others = enabledEntries(context).filterNot { isSame(it, target) }
            val updated = if (enable) others + target.flattenToShortString() else others
            Settings.Secure.putString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                updated.joinToString(":")
            )
            if (enable) Settings.Secure.putInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            true
        } catch (e: Exception) {
            false
        }
    }
}
