package com.kishan.adshield.util

import android.content.Context
import android.content.SharedPreferences
import java.net.InetAddress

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
    private const val KEY_STRICT_DOH = "key_strict_doh"
    private const val KEY_YT_AD_CENTER_BLOCK = "key_yt_ad_center_block"
    private const val KEY_AUTO_START = "key_auto_start_on_boot"
    private const val KEY_SHOW_NOTIFICATION = "key_show_notification"
    private const val KEY_AUTO_DISABLE_ACCESSIBILITY = "key_auto_disable_accessibility_on_bypass"
    private const val KEY_LOG_ALLOWED = "key_log_allowed_queries"
    private const val KEY_LOG_RETENTION_DAYS = "key_log_retention_days"
    private const val KEY_SELECTORS_URL = "key_selectors_url"
    private const val KEY_YT_SHORTS_SKIP = "key_yt_shorts_skip"
    private const val KEY_YT_COMPANION_CLOSE = "key_yt_companion_close"
    private const val KEY_SELECTOR_DUMP = "key_selector_dump"
    private const val KEY_META_SKIP = "key_meta_skip"
    private const val KEY_PRESETS_VERSION = "key_presets_version"
    private const val KEY_CENTER_AD_CLOSER = "key_center_ad_closer"
    private const val KEY_BROWSER_POPUP_SHIELD = "key_browser_popup_shield"
    private const val KEY_LINK_GUARDIAN = "key_link_guardian_enabled"
    private const val KEY_AUTO_RESET_NETWORK = "key_auto_reset_network"
    private const val KEY_AUTO_RESET_MODE = "key_auto_reset_mode"
    private const val KEY_SHIZUKU_SUPPORT = "key_shizuku_support_enabled"
    private const val KEY_AUTO_RESET_WAIT_SEC = "key_auto_reset_wait_sec"
    private const val KEY_AUTO_RESET_OFF_DELAY_SEC = "key_auto_reset_off_delay_sec"
    private const val KEY_AUTO_RESET_NOTIFY = "key_auto_reset_notify"
    private const val KEY_AUTO_RESET_COUNT_DAY = "key_auto_reset_count_day"
    private const val KEY_AUTO_RESET_COUNT = "key_auto_reset_count"
    private const val KEY_AUTO_RESET_LAST_TS = "key_auto_reset_last_ts"
    private const val KEY_ML_SENSITIVITY = "key_ml_sensitivity"
    private const val KEY_AUTO_UPDATE_CHECK = "key_auto_update_check"
    private const val KEY_LAST_NOTIFIED_UPDATE_TAG = "key_last_notified_update_tag"

    val AUTO_RESET_DURATION_OPTIONS = com.kishan.adshield.network.NetworkResetPolicy.DURATION_OPTIONS
    const val DEFAULT_AUTO_RESET_WAIT_SEC = com.kishan.adshield.network.NetworkResetPolicy.DEFAULT_WAIT_BEFORE_ON_SEC
    const val DEFAULT_AUTO_RESET_OFF_DELAY_SEC = com.kishan.adshield.network.NetworkResetPolicy.DEFAULT_AIRPLANE_OFF_DELAY_SEC
    const val ML_SENSITIVITY_RELAXED = "RELAXED"
    const val ML_SENSITIVITY_BALANCED = "BALANCED"
    const val ML_SENSITIVITY_STRICT = "STRICT"
    val ML_SENSITIVITY_OPTIONS = listOf(ML_SENSITIVITY_RELAXED, ML_SENSITIVITY_BALANCED, ML_SENSITIVITY_STRICT)

    const val DEFAULT_CUSTOM_DNS = "94.140.14.14"
    private const val ADGUARD_IP = "94.140.14.14"

    @Volatile
    private var cached: SharedPreferences? = null

    /** Device-protected prefs (readable before first unlock), resolved once and then cached. */
    private fun prefs(context: Context): SharedPreferences {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val app = context.applicationContext ?: context
            val deviceContext = if (app.isDeviceProtectedStorage) app else app.createDeviceProtectedStorageContext()
            try {
                deviceContext.moveSharedPreferencesFrom(app, PREFS_NAME)
            } catch (_: Exception) {
            }
            val p = deviceContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            cached = p
            return p
        }
    }

    /** Lets other components observe changes (e.g. the accessibility service rebuilding its package filter). */
    fun registerListener(context: Context, l: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs(context).registerOnSharedPreferenceChangeListener(l)

    fun unregisterListener(context: Context, l: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs(context).unregisterOnSharedPreferenceChangeListener(l)

    fun isVpnEnabled(context: Context) = prefs(context).getBoolean(KEY_VPN_ENABLED, false)
    fun setVpnEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_VPN_ENABLED, enabled).apply()

    fun isDohEnabled(context: Context) = prefs(context).getBoolean(KEY_DOH_ENABLED, true)
    fun setDohEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_DOH_ENABLED, enabled).apply()

    /** Strict DoH: never fall back to plaintext UDP when DoH fails (prevents downgrade attacks). Default: off. */
    fun isStrictDohEnabled(context: Context) = prefs(context).getBoolean(KEY_STRICT_DOH, false)
    fun setStrictDohEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_STRICT_DOH, enabled).apply()

    fun getUpstreamDns(context: Context): String =
        prefs(context).getString(KEY_UPSTREAM_DNS, "AdGuard (DoH/UDP)") ?: "AdGuard (DoH/UDP)"

    fun setUpstreamDns(context: Context, dns: String) =
        prefs(context).edit().putString(KEY_UPSTREAM_DNS, dns).apply()

    fun getCustomDns(context: Context): String =
        prefs(context).getString(KEY_CUSTOM_DNS, DEFAULT_CUSTOM_DNS) ?: DEFAULT_CUSTOM_DNS

    /** Stores the value only if it is a valid IP literal or an https:// DoH URL. Returns success. */
    fun setCustomDns(context: Context, value: String): Boolean {
        val v = value.trim()
        if (!isValidCustomDns(v)) return false
        prefs(context).edit().putString(KEY_CUSTOM_DNS, v).apply()
        return true
    }

    /** Accepts an IPv4/IPv6 literal (no DNS lookup is ever performed) or a valid https:// DoH endpoint. */
    fun isValidCustomDns(v: String): Boolean {
        if (v.startsWith("https://")) return isValidHttpsUrl(v)
        return isIpLiteral(v)
    }

    /** Validates that [u] is a syntactically valid https:// URL with a host and no whitespace/control chars. */
    fun isValidHttpsUrl(u: String): Boolean {
        if (u.length <= 10 || !u.startsWith("https://")) return false
        if (u.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) return false
        return try {
            val uri = java.net.URI(u)
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun isIpLiteral(v: String): Boolean {
        val ipv4 = Regex("^(25[0-5]|2[0-4]\\d|1?\\d?\\d)(\\.(25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}$")
        if (ipv4.matches(v)) return true
        if (v.contains(':') && v.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }) {
            return try { InetAddress.getByName(v); true } catch (_: Exception) { false } // literal: no lookup
        }
        return false
    }

    fun isHeuristicAiEnabled(context: Context) = prefs(context).getBoolean(KEY_HEURISTIC_AI, true)
    fun setHeuristicAiEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HEURISTIC_AI, enabled).apply()
        try { com.kishan.adshield.security.ThreatClassifier.clearCache() } catch (_: Throwable) {}
    }

    fun isYtAutoMuteEnabled(context: Context) = prefs(context).getBoolean(KEY_YT_AUTO_MUTE, false)
    fun setYtAutoMuteEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_YT_AUTO_MUTE, enabled).apply()

    fun isYtAdCenterBlockEnabled(context: Context) = prefs(context).getBoolean(KEY_YT_AD_CENTER_BLOCK, true)
    fun setYtAdCenterBlockEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_YT_AD_CENTER_BLOCK, enabled).apply()

    fun getLastSyncTime(context: Context) = prefs(context).getLong(KEY_LAST_SYNC_TIME, 0L)
    fun setLastSyncTime(context: Context, time: Long) =
        prefs(context).edit().putLong(KEY_LAST_SYNC_TIME, time).apply()

    fun getBypassedApps(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_BYPASSED_APPS, emptySet())?.toSet() ?: emptySet()

    fun setBypassedApps(context: Context, apps: Set<String>) =
        prefs(context).edit().putStringSet(KEY_BYPASSED_APPS, HashSet(apps)).apply()

    fun toggleAppBypass(context: Context, packageName: String): Boolean {
        val current = HashSet(getBypassedApps(context))
        val willBypass = if (current.contains(packageName)) {
            current.remove(packageName); false
        } else {
            current.add(packageName); true
        }
        setBypassedApps(context, current)
        return willBypass
    }

    /** IPv4/IPv6 address used for the plaintext-UDP upstream (and fallback when DoH is not strict). */
    fun getUpstreamDnsIp(context: Context): String {
        val selected = getUpstreamDns(context)
        return when {
            selected.contains("Cloudflare") -> "1.1.1.1"
            selected.contains("Quad9") -> "9.9.9.9"
            selected.contains("Google") -> "8.8.8.8"
            selected.contains("Custom") -> {
                val c = getCustomDns(context)
                if (isIpLiteral(c)) c else ADGUARD_IP // a DoH URL has no UDP address
            }
            else -> ADGUARD_IP
        }
    }

    /**
     * DoH endpoint for the current selection, or null when none applies
     * (Custom DNS with a plain IP -> plain UDP/53 to that IP).
     */
    fun getDohUrl(context: Context): String? {
        val selected = getUpstreamDns(context)
        return when {
            selected.contains("Cloudflare") -> "https://cloudflare-dns.com/dns-query"
            selected.contains("Quad9") -> "https://dns.quad9.net/dns-query"
            selected.contains("Google") -> "https://dns.google/dns-query"
            selected.contains("Custom") -> getCustomDns(context).takeIf { it.startsWith("https://") }
            else -> "https://dns.adguard-dns.com/dns-query"
        }
    }

    fun isAutoStartEnabled(context: Context) = prefs(context).getBoolean(KEY_AUTO_START, false)
    fun setAutoStartEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_AUTO_START, enabled).apply()

    /** When off the foreground notification is minimized (silent, no status-bar icon) - Android still requires one. */
    fun isNotificationEnabled(context: Context) = prefs(context).getBoolean(KEY_SHOW_NOTIFICATION, true)
    fun setNotificationEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_SHOW_NOTIFICATION, enabled).apply()

    fun isAutoDisableAccessibilityEnabled(context: Context) =
        prefs(context).getBoolean(KEY_AUTO_DISABLE_ACCESSIBILITY, true)

    fun setAutoDisableAccessibilityEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_AUTO_DISABLE_ACCESSIBILITY, enabled).apply()

    /** Whether allowed (non-blocked) queries are written to the log. Blocked ones are always logged. */
    fun isLogAllowedEnabled(context: Context) = prefs(context).getBoolean(KEY_LOG_ALLOWED, true)
    fun setLogAllowedEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_LOG_ALLOWED, enabled).apply()

    fun getLogRetentionDays(context: Context) = prefs(context).getInt(KEY_LOG_RETENTION_DAYS, 7)
    fun setLogRetentionDays(context: Context, days: Int) =
        prefs(context).edit().putInt(KEY_LOG_RETENTION_DAYS, days.coerceIn(1, 90)).apply()

    /** Auto-swipe past Shorts ads (YouTube app only). */
    fun isYtShortsSkipEnabled(context: Context) = prefs(context).getBoolean(KEY_YT_SHORTS_SKIP, true)
    fun setYtShortsSkipEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_YT_SHORTS_SKIP, enabled).apply()

    /** Close companion banners / cards shown under the player. */
    fun isYtCompanionCloseEnabled(context: Context) = prefs(context).getBoolean(KEY_YT_COMPANION_CLOSE, true)
    fun setYtCompanionCloseEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_YT_COMPANION_CLOSE, enabled).apply()

    /** Opt-in: scroll past sponsored posts in Facebook / Instagram (widens the accessibility scope to those apps). */
    fun isMetaSkipEnabled(context: Context) = prefs(context).getBoolean(KEY_META_SKIP, false)
    fun setMetaSkipEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_META_SKIP, enabled).apply()

    /** Which built-in blocklist presets were already offered, so deleted ones are not forced back. */
    fun getPresetsVersion(context: Context) = prefs(context).getInt(KEY_PRESETS_VERSION, 1)
    fun setPresetsVersion(context: Context, v: Int) = prefs(context).edit().putInt(KEY_PRESETS_VERSION, v).apply()

    /** Diagnostic: writes visible YouTube view ids/labels to logcat (tag AdShieldDump) so selectors can be fixed. Off by default. */
    fun isSelectorDumpEnabled(context: Context) = prefs(context).getBoolean(KEY_SELECTOR_DUMP, false)
    fun setSelectorDumpEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_SELECTOR_DUMP, enabled).apply()

    /** Optional https URL of a selectors.json that updates the YouTube/Spotify matching rules without a rebuild. */
    fun getSelectorsUrl(context: Context): String = prefs(context).getString(KEY_SELECTORS_URL, "") ?: ""
    fun setSelectorsUrl(context: Context, url: String): Boolean {
        val u = url.trim()
        if (u.isNotEmpty() && !isValidHttpsUrl(u)) return false
        prefs(context).edit().putString(KEY_SELECTORS_URL, u).apply()
        return true
    }

    /** Auto-dismiss center-screen modal and interstitial ads across apps once countdown/close button appears. Opt-in (expands accessibility scope). */
    fun isCenterAdCloserEnabled(context: Context) = prefs(context).getBoolean(KEY_CENTER_AD_CLOSER, false)
    fun setCenterAdCloserEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_CENTER_AD_CLOSER, enabled).apply()

    /** Aggressive browser pop-up, pop-under, and redirect shield. */
    fun isBrowserPopupShieldEnabled(context: Context) = prefs(context).getBoolean(KEY_BROWSER_POPUP_SHIELD, true)
    fun setBrowserPopupShieldEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_BROWSER_POPUP_SHIELD, enabled).apply()

    /** Link Guardian & Phishing Interceptor. */
    fun isLinkGuardianEnabled(context: Context) = prefs(context).getBoolean(KEY_LINK_GUARDIAN, true)
    fun setLinkGuardianEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_LINK_GUARDIAN, enabled).apply()

    const val AUTO_RESET_MODE_AIRPLANE = "AIRPLANE"
    const val AUTO_RESET_MODE_MOBILE_DATA = "MOBILE_DATA"
    const val AUTO_RESET_MODE_WIFI = "WIFI"
    val AUTO_RESET_MODES = listOf(AUTO_RESET_MODE_AIRPLANE, AUTO_RESET_MODE_MOBILE_DATA, AUTO_RESET_MODE_WIFI)

    /** Master opt-in switch for optional Shizuku integration across all supported features. */
    fun isShizukuSupportEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SHIZUKU_SUPPORT, false)

    fun setShizukuSupportEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_SHIZUKU_SUPPORT, enabled).apply()

    /** Auto reset network mode (AIRPLANE works everywhere; MOBILE_DATA and WIFI require Shizuku/Root). */
    fun getAutoResetMode(context: Context): String {
        val v = prefs(context).getString(KEY_AUTO_RESET_MODE, AUTO_RESET_MODE_AIRPLANE) ?: AUTO_RESET_MODE_AIRPLANE
        return if (v in AUTO_RESET_MODES) v else AUTO_RESET_MODE_AIRPLANE
    }

    fun setAutoResetMode(context: Context, mode: String) {
        val clean = if (mode in AUTO_RESET_MODES) mode else AUTO_RESET_MODE_AIRPLANE
        prefs(context).edit().putString(KEY_AUTO_RESET_MODE, clean).apply()
    }

    /** Auto reset network by cycling Airplane Mode ON/OFF when mobile network drops. */
    fun isAutoResetNetworkEnabled(context: Context) = prefs(context).getBoolean(KEY_AUTO_RESET_NETWORK, false)
    fun setAutoResetNetworkEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_AUTO_RESET_NETWORK, enabled).apply()

    /** Delay (seconds) to wait after losing mobile network before enabling Airplane Mode. */
    fun getAutoResetWaitSec(context: Context): Int =
        sanitizeAutoResetDuration(prefs(context).getInt(KEY_AUTO_RESET_WAIT_SEC, DEFAULT_AUTO_RESET_WAIT_SEC), DEFAULT_AUTO_RESET_WAIT_SEC)

    fun setAutoResetWaitSec(context: Context, seconds: Int) =
        prefs(context).edit().putInt(KEY_AUTO_RESET_WAIT_SEC, sanitizeAutoResetDuration(seconds, DEFAULT_AUTO_RESET_WAIT_SEC)).apply()

    /** Duration (seconds) to keep Airplane Mode ON before turning it back OFF. */
    fun getAutoResetOffDelaySec(context: Context): Int =
        sanitizeAutoResetDuration(prefs(context).getInt(KEY_AUTO_RESET_OFF_DELAY_SEC, DEFAULT_AUTO_RESET_OFF_DELAY_SEC), DEFAULT_AUTO_RESET_OFF_DELAY_SEC)

    fun setAutoResetOffDelaySec(context: Context, seconds: Int) =
        prefs(context).edit().putInt(KEY_AUTO_RESET_OFF_DELAY_SEC, sanitizeAutoResetDuration(seconds, DEFAULT_AUTO_RESET_OFF_DELAY_SEC)).apply()

    fun sanitizeAutoResetDuration(seconds: Int, fallback: Int): Int =
        com.kishan.adshield.network.NetworkResetPolicy.sanitizeDuration(seconds, fallback)

    /** Quiet notification whenever Auto reset network cycles Airplane Mode. */
    fun isAutoResetNotifyEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_RESET_NOTIFY, true)

    fun setAutoResetNotifyEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_AUTO_RESET_NOTIFY, enabled).apply()

    private fun todayKey(): String =
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    fun getAutoResetCountToday(context: Context): Int {
        val p = prefs(context)
        return if (p.getString(KEY_AUTO_RESET_COUNT_DAY, null) == todayKey()) p.getInt(KEY_AUTO_RESET_COUNT, 0) else 0
    }

    fun getAutoResetLastTimestamp(context: Context): Long =
        prefs(context).getLong(KEY_AUTO_RESET_LAST_TS, 0L)

    fun recordAutoResetCompleted(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val p = prefs(context)
        val today = todayKey()
        val prev = if (p.getString(KEY_AUTO_RESET_COUNT_DAY, null) == today) p.getInt(KEY_AUTO_RESET_COUNT, 0) else 0
        p.edit()
            .putString(KEY_AUTO_RESET_COUNT_DAY, today)
            .putInt(KEY_AUTO_RESET_COUNT, prev + 1)
            .putLong(KEY_AUTO_RESET_LAST_TS, nowMs)
            .apply()
    }

    /** On-device ML risk scorer sensitivity: RELAXED (88), BALANCED (82), STRICT (72). */
    fun getMlSensitivity(context: Context): String {
        val v = prefs(context).getString(KEY_ML_SENSITIVITY, ML_SENSITIVITY_BALANCED) ?: ML_SENSITIVITY_BALANCED
        return if (v in ML_SENSITIVITY_OPTIONS) v else ML_SENSITIVITY_BALANCED
    }

    fun setMlSensitivity(context: Context, value: String) {
        val clean = if (value in ML_SENSITIVITY_OPTIONS) value else ML_SENSITIVITY_BALANCED
        prefs(context).edit().putString(KEY_ML_SENSITIVITY, clean).apply()
        try { com.kishan.adshield.security.ThreatClassifier.clearCache() } catch (_: Throwable) {}
    }

    fun getMlDomainThreshold(context: Context): Int = when (getMlSensitivity(context)) {
        ML_SENSITIVITY_RELAXED -> com.kishan.adshield.security.OnDeviceRiskModel.DOMAIN_THRESHOLD_RELAXED
        ML_SENSITIVITY_STRICT -> com.kishan.adshield.security.OnDeviceRiskModel.DOMAIN_THRESHOLD_STRICT
        else -> com.kishan.adshield.security.OnDeviceRiskModel.DOMAIN_THRESHOLD_BALANCED
    }

    fun getMlUrlThreshold(context: Context): Int = when (getMlSensitivity(context)) {
        ML_SENSITIVITY_RELAXED -> com.kishan.adshield.security.OnDeviceRiskModel.URL_THRESHOLD_RELAXED
        ML_SENSITIVITY_STRICT -> com.kishan.adshield.security.OnDeviceRiskModel.URL_THRESHOLD_STRICT
        else -> com.kishan.adshield.security.OnDeviceRiskModel.URL_THRESHOLD_BALANCED
    }

    /** Periodic background update check (runs inside the 12-hour sync worker when a token is built in). */
    fun isAutoUpdateCheckEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_UPDATE_CHECK, true)

    fun setAutoUpdateCheckEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_AUTO_UPDATE_CHECK, enabled).apply()

    fun getLastNotifiedUpdateTag(context: Context): String =
        prefs(context).getString(KEY_LAST_NOTIFIED_UPDATE_TAG, "") ?: ""

    fun setLastNotifiedUpdateTag(context: Context, tag: String) =
        prefs(context).edit().putString(KEY_LAST_NOTIFIED_UPDATE_TAG, tag).apply()
}
