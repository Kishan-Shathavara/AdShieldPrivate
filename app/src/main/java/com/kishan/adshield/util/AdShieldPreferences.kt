package com.kishan.adshield.util

import android.content.Context
import android.content.SharedPreferences

object AdShieldPreferences {
    private const val PREFS_NAME = "adshield_preferences"
    private const val KEY_VPN_ENABLED = "key_vpn_enabled"
    private const val KEY_UPSTREAM_DNS = "key_upstream_dns"
    private const val KEY_CUSTOM_DNS = "key_custom_dns"
    private const val KEY_HEURISTIC_AI = "key_heuristic_ai"
    private const val KEY_YT_AUTO_MUTE = "key_yt_auto_mute"
    private const val KEY_LAST_SYNC_TIME = "key_last_sync_time"
    private const val KEY_BYPASSED_APPS = "key_bypassed_apps"
    private const val KEY_DOH_ENABLED = "key_doh_enabled"
    private const val KEY_YT_AD_CENTER_BLOCK = "key_yt_ad_center_block"
    private const val KEY_AUTO_START = "key_auto_start_on_boot"
    private const val KEY_SHOW_NOTIFICATION = "key_show_notification"
    private const val KEY_AUTO_DISABLE_ACCESSIBILITY = "key_auto_disable_accessibility_on_bypass"

    @Volatile
    private var isMigrated = false

    private fun prefs(context: Context): SharedPreferences {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
            val deviceContext = if (context.isDeviceProtectedStorage) context else context.createDeviceProtectedStorageContext()
            if (!isMigrated) {
                synchronized(this) {
                    if (!isMigrated) {
                        try {
                            deviceContext.moveSharedPreferencesFrom(context, PREFS_NAME)
                        } catch (_: Exception) {}
                        isMigrated = true
                    }
                }
            }
            return deviceContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun isVpnEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_VPN_ENABLED, false)
    }

    fun setVpnEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_VPN_ENABLED, enabled).apply()
    }

    fun isDohEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_DOH_ENABLED, true)
    }

    fun setDohEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_DOH_ENABLED, enabled).apply()
    }

    fun getUpstreamDns(context: Context): String {
        return prefs(context).getString(KEY_UPSTREAM_DNS, "AdGuard (DoH/UDP)") ?: "AdGuard (DoH/UDP)"
    }

    fun setUpstreamDns(context: Context, dns: String) {
        prefs(context).edit().putString(KEY_UPSTREAM_DNS, dns).apply()
    }

    fun getCustomDns(context: Context): String {
        return prefs(context).getString(KEY_CUSTOM_DNS, "94.140.14.14") ?: "94.140.14.14"
    }

    fun setCustomDns(context: Context, ip: String) {
        prefs(context).edit().putString(KEY_CUSTOM_DNS, ip.trim()).apply()
    }

    fun isHeuristicAiEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_HEURISTIC_AI, true)
    }

    fun setHeuristicAiEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HEURISTIC_AI, enabled).apply()
    }

    fun isYtAutoMuteEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_YT_AUTO_MUTE, false)
    }

    fun setYtAutoMuteEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_YT_AUTO_MUTE, enabled).apply()
    }

    fun isYtAdCenterBlockEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_YT_AD_CENTER_BLOCK, true)
    }

    fun setYtAdCenterBlockEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_YT_AD_CENTER_BLOCK, enabled).apply()
    }

    fun getLastSyncTime(context: Context): Long {
        return prefs(context).getLong(KEY_LAST_SYNC_TIME, 0L)
    }

    fun setLastSyncTime(context: Context, time: Long) {
        prefs(context).edit().putLong(KEY_LAST_SYNC_TIME, time).apply()
    }

    fun getBypassedApps(context: Context): Set<String> {
        return prefs(context).getStringSet(KEY_BYPASSED_APPS, emptySet()) ?: emptySet()
    }

    fun setBypassedApps(context: Context, apps: Set<String>) {
        prefs(context).edit().putStringSet(KEY_BYPASSED_APPS, apps).apply()
    }

    fun toggleAppBypass(context: Context, packageName: String): Boolean {
        val current = HashSet(getBypassedApps(context))
        val willBypass = if (current.contains(packageName)) {
            current.remove(packageName)
            false
        } else {
            current.add(packageName)
            true
        }
        setBypassedApps(context, current)
        return willBypass
    }

    fun getUpstreamDnsIp(context: Context): String {
        val selected = getUpstreamDns(context)
        return when {
            selected.contains("Cloudflare") -> "1.1.1.1"
            selected.contains("Quad9") -> "9.9.9.9"
            selected.contains("Google") -> "8.8.8.8"
            selected.contains("Custom") -> getCustomDns(context)
            else -> "94.140.14.14" // Default AdGuard DNS
        }
    }

    fun getDohUrl(context: Context): String {
        val selected = getUpstreamDns(context)
        return when {
            selected.contains("Cloudflare") -> "https://cloudflare-dns.com/dns-query"
            selected.contains("Quad9") -> "https://dns.quad9.net/dns-query"
            selected.contains("Google") -> "https://dns.google/dns-query"
            else -> "https://dns.adguard-dns.com/dns-query"
        }
    }

    /** Whether AdShield should auto-start the VPN when the device boots. Default: false. */
    fun isAutoStartEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_AUTO_START, false)
    }

    fun setAutoStartEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_START, enabled).apply()
    }

    /** Whether the persistent status notification in the notification bar is shown. Default: true. */
    fun isNotificationEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_SHOW_NOTIFICATION, true)
    }

    fun setNotificationEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_NOTIFICATION, enabled).apply()
    }

    /** Whether to automatically turn off Accessibility service when a bypassed app (e.g. banking) is opened. Default: true. */
    fun isAutoDisableAccessibilityEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_AUTO_DISABLE_ACCESSIBILITY, true)
    }

    fun setAutoDisableAccessibilityEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_DISABLE_ACCESSIBILITY, enabled).apply()
    }
}


